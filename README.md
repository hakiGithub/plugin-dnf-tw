# plugin-dnf-tw

GamePlatform（PF4J + Spring 子容器 + Wujie 微前端）的 DNF 台服私服 GM 管理插件，
移植自 [dnf-console-main](https://github.com/dnf-console)（Go + gin + gorm / Vue3 + Element Plus）。

## 功能

- **仪表盘**：账号/角色总数、D币/D点充值统计与按月图表、充值 Top5、游戏库连接健康检查
- **账号管理**：列表（角色数/金币/金库/D币/D点）、创建（初始 D币1000/D点50）、编辑、删除、改密、充值（设置为给定值，源系统语义）、重置建角色
- **角色管理**：按 UID 查角色（名称乱码自动修正）、修改 QP、修改 PVP、任务重置
- **邮件发放**：GM 邮件（letter + postal 双表），物品字典（gold.txt 懒导入）、强化/锻造/异界属性/金币附件
- **日志查询**：充值日志、操作日志（插件 ExtensionClient 自记录）
- **版本管理**：实例 ZIP 预检、PVF / `df_game_r` / DP2 / 启动脚本 / 密钥替换、异步执行与最近 200 条历史

架构决策见 [docs/design/adr/](docs/design/adr/)，游戏库表结构见 [docs/glossary.md](docs/glossary.md)。

## 构建

```bash
# 前端（产物输出到 src/main/resources/ui/）
cd frontend && npm install && npm run build

# 后端（shade MySQL 驱动，产出 target/plugin-dnf-tw-1.0.0.jar）
mvn clean package -DskipTests
```

依赖宿主 SDK `io.github.hakigithub:gpm-plugin` / `io.github.hakigithub:gpm-api` 1.0.0（provided），需先在平台仓库安装 SDK。

## 部署（独立仓库热部署）

```bash
# 平台仓库
PLUGIN_ID=plugin-dnf-tw JAR_NAME=plugin-dnf-tw-1.0.0.jar \
  bash scripts/deploy-plugin.sh --skip-build --jar /path/to/plugin-dnf-tw-1.0.0.jar
```

另需一次性在主应用创建游戏元数据 `backend/core/src/main/resources/games/dnf_tw.yml`（部署向导）。

服务端版本包上传还需要在宿主配置足够大的 Multipart 限制，例如：

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 2GB
      max-request-size: 2GB
```

版本包格式与默认路径见 [docs/server-version-package.md](docs/server-version-package.md)。

## 游戏库连接配置（环境变量，ADR-0001）

主应用 `application.yml` 不含插件配置，通过松弛绑定环境变量注入，前缀 `dnf.tw`：

```bash
DNF_TW_DTAIWAN_HOST=192.168.x.x
DNF_TW_DTAIWAN_USER=game
DNF_TW_DTAIWAN_PASSWORD=...
# 五库共用 host/user/password；端口默认 3306
```

库：`d_taiwan`（账号）、`taiwan_cain`（角色）、`taiwan_cain_2nd`（道具/邮件）、`taiwan_billing`（点券）、`taiwan_login`（登录）。

## 验证

1. `GET /api/pf4j/plugin/dnf_tw/manifest` → 返回 `frontend.menus`（5 个菜单）
2. `GET /api/plugin/dnf_tw/dashboard/health` → `gameDbConnected: true`
3. 侧边栏菜单可点开无白屏（路由 path 与 `getMenus()` 对齐）
