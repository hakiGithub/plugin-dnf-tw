package com.gameplatform.plugin.dnftw.auction;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.PluginLogService;
import com.gameplatform.plugin.extension.ExtensionClient;
import com.gameplatform.plugin.extension.ListOptions;
import com.gameplatform.plugin.service.FileAccessService;
import com.gameplatform.plugin.service.InstanceFileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import com.gameplatform.vo.InstanceVO;
import lombok.Data;

import java.io.File;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * 拍卖行管理（ADR-0010，移植 auction_agent_27.py）：
 * 停 → 扫货（白名单低价回收，frida.pending_mail 退款）→ 补货/续期 → 启。
 * 仅实例源（启停需宿主机 docker exec）。
 */
@Service
@RequiredArgsConstructor
public class AuctionService {

    private static final int DEPOSIT = 10_000;   // 上架押金
    private static final double FEE_RATE = 0.03; // 手续费 3%

    private final GameDbManager gameDb;
    private final DbConnectionResolver connectionResolver;
    private final ExtensionClient extensionClient;
    private final InstanceQueryService instanceQueryService;
    private final FileAccessService fileAccessService;
    private final InstanceFileService instanceFileService;
    private final PluginLogService logService;

    public record RunReport(int bought, int restocked, int renewed) { }

    // ==================== 配置 ====================

    /**
     * 实例生效配置：命令为空时按实例容器名自动生成（容器名解析链与平台
     * DockerInstanceSyncStrategy 对齐：runtime_metadata.containerName →
     * configInfo.containerName/CONTAINER_NAME/container_name → docker 兜底
     * game-instance-{id} → 实例名）。用户显式填写的命令原样生效。
     */
    public AuctionConfigSpec config(long instanceId) {
        AuctionConfigSpec spec = extensionClient.list(AuctionConfigResource.class, new ListOptions()).stream()
                .filter(r -> r.getSpec() != null && r.getSpec().getInstanceId() != null
                        && r.getSpec().getInstanceId() == instanceId)
                .findFirst()
                .map(r -> r.getSpec())
                .orElseGet(AuctionConfigSpec::new);
        if (spec.getAuctionDb() == null || spec.getAuctionDb().isBlank()) {
            spec.setAuctionDb(new AuctionConfigSpec().getAuctionDb());
        }
        if (spec.getPriceJitter() <= 0) {
            spec.setPriceJitter(new AuctionConfigSpec().getPriceJitter());
        }
        if (spec.getStopCmd() == null || spec.getStopCmd().isBlank()
                || spec.getStartCmd() == null || spec.getStartCmd().isBlank()) {
            String container = resolveContainerName(instanceId);
            String prefix = "docker exec -w /home/neople/auction " + container + " ";
            if (spec.getStopCmd() == null || spec.getStopCmd().isBlank()) {
                spec.setStopCmd(prefix + "killall -9 df_auction_r");
            }
            if (spec.getStartCmd() == null || spec.getStartCmd().isBlank()) {
                spec.setStartCmd(prefix + "/data/run/start_auction.sh");
            }
        }
        return spec;
    }

    /** 实例容器名（与平台 DockerInstanceSyncStrategy 的解析链保持一致） */
    private String resolveContainerName(long instanceId) {
        InstanceVO instance = instanceQueryService.getInstanceById(instanceId);
        if (instance == null) {
            throw new IllegalArgumentException("实例不存在：" + instanceId);
        }
        Map<String, Object> runtime = instance.getRuntimeMetadata();
        if (runtime != null && runtime.get("containerName") instanceof String s && !s.isBlank()) {
            return s;
        }
        Map<String, Object> config = instance.getConfigInfo();
        if (config != null) {
            for (String key : new String[]{"containerName", "CONTAINER_NAME", "container_name"}) {
                if (config.get(key) instanceof String s && !s.isBlank()) {
                    return s;
                }
            }
        }
        if ("docker".equalsIgnoreCase(instance.getDeployType())) {
            return "game-instance-" + instanceId;
        }
        return instance.getInstanceName();
    }

    public void saveConfig(long instanceId, AuctionConfigSpec spec, String operator,
                           jakarta.servlet.http.HttpServletRequest request) {
        spec.setInstanceId(instanceId);
        AuctionConfigResource existing = extensionClient.list(AuctionConfigResource.class, new ListOptions()).stream()
                .filter(r -> r.getSpec() != null && r.getSpec().getInstanceId() != null
                        && r.getSpec().getInstanceId() == instanceId)
                .findFirst().orElse(null);
        if (existing != null) {
            existing.setSpec(spec);
            extensionClient.update(existing);
        } else {
            AuctionConfigResource r = new AuctionConfigResource();
            r.setName("auction-config-instance-" + instanceId);
            r.setSpec(spec);
            extensionClient.create(r);
        }
        logService.operateLog("instance:" + instanceId, operator, "拍卖行配置", spec.toString(), request);
    }

