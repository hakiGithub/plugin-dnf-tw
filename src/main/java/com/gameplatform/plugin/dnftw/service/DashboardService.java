package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.vo.InstanceVO;
import com.gameplatform.plugin.dnftw.extension.RechargeLogResource;
import com.gameplatform.plugin.dnftw.extension.RechargeLogSpec;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import com.gameplatform.plugin.extension.ExtensionClient;
import com.gameplatform.plugin.service.InstanceQueryService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 仪表盘统计（移植自 biz/dash/*）。充值数据来自插件自记的 ExtensionClient 日志（ADR-0002 行为差异），
 * 日志按连接源（sourceKey）过滤，天然支持多实例隔离。
 * <p>
 * 多实例聚合（ADR-0003 / Q7、Q15）：对象 = 自动实例（listByGameCode，接管感知）+
 * 未关联实例的档案；关联实例的档案即该实例的替身，不重复出现。失败来源降级标注，不拖垮整页。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final GameDbManager gameDb;
    private final ExtensionClient extensionClient;
    private final InstanceQueryService instanceQueryService;
    private final DbProfileService dbProfileService;
    private final DbConnectionResolver connectionResolver;

    @Data
    public static class StatCount {
        private long userTotal;
        private long characTotal;
        private long ceraTotal;
        private long ceraPointTotal;
    }

    @Data
    public static class TopInfo {
        private int uid;
        private String accountName;
        private long total;
    }

    @Data
    public static class ChartSeries {
        private List<String> date = new ArrayList<>();
        private List<Long> total = new ArrayList<>();
    }

    @Data
    public static class Chart {
        private ChartSeries cera = new ChartSeries();
        private ChartSeries ceraPoint = new ChartSeries();
    }

    /** 聚合总览单项：一个连接源的健康度与核心统计 */
    @Data
    public static class OverviewItem {
        private String sourceKey;
        private String name;
        private String kind;          // instance | profile
        private Long instanceId;
        private String profileId;
        private Long linkedInstanceId;
        private boolean connected;
        private String error;
        private StatCount stat;       // 连接失败时为 null
    }

    /** 多实例聚合总览：实例（接管感知）+ 未关联实例的档案，失败来源降级标注 */
    public List<OverviewItem> aggregate() {
        List<OverviewItem> items = new ArrayList<>();

        List<InstanceVO> instances = instanceQueryService.listByGameCode("dnf_tw");
        for (InstanceVO inst : instances) {
            try {
                DbConnection conn = connectionResolver.resolve(inst.getId(), null);
                OverviewItem item = baseItem(conn, inst.getInstanceName(), "instance");
                item.setInstanceId(inst.getId());
                if (conn.sourceKey().startsWith("profile:")) {
                    item.setName(inst.getInstanceName() + "（档案接管）");
                }
                items.add(probe(item, conn));
            } catch (Exception e) {
                OverviewItem failed = new OverviewItem();
                failed.setSourceKey("instance:" + inst.getId());
                failed.setName(inst.getInstanceName());
                failed.setKind("instance");
                failed.setInstanceId(inst.getId());
                failed.setConnected(false);
                failed.setError(e.getMessage());
                items.add(failed);
            }
        }

        for (DbProfileService.ProfileVO profile : dbProfileService.list()) {
            if (profile.getSpec() != null && profile.getSpec().getLinkedInstanceId() != null) {
                continue; // 关联实例的档案已作为该实例的替身出现
            }
            try {
                DbConnection conn = connectionResolver.resolve(null, profile.getId());
                OverviewItem item = baseItem(conn, profile.getName(), "profile");
                item.setProfileId(profile.getId());
                items.add(probe(item, conn));
            } catch (Exception e) {
                OverviewItem failed = new OverviewItem();
                failed.setSourceKey("profile:" + profile.getId());
                failed.setName(profile.getName());
                failed.setKind("profile");
                failed.setProfileId(profile.getId());
                failed.setConnected(false);
                failed.setError(e.getMessage());
                items.add(failed);
            }
        }
        return items;
    }

    private OverviewItem baseItem(DbConnection conn, String name, String kind) {
        OverviewItem item = new OverviewItem();
        item.setSourceKey(conn.sourceKey());
        item.setName(name);
        item.setKind(kind);
        return item;
    }

    /** 探测连接：失败时强制重建一次（隧道断开自愈路径）再测 */
    private OverviewItem probe(OverviewItem item, DbConnection conn) {
        try {
            item.setStat(statCount(conn));
            item.setConnected(true);
        } catch (Exception first) {
            try {
                gameDb.rebuild(conn);
                item.setStat(statCount(conn));
                item.setConnected(true);
            } catch (Exception second) {
                item.setConnected(false);
                item.setError(second.getMessage());
            }
        }
        return item;
    }

    public StatCount statCount(DbConnection conn) {
        StatCount sc = new StatCount();
        sc.setUserTotal(gameDb.dTaiwan(conn).queryForObject("SELECT COUNT(*) FROM accounts", Long.class));
        sc.setCharacTotal(gameDb.taiwanCain(conn).queryForObject(
                "SELECT COUNT(*) FROM charac_info WHERE delete_flag = 0", Long.class));
        for (RechargeLogResource r : extensionClient.listAll(RechargeLogResource.class)) {
            RechargeLogSpec spec = r.getSpec();
            if (spec == null || spec.getAction() == null
                    || !conn.sourceKey().equals(spec.getSourceKey())) {
                continue;
            }
            if (spec.getAction() == PluginLogService.ACTION_RECHARGE_CERA) {
                sc.setCeraTotal(sc.getCeraTotal() + orZero(spec.getNumber()));
            } else if (spec.getAction() == PluginLogService.ACTION_RECHARGE_CERA_POINT) {
                sc.setCeraPointTotal(sc.getCeraPointTotal() + orZero(spec.getNumber()));
            }
        }
        return sc;
    }

    public Map<String, Object> top5(DbConnection conn) {
        Map<Integer, Long> cera = new HashMap<>();
        Map<Integer, Long> ceraPoint = new HashMap<>();
        for (RechargeLogResource r : extensionClient.listAll(RechargeLogResource.class)) {
            RechargeLogSpec spec = r.getSpec();
            if (spec == null || spec.getUid() == null || spec.getAction() == null
                    || !conn.sourceKey().equals(spec.getSourceKey())) {
                continue;
            }
            Map<Integer, Long> target = spec.getAction() == PluginLogService.ACTION_RECHARGE_CERA
                    ? cera : ceraPoint;
            target.merge(spec.getUid(), (long) orZero(spec.getNumber()), Long::sum);
        }
        Map<String, Object> resp = new HashMap<>();
        resp.put("cera", topOf(conn, cera));
        resp.put("cera_point", topOf(conn, ceraPoint));
        return resp;
    }

    /** 当年按月充值汇总（Java 侧聚合，见 ADR-0002） */
    public Chart chart(DbConnection conn) {
        int year = LocalDateTime.now().getYear();
        long[] cera = new long[12];
        long[] ceraPoint = new long[12];
        for (RechargeLogResource r : extensionClient.listAll(RechargeLogResource.class)) {
            RechargeLogSpec spec = r.getSpec();
            if (spec == null || spec.getTime() == null || spec.getAction() == null
                    || !conn.sourceKey().equals(spec.getSourceKey())) {
                continue;
            }
            LocalDateTime t = LocalDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(spec.getTime()), ZoneId.systemDefault());
            if (t.getYear() != year) {
                continue;
            }
            long[] target = spec.getAction() == PluginLogService.ACTION_RECHARGE_CERA ? cera : ceraPoint;
            target[t.getMonthValue() - 1] += orZero(spec.getNumber());
        }
        Chart chart = new Chart();
        for (int i = 0; i < 12; i++) {
            String label = (i + 1) + "月";
            chart.getCera().getDate().add(label);
            chart.getCeraPoint().getDate().add(label);
            chart.getCera().getTotal().add(cera[i]);
            chart.getCeraPoint().getTotal().add(ceraPoint[i]);
        }
        return chart;
    }

    public String accountName(DbConnection conn, int uid) {
        List<String> names = gameDb.dTaiwan(conn).query(
                "SELECT accountname FROM accounts WHERE UID = ?", (rs, i) -> rs.getString(1), uid);
        return names.isEmpty() ? String.valueOf(uid) : names.get(0);
    }

    private List<TopInfo> topOf(DbConnection conn, Map<Integer, Long> totals) {
        return totals.entrySet().stream()
                .sorted(Map.Entry.<Integer, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(5)
                .map(e -> {
                    TopInfo t = new TopInfo();
                    t.setUid(e.getKey());
                    t.setAccountName(accountName(conn, e.getKey()));
                    t.setTotal(e.getValue());
                    return t;
                })
                .collect(Collectors.toList());
    }

    private int orZero(Integer v) {
        return v != null ? v : 0;
    }
}
