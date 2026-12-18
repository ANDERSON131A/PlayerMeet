# 後續 Adapter 實作規劃（非核心）

此文件允許平台專屬細節；core-api/domain/runtime 不得引用這些細節。

## Paper Adapter

- 將聊天、死亡、成就、加入/離開等事件映射為 generic envelope；尊重已取消事件與現有聊天插件相容性，不重播被取消的聊天。
- 聊天呈現採 Adventure Component/ClickEvent/HoverEvent。提及點擊可用 suggest command、受控 callback 或專屬簡易 composer；原版 Client 不保證支援在任意游標處插入文字。驗證實際目標版本。
- 例：顯示 [DC] 安德森：看我的房子 [house.png]，點 filename 觸發 open URL；如需更新過期 URL，受控 callback 回傳新可點擊連結。原版 client 可能要求使用者確認。
- 以 UUID 識別 MC 玩家，玩家名稱、皮膚只是呈現資料。必要時整合 LuckPerms 等可選 provider。
- 遊戲 API 呼叫依目標 Paper/（若未來支援）Folia 的 thread ownership 規則；捕捉事件快速完成，外部 I/O 非同步。
- 經濟 provider 需核實插件是否能列舉離線帳戶；可用具完整快照的專屬 adapter 或明確標註部分排名，避免掃全服阻塞主線程。

## Discord Adapter

- Gateway 接收消息及相關更新/刪除/重連事件；對必要 intent 和 permission 作 fail-fast 檢查。Webhooks 負責可覆蓋作者姓名/頭像的輸出，Bot 負責互動、命令、管理消息等。
- Discord User ID、guild/channel/thread/message ID 映射成 opaque IDs；群組 nickname/avatar 與 global profile 分開快取。Webhooks 的 username/avatar_url 使用 resolver 結果，不是重新登入使用者。
- Bot 負責 /topmoney 等命令；快速 acknowledge/defer，建立可長期編輯的普通 Bot 消息，回覆原 command 建立結果。不要長期依賴有效期有限的 interaction token。
- 依擁有者及憑證選擇 edit/delete；Bot 不能把任意其他人/其他 webhook 的消息當作自己的可編輯容器。
- 以 message ID + channel/thread 保存引用，Gateway 維護觀測，REST 用於尾端 resync 及必要 reconciliation，遵守 rate-limit header/retry。
- 解析附件 metadata、filename、真實 mention IDs、回覆引用；附件 signed URL 可能過期，可重新 fetch 有權限的原消息以刷新。避免全量轉發 CDN URL。
- 發送時 allowed_mentions 白名單，防止 user text 意外觸發 @everyone、role mention；codeblock 內容安全轉義並計入平台上限。
- Token 不可進 config examples 或 trace；授權與最低權限先配置再連線。
- 目標版本的 SDK、事件 intents、permissions、JAR shading 方案於 Adapter 實作前重新查核官方文檔與實機測試。

## 映射表

| 核心語意 | Paper | Discord |
|---|---|---|
| ExternalActorRef | Player UUID | User ID + realm |
| MessageRef | 虛擬消息引用或不可編輯能力 | Channel/thread + message ID |
| Attachment | Component 的 label/open URL | attachment/channel message |
| Action | suggest command/callback | button/slash command |
| create | send component | send bot/webhook |
| edit/delete | 若不支援明示能力缺失 | message edit/delete（只限可授權操作） |
| DataProvider | 經濟及其他插件 | 可選的社群資料來源 |

## 交付

核心 v0.1 驗收后，建立 adapter 契約測試、Paper 測試服、Discord 測試 guild、真實 E2E（聊天、頭像、Tag、附件、聚合、排程、重啟、限流）。第一個部署可單一 JAR；未來拆為獨立 service 不改 domain。皆非此 plan 的已實作交付。

官方參考入口（實作時確認當前版本）：
- https://docs.papermc.io/adventure/text/
- https://docs.papermc.io/paper/dev/
- https://discord.com/developers/docs/resources/webhook
- https://discord.com/developers/docs/resources/message
- https://discord.com/developers/docs/topics/rate-limits
- https://discord.com/developers/docs/interactions/receiving-and-responding
