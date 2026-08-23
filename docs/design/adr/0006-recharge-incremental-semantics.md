# ADR-0006: 充值语义统一为增量

- 状态：已接受
- 日期：2026-08-22
- 关联：AY.DNF.GMTool 分析文档 §4.3.1

## 背景

v1.0.0 移植 dnf-console 语义：充值 = `UPDATE cash_cera SET cera = ?`（设置为给定值）。
C# GM 工具（AY.DNF.GMTool）语义为增量：`cera = cera + ?`。两套源系统不一致，
"设置为值"容易在前端回显当前余额时被误当增量使用，造成误充值。

## 决策

所有充值/资源发放接口统一为**增量语义**：

- 账号级：D币（`cash_cera.cera`）、D点（`cash_cera_point.cera_point`）→ `x = x + N`
- 角色级（新增）：金币（`inventory.money`）、SP（`skill.remain_sp` 与 `remain_sp_2nd` 同加）、
  TP（`skill.remain_sfp_1st` 与 `remain_sfp_2nd` 同加）、QP（`charac_quest_shop.qp`）、
  PVP 胜场（`pvp_result.win`）、PVP 胜点（`pvp_result.pvp_point`）

破坏性变更：v1.0.0 的 `/accounts/{uid}/recharge` 由"设置"改为"加值"，前端文案同步改为"增量充值"。

## 备注

C# 版注释的生效时机如实保留到前端提示：SP/TP 需重启游戏服务生效；
D币/D点/金币重新选角色后生效（游戏服务端有内存缓存）。
