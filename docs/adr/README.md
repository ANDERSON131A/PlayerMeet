# Architecture Decision Records

狀態：Accepted = 使用者已明確決定的方向；Proposed = 本次規劃建議，實作前可修正。

| ADR | 狀態 | 內容 |
|---|---|---|
| [001](001-core-first.md) | Accepted | 平台無關核心 + SITL 優先 |
| [002](002-message-model.md) | Proposed | 語意訊息與生命週期、尾端聚合 |
| [003](003-runtime.md) | Proposed | Port、序列化與不確定結果、工具鏈 |
| [004](004-reference-runtime.md) | Accepted | Java 21、標準 JDK 工具、離線測試 |
| [005](005-durable-checkpoints.md) | Implemented | Durable checkpoint, fail-closed recovery and bounded retention |
| [006](006-customization.md) | Implemented | Safe templates, policy reload, provider snapshots and route limits |

新增決策應列背景、方案、取捨、驗證方式。

- [ADR 007 — Per-destination asynchronous mutations](007-async-mutation.md)
- [ADR 008 — 在同步聊天事件確認收件範圍](008-chat-viewers.md)
