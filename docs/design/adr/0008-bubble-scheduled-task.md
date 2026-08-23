# ADR-0008: 泡点发放接入平台 ScheduledTask（ADR-0011）

- 状态：已接受
- 日期：2026-08-22
- 关联：平台 ADR-0011（定时任务）、`references/scheduled_task.md` v3.8.0

## 背景

C# 工具的泡点系统 = 进程内后台线程周期性给**全体账号**加 D币/D点，日志仅内存。
移植到插件后不能走子容器 `@Scheduled`（有静默失效疑点），也不适合任务中心 TaskHandler
（一次性任务，无周期调度）。

## 决策

接入平台定时任务体系（v3.8.0 新增）：

- `BubbleGrantScheduleHandler implements ScheduledTaskHandler`（`getKey() = "bubbleGrant"`）：
  按 payload `{type: cera|cera_point, amount: N}` 执行 `UPDATE cash_cera[_point] SET x = x + N`
  （全表无 WHERE——源工具设计如此，属"全服发放"语义），`ctx.log` 记录发放数量与影响行数。
- 计划由用户在插件"活动管理 → 泡点发放"页通过 `ScheduleService.create()` 编程式创建
  （cron 由页面按"间隔分钟"生成，如每 30 分钟 `0 */30 * * * ?`）。
  不注册声明式默认计划（默认开启全服发放风险高，应由用户显式创建）。
- 修正源工具两个已知陷阱：方法名反置（SendDPoint→cash_cera）按实际语义命名；
  D点日志误用 DCoin 变量的 bug 不复刻。
- 每次发放是一条 run 记录，可在平台"任务中心 → 定时计划"查看历史/启停/手动触发。

## 安全边界

- handler 内不做全表 UPDATE 的事务包裹（单语句原子），失败即 FAILED run，下一轮 cron 天然重试。
- amount 上限校验（0 < amount ≤ 1,000,000）防止手滑输入巨大值。
