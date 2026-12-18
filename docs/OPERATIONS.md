# 安全、可觀測性與運維

## 安全預設
- 身分綁定驗證兩端控制權、唯一性、撤銷、短效 challenge、節流及審核。
- 對每個互動 action 重新驗證 actor、namespace/realm、scope、目標、權限、期限，不能信任來源顯示名稱或 callback 文字。
- Mentions 預設只精確 target；broadcast/role ping 預設禁止。
- 每個 route 檢查資訊可見性（包含原文連結、附件及 provider 資料）。私人消息不得自動跨端公開。
- 對 URI 做 scheme/host policy；若需服務端網路 fetch，Adapter 應防 SSRF、重導向、超大檔案。預設不下載/存放用戶附件。
- 以資料最少化保存 profile、source ref、審核、必要 message state；明確配置內容留存、清除及 opt-out。
- 不授權任意 console/遠端命令；此類功能不屬於 MVP。

## 可觀測
每個事件有 eventId/correlationId、ruleId，輸出有 operationId、ref、generation、version。structured logs 需記 decision code，避免完整私人聊天及秘密。metrics：queue depth、backpressure、create/edit/delete/no-op、aggregation ratio、retries、429、uncertain、stale panel、job lag、adapter connection state、event-to-delivery latency。
對停用規則、過期任務、反覆 missing、permission lost、overflow、未知結果提供明確診斷與復原方式。

## 降級
端點斷線 -> pause or bounded queue；重連 -> inspect tail/refresh panel/reconcile。資料源故障 -> retain last good snapshot 並標示 stale；無資料 -> 清楚的 empty state。禁止 unbounded retry。部署後需有可安全查詢的狀態、取消 job、停止 route、重新同步、重建 panel；操作可審核，不影響未受管理的消息。

## 資料持久化
核心 store 只保存平台中立 DTO，資料 schema/version 可遷移；敏感憑證由 Adapter secret store 管理。不保證跨平台 exactly-once：使用穩定鍵、CAS、outbox 與 reconciliation，保留未知結果。備份/恢復及 migration 的真實 storage 實測留待後續。
