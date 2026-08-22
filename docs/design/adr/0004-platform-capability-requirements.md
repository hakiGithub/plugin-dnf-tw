# ADR-0004: 平台侧能力需求（dnf-tw 多实例依赖）

- 状态：已实施（平台侧对应 ADR-0009，平台 v3.7.0，2026-08-18 落地并重启验证）
- 日期：2026-08-18
- 关联：ADR-0003

dnf-tw 插件多实例连接模型对平台的三项需求，按依赖强度排序。

## 1. SshTunnelService SPI（硬依赖，已实施）

`backend/plugin` 接口（包名 `com.gameplatform.plugin.service.SshTunnelService`），
core 基于 `SshUtil` 的共享 SshClient/会话池 + Apache MINA SSHD 本地端口转发实现，
经插件子容器注入：

```java
public interface SshTunnelService {
    /** 用平台已登记主机的凭据开隧道 */
    TunnelHandle openByHost(Long hostId, String remoteHost, int remotePort);
    /** 用调用方自带凭据开隧道（宿主不落库、不写日志，插件连接档案场景） */
    TunnelHandle openWithCredentials(SshEndpoint ssh, String remoteHost, int remotePort);
    void close(TunnelHandle handle);
}
```

- `TunnelHandle(id, localPort, remoteHost, remotePort, ownerPluginId)`、
  `SshEndpoint(host, port, user, password, privateKey)`（record；三参便捷构造 port=22；
  toString 已脱敏）。
- 去重键 `(ownerPluginId, 凭据来源, remoteHost, remotePort)`：同插件同目标复用句柄+引用计数，
  跨插件不共享；`close()` 幂等，归零才真正关闭。
- 本地端口仅绑 `127.0.0.1`、OS 随机分配。
- **会话钉住**（与原始提议的差异）：`openByHost` 钉住会话、空闲回收器跳过——
  隧道流量不算会话活跃也不会被误杀，隧道**不做空闲回收**。
- 三层关闭兜底：close 归零 → 插件 stop/unload 宿主强制关闭全部句柄 → 宿主删主机联动关闭
  （仅平台凭据隧道）。
- 平台凭据（openByHost）与插件凭据（openWithCredentials）完全隔离，后者宿主不持久化。

## 2. configInfo.database 组装（已实施，插件侧另有裸变量回退）

落地细节（与提议一致的补充）：yml `dockerCompose.database` 声明为**变量名引用式**
（`portVar: MYSQL_PORT` / `passwordVar: DNF_DB_ROOT_PASSWORD`，另有 `port`/`password` 字面量兜底）；
`databases` 库名列表；随部署节纳入 ADR-0008 合并体系。

- 游戏元数据 yml 增加 database 声明段（声明式通用机制，其他带 DB 的游戏可复用），
  dnf_tw.yml 声明 `MYSQL_PORT`/`DNF_DB_ROOT_PASSWORD` 变量与五库名。
- `DockerComposeAdapter` 部署完成时按声明组装（用户输入值 > 默认值，与 .env 生成同源同规则）
  写入该实例**已有的 `configInfo` JSON 字段**（如 `configInfo.database = {type, host, port, user,
  password, databases[]}`）。
- 不新增表字段、不改 `InstanceVO`（`configInfo` 已透出）。
- 组装机制上线前部署的老实例由插件侧裸 compose 变量回退解析，无需重部署。

## 3. onInstanceUpdate 钩子（已实施，插件侧有签名兜底）

落地语义补充：`InstanceServiceImpl.updateInstance` 写回时与 `DockerComposeAdapter.deploy`
走**同一条组装路径**（部署与更新同构）；钩子实参为更新后的**完整新 configInfo**，
每次更新都触发、平台侧不做 diff（配置是否真变由插件自行比对）。
陷阱：`onInstanceCreate` 在部署前触发、其 configInfo 尚无 database 节——插件保持懒建模型。

- `GameEnhancementExtension` 增加 `default void onInstanceUpdate(Long instanceId, Map<String, Object> config)`，
  `InstanceServiceImpl.updateInstance` 处接线（与现有四个实例钩子同模式）。
- 插件消费：实例 configInfo 变更（改密码/端口）→ 主动失效对应连接池。

## 4. 已有能力确认（无需平台改动）

- `onInstanceCreate/Start/Stop/Delete` 四钩子已存在且已接线
  （`PluginLifecycleHook` + `InstanceServiceImpl`）；插件仅消费 Delete（关闭对应池+隧道），
  Create/Start/Stop 不消费（懒建 + 池兜底）。
- `InstanceQueryService.getInstanceById/listByGameCode`、`HostQueryService.getHostById`
  满足自动解析需求；`HostVO` 不含 SSH 凭据，凭据边界见第 1 条。
