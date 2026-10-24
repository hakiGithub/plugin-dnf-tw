# ADR-0011: 服务端版本包替换

- 状态：已接受
- 日期：2026-10-25
- 关联：ADR-0003（连接源模型）、ADR-0007（高危操作防护）

## 背景

dnf_tw 服务端存在 `Script.pvf`、`df_game_r`、DP2 运行时、启动脚本和 RSA
密钥等多类可替换文件。它们不总是一起升级：有时只换 PVF，有时只换等级补丁；
DP2 变更还会依赖启动脚本中的 `LD_PRELOAD` 顺序。手工在多台实例间复制文件
容易漏文件、漏权限或错配版本。

## 决策

### 仅实例源执行

版本替换使用 `InstanceFileService` 和 `InstanceQueryService`，因此只支持
平台自动解析的 **实例连接源**。连接档案没有实例生命周期与文件根目录，预检
可以查看包，但不允许执行。

实例相对路径根目录由平台按部署类型解析；dnf_tw Docker Compose 实例的根目录
是容器工作目录 `/data`。默认映射：

| 类别 | 包内目录 | 实例相对目标 |
|---|---|---|
| `pvf` | `pvf/Script.pvf` | `Script.pvf` |
| `game` | `game/df_game_r` | `df_game_r` |
| `dp2` | `dp2/**` | `dp/**`（合并覆盖） |
| `scripts` | `scripts/start_game.sh` | `run/start_game.sh` |
| `keys` | `keys/privatekey.pem`、`keys/publickey.pem` | 根目录同名文件 |

路径、`chmod` 命令模板和 ZIP 限制均按实例保存在 ExtensionClient。

### ZIP 契约

ZIP 必须包含 `manifest.json`，结构与 [server-version-package.md](../server-version-package.md)
一致。读取器按清单校验类别、路径、SHA-256、条目数和解压总量；未知类别或
未声明条目直接拒绝。内容解压到独立临时目录，执行结束或预检结束即清理。

包内有什么就处理什么，不强制 PVF 与 `df_game_r` 成对出现。DP2 文件采用逐项
覆盖，不清空目标 `dp/` 目录。

### 执行顺序

1. 再次校验包并创建历史记录。
2. 确认实例停止；停止失败时不写任何文件。
3. 包内显式启动脚本先覆盖；随后只要包内含 DP2 或启动脚本，就检查并修复
   `LD_PRELOAD` 行。
4. 写入其余文件，每个文件写入后通过 `InstanceFileService.computeDigest`
   核对 SHA-256。
5. 启动实例；启动失败时保留已写现场，不自动回滚。

取消和超时只在文件边界生效：当前文件会安全完成并校验，后续文件不再写入。
传输期间的取消通过 `FileTransferProgressCallback` 中止上传。

### 历史与安全

历史只保存任务 ID、包名/版本、包与目标文件摘要、操作者、IP、执行状态等
元数据；不保存 PVF、私钥或脚本正文。每个实例保留最近 200 条。权限命令和
所有失败均保留在任务日志与历史错误中，且文件变更不做自动回滚。

## 后果

- 版本升级可在插件内完成预检、按实例替换、重启和追溯。
- 大包不整体载入 JVM 内存；宿主的 Multipart 上限仍需配置为大于上传包大小。
- 启动脚本修复规则目前固定为 dnf-custom 的 DP2 preload 顺序；自动替换启动
  脚本的通用模板留待后续明确规则。
- 失败后由运维依据历史与任务日志决定恢复现场，插件不尝试猜测回滚。
