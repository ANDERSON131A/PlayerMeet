# ADR-003：執行與工具鏈
Status: Proposed

建議 JVM Java 21 + Gradle Wrapper，便於未來 JVM plugin 包裝；Java/Kotlin/其他語言未正式指定，先確認目標 JVM、CI 工具鏈與 interop。核心不要平台 SDK 或真實網路，Ports 可使用標準庫型別；測試依賴只在 test module。

建議每 endpoint mailbox/serial executor，outbox+transaction state，Clock / Scheduler / ID injected。可先 in-memory transactional store + snapshot fake；真實 SQLite/其他 backend 留待 adapter/bootstrap 決策。禁止聲稱 exactly-once，未知送出結果記 uncertain 並 reconcile。驗證 T24–T34。
