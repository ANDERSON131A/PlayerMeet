# 驗收與需求追蹤

所有測試使用 production core + virtual ports（除純 unit 與 contract）。未執行的測試不可標記 PASS。下面是未實作的驗收案例，不是現成測試報告。

| Case | 需求 | Given / When | Then |
|---|---|---|---|
| T01 | U01 | 新增第三種任意 namespace | 不修改 core 分支邏輯，無平台 SDK imports |
| T02 | U02 | 同 seed、同輸入回放兩次 | state、semantic trace、端點消息及 operation ID 一致（忽略 host 診斷時間） |
| T03 | U03 | 已綁定、來源名英文、另一 profile 中文名/頭像 | configured name/avatar、正確 canonical ID |
| T04 | U03 | 未綁定、缺 avatar、profile timeout/更新/解綁 | fallback 正確、下一則消息採更新資料 |
| T05 | U04 | 多死亡/成就事件，fixed append，插入人類訊息 | 固定 ref 不變，依設定分區塊，保留最後 N 筆 |
| T06 | U04 | 字數、code fences、Unicode/CJK、超長單筆、跨日 | 不超能力限制，不破壞格式，按 policy 輪替 |
| T07 | U05 | 點擊同名兩人之一並送出草稿 | 提及實際 target ID；不誤 ping 同名人 |
| T08 | U05 | 權限取消、過期 action、群組廣播、重複 ping | 拒絕/限流，不產生意外 mention |
| T09 | U06 | 圖、影片、多附件、過期連結、無 click capability | 可理解檔名與語意 target；不輸出長 URL；可降級 |
| T10 | U07 | 以命令建立排名面板，provider 更新，advance 到 interval | 同一 ref、正確排序、無新訊息 |
| T11 | U07 | 快照未變、重複命令、資料缺失/timeout/partial、同分 | no-op 或 stale；單面板，固定排序且不冒稱完整 |
| T12 | U08 | TTL 60s，virtual time +59s 再 +1s | 第 59 秒在，60 秒刪除（無故障時） |
| T13 | U08 | 重啟跨過 TTL，duplicate job，舊 generation job | 過期 ref 僅刪一次，不刪新消息 |
| T14 | U09 | 關閉 route，修改 format/interval，非法 config | 新政策生效、無效拒絕、舊版仍可用 |
| T15 | U10 | H1,E1,E2,E3 | [H1,B1(E1,E2,E3)]，同一 message ID |
| T16 | U10 | 接 T15，H2,E4,E5 | [H1,B1,H2,B2(E4,E5)]，B1 封存 |
| T17 | U10 | 其他 system、不同作者、不同 scope/format、超 cap | 不合併不相容或非自有消息 |
| T18 | U10 | 自身 echo 先到、固定面板在尾端以外 edit | 不誤判新 boundary；尾端順序不改 |
| T19 | U10 | disconnect 間插人類消息，reconnect | resync，不修改舊 B1 |
| T20 | U10 | debounce 中插 H2，或 edit 前觀測 H2 | 切批；不跨已知人類邊界 |
| T21 | U10 | edit 已出發時 H2 抵達 | 記 race，不冒稱原子；後續新建 |
| T22 | U10 | H2 被刪除後尾端回到舊 B1 | 不重新打開封存群 |
| T23 | S02 | 同事件 permanent append + ephemeral create | 分開 ref；TTL 不破壞永久紀錄 |
| T24 | S07 | 429、retryAt、timeout、Forbidden、NotFound | 有界重試、無忙等、明示降級 |
| T25 | S07 | create remote commit 後 response timeout / local commit fail | reconcile 不盲重送；不確定標示 |
| T26 | S08 | duplicate ingress + 自身回聲 + 環狀路由 | 不重複發送，不無限循環 |
| T27 | S08 | 私密來源轉公開、跨 realm actor、未授權 panel | 拒絕，無敏感資料外洩 |
| T28 | S10 | 同 endpoint 多事件並行、另一端點慢速 | 同端有序處理，不全局阻塞 |
| T29 | S11 | 管理員刪 managed panel / event message | 依 missing policy stop/recreate，有限次 |
| T30 | U02/S07 | 重啟中 pending job、outbox、identity link | 依 snapshot 恢復，確認事件不因重播重複 |
| T31 | U01/U02 | 不提供任何外網、bot token、Paper server | 所有 core unit/contract/SITL 可運行 |
| T32 | S04 | 隨機有界輸入、重複/刪除/延遲、seed 重播 | 不破 invariants，fail trace 可復現 |
| T33 | U09 | 缺 edit/delete/author-override 能力 | 明示降級或拒絕 critical route |
| T34 | S07 | 佇列滿、provider hang、持續斷線 | 有界資源與告警，核心不無限等待 |
| T35 | U03/S05 | 同平台帳號被並行綁定到兩人 | 依唯一性政策原子成功/拒絕其一，審核可追 |
| T36 | U10 | 人類已等待很久才出現 E2，無 max-age | 仍依尾端相容性合併，不是固定窗口 |

## Definition of Done（核心 v0.1）

- 所有 U01–U10 至少有對應可執行的測試，T01–T36 已實作並通過；若 S 建議調整須更新 ADR 與矩陣，不得跳過 U。
- CI 可在乾淨環境一條 documented command 執行所有測試；依賴鎖定，無 secret、外網平台依賴或真實等待。
- 覆蓋所有 lifecycle state transitions 與 fault outcome；建議 domain branch coverage >= 85%，但 coverage 不是 correctness。
- 基準壓力測試：例如 10,000 個 deterministic events，無無限 queue / jobs / duplicate deliveries；記錄實測耗時與峰值，不事先宣稱效能。
- 完成架構依賴檢查、配置 schema、API 文檔、SITL 操作手冊、可重現 seed 與 CI report。
- 不將 Adapter 真實平台能力、JAR 上線或未驗證整合標示為已完成。
