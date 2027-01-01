# REVISION_LOG（自进化修订记录）

> 本文件由自进化协议维护：每次更新根 `AGENTS.md` 后追加一行，不删不改历史行。
> 路径优先 `local/agents/REVISION_LOG.md`；存量 `docs/agents/REVISION_LOG.md` 视为历史分片。
> 顶部「自进化版本」必须与最后一行版本对应；有 `scripts/check_revision_log.py` 的仓继续用机械闸。

| 自进化版本 | 日期 | 触发原因 | 更新内容摘要 | 对应项目版本 | 已校验 |
| :---: | ---------- | --- | --- | :---: | :-: |
| v1.0 | YYYY-MM-DD | 初始化台账 | 建立 GOTCHAS / REVISION_LOG 标准表头 | 当前版本 | — |
| v1.1 | 2026-11-01 | 同步治理 §17 自主收口条款（ADR-0015） | 根 AGENTS.md §6 增「提交 / 推送 / 合并 / CI 监控在任务结尾自主完成，不询问用户」一行 | — | ✅ |
| v1.2 | 2026-11-04 | docs 索引收口（README 改版注记） | 补 docs/README、README 改版说明、ARCHITECTURE/CONTRIBUTING/tech-debt/wine 路径同步；AGENTS.md 本批未改 | — | ✅ |
| v1.3 | 2026-12-01 | 校准 AGENTS.md 哈希基线：local/agents/.ledger-baseline.json 未随最近一次 AGENTS 调整刷新，pre-push 每次都判「AGENTS 已变更」 | 仅补记本次校准，AGENTS.md 内容本轮无改动；同批提交 compat-matrix 工具、兼容性总览与 2026-11-28 审查报告；GOTCHAS 追加一行 | 未发版 | ✅ |
| v1.4 | 2027-01-01 | D5 合规整改：AGENTS.md 措辞对齐契约 v2（补「按登记口径放行」、local 文档改规范标注） | 未改条款语义；同批修复 CHANGELOG 治理链接、GOTCHAS 表内断行并补编号勘误、README 图注与 Gradle 版本、ARCHITECTURE 计数与目录引用、ci/README、NOTICE、release-governance 过时陈述、归档件首行自述 | 未发版 | ✅ |