    // ==================== frida 表初始化（源脚本 init 逻辑） ====================

    public void initTables(DbConnection conn) {
        JdbcTemplate server = gameDb.database(conn, "information_schema");
        server.execute("CREATE DATABASE IF NOT EXISTS frida DEFAULT CHARSET utf8");
        JdbcTemplate frida = gameDb.database(conn, "frida");
        frida.execute("""
                CREATE TABLE IF NOT EXISTS pending_mail (
                  id int AUTO_INCREMENT PRIMARY KEY,
                  charac_no int NOT NULL,
                  title varchar(64) NOT NULL,
                  text varchar(255) NOT NULL,
                  gold int NOT NULL DEFAULT 0,
                  status tinyint NOT NULL DEFAULT 0,
                  created_at datetime NULL,
                  KEY idx_status (status))""");
        frida.execute("""
                CREATE TABLE IF NOT EXISTS auction_whitelist (
                  item_id int unsigned NOT NULL PRIMARY KEY,
                  cname varchar(64) DEFAULT NULL,
                  system_price int NOT NULL,
                  quantity int NOT NULL DEFAULT 1,
                  stack_size int NOT NULL DEFAULT 1,
                  upgrade tinyint unsigned DEFAULT 0,
                  endurance smallint unsigned DEFAULT 35,
                  seal_flag tinyint unsigned DEFAULT 1)""");
        frida.execute("""
                CREATE TABLE IF NOT EXISTS auction_system_config (
                  id tinyint PRIMARY KEY DEFAULT 1,
                  owner_id int NOT NULL DEFAULT 0,
                  owner_name varchar(20) NOT NULL DEFAULT '系统',
                  owner_nexon_id varchar(25) NOT NULL DEFAULT '0',
                  owner_type tinyint NOT NULL DEFAULT 1)""");
        frida.update("INSERT IGNORE INTO auction_system_config (id) VALUES (1)");
    }

    // ==================== 白名单 CRUD ====================

    @Data
    public static class WhitelistItem {
        private int itemId;
        private String cname;
        private int systemPrice;
        private int quantity;
        private int stackSize;
        private int upgrade;
        private int endurance;
        private int sealFlag;
    }

    /** 白名单分页 + keyword（cname/item_id 过滤） */
    public Map<String, Object> whitelistPage(DbConnection conn, String keyword, int page, int size) {
        initTables(conn);
        String where = " WHERE 1=1";
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            where += " AND (cname LIKE ? OR CAST(item_id AS CHAR) LIKE ?)";
            args.add("%" + keyword + "%");
            args.add("%" + keyword + "%");
        }
        JdbcTemplate frida = gameDb.database(conn, "frida");
        Long total = frida.queryForObject("SELECT COUNT(*) FROM auction_whitelist" + where, Long.class, args.toArray());
        List<Object> qArgs = new ArrayList<>(args);
        qArgs.add(size);
        qArgs.add((page - 1) * size);
        List<WhitelistItem> records = frida.query(
                "SELECT item_id, cname, system_price, quantity, stack_size, upgrade, endurance, seal_flag " +
                        "FROM auction_whitelist" + where + " ORDER BY item_id LIMIT ? OFFSET ?",
                (rs, i) -> {
                    WhitelistItem w = new WhitelistItem();
                    w.setItemId(rs.getInt(1));
                    w.setCname(rs.getString(2));
                    w.setSystemPrice(rs.getInt(3));
                    w.setQuantity(rs.getInt(4));
                    w.setStackSize(rs.getInt(5));
                    w.setUpgrade(rs.getInt(6));
                    w.setEndurance(rs.getInt(7));
                    w.setSealFlag(rs.getInt(8));
                    return w;
                }, qArgs.toArray());
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", records);
        resp.put("total", total != null ? total : 0);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    public List<WhitelistItem> whitelist(DbConnection conn) {
        initTables(conn);
        return gameDb.database(conn, "frida").query(
                "SELECT item_id, cname, system_price, quantity, stack_size, upgrade, endurance, seal_flag " +
                        "FROM auction_whitelist ORDER BY item_id",
                (rs, i) -> {
                    WhitelistItem w = new WhitelistItem();
                    w.setItemId(rs.getInt(1));
                    w.setCname(rs.getString(2));
                    w.setSystemPrice(rs.getInt(3));
                    w.setQuantity(rs.getInt(4));
                    w.setStackSize(rs.getInt(5));
                    w.setUpgrade(rs.getInt(6));
                    w.setEndurance(rs.getInt(7));
                    w.setSealFlag(rs.getInt(8));
                    return w;
                });
    }

