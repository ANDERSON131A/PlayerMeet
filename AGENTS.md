# Agent 開發交接

- 首先閱讀 README、PLAN 及需求、契約、生命週期、SITL、驗收文件。不得把「建議」當成已確認需求。
- 在著手實作前，以 ADR 記錄語言、建置工具、持久化與並行模型；預設提案 Java 21 + Gradle，先驗證本地工具鏈。
- 核心的依賴方向永遠朝內。核心不能引用 Paper、Bukkit、Discord、JDA、Webhook HTTP payload、Adventure，也不得直接呼叫網路、系統時鐘、睡眠或真實排程器。
- 核心中 ID 一律 opaque；平台專屬詞彙只能存在 Adapter 規劃、測試對照說明或未來 Adapter。
- 不在核心把外部使用者輸入當成格式指令或可執行操作。權限及可見性檢查不可由 Renderer 取代。
- 先確定 Port 契約及 SITL 模型，按 PLAN 垂直切片開發；每階段增加 unit、contract、SITL regression。
- 不以 mock 呼叫次數代替使用者可見狀態驗證；必須驗證訊息數量、順序、更新內容、ID、TTL 與重啟恢復。
- 測試不靠 sleep；注入 VirtualClock、VirtualScheduler、DeterministicIdGenerator。固定 seed，記錄失敗 scenario。
- 不承諾 exactly-once；明確處理重送、未知結果及復原。
- 不交付空殼或假裝通過未執行的測試。記錄真實指令、退出碼、測試報告和未完成項目。
- 如文件互相矛盾，優先 REQUIREMENTS 中使用者明確需求，再依 ADR 與驗收矩陣釐清；重大變更另立 ADR。
