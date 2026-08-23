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
| `RechargeLogResource` | RechargeLogResource | 充值日志（uid/action/number/ip/time） |
| `OperateLogResource` | OperateLogResource | 操作日志（username/action/result/ip/time） |

## 第二轮新增术语（AY.DNF.GMTool 对照）

- **角色资源**：金币（`inventory.money`）、SP/TP（`taiwan_cain_2nd.skill` 的 remain_sp/remain_sp_2nd、remain_sfp_1st/remain_sfp_2nd）、QP、PVP 胜场/胜点（`pvp_result.win`/`pvp_point`）。充值一律增量（ADR-0006）。
- **开槽**：`charac_stat.add_slot_flag`（1左/2右/3双开）。
- **无限负重 / 副职满级**：`charac_info.inven_weight` / `charac_stat.expert_job_exp` 置 99999999。
- **装备等级上限**：`charac_manage_info.max_equip_level`（置 255 解除）。
- **转职/觉醒**：`charac_info.job` + `grow_type`；lev<50 时 grow_type 强制 0（未觉醒）。
- **全图地狱**：`taiwan_cain.member_dungeon.dungeon`（text，格式 `id|难度,...`，3=地狱）。插件实现为将该账号现有解锁记录的全部难度升级为 3，不依赖字典。
- **释放角色名**：`charac_info` 中 `delete_flag=1` 的行 `charac_name` 前缀 `del_`。
- **封禁**：`d_taiwan.member_punish_info`（m_id/punish_type/punish_value/apply_flag/start_time/end_time）。⚠️ 列语义依私服版本，解封=按 m_id 删除记录。
- **活动**：`d_taiwan.dnf_event_info`（定义）+ `dnf_event_log`（生效行，parameter1/2 为倍数/开关）。
- **在线状态**：`taiwan_login.login_account_3.login_status=1`；最后游玩时间 `charac_stat.last_play_time`。
- **删角色 blob**：`charac_view.info`（SharpZip 压缩、148 字节/角色定长）——本轮**不改写**（ADR-0007）。
- **泡点**：周期性全体账号加 D币/D点（全表 UPDATE），走平台 ScheduledTask `bubbleGrant`（ADR-0008）。
- **职业字典**：`resources/dict/jobs.json`（可编辑，job id → 名称）；PVF 导入为后续项，届时以导入数据为准。