    public void saveWhitelist(DbConnection conn, WhitelistItem item, String operator,
                              jakarta.servlet.http.HttpServletRequest request) {
        initTables(conn);
        gameDb.database(conn, "frida").update(
                "INSERT INTO auction_whitelist " +
                        "(item_id, cname, system_price, quantity, stack_size, upgrade, endurance, seal_flag) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE cname = VALUES(cname), system_price = VALUES(system_price), " +
                        "quantity = VALUES(quantity), stack_size = VALUES(stack_size), upgrade = VALUES(upgrade), " +
                        "endurance = VALUES(endurance), seal_flag = VALUES(seal_flag)",
                item.getItemId(), item.getCname(), item.getSystemPrice(), item.getQuantity(),
                item.getStackSize(), item.getUpgrade(), item.getEndurance(), item.getSealFlag());
        logService.operateLog(conn.sourceKey(), operator, "拍卖行白名单",
                "item=" + item.getItemId() + " " + item.getCname(), request);
    }

    public void deleteWhitelist(DbConnection conn, int itemId, String operator,
                                jakarta.servlet.http.HttpServletRequest request) {
        gameDb.database(conn, "frida").update("DELETE FROM auction_whitelist WHERE item_id = ?", itemId);
        logService.operateLog(conn.sourceKey(), operator, "拍卖行白名单删除", "item=" + itemId, request);
    }

    // ==================== 主流程 ====================

    /** 拍卖行状态（当月分表存在 = 拍卖行数据可用，借鉴 C# 判定法） */
    public Map<String, Object> state(DbConnection conn, long instanceId) {
        initTables(conn);
        AuctionConfigSpec cfg = config(instanceId);
        JdbcTemplate auction = gameDb.database(conn, cfg.getAuctionDb());
        Map<String, Object> resp = new HashMap<>();
        try {
            resp.put("listedTotal", auction.queryForObject("SELECT COUNT(*) FROM auction_main", Long.class));
            resp.put("systemListed", auction.queryForObject(
                    "SELECT COUNT(*) FROM auction_main WHERE owner_type = 1", Long.class));
            resp.put("pendingMail", gameDb.database(conn, "frida").queryForObject(
                    "SELECT COUNT(*) FROM pending_mail WHERE status = 0", Long.class));
        } catch (Exception e) {
            resp.put("error", e.getMessage());
        }
        return resp;
    }

    /** 实例容器内拉取 Script.pvf 到本地临时文件（PVF 导入用，ADR-0009） */
    public String fetchPvf(long instanceId, Consumer<String> log) {
        for (String rel : new String[]{"Script.pvf", "data/Script.pvf"}) {
            try {
                if (!instanceFileService.exists(instanceId, rel)) {
                    continue;
                }
                File tmp = File.createTempFile("dnf-tw-script-", ".pvf");
                tmp.deleteOnExit();
                instanceFileService.downloadFile(instanceId, rel, tmp.getAbsolutePath());
                log.accept("已从实例 " + instanceId + " 下载 " + rel + "（" + tmp.length() / 1024 / 1024 + " MB）");
                return tmp.getAbsolutePath();
            } catch (Exception e) {
                log.accept("尝试 " + rel + " 失败：" + e.getMessage());
            }
        }
        throw new IllegalArgumentException("实例数据目录下未找到 Script.pvf（尝试过 Script.pvf / data/Script.pvf），请改用手动上传");
    }

