# 后端问题追踪与优化留痕

- [known-issues.md](known-issues.md)：后端已知问题清单（`I-01` ~ `I-18`，仅列问题与状态）。
- [roadmap.md](roadmap.md)：与 `known-issues.md` 一一对应的解决方案（解决后据实填入）。
- `records/`：按编号记录每个已解决问题的前后效果变化。

## 已完成 / 进行中记录

| 编号 | 主题 | 状态 | 前后核心变化 | 记录 |
| :--- | :--- | :---: | :--- | :--- |
| **I-01** | 数据库二级索引与低效查询优化 | 部分完成 | 3 张核心写表 `UPDATE`/`DELETE` 由全表扫加锁变为 `range` 精准行锁；`findDueEventIds` 命中覆盖索引免回表 | [i-01-db-indexes.md](records/i-01-db-indexes.md) |
