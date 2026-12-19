# PlayerMeet 需求與驗收清單

2026-12-19 · paper 分支 · v0.6.4-SNAPSHOT（開發中，未發行）

**結論：可進入隔離測試服驗證，尚未達到正式服替換 DiscordSRV 的條件。**

20 項需求中，15 項已勾選，5 項部分達成。每項權重不同，不換算成上線百分比。勾選只涵蓋該行寫明的行為。U01–U10 沿用 docs/REQUIREMENTS.md，U11–U20 整理後續要求。你的需求優先於 DiscordSRV 預設及開發建議。

**2026-12-19 續測**：[G2 階段紀錄](paper/reports/g2-local.md)。P03 已修正限區聊天外流；CLI07 驗證新舊通知到期、設定拒絕及保留服務；L6–L8 驗證綁定碼限制與公開暴露風險。隔離服主控台已擴充至 16 項。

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
- [ ] U16　部分達成。CLI01–07、P22 通過。隔離服主控台的 /help、別名、命名空間、錯誤提示、設定修復後 reload 已驗。玩家端顯示、Tab、權限與其他插件別名衝突待驗。
- [x] U17　VM 可從 CLI 呼叫插件、注入事件、檢查輸出。空白資料目錄的基本指令驗收已列入 build-offline.sh。Debug 類別不打進候選 JAR。
- [ ] U18　部分達成。Java 25 + 官方 Paper 26.1.2.build.74 API 編譯已通過（2026-12-19，Windows + Maven 3.9.16），Purpur 26.1.2 build 2591 實機載入與主控台六項檢查（help、bukkit:help bridge、playermeet、discord help admin、bridge reload、playermeet status）已通過並正常關服。真實玩家端、測試 Discord、Vault 經濟供應者尚未驗證。
- [x] U19　完成。於服主本機（Windows 11 + Git Bash）以 SSH（git@github.com:ANDERSON131A/PlayerMeet.git）推送並核對遠端 SHA：main=a0b94b3、plan=0ec59ea、dev/core=b869ab8（+7）、paper=9370198（+20），四分支歷史保留、純快轉無強推。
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

1. **上線前**　在隔離服用真實玩家驗證 /help、/bukkit:help bridge、/playermeet、/discord、權限、點擊與 Tab。測試其他插件佔用別名時的行為，以及分區聊天和隱身玩家。
2. **上線前**　以測試 Discord 頻道及實際 Vault 供應者驗證頭像、通知刪除、提及、附件、管理員建立排行與更新。驗證重新連線、備份還原和變更頻道後的安全遷移。
3. **已修正並離線驗收**　say 和 help 的錯誤語法會提示正確用法。unlink 帶多餘參數時不會解除綁定。
4. **長期運行**　真實連續 24 小時測量主執行緒耗時、記憶體、佇列及斷線復原。檢查同步讀取對工作執行緒的影響。完成 GitHub 推送及遠端 commit 比對。

### DiscordSRV 差異與選配

尚未完整移植 Bot 狀態、啟停公告、首次加入及離開的 Embed、色碼、提及音效、主控台聊天輸出和舊帳號綁定。list 會過濾無聊天權限的玩家，未整合隱身插件。舊版遠端執行主控台指令沒有自動開放。這些是相容性差異，不逐項視為你要求開發的功能。

## 自檢紀錄

- 2026-12-19（服主本機 Windows 11 + Git Bash，JDK 25.0.5.1 + Maven 3.9.16）：G0 重現基線 16 行 RESULT / 139 項全數通過，ExtraAudit A1–A3 通過；harness 修正為跨平台 classpath 分隔符。G1 正式建置成功（JAR SHA256 964d79b0999ec1f7c0990f16bd37eafab50240d01bb9556f84bed1f53abdd36e），AdventureSmoke 對真實官方 API 通過，Purpur 26.1.2 build 2591 載入並通過六項主控台檢查、正常關服。過程修正：.m2 遭 install:install-file 空殼 kyori POM 遮蔽（已清除重下）、WindowsApps python3 殼程式誤判（改實測解譯器）、伺服器主控台非 UTF-8 位元組（強制 UTF-8 啟動＋容錯解碼）、殘留測試服佔用 25591（加啟動前埠檢查與 pump 提前中止）。U09 新增 docs/CONFIG-OPTIONS.md 可調項矩陣。
- ./paper/build-offline.sh 回傳 0，共 139 項測試與情境組。含 25 組 Paper 模擬及 6 組 CLI 和 4 組跨程序升級驗證。數量不等同功能數或覆蓋率。
- 另跑 A1–A3，未併入 139 項。來源在 paper/debug/src/one/ancraft/bridge/paper/ExtraAudit.java。實測記錄在 paper/reports/requirements-audit.txt。
- 0.6.1、0.6.2、0.6.3 分別建立資料，再由新版本接手。三輪均通過 U1–U4，詳見 paper/reports/upgrade-matrix.txt。僅使用合成資料和模擬服務。
- 本輪未交付 JAR。沒有使用私人 Token。正式建置缺工具，未執行真實連線。
- 重跑指令見 paper/debug/README.md。既有證據包含 paper/reports/command-smoke.txt、paper/reports/paper-fixture-tests.txt、reports/soak-tests.txt 和 docs/ACCEPTANCE.md。

## 交接補遺｜從第一次立項到交給本地 agent

上方 U01–U20 的勾選表示已有指定範圍的本地證據。下方逐項記錄後續細節和未結案的驗收，不能把兩張清單加總為完成率。**只要有實服驗收空格，不能宣稱正式可用。** 對照 [交接指南](HANDOFF.md) 與 [測試步驟](docs/STAGING.md)。

