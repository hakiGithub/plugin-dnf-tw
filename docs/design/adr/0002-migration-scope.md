# ADR-0002: 移植范围与模块取舍

- 状态：已接受
- 日期：2026-08-17
- 源项目：`D:\program\open_source\dnf-console-main`（Go + gin + gorm / Vue3 + EP）

## 移植模块

| 模块 | 源位置 | 去向 |
|---|---|---|
| 仪表盘（统计/Top5/图表） | `biz/dash/*` | `/api/plugin/dnf_tw/dashboard/**`，充值图表改用插件自记的 ExtensionClient 充值日志 |
| 账号管理（列表/创建/编辑/删除/充值/改密/重置建角色） | `biz/gm/service/accounts.go` | `/api/plugin/dnf_tw/accounts/**` |
| 角色管理（查询/QP/PVP 编辑） | `biz/gm/service/roles.go` | `/api/plugin/dnf_tw/roles/**` |
| GM 邮件（letter + postal 双表） | `biz/gm/service/email.go` | `/api/plugin/dnf_tw/roles/{characNo}/email` |
| 角色任务重置 | `biz/gm/service/task.go` | `/api/plugin/dnf_tw/roles/{characNo}/tasks` |
| 物品代码（gold 字典） | `biz/gm/service/gold_init.go` + `source/gold.txt` | 复制 gold.txt 到插件 resources；首次访问空表时导入 `taiwan_cain_2nd.gold` |
| 充值日志 | `biz/log/*` | 充值动作由插件写 ExtensionClient 日志资源；查询接口走 ExtensionClient list |
| 操作日志 | `biz/log/*`（gin middleware 记录） | 插件控制器内显式记录到 ExtensionClient 日志资源 |

## 丢弃模块及理由

| 模块 | 理由 |
|---|---|
| console 自身登录/JWT/用户/角色/casbin RBAC（`biz/user/*`、`middleware/casbin_rbac.go`） | 平台已有统一认证与权限体系 |
| client 登录/注册服务（`biz/client/*`，RSA 握手） | 用户未选择；游戏客户端直连游戏服的既有链路，与平台管理面无关。如需可作为后续项 |
| 拍卖行开关（`biz/gm/service/auction.go`） | 用户未选择；记为后续项（涉及额外两个库 taiwan_cain_auction_gold/cera 与按月分表） |
| Windows 服务守护（`cmds`、daemon） | 由平台的实例启停管理承担 |

## 行为差异说明

- 角色名乱码修正：源项目用 `CONVERT(BINARY(CONVERT(charac_name USING latin1)) USING utf8)` 修正 latin1 乱码，移植保留该 SQL。
- 密码哈希：与源项目一致使用裸 MD5（游戏端校验要求），不改算法。
- 充值图表的"按月汇总"：源项目用 SQLite `strftime` 查自己的 recharge_log；移植后数据在 ExtensionClient 资源的 spec JSON 中，改为读出后在 Java 侧按月聚合（量级为 GM 操作日志，规模可控）。
- 充值语义：源项目 `RechargeAccount` 是**直接设置** cera/cera_point 值（UPDATE 为传入值），不是增量，移植保持一致并在前端文案标注"设置为"。

## 后续项（不在第一版）

拍卖行管理、client 登录服务、批量邮件（可接入平台 TaskHandler 异步化）。
