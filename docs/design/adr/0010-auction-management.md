# ADR-0010: 拍卖行管理（扫货/补货/启停，移植 auction_agent_27.py）

- 状态：已接受
- 日期：2026-08-23
- 源：`D:\program\ai\auction\auction_agent_27.py`（Python，鱼尾服 centos 环境的 cron 脚本）

## 决策

### 仅实例源可用

启停命令是**宿主机上的 docker exec**（`killall df_auction_r` / `start_auction.sh`），
需要 hostId → 只有平台实例源能解析。档案源调用拍卖行接口直接拒绝（前端也禁用入口）。
字典/白名单等纯 DB 操作理论上档案可用，但为避免半可用状态，整个拍卖行模块统一仅实例。

### 数据库（与源脚本一致的三个库）

- `taiwan_cain_auction_gold`（可配）：`auction_main`（拍卖行主表，读写）
- `frida`（自动建库建表，源脚本 init 逻辑移植）：
  - `pending_mail`：扫货退款邮件（游戏端 frida.js 消费，**不是**我们的 postal——保持原机制）
  - `auction_whitelist`：白名单（item_id/cname/system_price/quantity/stack_size/upgrade/endurance/seal_flag）
  - `auction_system_config`：系统上架者身份（id=1 默认行）

### 主流程 runOnce（顺序与算式 1:1 移植）

1. **停**：`FileAccessService.executeCommand(hostId, stopCmd)`
2. **扫货**：白名单内、owner_type=0、`unit_price < system_price × random(0.8,1.2)` 的拍卖记录
   → 退款 = 成交价 − 3% 手续费 + 押金 10000 → 插 `frida.pending_mail` → 删 `auction_main`
3. **补货+续期**：不足 2h 过期的系统物品续期到 +24h；按白名单把系统上架补齐
   （条数 = ceil(quantity/stack_size)，末条不满堆；单价 = system_price × random(0.8,1.2)，
   一口价 = system_price × 数量；binary 列按源脚本 UNHEX 填零）
4. **启**：`executeCommand(hostId, startCmd)`

### 配置

每实例一份，ExtensionClient `MODEL_ISOLATED` 资源 `AuctionConfigResource`：
stopCmd / startCmd / auctionDb（默认 taiwan_cain_auction_gold）。默认值取自源 config.yaml 的 docker exec 命令。

### 执行形态

- 手动：任务中心 TaskHandler（type=auctionRun，异步 + 进度日志）
- 定时：ScheduledTaskHandler（key=auctionRun）+ 插件页创建计划（同泡点模式，ADR-0008）
- 白名单商品选择：远程搜索 PVF 字典（ADR-0009 的 stackables/equipments），回填 item_id + 名称

## 风险与防护

- 补货/扫货均为直接写游戏表，操作日志全程记录（ExtensionClient）
- 停拍卖行后若后续步骤异常，finally 中仍尝试启动（源脚本无此保护，属修复）
- 全流程幂等：重复执行只是再次扫货/补齐差额
