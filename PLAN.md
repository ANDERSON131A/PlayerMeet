# PLAN — 開發計畫

目標：將 PlayerMeet Core 交付為平台無關、可離線、可確定性回歸的核心程式庫。此 plan commit 是規格交接，不是程式完成版。

## P0 — 建立工程與決策
- [ ] 確定語言、工具鏈、CI、module names；以 ADR 記錄。
- [ ] core-api/domain/runtime/config/sitl/tests 的依賴檢查、建置、單一測試入口。
- [ ] 定稿 ID、event envelope、時間及 Error/Result 型別。
- [ ] 確認 U/S/F 優先級和 unresolved decisions。

退出條件：clean CI 能建置；無 platform SDK；Port contract 可編譯。

## P1 — SITL 基礎
- [ ] 虛擬端點、虛擬時鐘/排程、ID、記憶體交易 store、trace。
- [ ] Scenario runner、fault controller、snapshot/restart、第一批 regression fixtures。
- [ ] 空系統的 deterministic replay、不同 namespace、跨端事件。

退出條件：T01/T02/T31；runner 可在 CI 離線執行。

## P2 — Identity + Semantic Chat
- [ ] 身分映射、原子 link/unlink、profile 優先級及 fallback。
- [ ] semantic parts、router、轉發回聲防循環。
- [ ] Mention action、filename attachment、capability fallback、安全檢查。
- [ ] User text 不成為命令或任意 mention。

退出條件：T03/T04/T07–T09/T26/T27/T33/T35。

## P3 — ManagedMessage + Adaptive Aggregate
- [ ] create、append-fixed、append-adaptive、replace-fixed 共同契約。
- [ ] Channel tail state、boundary、same-author/group、position、size cap、debounce、rollover。
- [ ] 每 destination serialized execution；自有回聲與外部 observation。
- [ ] 多路由、固定紀錄與臨時通知同時輸出。
- [ ] TTL scheduling/generation 清理、刪除/重建規則。

退出條件：T05/T06/T12/T13/T15–T23/T28/T36；無已知跨人類邊界污染。

## P4 — Live Panels 與配置
- [ ] DataProvider contract、snapshot、projection、top ranking、tie-break/stale。
- [ ] command -> fixed panel、interval、no-op、duplicate command。
- [ ] typed configuration, schema validation, atomic reload、revision、能力檢查。
- [ ] 所有 U09 所述策略可調。

退出條件：T10/T11/T14/T29/T33；示例面板不洗版。

## P5 — 故障、復原、完整版核心驗收
- [ ] outbox、dedup、timeout/429/403/404、unknown outcome reconciliation、backpressure。
- [ ] 重啟/恢復、斷線 resync、有限重試、telemetry。
- [ ] T01–T36 完整回歸，property test seeds、壓力測試、報告。
- [ ] 公開 core API documentation、SITL CLI/demo、開發與執行手冊。
- [ ] 檢查驗收矩陣及所有技術債，tag 核心版本。

退出條件：ACCEPTANCE Definition of Done。尚未通過不能進入真實部署。

## P6 — 後續獨立工作（不是核心計畫的完成要求）
- Paper Adapter、Discord Adapter、單一 JAR bootstrap。
- 經濟/LuckPerms 等可選 integrations；真實測試服/測試 guild。
- E2E、實機 thread/permission/rate-limit 測試及部署手冊。
- 再評估多服、Web 管理介面及工作流；不先增加重量。

## Task Breakdown — G2（2026-12-19）

- 🟡 U09：修正 CommandSmoke CLI07 的驗收方式。以 MockDiscord 中可見的通知 ID、到期時間及固定歷史判斷重載效果，確認既有通知未提前失效。
- 🔴 U11：可平行驗證 BridgePlugin 聊天收件範圍。用 Paper fixture 重現限區訊息外流，阻擋非全服收件的聊天，回歸公開、取消及權限案例。注意 Paper 非同步事件與主執行緒邊界。
- 🟡 合併後跑 G0、G1，更新 TODO 與驗收證據。維持核心及資料格式相容；實際客戶端、Discord、Vault 和長跑另驗。

## Task Breakdown — G4 經濟整合

- 🔴 用 DebugCli 重現 Vault 消失或回傳非有限餘額時的榜單行為；VaultSnapshot 與 BridgeService 應區分不可用與空榜。驗收：保留舊排名、標記過期、恢復後沿用 ID。
- 🟡 在隔離 Purpur 使用 Vault + EssentialsX，新增獨立 debug 探針驗證實際離線帳號、餘額變化和供應者失效。與 G2 玩家協議測試分開執行。探針不得進正式 JAR。

## Task Breakdown — 離線優先

- 任何實機驗收前先用完整歷史的獨立副本執行 G0。失敗即停止進入實機階段；新的缺陷先加入可重播回歸。
- 核對 503 回覆不明、重啟後核對與放棄、TTL 刪除重試、面板刪除、純附件及權限補全；四版合成資料逐一跑升級與回滾。

## 交付物清單

core library build artifact、使用者 API、configuration schema/examples、SITL runner、unit/contract/scenario/property tests、CI recipe、真實執行報告與失敗重播、README 與 ADR。測試不得要求真實平台憑證或伺服器啟動。

## v0.3 進度（paper）
- 已完成：Checkpoint Port、版本化 state codec、原子磁碟 checkpoint、跨程序恢復、崩潰視窗保守處理、有限保留、選用 policies.json、管理 queue/retry/abandon、Paper CI 設定。
- 測試：原 T01–T36 及新增 D01–D11、C01–C02、P17；每個為代表性驗收組，不宣稱全部計畫子條件已完成。
- 尚待：官方 Paper API Java 25 + 真實 Paper/Discord/Vault E2E、完整非同步 endpoint scheduler、route bucket rate limit、dead-letter retry、增量資料庫/長時間真實負載、配置熱重載與通用 Provider API。
