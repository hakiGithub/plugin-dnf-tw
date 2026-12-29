# plugin-dnf-tw

DNF 台服私服 GM 管理插件，为 [Game Platform Manager](https://github.com/hakiGithub/game_platform_manager) 提供账号、角色、邮件、点券、活动、拍卖行、PVF 字典与服务端版本管理能力。

功能设计移植自开源项目 `dnf-console`（Go + Gin + Gorm / Vue 3 + Element Plus），基于平台 PF4J（Spring 子容器）+ Wujie 微前端运行。

## 基本信息

| 项 | 值 |
|---|---|
| `plugin.id` | `plugin-dnf-tw` |
| `gameCode` | `dnf_tw` |
| 插件版本 | `1.0.0-SNAPSHOT` |
| 插件形态 | **平台级 GM 工具**：所有菜单 `requireInstance=false`，不强制绑定单个游戏实例 |
| 通信路线 | 直连游戏 MySQL（支持页面配置 SSH 隧道或 TCP 直连，可选关联实例） |
| REST 前缀 | `/api/plugin/dnf_tw/` |
| 前端开发端口 | `3120` |

## 功能特性

菜单由 `DnfTwExtension.getMenus()` 声明，共 11 项：

| 菜单 | 路由 | 说明 |
|---|---|---|
| 仪表盘 | `/dashboard` | 账号/角色总数、D 币与 D 点充值统计及按月图表、充值 Top5、游戏库连接健康检查 |
| 连接管理 | `/connections` | 维护数据库连接档案：直连 / SSH 隧道、连接测试、关联平台实例（接管实例请求）或纳管外部数据库 |
| 账号管理 | `/accounts` | 账号分页列表（角色数/金币/金库/D 币/D 点）、创建、编辑、删除、改密、点券充值（设为指定值）、重置建角色状态 |
| 角色管理 | `/roles` | 按 UID 查询角色（名称乱码自动修正）、修改 QP、修改 PVP 段位/点数、任务重置 |
| 邮件发放 | `/email` | GM 邮件（`letter` + `postal` 双表），物品字典懒加载（`gold.txt`），支持强化、锻造、异界属性与金币附件 |
| 在线监控 | `/online` | 游戏在线状态监控与查询 |
| 活动管理 | `/activities` | GM 活动配置与管理，配合定时任务执行 |
| 拍卖行 | `/auction` | 拍卖行数据查询与定时结算/处理（`AuctionRunScheduleHandler`） |
| 字典管理 | `/pvf` | PVF 物品与装备字典查询与维护 |
| 版本管理 | `/server-version` | 服务端 ZIP 版本包上传预检，PVF / `df_game_r` / DP2 / 启动脚本 / 密钥替换，异步执行与最近 200 条历史 |
| 日志查询 | `/logs` | 游戏充值日志查询，以及插件通过 `ExtensionClient` 自记录的操作审计日志 |

此外，插件通过 `ScheduledTaskHandler`（如 `BubbleGrantScheduleHandler`）与 `ScheduleController` 提供定时任务支持，并响应 `onInstanceUpdate` / `onInstanceDelete` 生命周期钩子维护关联实例的数据源状态。

## 数据库连接配置

插件需要访问 DNF 的 5 个游戏库：

| 数据库 | 用途 |
|---|---|
| `d_taiwan` | 账号、点券相关基础数据 |
| `taiwan_cain` | 角色数据 |
| `taiwan_cain_2nd` | 道具与邮件数据 |
| `taiwan_billing` | D 币 / 点券计费数据 |
| `taiwan_login` | 登录认证数据 |

### 连接档案（当前唯一配置入口）

游戏库连接通过插件内的 **「连接管理」** 页面（后端接口前缀 `/api/plugin/dnf_tw/connections`）维护，档案持久化在平台 `ExtensionClient`（`DbProfileResource`）中：

- **通道模式 `tunnelMode`**：
  - `tunnel`（默认）：通过 SSH 隧道连接数据库，需填写 SSH 主机、端口、用户及密码或 OpenSSH/PEM 私钥。此时 `dbHost`/`dbPort` 按 SSH 远端视角填写（默认同机数据库可填 `127.0.0.1`）。
  - `direct`：TCP 直连数据库，`dbHost`/`dbPort` 为插件进程（平台后端所在机器）可达的地址。
- **关联实例**：可设置 `linkedInstanceId` 关联平台实例；关联后该实例的请求优先走此档案，实例地址变更时插件自动刷新连接池。
- **敏感字段保护**：`dbPassword`、`sshPassword`、`sshPrivateKey` 不会通过 API 回传明文（仅返回是否已设置）；更新档案时对应字段留空表示保留原值。

> **迁移提示**：早期 ADR-0001 采用 `DNF_TW_*` 环境变量注入连接的方式已被连接档案取代，当前代码不再读取 `DNF_TW_*` 环境变量。升级插件后请在「连接管理」页面创建连接档案。

MySQL JDBC 驱动（`mysql-connector-j`）由本插件通过 Maven Shade 打包进 JAR（宿主不提供该驱动）。

## 构建与测试

### 环境要求

- JDK 17+、Maven 3.8+、Node.js 18+
- 平台 SDK（`io.github.hakigithub:gpm-plugin` / `gpm-api` `1.0.0`）已发布到 Maven Central，构建时会自动下载，无需本地预装。

### 使用构建脚本（推荐）

脚本自动完成"前端构建（输出到 `src/main/resources/ui/`）→ Maven Shade 打包"，并支持一键热部署：

```powershell
# Windows PowerShell：仅打包
.\scripts\build.ps1

# 打包并热部署到平台（内部经 Git Bash 调用平台 deploy-plugin.sh）
.\scripts\build.ps1 -Deploy
```

```bash
# Git Bash / Linux
bash scripts/build.sh              # 仅打包
bash scripts/build.sh --deploy     # 打包并热部署（可用 PLATFORM_REPO 环境变量指定平台路径）
```

### 手动构建

```powershell
Push-Location frontend
npm install
npm run build
Pop-Location

mvn clean package -DskipTests
```

**构建产物**：`target/plugin-dnf-tw-1.0.0-SNAPSHOT.jar`。

> 注意：当前 `pom.xml` 版本号为 `1.0.0-SNAPSHOT`，部署时 `JAR_NAME` 必须与文件名一致。

### GitHub Actions 自动构建

仓库内置两条互不干扰的工作流：

- **单元测试 CI（[`.github/workflows/build.yml`](.github/workflows/build.yml)，工作流名 `test`）**：push 到 `main`/`master`、提交 Pull Request 时自动触发，只从 Maven Central 解析 GamePlatform SDK 并执行 `mvn -B clean test`；**不构建前端、不打包 JAR、不上传任何产物**，推送 `v*` tag 也不会触发。
- **手动打包 JAR（[`.github/workflows/release.yml`](.github/workflows/release.yml)，工作流名 `release`）**：只在 Actions 页面手动 `Run workflow` 触发，用于功能积累一批后打包看效果。流程包含前端构建、`mvn -B clean package` 与 `plugin.properties`/`ui/index.html`/`Plugin-Id` 校验；产物只上传到该次 Actions 运行页的 **Artifacts**（名称 `plugin-dnf-tw-jar`，保留 30 天）供下载测试，**不会创建或上传到 GitHub Release**。

下载 Artifact 后放入主平台 `game_platform_manger/backend/plugins/`（或用 `scripts/deploy-plugin.sh` 热部署），即可在「插件扩展台」加载。

## 部署与运行要求

### 平台侧准备

- 主平台已内置游戏元数据 `backend/core/src/main/resources/games/dnf_tw.yml`，无需手工创建。
- 插件 JAR 放入 `game_platform_manger/backend/plugins/` 启动加载，或使用上方 `scripts/build.ps1 -Deploy` 自动热部署。
- **大版本包上传限制**：「版本管理」需要上传较大的服务端 ZIP 包，请在主平台配置中调大 Spring Multipart 上限，例如：

  ```yaml
  spring:
    servlet:
      multipart:
        max-file-size: 2GB
        max-request-size: 2GB
  ```

### 部署后自检

1. 插件清单接口返回菜单列表（11 项菜单）：`GET /api/pf4j/plugin/dnf_tw/manifest`。
2. 在「连接管理」中保存档案并通过连接测试后，调用 `GET /api/plugin/dnf_tw/dashboard/health` 确认 `gameDbConnected: true`。
3. 逐个点击侧边栏菜单确认页面正常渲染（路由 `path` 已与 `getMenus()` 对齐）。

## 前端开发调试

```powershell
Set-Location frontend
npm run dev    # http://localhost:3120，/api 代理到主平台 http://localhost:8080
```

- Wujie 模式下由主应用挂载到 `/plugin/dnf_tw/ui/`（hash 路由）。
- 修改前端路由 `path` 时必须同步修改 `DnfTwExtension.getMenus()`，否则菜单点击白屏。

## 项目结构

```text
plugin-dnf-tw/
├── pom.xml                           # 单模块 POM（Shade 打包 MySQL 驱动，version 1.0.0-SNAPSHOT）
├── scripts/
│   ├── build.ps1                     # Windows 构建与热部署脚本
│   └── build.sh                      # Bash 构建与热部署脚本
├── src/
│   ├── main/
│   │   ├── java/com/gameplatform/plugin/dnftw/
│   │   │   ├── DnfTwPlugin.java      # PF4J 入口
│   │   │   ├── DnfTwExtension.java   # 扩展点实现与 11 项菜单声明
│   │   │   ├── controller/           # REST 控制器（连接、账号、角色、邮件、PVF、版本等）
│   │   │   ├── gamedb/               # 多库连接池、SSH 隧道与实例连接解析
│   │   │   ├── extension/            # ExtensionClient 资源模型（连接档案、日志等）
│   │   │   ├── pvf/                  # PVF 文件解析与字典处理
│   │   │   ├── serverversion/        # 服务端版本包预检与替换
│   │   │   ├── service/              # 业务服务
│   │   │   ├── task/                 # 异步任务处理器
│   │   │   └── schedule/             # 定时任务处理器
│   │   └── resources/
│   │       ├── plugin.properties     # PF4J 清单
│   │       └── ui/                   # 前端构建产物（不入 Git）
│   └── test/                         # 单元测试
├── frontend/                         # Vue 3 + TypeScript + Vite + Element Plus 子应用
└── docs/
    ├── design/adr/                   # 架构决策记录（含连接与持久化决策）
    ├── glossary.md                   # 游戏库表结构术语表
    └── server-version-package.md     # 服务端版本包格式与默认路径说明
```

## 相关文档与许可证

- [游戏库表结构术语表](docs/glossary.md)
- [服务端版本包格式说明](docs/server-version-package.md)
- [架构决策记录](docs/design/adr/)
- 宿主平台：[hakiGithub/game_platform_manager](https://github.com/hakiGithub/game_platform_manager)

本仓库暂未附带 `LICENSE` 文件，默认保留所有权利。
