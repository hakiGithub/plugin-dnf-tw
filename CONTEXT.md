# CONTEXT

dnf-tw 插件领域术语表。游戏库表结构与业务术语（五库、UID/m_id、charac_no 等）见 [docs/glossary.md](docs/glossary.md)。

## 连接与实例管理

| 术语 | 定义 |
|---|---|
| **实例（Instance）** | 平台部署向导创建的一套 dnf_tw 游戏服（docker-compose 部署，自带 MySQL）。一个平台可同时存在多个 dnf_tw 实例，各自独立一套游戏库。 |
| **自动解析（Auto-resolution）** | 插件从实例登记信息推导其数据库连接端点的过程，无需人工登记。解析不到时由人工兜底。 |
| **连接档案（Connection Profile）** | 人工登记的一份数据库连接信息。可独立存在（服务平台外的服务器），也可关联某个实例。 |
| **接管（Override）** | 连接档案关联实例后，该实例的一切数据访问改走档案所载连接，自动解析对它不再生效。 |
| **直连（Direct）** | 插件直接访问数据库端口（host:port）的通道模式。 |
| **隧道（Tunnel）** | 经 SSH 端口转发访问数据库的通道模式，数据库端口无需对外暴露。自动解析的实例默认走隧道。 |
| **连接参数签名（Connection Signature）** | 一份连接全部有效参数的摘要，用于识别"是否还是同一条连接"；参数变更即视为新连接，旧连接自行废弃。 |
| **连接源（Connection Source）** | 一次数据访问的来源选择：自动解析的实例或人工登记的连接档案。页面、任务和日志都用它指代"当前操作哪一套五库"。 |

## 服务端版本

| 术语 | 定义 |
|---|---|
| **实例版本包（Server Version Package）** | 带 `manifest.json` 的 ZIP，可包含 PVF、`df_game_r`、DP2、启动脚本和密钥；仅实例连接源可执行替换。 |
| **版本包预检（Package Inspection）** | 在停止实例前校验清单、路径、摘要和限制，并展示实例目标路径及是否触发启动脚本检查。 |
| **版本替换（Version Apply）** | 停止实例、覆盖包内文件、按需修复 DP2 启动脚本并重新启动的异步任务；失败不自动回滚。 |
| **DP2 合并覆盖（DP2 Merge）** | 将包内 `dp2/**` 逐文件写到实例 `dp/**`，不清空目标目录中未出现在包内的文件。 |
| **启动脚本修复（Startup Script Repair）** | 将 `LD_PRELOAD` 调整为 dnf-custom 所需的 jemalloc、glibc compat、DP2 preload 与 frida 顺序。 |

## 数据访问

| 术语 | 定义 |
|---|---|
| **五库（Five Game Databases）** | 一套 dnf_tw 实例自带的 5 个 MySQL 库：`d_taiwan` / `taiwan_cain` / `taiwan_cain_2nd` / `taiwan_billing` / `taiwan_login`。同实例的五库共用同一端点与凭证，仅库名不同。 |
| **单实例模式（Legacy Single-Instance Mode）** | 经环境变量配置唯一一组连接、不区分实例的早期模式。已随多实例模型落地而移除（ADR-0003）。 |
