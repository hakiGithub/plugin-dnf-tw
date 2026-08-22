# 术语表（dnf_tw 插件）

## 游戏数据库（私服 MySQL，5 库）

| key | 库名 | 职责 | 用到的表 |
|---|---|---|---|
| `d_taiwan` | d_taiwan | 账号库 | `accounts`(UID/accountname/password(MD5)/qq)、`member_info`、`member_white_account`、`limit_create_character` |
| `taiwan_cain` | taiwan_cain | 角色库（一区） | `charac_info`(m_id/charac_no/charac_no/lev/delete_flag)、`charac_quest_shop`(qp)、`pvp_result`(win/pvp_grade/pvp_point)、`new_charac_quest`(play_N/play_N_trigger)、`account_cargo`(money/capacity) |
| `taiwan_cain_2nd` | taiwan_cain_2nd | 道具/邮件/金币库 | `inventory`(money 按角色)、`letter`、`postal`、`gold`（物品代码字典）、`member_avatar_coin` |
| `taiwan_billing` | taiwan_billing | 点券充值库 | `cash_cera`(cera D币)、`cash_cera_point`(cera_point D点) |
| `taiwan_login` | taiwan_login | 登录记录库 | `member_login` |

## 业务术语

- **UID / m_id**：账号主键，账号库与角色库通过它关联（billing 库列名为 `account`）。
- **charac_no**：角色编号，角色库/道具库外键；GM 邮件、任务重置均按它操作。
- **D币（cera）/ D点（cera_point）**：游戏两种点券货币，充值=直接设置为给定值（源项目语义）。
- **QP**：任务商店点数（`charac_quest_shop.qp`）。
- **PVP 段位**：`pvp_result` 的 win/pvp_grade/pvp_point。
- **GM 邮件**：向 `letter` 插一条 GM 信件，再向 `postal` 插附件（item_id=物品代码、add_info=数量、gold=金币、upgrade/seperate_upgrade/amplify_* 强化属性、seal_flag 封装），二者通过 `letter_id` 关联。
- **gold.txt**：物品代码字典源文件（`[code] name:名称` 格式），首次使用导入 `taiwan_cain_2nd.gold` 表，供邮件发放时选择物品。
- **重置建角色**：清空 `limit_create_character` 中该账号的计数行。
- **任务重置**：将 `new_charac_quest` 中所选 `play_1` 行的所有 `play_N_trigger` 置 0，使角色可重接任务。
- **乱码修正**：角色名以 latin1 存储，读取时 `CONVERT(BINARY(CONVERT(charac_name USING latin1)) USING utf8)`。

## 插件自有资源（ExtensionClient，MODEL_ISOLATED）

| 资源 | kind | 说明 |
|---|---|---|
| `RechargeLogResource` | RechargeLogResource | 充值日志（uid/action(1=D币,2=D点)/number/ip/time） |
| `OperateLogResource` | OperateLogResource | 操作日志（username/action/result/ip/time） |
