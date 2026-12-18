# PlayerMeet 需求與驗收清單

2026-12-19 · paper 分支 · v0.6.4-SNAPSHOT（開發中，未發行）

**結論：可進入隔離測試服驗證，尚未達到正式服替換 DiscordSRV 的條件。**

20 項需求中，14 項通過本地驗收，5 項部分達成，1 項尚未完成。每項權重不同，不換算成上線百分比。勾選只涵蓋該行寫明的行為。U01–U10 沿用 docs/REQUIREMENTS.md，U11–U20 整理後續要求。你的需求優先於 DiscordSRV 預設及開發建議。

## 原始需求

- [x] U01　獨立 Java 核心。核心可單獨編譯，無 Paper、Discord SDK 或平台連線依賴。外殼負責事件及輸出。T01、T31。
- [x] U02　SITL、可重播回歸與瞬間抽樣。含故障、重啟、虛擬時間、壓力測試與可見訊息紀錄。T02、T30、T32、S01。
- [x] U03　帳號綁定後使用 Discord 暱稱、頭像。一次性驗證碼、解除、重啟保存與未綁定回退均有測試。P09、P15、P16、A1。五位 Base36、不分大小寫、點擊複製完整指令、原生斜線指令與指定頻道純文字貼上、歷史不執行見 L1–L5。
- [x] U04　死亡與成就用程式碼區塊彙整，編輯相同訊息。固定歷史和聊天室自適應彙整可分開使用。P04、P21。
- [x] U05　遊戲內點暱稱填入指定 Discord 使用者的提及草稿，輸入訊息後送出。按 Tab 可補已觀察過的名字或 ID。尚無全群即時搜尋。P05、P07、P19。
- [x] U06　Discord 上傳附件在遊戲內只顯示可點擊檔名。純文字貼上的 URL 不在這項測試內。P05。
- [x] U07　Discord /topmoney 透過 Vault 取得排行，定時編輯相同訊息，重啟保留面板。範圍限 Bukkit 已知帳號，資料標示為部分。P10、P17。
- [x] U08　獨立死亡通知可設刪除秒數，刪除後仍有彙整紀錄。P11、P17、A2。私人包尚未指定通知頻道。
- [ ] U09　部分達成。頻道、轉發、身分、聚合、通知、排行及規則可調。提及互動、部分提示與樣式仍寫在程式內，尚未逐一驗證所有選項。
- [x] U10　Bot 自己的相容彙整訊息仍在尾端就繼續編輯，真人插話後另開。不同作者及獨立面板不混併。P06、T36、A3。

## 後續要求

- [x] U11　雙向聊天、避免轉發循環、尊重取消事件及聊天權限。P03、P05、P08。
- [x] U12　專案更名 PlayerMeet，保留 plan、dev/core、paper、main 分支、設計文件、README 和 Git 歷史。
- [x] U13　新安裝使用 config.yml、messages.yml，可選 policies.yml。支援舊版 properties 回退。限兩格縮排等 YAML 子集，無法直接套用整份 DiscordSRV YAML。
- [x] U14　Bot Token 是唯一必填密鑰。Bot 查詢伺服器、自建及重用自己管理的 Webhook、同步斜線指令、處理權限降級。多伺服器須明確指定目的地。P18、P21、P23、P25。另見 paper/reports/style-smoke.txt 的 S1–S7，涵蓋舊設定升級、實際色碼、Webhook 自動重建及權限恢復。
- [ ] U15　部分達成。ANCRAFT 已保留 global、邀請連結、聊天分隔符、list、四組自動回覆及雙向聊天。P24 與私人包比對通過。舊版差異見下方。
- [ ] U16　部分達成。根指令、別名、中文說明、權限、Tab、管理員與主控台、reload 初次連線與錯誤回退已通過。CLI01–06、P22。真實 /help 與客戶端顯示待驗。
- [x] U17　VM 可從 CLI 呼叫插件、注入事件、檢查輸出。空白資料目錄的基本指令驗收已列入 build-offline.sh。Debug 類別不打進候選 JAR。
- [ ] U18　部分達成。Paper 外殼與離線 JAR 已有。Java 25、官方 Paper 26.x 編譯、Purpur 載入、真實 Discord 和 Vault 經濟供應者尚未驗證。
- [ ] U19　未完成。遠端指向 ANDERSON131A/PlayerMeet，VM 無法解析 github.com，無法確認遠端分支或完成 SSH 推送。
- [ ] U20　部分達成。長期運行已有狀態保存、去重、待送復原、限流、重連和歷史補回。虛擬 24 小時通過，尚缺實際長跑、資源量測及正式切換演練。