    public RunReport runOnce(long instanceId, Consumer<String> log) {
        InstanceVO instance = instanceQueryService.getInstanceById(instanceId);
        if (instance == null || instance.getHostId() == null) {
            throw new IllegalArgumentException("实例不存在或未关联宿主机（拍卖行仅实例源）");
        }
        Long hostId = instance.getHostId();
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        AuctionConfigSpec cfg = config(instanceId);
        initTables(conn);

        JdbcTemplate auction = gameDb.database(conn, cfg.getAuctionDb());
        JdbcTemplate frida = gameDb.database(conn, "frida");

        int bought;
        RunReport report;
        boolean stopped = false;
        try {
            // [1/4] 停
            log.accept("[1/4] 关闭拍卖行...");
            exec(hostId, cfg.getStopCmd(), log);
            stopped = true;

            // [2/4] 扫货
            bought = buyUnderpriced(auction, frida, cfg, log);

            // [3/4] 补货 + 续期
            int renewed = renewNearExpiry(auction, frida, log);
            int restocked = restock(auction, frida, cfg, log);
            report = new RunReport(bought, restocked, renewed);
        } finally {
            if (stopped) {
                // 源脚本无此保护：异常也要把拍卖行拉起来
                log.accept("[4/4] 开启拍卖行...");
                try {
                    exec(hostId, cfg.getStartCmd(), log);
                } catch (Exception e) {
                    log.accept("启动拍卖行失败：" + e.getMessage() + " —— 请人工检查！");
                }
            }
        }
        logService.operateLog("instance:" + instanceId, "system", "拍卖行执行",
                "扫货 " + report.bought() + "，补货 " + report.restocked() + "，续期 " + report.renewed(), null);
        return report;
    }

    /** 扫货：白名单内玩家低价上架 → pending_mail 退款 → 删除记录 */
    private int buyUnderpriced(JdbcTemplate auction, JdbcTemplate frida, AuctionConfigSpec cfg,
                               Consumer<String> log) {
        log.accept("[2/4] 扫货（收购白名单内低价物品）...");
        double factor = 1.0 - cfg.getPriceJitter()
                + ThreadLocalRandom.current().nextDouble(cfg.getPriceJitter() * 2);
        List<Map<String, Object>> rows = auction.queryForList(
                "SELECT a.auction_id, a.owner_id, " +
                        "COALESCE(NULLIF(a.instant_price, -1), a.unit_price) AS sell_price, " +
                        "a.item_id, w.system_price, w.cname " +
                        "FROM auction_main a " +
                        "INNER JOIN frida.auction_whitelist w ON a.item_id = w.item_id " +
                        "WHERE a.owner_type = 0 AND a.unit_price < w.system_price * ?",
                factor);
        for (Map<String, Object> row : rows) {
            long auctionId = ((Number) row.get("auction_id")).longValue();
            int ownerId = ((Number) row.get("owner_id")).intValue();
            long sellPrice = row.get("sell_price") == null ? 0 : ((Number) row.get("sell_price")).longValue();
            int itemId = ((Number) row.get("item_id")).intValue();
            long systemPrice = ((Number) row.get("system_price")).longValue();
            String cname = (String) row.get("cname");
            sellPrice = sellPrice > 0 ? sellPrice : systemPrice;
            long fee = (long) (sellPrice * FEE_RATE);
            long gold = sellPrice - fee + DEPOSIT;
            String itemDesc = (cname != null && !cname.isEmpty() ? cname : "item_id=" + itemId);
            if (itemDesc.length() > 12) {
                itemDesc = itemDesc.substring(0, 12);
            }
            String text = "[您上架的 " + itemDesc + " 已被系统回收]\n  成交价 + " + sellPrice
                    + "\n  押金 + " + DEPOSIT + "\n  手续费 - " + fee + "\n共 " + gold + " 金币。";
            if (text.getBytes().length > 156) {
                text = "您上架的 " + itemDesc + " 已被系统回收，成交价 " + sellPrice + " 金币，共 " + gold + " 金币。";
            }
            frida.update("INSERT INTO pending_mail (charac_no, title, text, gold, status) VALUES (?, ?, ?, ?, 0)",
                    ownerId, "拍卖行", text, gold);
            auction.update("DELETE FROM auction_main WHERE auction_id = ?", auctionId);
            log.accept("  收购 auction_id=" + auctionId + " owner=" + ownerId + " gold=" + gold);
        }
        log.accept("  共处理 " + rows.size() + " 件");
        return rows.size();
    }

    /** 续期：不足 2h 过期的系统物品推到 +24h */
    private int renewNearExpiry(JdbcTemplate auction, JdbcTemplate frida, Consumer<String> log) {
        Map<String, Object> cfg = frida.queryForMap(
                "SELECT owner_id, owner_name, owner_nexon_id, owner_type FROM auction_system_config WHERE id = 1");
        long now = System.currentTimeMillis() / 1000;
        int renewed = auction.update(
                "UPDATE auction_main a SET a.occ_time = NOW(), a.expire_time = ? " +
                        "WHERE a.expire_time < ? AND a.owner_id = ? AND a.owner_name = ? " +
                        "AND a.owner_nexon_id = ? AND a.owner_type = ?",
                now + 24 * 3600, now + 2 * 3600,
                cfg.get("owner_id"), cfg.get("owner_name"), cfg.get("owner_nexon_id"), cfg.get("owner_type"));
        if (renewed > 0) {
            log.accept("  续期 " + renewed + " 件即将过期物品");
        }
        return renewed;
    }