### 服主明確要求與修正

- [x] U01、U02、U12　先立 plan 分支、計畫系列 Markdown 與 ADR，再做獨立 Java 核心、自回歸 SITL、可重播故障及瞬間採樣。建立 paper 外殼，命名 PlayerMeet，README 保留交付、分支、架構、功能四節。
- [x] U17　開發 CLI 支援列出、直接呼叫允許的函式、互動 shell、腳本和 snapshot。所有功能走本機測試替身，插件內不留正式服任意執行入口。
- [x] U03　遊戲內 /playermeet link 點擊即複製完整 /link XXXXX，固定五位 Base36、保留前導零、不分大小寫、一次性、重取舊碼失效、可調時效、可解綁。沒有真網址或長數字。Discord 原生 slash 與指定頻道純文字皆有離線測試。
- [x] U03、U14　未綁定採 MC displayName 與 MC 頭像。綁定採 DC 群內暱稱與頭像，缺少時回退。名稱及頭像開關獨立。提及和歷史訊息不得把缺欄位當作清除。
- [x] U04、U08、U10　死亡、成就用 code block 編輯更新。聊天室尾端依最後作者與相容性聚合，真人插話切開，即使隔很久也不能只依時間切段。另可有固定歷史、60 秒自刪死亡通知。不同玩家不可冒用同一作者，獨立排行不可混入。
- [x] U05、U06　點 DC 名字填入提及草稿，用穩定 ID 指定對象，玩家確認後發送。附件顯示可點擊的檔名，正文不噴出 CDN 路徑。此處涵蓋 Discord attachment，裸貼 URL 另列選配。
- [x] U07　Discord /topmoney 建立 code block，Vault 加經濟插件為目標。可設週期與筆數，編輯原訊息，重啟保留引用。模擬資料源通過，實際供應者未驗。
- [x] U11、U13、U14　雙向聊天、不回音、尊重取消和權限。主要設定用 yml。Bot Token 為唯一密鑰，Bot 查詢、建立、重用與修復自己的 Webhook，管理 slash 指令。不能要求服主自建 Webhook 或交網址。
- [x] U15　依原 ANCRAFT 設定調整分隔符、#6283A0 暱稱和白色正文。沿用 global 對應頻道、邀請、list、!Iip、!site、QQ、邊緣。精確內容見私有參考。若與 DiscordSRV 衝突，以服主新要求為準。
- [x] U16　根指令、玩家與管理說明、/bridge、/discord、/playermeet、?、help admin、reload、status、權限分流、可點選說明和 Tab 進入每輪 CLI 回歸。空設定也要可操作，無效設定保留原服務。
- [ ] U09　完成可調項清單與逐項驗證。優先處理互動開關、提及行為、提示文字、樣式、事件類型與目的地、通知秒數、排行週期。標明哪些可 reload、哪些需重啟或遷移。避免把硬編碼當成已支援。
- [ ] U15、U16　比對原服真實聊天前綴、原生斜線指令、顏色、剪貼簿、Tab、全域 /help、別名衝突，確認繁中 UI 可讀。舊 DiscordSRV 功能逐項記錄保留、替代、刻意不開或待決。不能自行把所有舊功能變成必做。
- [ ] U18　JDK 25 + 官方 API 正式編譯與 Purpur 26.1.2 build 2591 載入已於 2026-12-19 完成（G1）。玩家端、測試 Discord、真實 Vault 經濟插件仍待驗，完成 STAGING 的 G2–G5。不得以 2592 的其他專案紀錄代替。
- [x] U19　已於服主本機以 SSH 完成比對與推送（2026-12-19）：交接包四分支 SHA 與 BRANCHES.txt 一致；dev/core、paper 純快轉推送後遠端 SHA 核對無誤；GitHub App 未使用。
- [ ] U20　要長期使用。完成備份、升級、故障恢復、回滾、長跑和切換演練。服主不接受半成品，不能請他反覆停服測基本問題。只有所有阻塞項通過才提出正式切換。
- [x] 交接　整理完整 repo、設計理由、歷次觀察、需求追蹤、重現方式、後續優先順序、測試證據及本地 agent 入口。此項只代表開發交接。

### 工程建議與已知風險，依優先順序

- [ ] P0　補齊真實建置與整合測試。測試服與正式服隔離，開發者自行排除所有 CLI 可重現問題。追蹤每個失敗的第一個原因、修正和重跑結果。
- [ ] P0　檢驗普通文字 /link 在公開頻道的暴露、重放、撞碼與刷碼風險，確認多 Bot 不會轉播。評估全域節流與更安全的回覆策略，不私自新增高權限或改掉五碼體驗。
- [ ] P0　驗證舊版升級與回滾。既有頻道需更換時，另做具 dry run、備份、可還原及待送處置的 scope 遷移。不可只改雜湊或刪除狀態。跨 DiscordSRV 舊帳號匯入尚未實作，先盤點來源與衝突。
- [ ] P1　量測主執行緒、磁碟 checkpoint、Gateway 重連、429、補歷史上限、遠端結果不明、Vault 掃描及大量玩家的尖峰。檢查同步 REST 查詢對工作執行緒的影響。
- [ ] P1　檢查 list 對隱身玩家的可見性、中文成就與死亡翻譯、插件聊天範圍、純圖片、過期附件、前綴來源和同名暱稱。支援不完整時先明確告知限制。
- [ ] P2　按需求決定裸貼 CDN URL 折疊、全群搜尋、Bot 狀態、開停服公告、Embed、提及音效與更多提供者。原始 S01–S13 與 F 見 docs/REQUIREMENTS.md，未確認方向不得擴大成強制範圍。