## ANCRAFT 安裝前核對

| 功能 | 私人設定包現況 | 影響 |
|---|---|---|
| Bot | chat 已填，Token 空白 | 需使用新 Token，授權頻道並啟用 Message Content Intent |
| 綁定玩家 | 名稱、頭像和 Webhook 均啟用 | 需要管理 Webhook 權限，否則改用 Bot 發話 |
| 聊天室 | 自適應事件區塊啟用，同玩家聊天連發合併關閉 | 死亡、成就、加入及退出可合併，一般聊天逐則發送 |
| 固定歷史 | discord.events 空白 | 不另建固定歷史 |
| 臨時死亡通知 | discord.alerts 空白，TTL 設為 60 秒 | 不另發臨時通知。需要時在初次啟動前填好目的頻道 |
| 排行 | rankings 空白，功能開啟，間隔 60 秒 | 回到聊天頻道，預設只允許管理伺服器者或管理員建立 |

**既有安裝請先備份。** FileCheckpoint.scope 包含頻道 ID。已有 runtime-state.bin 後改頻道，即使重啟也可能因範圍不同而拒絕載入。不可直接刪除狀態檔。

## 下一輪按優先級驗收

1. **上線前**　用 Java 25、Maven 3.9+ 和官方 API 建置。隔離服驗證 /help、/bukkit:help bridge、/playermeet、/discord、權限、點擊與 Tab。測試其他插件佔用別名時的行為。
2. **上線前**　以測試 Discord 頻道及實際 Vault 供應者驗證頭像、通知刪除、提及、附件、管理員建立排行與更新。驗證重新連線、備份還原和變更頻道後的安全遷移。
3. **已修正並離線驗收**　say 和 help 的錯誤語法會提示正確用法。unlink 帶多餘參數時不會解除綁定。
4. **長期運行**　真實連續 24 小時測量主執行緒耗時、記憶體、佇列及斷線復原。檢查同步讀取對工作執行緒的影響。完成 GitHub 推送及遠端 commit 比對。

### DiscordSRV 差異與選配

尚未完整移植 Bot 狀態、啟停公告、首次加入及離開的 Embed、色碼、提及音效、主控台聊天輸出和舊帳號綁定。list 會過濾無聊天權限的玩家，未整合隱身插件。舊版遠端執行主控台指令沒有自動開放。這些是相容性差異，不逐項視為你要求開發的功能。

## 自檢紀錄

- ./paper/build-offline.sh 回傳 0，共 139 項測試與情境組。含 25 組 Paper 模擬及 6 組 CLI 和 4 組跨程序升級驗證。數量不等同功能數或覆蓋率。
- 另跑 A1–A3，未併入 139 項。來源在 paper/debug/src/one/ancraft/bridge/paper/ExtraAudit.java。實測記錄在 paper/reports/requirements-audit.txt。
- 0.6.1、0.6.2、0.6.3 分別建立資料，再由新版本接手。三輪均通過 U1–U4，詳見 paper/reports/upgrade-matrix.txt。僅使用合成資料和模擬服務。
- 本輪未交付 JAR。沒有使用私人 Token。正式建置缺工具，未執行真實連線。
- 重跑指令見 paper/debug/README.md。既有證據包含 paper/reports/command-smoke.txt、paper/reports/paper-fixture-tests.txt、reports/soak-tests.txt 和 docs/ACCEPTANCE.md。