    /** 补货：按白名单补齐系统上架（条数=ceil(quantity/stack_size)，末条不满堆，单价±jitter） */
    private int restock(JdbcTemplate auction, JdbcTemplate frida, AuctionConfigSpec cfg, Consumer<String> log) {
        log.accept("[3/4] 系统补货...");
        Map<String, Object> sys = frida.queryForMap(
                "SELECT owner_id, owner_name, owner_nexon_id, owner_type FROM auction_system_config WHERE id = 1");
        List<Map<String, Object>> whitelist = frida.queryForList(
                "SELECT item_id, system_price, quantity, stack_size, upgrade, endurance, seal_flag FROM auction_whitelist");
        long nextId = auction.queryForObject("SELECT COALESCE(MAX(auction_id), 0) + 1 FROM auction_main", Long.class);
        long expire = System.currentTimeMillis() / 1000 + 24 * 3600;
        int total = 0;

        List<Object[]> batch = new ArrayList<>();
        for (Map<String, Object> w : whitelist) {
            int itemId = ((Number) w.get("item_id")).intValue();
            long systemPrice = ((Number) w.get("system_price")).longValue();
            int quantity = ((Number) w.get("quantity")).intValue();
            int stackSize = Math.max(1, ((Number) w.get("stack_size")).intValue());
            int upgrade = w.get("upgrade") == null ? 0 : ((Number) w.get("upgrade")).intValue();
            int endurance = w.get("endurance") == null ? 35 : ((Number) w.get("endurance")).intValue();
            int sealFlag = w.get("seal_flag") == null ? 1 : ((Number) w.get("seal_flag")).intValue();
            int targetRecords = (quantity + stackSize - 1) / stackSize;

            Long current = auction.queryForObject(
                    "SELECT COUNT(*) FROM auction_main WHERE item_id = ? AND owner_type = ?",
                    Long.class, itemId, sys.get("owner_type"));
            int need = Math.max(0, targetRecords - (current != null ? current.intValue() : 0));
            for (int i = 0; i < need; i++) {
                int pos = (current != null ? current.intValue() : 0) + i;
                int addInfo = pos < targetRecords - 1 ? stackSize : quantity - (targetRecords - 1) * stackSize;
                double jitter = 1.0 - cfg.getPriceJitter()
                        + ThreadLocalRandom.current().nextDouble(cfg.getPriceJitter() * 2);
                double unitPrice = systemPrice * jitter;
                long instantPrice = systemPrice * addInfo;
                batch.add(new Object[]{nextId, expire, sys.get("owner_id"), sys.get("owner_name"),
                        sys.get("owner_type"), sys.get("owner_nexon_id"), instantPrice, sealFlag,
                        itemId, addInfo, upgrade, endurance, unitPrice});
                nextId++;
                total++;
            }
        }
        if (!batch.isEmpty()) {
            for (int i = 0; i < batch.size(); i += 200) {
                List<Object[]> part = batch.subList(i, Math.min(i + 200, batch.size()));
                auction.batchUpdate("INSERT INTO auction_main (auction_id, occ_time, expire_time, " +
                        "owner_id, owner_name, owner_type, owner_nexon_id, buyer_id, buyer_name, price, instant_price, " +
                        "seal_flag, item_id, add_info, upgrade, amplify_option, amplify_value, seal_cnt, endurance, " +
                        "extend_info, black_point, unit_price, random_option, roi_high_key, roi_low_key, " +
                        "seperate_upgrade, item_guid) VALUES " +
                        "(?, NOW(), ?, ?, ?, ?, ?, -1, '', -1, ?, ?, ?, ?, ?, 0, 0, 0, ?, 0, 0, ?, " +
                        "UNHEX(REPEAT('00', 14)), 0, 0, 0, UNHEX(REPEAT('00', 10)))", part);
            }
        }
        log.accept("  共补货 " + total + " 件");
        return total;
    }

    private void exec(Long hostId, String cmd, Consumer<String> log) {
        if (cmd == null || cmd.isBlank()) {
            log.accept("  未配置命令，跳过");
            return;
        }
        FileAccessService.CommandResult r = fileAccessService.executeCommand(hostId, cmd, 60_000);
        if (!r.isSuccess()) {
            throw new IllegalStateException("命令执行失败: " + cmd + " → " + r.getError());
        }
    }
}
