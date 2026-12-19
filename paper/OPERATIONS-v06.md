# PlayerMeet 0.6 切換手冊

## 從 0.6.1 升級到 0.6.2

停服備份、換掉舊 JAR、保留原資料和 Token，重新啟動。不要用無 Token 的範例覆蓋現用設定。不要同時讓 DiscordSRV 轉發同一頻道。無需提供 Webhook 網址。

- `webhook=managed` 表示 Bot 已取得自己管理的 Webhook。第一次正常聊天請確認作者與正文分開。Webhook 被刪除後，送出收到 404 時會安排重建並重試。
- `webhook=off` 請檢查是否明確將 discord.webhook.enabled 設為 false。新版 YAML 和 properties 在未指定開關時都會自動管理。舊手動網址仍支援，狀態為 manual。
- `bot fallback` 表示暫用 Bot 名義轉發。狀態會顯示 list 或 create、HTTP 狀態及 Discord 數字錯誤碼。403 請檢查此頻道有效權限。不要把密鑰或 Webhook URL 貼進日誌。
- 遊戲內可直接點暱稱標註。舊預設和舊 ANCRAFT 格式會自動套用新外觀。可用 messages.yml 的 chat.discord-format 自訂，例如 `"&f丨 &#6283A0%name% &f丨↣ &f%message%"`。只解析此模板的白色、重設與六位色碼。
- 未綁定時讀取 Paper displayName 和 MC 頭像。若前綴是其他聊天插件只在最終輸出時加上的，displayName 可能沒有該前綴。已綁定時預設優先 Discord 名稱及頭像。

## 在測試服驗證

1. 備份插件和資料目錄。停用 DiscordSRV，避免同頻道雙重轉發與 /discord 衝突。保留舊資料以便回復。正式編譯請使用 Java 25、Maven 3.9+ 執行 `./paper/build.sh`，將 `paper/target/PlayerMeet.jar` 放入 plugins。
2. 邀請 Bot，啟用 Message Content Intent，授予 bot 和 applications.commands 範圍。聊天頻道需要檢視頻道、傳送訊息、讀取歷史訊息和管理 Webhook。其他目標頻道需能檢視、讀取及發送。無需授予 Administrator。
3. 初次啟動再停服，或解壓私人設定包到 plugins。確認路徑為 `plugins/PlayerMeet/config.yml`。填入 `discord.token` 或設定環境變數 `ANCRAFT_DISCORD_TOKEN`，環境變數優先。曾分享的 Token 請先重設。私人設定不進 Git。
4. 設定 `discord.chat` 為普通文字頻道 ID，Bot 會推導 guild。Bot 只在一個伺服器且只有一個名為 playermeet 的普通文字頻道時，兩個 ID 皆可留空。多個伺服器且沒有指定目標時會停止初始化。所有目的地須屬於同一伺服器。
5. 重啟後執行 `/playermeet status`，檢查 ready 和 managed。Bot 僅重用自身建立、同頻道且名為 PlayerMeet 的 Webhook。找不到就建立，無法管理時以 Bot 發話，30 秒後自動再試，或執行 /playermeet reload 提早重試。此時無個人頭像。若設定初始化失敗，修正後重啟。
6. 雙向各送一句測試訊息，測試圖片檔名、點擊暱稱、死亡和成就聚合。插入真人訊息後確認下一個事件另開新區塊。測試綁定、解除、重啟、權限不足和 Vault。確認後再切正式服。回復時先停服，移除新 JAR，還原舊插件和備份並更新舊插件使用的 Token。

## 玩家與管理員

- `/playermeet`、`/bridge`、`/discord` 開啟可點選說明。點擊會填入輸入列，按 Enter 確認。若別名衝突可用 `/playermeet:bridge`。
- `/playermeet link` 產生五位一次性 Base36 綁定碼（0–9、A–Z，大小寫皆可），預設 5 分鐘內有效。點亮色指令會把整行 `/link 0A7KZ` 複製到剪貼簿，範例碼請換成自己的。到 Discord 選擇 PlayerMeet 的 /link，在 code 欄可貼整行或只填五碼。若當作普通文字送出，僅設定的橋接頻道會受理，原訊息在 Discord 公開可見，不轉發至 MC，歷史補回不執行。重新取得會取消前一組。解除用 `/playermeet unlink`。綁定後優先顯示 Discord 暱稱及頭像。
- `/playermeet tag 暱稱 訊息` 可按 Tab 補已觀察到的使用者。同名或空格暱稱建議點暱稱 使用 ID。一般玩家權限為 ancraftbridge.chat 和 ancraftbridge.link。
- 管理員使用 `/playermeet help admin`，權限 ancraftbridge.admin 預設授予 OP。panel refresh 與 panel stop 可補面板 ID。未連線時，填好 Token 後可直接執行 `/playermeet reload` 重試初始化。已連線時可重載文案、事件、排行榜間隔、邀請連結、面板管理員與自訂規則。佇列未清空或設定無效時保留原設定。更換 Token、目的頻道、Webhook、雙向同步開關、歷史補發開關、排行榜開關或掃描批量需重啟。變更頻道前請備份，既有 checkpoint 有範圍保護，不會自動遷移。
- 裸 `/help` 由伺服器管理。插件提供 `/playermeet help`、`/playermeet ?` 與指令說明資料，未覆寫伺服器指令。
- Discord 的 list 僅列出有跨服聊天權限、預設可見且沒有任何 `vanished=true` 標記的玩家。名單與人數每 20 ticks 更新一次。只按觀察者隱藏、未設定上述標記的插件可能仍會曝光；此時將 messages.yml 的 list.trigger 設為空字串。replies.r1 至 r32 為精確匹配，歷史補發不會重複回覆。
- /topmoney 預設在聊天頻道，每 60 秒更新。需要 Vault 及經濟供應者。panel-admins 空清單限管理伺服器或管理員，有填則限指定 ID。
- `[Partial data]` 表示只掃描 Bukkit 已知帳號，`No records` 表示掃描成功但沒有資料。若供應者消失或讀取失敗，既有榜單下次更新會保留舊值並顯示 `[Stale data]`；首次取不到資料時不建立空榜。請用 `/playermeet diagnose` 檢查 `economy` 是否存在。掃描失敗後 30 秒重試，成功後等下次面板更新或執行 `/playermeet panel refresh wealth`。

## 設定範圍

YAML 使用兩格縮排、對照表、列表和單行字串，ID 建議加引號。未支援錨點、多行區塊及 DiscordSRV 的色碼與模板語法。只有 bridge.properties 時延用舊版設定，放入 config.yml 即優先採用 YAML。帳號綁定資料保留原格式。自訂規則可用 policies.yml 或 policies.json，兩者擇一，會取代內建規則。

預設死亡、成就、加入及退出共用自適應程式碼區塊。另填 discord.events 才會建立固定歷史，另填 discord.alerts 才會新增獨立死亡通知並於預設 60 秒後刪除。建議使用不同頻道，以免打斷聊天室聚合。

私人包僅帶入原 global 頻道、邀請、聊天分隔符、list 與四組回覆。不匯入 DiscordSRV 帳號綁定、遠端主控台或其他權限。尚未同步舊版 Bot 狀態、啟停公告、完整 Embed 和提示音。
