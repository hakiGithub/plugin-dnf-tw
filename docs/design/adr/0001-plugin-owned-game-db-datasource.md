# ADR-0001: 插件自持游戏 MySQL DataSource

- 状态：已接受（自建连接池架构保留；连接参数来源经 ADR-0003 修订，环境变量单实例模式已移除）
- 日期：2026-08-17
- 关联：平台 ADR-0002（主应用与插件范围隔离）、ADR-0003（多实例连接模型）

## 背景

dnf-console（被移植的源项目）通过 Go gorm 直连 DNF 台服私服的 5 个 MySQL 库：
`d_taiwan`（账号）、`taiwan_cain`（角色）、`taiwan_cain_2nd`（道具/邮件/金币）、
`taiwan_billing`（充值点券）、`taiwan_login`（登录记录）。

GamePlatform 平台的插件持久化唯一入口 `ExtensionClient` 面向的是**平台自身数据库**
（`ext_plugin_{pluginId}_{resource}` 动态表），宿主服务面（HostQueryService /
InstanceQueryService / InstanceFileService / FileAccessService）也不提供任意 JDBC 能力。
游戏数据库是既有的外部系统，表结构由游戏服务端定义，无法迁移到 ExtensionClient 模型。

## 决策

插件 `dnf-tw` 在自己的 Spring 子容器内**自建连接池**直连游戏库：

- `DnfGameDbProperties`（`@ConfigurationProperties(prefix = "dnf.tw")`）定义 5 库连接参数，
  全部字段提供 Java 默认值，运行期通过环境变量覆盖（`DNF_TW_...`）。
- 每库一个懒初始化的 HikariDataSource + JdbcTemplate，按 key（`d_taiwan` 等）路由。
- 首次连接失败不抛出插件加载异常，返回带明确指引的 API 错误（配置缺失时提示设置环境变量）。
- 对游戏库只做**显式 SQL**（SELECT/INSERT/UPDATE/DELETE），不引入 ORM 建表/迁移，
  不修改游戏库表结构；`gold` 字典表初始化沿用源项目行为（仅在空表时导入，见 ADR-0002）。

## 隔离边界（与平台 ADR-0002 对齐）

- 主应用 `application.yml` 不包含任何 `dnf.tw` 前缀配置；连接参数只经环境变量注入。
- 主应用 DB 迁移目录不出现 `dnf_tw_*` 表。
- 插件自有数据（操作日志、充值日志）走 `ExtensionClient`（`@ExtensionModel`），与游戏库无关。

## 后果

- 优点：无宿主改动，插件独立交付；游戏库凭证不落主应用配置。
- 缺点：插件内多一套连接池与 SQL 层；连接参数需部署方按环境提供。
- 风险：游戏库不可达时功能全降级——通过统一的健康检查接口暴露状态。
