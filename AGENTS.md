# Agent 開發交接

- 接手先讀 [CURRENT.md](CURRENT.md) 確認服主實測版本、最新交付與下一步，再讀以下歷史文件。新回報、交付、實測結論或切換專案前同步更新 CURRENT.md。

- 目前從 paper 分支接手，先讀 HANDOFF.md、TODO.md、docs/STAGING.md，再閱讀 README、PLAN 及需求、契約、生命週期、SITL、驗收文件。不得把「建議」當成已確認需求。
- 沿用既有 ADR 和建置流程。Java 21 執行離線建置，正式插件用 Java 25 + Maven。變更語言、建置、持久化或並行模型時另記 ADR。
- 核心的依賴方向永遠朝內。核心不能引用 Paper、Bukkit、Discord、JDA、Webhook HTTP payload、Adventure，也不得直接呼叫網路、系統時鐘、睡眠或真實排程器。
- 核心中 ID 一律 opaque；平台專屬詞彙只能存在 Adapter 規劃、測試對照說明或未來 Adapter。
- 不在核心把外部使用者輸入當成格式指令或可執行操作。權限及可見性檢查不可由 Renderer 取代。
- 先確定 Port 契約及 SITL 模型，按 PLAN 垂直切片開發；每階段增加 unit、contract、SITL regression。
- 不以 mock 呼叫次數代替使用者可見狀態驗證；必須驗證訊息數量、順序、更新內容、ID、TTL 與重啟恢復。
- 測試不靠 sleep；注入 VirtualClock、VirtualScheduler、DeterministicIdGenerator。固定 seed，記錄失敗 scenario。
- 不承諾 exactly-once；明確處理重送、未知結果及復原。
- 不交付空殼或假裝通過未執行的測試。記錄真實指令、退出碼、測試報告和未完成項目。
- 服主要求先做完能在本機完成的測試，再進入實機驗收。實機前用完整 Git 歷史的乾淨副本跑 `bash paper/debug/offline-gate.sh`，核對退出碼、當次報告及本次改動的未覆蓋情境。失敗先修正與回歸，不拿實服代替可離線重現的檢查。
- 如文件互相矛盾，優先 TODO 中使用者後續修正及 REQUIREMENTS 中的明確需求，再依 ADR 與驗收矩陣釐清；重大變更另立 ADR。
