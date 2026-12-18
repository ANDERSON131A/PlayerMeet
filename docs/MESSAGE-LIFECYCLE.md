# 訊息生命週期及聚合規格

## 四種主要模式

| 模式 | 建立條件 | 更新條件 | 時間語意 |
|---|---|---|---|
| create | 每個可交付 intent | 無 | 可帶 TTL |
| append-fixed | logicalKey 無已知有效 ref | 同 logicalKey 持續追加 | 可輪替、rolling window |
| append-adaptive | 頻道尾端不相容或不可信 | 目前尾端仍是自己管理的相容消息 | 不依賴固定時間窗 |
| replace-fixed | 面板尚未建立 | 週期快照變更 | interval 與 stale policy |

模板與模式獨立；永久紀錄不必每筆都新建。一次事件可由多個 route 產生各自擁有 ID/TTL 的 intent。
固定紀錄和面板的更新不改變尾端的位置；若後來人類發訊息，固定面板仍可編輯舊消息，adaptive 不可以。

## Adaptive-append 規範

每個 endpoint/location 保存 TailState：lastObservedRef、logical author、transport owner、classification、observation sequence、confidence、active compatible managed ref。視為尾端的依據是可觀測的 messages，而非最後一次 API 操作。編輯既有非尾端消息不使其成為尾端。

1. 事件入佇列，規則產生 intended group/author key。
2. 若 tail unknown（啟動、重連、缺序號、消息刪除），先 inspectTail。同時處理增量觀測；無法取得可信狀態時用保守 create 或延後（可配置），不盲改舊消息。
3. 若尾端是本系統管理的 ref，owner、authorPresentationKey、groupKey、scope、格式、相容 kinds、策略、entries/size-age 上限均符合，產生 edit；否則 create。
4. 若為其他 bot、外部 webhook、人類、不可編輯、類型不相容或已封存 ref，切開批次。預設所有非自有消息皆為 boundary；其他 bot 的 boundary 行為可選但不能改其訊息。
5. 邏輯 MC-origin 玩家聊天應當視為人類內容：不同作者不能合併，且其聊天切斷先前系統通知。可另選同一玩家的連續聊天合併；頭像/名稱變更視為 presentation key 變更。
6. 對同 destination serialize。發送 edit 前 recheck 已知 observation version；版本變更則重新決策。API 執行中外部消息到達仍有不可消除競爭，記錄 race；不要為追求完美時間順序再刪除/重發已確認內容。從下一 intent 起尊重新尾端。
7. 只有成功確認才更新 managed ref + committed entries。新消息回聲可先於 API response，需要比對 operationId/ref，不能把自己的回聲視為人類。
8. 最新人類訊息被刪除，不預設重新打開已封存聚合群。保留 boundary generation；之後建立新容器。

### 例子

事件序列 A：人類 H1 -> 系統 E1 -> E2 -> E3
預期：[H1, B1(E1,E2,E3)]，create 1、edit 2（debounce 開啟時可少於 2）。

事件序列 B：延續 A -> 人類 H2 -> E4 -> E5
預期：[H1, B1(E1,E2,E3), H2, B2(E4,E5)]。B1 不再 append。

事件序列 C：固定面板 F1 既有 -> 人類 H1 -> E1 -> F1 refresh -> E2
更新 F1 不改尾端，E2 可與 E1 聚合。

## 界線、容量與 debounce

- maxEntries 或 estimated render size 達上限：append-adaptive 以新容器 rollover；append-fixed 可採 rolling-window（移除最舊記錄）或封存舊容器、新建，優先依明示策略。
- 單筆超長：依政策截斷並標示、拆分或拒絕；不因截斷破壞 Mention/Link 或格式邊界。
- 每日輪替：明確 timezone、day key、DST 及重啟跨日；既有昨日消息保持封存。
- debounce 是降低更新頻率，不是邊界；批次中出現 boundary 必須切分，不可跨人類訊息混合。處理未確認的 create 時，將下一批 intent 排隊而非假設 ref 存在。
- 平台字符上限由能力/估算器提供；code fence 應算入限制，輸入中的 fence 必須安全轉義。
- codeblock 內的文字不可期待會觸發標記/mention；需要 ping 的通知另行生成語意輸出。

## TTL / 週期面板

TTL 起算於 create confirmed time；若 create outcome 未知，先 reconciliation，不依賴 speculative ID。保存 expiresAt + ref + generation，重啟優先補跑過期工作。404/NotFound 可視作已刪除；Forbidden 停止重試並告警；RateLimited 依 retryAt，避免忙等。重複 job 不重複影響新消息。若舊 id 被重建，generation 不同，舊 job 無權刪新 id。

Live Panel 以 logicalKey 維持唯一活動 ref；同一指令重複觸發返回已存在的 panel（必要時刷新），不是每次新建，除非配置 request-scoped。refresh 使用 fixed-delay 或 fixed-rate 但禁止重疊執行；逾期合併 refresh，不補跑全部歷史周期。資料未變不 edit；重啟重新查有效 ref、恢復下一次刷新。管理員刪除時可 stop/warn 或 recreate（限次 + cooldown）。

## 狀態機

```text
PLANNED -> PENDING -> CONFIRMED -> ACTIVE -> ARCHIVED
                    -> RETRY_WAIT -> PENDING
                    -> UNCERTAIN -> RECONCILING -> CONFIRMED / DEGRADED
ACTIVE -> DELETE_PENDING -> DELETED
ACTIVE -> MISSING -> STOPPED / PLANNED(new generation)
ACTIVE -> EDIT_PENDING -> ACTIVE(new version) / DEGRADED
```

每個操作的穩定 key、generation、期望 version 需持久保存。重播事件需去重其 (eventId, ruleId, destination)；去重資料具明示 retention，不能承諾永久去重。成功送出但 commit 失敗須能以 operation ref reconciliation；不可把 unknown 當作可安全重試。測試必須覆蓋這些狀態轉換。
