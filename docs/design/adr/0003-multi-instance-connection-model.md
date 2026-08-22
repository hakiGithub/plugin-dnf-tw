# ADR-0003: 多实例连接模型（instanceId + 连接档案）

- 状态：已接受（平台能力已落地，见 ADR-0004）
- 日期：2026-08-18
- 关联：ADR-0001（自持 DataSource 架构保留，连接参数来源被本 ADR 取代）、ADR-0004（平台侧能力需求，平台侧 ADR-0009 已实施）

## 背景

插件移植期沿用"环境变量配置唯一一组连接"的单实例模式。多实例管理需求：平台部署向导可同时部署多套 dnf_tw 实例（每套 docker-compose 自带独立 MySQL，五库独立），GM 需按实例管理账号/角色/邮件/充值；另有平台外手工搭建的服务器需要纳管，且数据库端口通常不对公网暴露。

## 决策

### 连接来源（仅两个）

1. **自动解析**：按 instanceId 从实例登记信息推导端点。解析链：
   `configInfo.database`（平台部署时组装写入，见 ADR-0004）→ 裸 compose 变量回退
   （`configInfo.MYSQL_PORT` / `configInfo.DNF_DB_ROOT_PASSWORD`，兼容组装机制上线前部署的实例）。
   解析时校验 `instance.gameCode == dnf_tw`，防跨游戏越权探测。五库共用同一端点，仅库名不同。
2. **连接档案（DbProfile）**：人工登记，ExtensionClient `MODEL_ISOLATED` 资源。
   字段：名称、DB 端口/用户/密码、通道模式（直连/隧道）、SSH 凭据（密码/私钥二选一）、可选关联 instanceId。
   密码/私钥明文存 `ext_plugin_*` 表（与平台主机凭据明文存库先例一致）；前端展示打码，API 不回传明文（仅返回是否已设置）。

**接管**：档案关联 instanceId 后，该实例一切数据访问改走档案，自动解析对它不再生效。
请求不带 instanceId 时由页面选择档案（`/api/plugin/dnf_tw/profiles/{profileId}/...`）。

**删除环境变量单实例模式**：`DnfGameDbProperties` 的环境变量绑定与 `getConfigFields()` 的
`dTaiwan*` 4 个字段移除（新开发项目，无历史数据包袱）。

### 通道模式

- 自动实例默认**隧道**：SSH 登录实例所在宿主机，远端目标为宿主机视角 `127.0.0.1:{mysqlPort}`，
  数据库端口无需对外可达。
- 档案逐条可选直连/隧道；隧道经平台 `SshTunnelService` SPI 开启（见 ADR-0004），
  插件 jar 零 SSH 依赖（不 shade SSH 库）。

### 连接池

- 每实例×每库一个 Hikari 池（现有 SQL 不带库名前缀的 default-schema 语义保持不变，SQL 零改动），
  `maximumPoolSize` 降为 2，懒创建。
- **驱动加载陷阱（2026-08-19 实测）**：HikariCP 由宿主提供（宿主 classpath 无 MySQL 驱动），
  走 `DriverManager` 时调用方类加载器看不到插件 shaded 的驱动 → `No suitable driver`。
  必须在插件代码内直接 `new MysqlDataSource()` 交给 `HikariConfig.setDataSource()` 包装，
  绕开 DriverManager 注册发现机制。
- **字符串格式化陷阱**：`"a%s" + "b".formatted(x)` 优先级陷阱——`formatted` 只绑定最后一段字面量，
  前段占位符不替换（MySQL URL 解析器报 `URLDecoder: Incomplete trailing escape`）。拼接串必须整体加括号。
- 池与隧道按**连接参数签名**缓存：签名变化即销毁旧池旧隧道并立即重建（非惰性收缩）。
  签名含敏感原值（含 SSH 密码/私钥），仅供内存比对，禁止输出日志；
  注意不能用平台 `SshEndpoint.toString()` 参与签名（平台已脱敏，凭据变更不产生签名变化）。
- 钩子释放：`onInstanceUpdate`/`onInstanceDelete` 释放对应实例的池+隧道
  （Update 每次触发、平台无 diff，靠"全量失效+签名兜底"幂等）；插件 `onUnload()` 全量关闭
  （平台另有插件卸载强制关闭、删主机联动关闭两层兜底）。
- 无主动探活定时线程，断线由池的 connection-test 兜底。

### API 与前端

- 路径段路由：`/api/plugin/dnf_tw/instances/{instanceId}/accounts` 与
  `/api/plugin/dnf_tw/profiles/{profileId}/accounts` 同构。
- 新增"连接管理"菜单（`requireInstance=FALSE`）：自动实例列表（标注"自动"）+ 档案 CRUD（可关联实例）。
- 业务页（accounts/roles/email）改 `requireInstance=FALSE`，顶部连接源切换器
  （自动实例 + 档案分组列表）；当前源持久化 localStorage，无有效持久化时默认选第一个实例，
  其次第一个档案。
- dashboard 聚合全部自动实例（`listByGameCode("dnf_tw")`）+ 全部档案（含未关联实例的平台外服务器），
  失败实例降级标注"连接失败"徽标，不拖垮整页。
- 操作日志/充值日志 Spec 增加 `sourceKey` 字段（`instance:N` / `profile:N`，统一覆盖实例与档案
  两种来源），支持按源过滤（无历史数据迁移问题）。

## 后果

- 优点：连接信息两源清晰（自动解析/人工档案）；平台外服务器可纳管；数据库可不暴露公网；
  SQL 层零改动。
- 平台依赖已解除：ADR-0004 三项能力已在平台 v3.7.0（ADR-0009，2026-08-18）落地并重启验证——
  `SshTunnelService` SPI、`configInfo.database` 组装（部署与更新同路径）、`onInstanceUpdate` 钩子均可用。
- 遗留注意：平台 `onInstanceCreate` 在部署前触发（configInfo 尚无 database 节），插件保持懒建模型，
  勿在 Create 钩子预读 database。
