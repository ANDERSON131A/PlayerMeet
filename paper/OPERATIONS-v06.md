# PlayerMeet 0.6 切換手冊

## 在測試服驗證

1. 備份插件和資料目錄。停用 DiscordSRV，避免同頻道雙重轉發與 /discord 衝突。保留舊資料以便回復。正式編譯請使用 Java 25、Maven 3.9+ 執行 `./paper/build.sh`，將 `paper/target/PlayerMeet.jar` 放入 plugins。
2. 邀請 Bot，啟用 Message Content Intent，授予 bot 和 applications.commands 範圍。聊天頻道需要檢視頻道、傳送訊息、讀取歷史訊息和管理 Webhook。其他目標頻道需能檢視、讀取及發送。無需授予 Administrator。
3. 初次啟動再停服，或解壓私人設定包到 plugins。確認路徑為 `plugins/PlayerMeet/config.yml`。填入 `discord.token` 或設定環境變數 `ANCRAFT_DISCORD_TOKEN`，環境變數優先。曾分享的 Token 請先重設。私人設定不進 Git。
4. 設定 `discord.chat` 為普通文字頻道 ID，Bot 會推導 guild。Bot 只在一個伺服器且只有一個名為 playermeet 的普通文字頻道時，兩個 ID 皆可留空。多個伺服器且沒有指定目標時會停止初始化。所有目的地須屬於同一伺服器。
5. 重啟後執行 `/playermeet status`，檢查 ready 和 managed。Bot 僅重用自身建立、同頻道且名為 PlayerMeet 的 Webhook。找不到就建立，無法管理時以 Bot 發話，下次聊天距失敗至少 30 秒再試。此時無個人頭像。若設定初始化失敗，修正後重啟。
6. 雙向各送一句測試訊息，測試圖片檔名、點擊 [@]、死亡和成就聚合。插入真人訊息後確認下一個事件另開新區塊。測試綁定、解除、重啟、權限不足和 Vault。確認後再切正式服。回復時先停服，移除新 JAR，還原舊插件和備份並更新舊插件使用的 Token。

## 玩家與管理員

- `/playermeet`、`/bridge`、`/discord` 開啟可點選說明。點擊會填入輸入列，按 Enter 確認。若別名衝突可用 `/playermeet:bridge`。
- `/playermeet link` 產生一次性綁定碼，預設 300 秒內到 Discord 使用 /link。解除用 `/playermeet unlink`。綁定後優先顯示 Discord 暱稱及頭像。
- `/playermeet tag 暱稱 訊息` 可按 Tab 補已觀察到的使用者。同名或空格暱稱建議點 [@] 使用 ID。一般玩家權限為 ancraftbridge.chat 和 ancraftbridge.link。
- 管理員使用 `/playermeet help admin`，權限 ancraftbridge.admin 預設授予 OP。panel refresh 與 panel stop 可補面板 ID。未連線時，填好 Token 後可直接執行 `/playermeet reload` 重試初始化。已連線時可重載文案、事件、排行榜間隔、邀請連結、面板管理員與自訂規則。佇列未清空或設定無效時保留原設定。更換 Token、目的頻道、Webhook、雙向同步開關、歷史補發開關、排行榜開關或掃描批量需重啟。變更頻道前請備份，既有 checkpoint 有範圍保護，不會自動遷移。
- 裸 `/help` 由伺服器管理。插件提供 `/playermeet help`、`/playermeet ?` 與指令說明資料，未覆寫伺服器指令。
- Discord 的 list 顯示有跨服聊天權限的線上玩家。未整合隱身插件，若需隱身請將 messages.yml 的 list.trigger 設為空字串。replies.r1 至 r32 為精確匹配，歷史補發不會重複回覆。
- /topmoney 預設在聊天頻道，每 60 秒更新。需要 Vault 及經濟供應者。panel-admins 空清單限管理伺服器或管理員，有填則限指定 ID。

## 設定範圍

YAML 使用兩格縮排、對照表、列表和單行字串，ID 建議加引號。未支援錨點、多行區塊及 DiscordSRV 的色碼與模板語法。只有 bridge.properties 時延用舊版設定，放入 config.yml 即優先採用 YAML。帳號綁定資料保留原格式。自訂規則可用 policies.yml 或 policies.json，兩者擇一，會取代內建規則。

預設死亡、成就、加入及退出共用自適應程式碼區塊。另填 discord.events 才會建立固定歷史，另填 discord.alerts 才會新增獨立死亡通知並於預設 60 秒後刪除。建議使用不同頻道，以免打斷聊天室聚合。

私人包僅帶入原 global 頻道、邀請、聊天分隔符、list 與四組回覆。不匯入 DiscordSRV 帳號綁定、遠端主控台或其他權限。尚未同步舊版 Bot 狀態、啟停公告、完整 Embed 和提示音。
