# 服务端版本包

## 格式

```text
manifest.json
pvf/Script.pvf
game/df_game_r
dp2/libdp2pre.so
dp2/df_game_r.lua
scripts/start_game.sh
keys/privatekey.pem
keys/publickey.pem
```

包内文件可任意组合；至少声明一个文件。`dp2/**` 会映射到实例 `dp/**`，
其余类别使用实例配置的单文件目标路径。

## manifest.json

```json
{
  "schemaVersion": 1,
  "name": "2026.10 正式服",
  "version": "2026.10.25",
  "files": [
    {
      "category": "pvf",
      "path": "pvf/Script.pvf",
      "sha256": "<64 位小写十六进制>"
    },
    {
      "category": "game",
      "path": "game/df_game_r",
      "sha256": "<64 位小写十六进制>"
    }
  ]
}
```

类别只能是 `pvf`、`game`、`dp2`、`scripts`、`keys`。清单声明了但 ZIP
中不存在的文件、ZIP 中存在但清单未声明的文件、重复路径或摘要不匹配都会被拒绝。

## 默认目标与权限

| 类别 | 实例相对目标 | 默认模式 |
|---|---|---|
| `pvf` | `Script.pvf` | `0644` |
| `game` | `df_game_r` | `0755` |
| `dp2` | `dp/**` | `0755` |
| `scripts` | `run/start_game.sh` | `0755` |
| `keys` 私钥 | `privatekey.pem` | `0600` |
| `keys` 公钥 | `publickey.pem` | `0644` |

默认限制为 5000 个条目、单文件 512 MiB、总解压 2 GiB。实例配置页可调整，
但宿主 Multipart 上限不受插件配置控制。
