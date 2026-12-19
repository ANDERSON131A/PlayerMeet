# PlayerMeet｜本地 agent 接手指南

> **先讀 [CURRENT.md](CURRENT.md)**：這裡保留歷史交接背景。最新版本、服主正在測的 JAR、缺陷處理與待驗項目以進度摘要為準。

2026-12-19 · ANCRAFT · paper · 0.6.4-SNAPSHOT · **未發行，正式服維持現狀**

## 可直接交給本地 agent 的任務

> 請在還原的 PlayerMeet repo 的 paper 分支接手。先讀 AGENTS.md、HANDOFF.md、TODO.md 和 docs/STAGING.md。先確認 Git 基線和測試能重現，再用 JDK 25、Maven、官方 Paper API 建置，在獨立 Purpur 26.1.2 build 2591、測試 Discord 與 Vault 經濟環境完成驗收。針對缺陷先補回歸，再修正並複測，留下 commit、結果、玩家視角證據與回滾紀錄。不能讓服主停正式服來排查基本功能。缺憑證時先做不需憑證的工作，明列阻塞，不要拿正式 Token 做測試。保持核心平台無關。只交付已驗證的正式建置，離線候選 JAR 禁止部署。不要自行切換正式服、發佈 release 或覆寫遠端歷史。

## 先辨認手上的版本

- 最後程式提交為 `7577f715c4718762f618ba3e8134fd35e7c2a59a`。本包在其後新增交接文件，精確 HEAD 見外層 `BRANCHES.txt`。以這次的 bundle 為準。早期同名封存停在 `b15449e`。
- `main` 是起點，`plan` 留存最初規劃，`dev/core` 是先前的核心里程碑。**從 paper 繼續**，其中含後來的核心修正。原規劃的 Gradle 提案已被目前的 shell + Maven 實作取代。
- 版本脈絡依序為 `c33f0ba` YAML 與 Bot 自管、`d4a6fe5` 無設定 reload 和指令、`dbccabc` 樣式及 Webhook、`b15449e` 五碼剪貼簿、`7577f71` 防誤操作、舊 slash schema、缺欄位時保留群資料及升級測試。
- GitHub 目標為 `git@github.com:ANDERSON131A/PlayerMeet.git`，服主偏好 SSH。原 VM 無法解析 GitHub，沒有成功推送的證據，遠端內容未知。包內不含 SSH 金鑰。若已有本地 clone，**另建空目錄還原**，再用 git fetch 比對。切勿直接覆蓋現有工程。

## 需求優先順序

1. 服主後續的明確修正優先，尤其是截圖風格、自動 Webhook、五碼複製、基本指令、避免反覆停服。完整勾選與實服待辦見 [TODO.md](TODO.md)。
2. DiscordSRV 僅供對照既有使用方式。使用者要的是長期運作的 PlayerMeet。不要照搬整套設定、遠端主控台權限或不相容的預設。
3. [原始需求與補充](docs/REQUIREMENTS.md) 的 U 是早期要求，S 是工程建議，F 為探索。後來已明確要求真實插件與長期驗收，因此早期把實機 E2E 列為未來探索的說法已過時。
4. 文件年代不同。操作以 [驗收手冊](docs/STAGING.md)、現行 Settings、BridgePlugin、plugin.yml 和實測為準。保留 [README 的四節](README.md)、[PLAN](PLAN.md)、[ADR](docs/adr/README.md) 與各版報告供查證。歷史 log 不代表當前行為。

## 程式地圖與設計理由

| 位置 | 主要責任 | 修改時注意 |
|---|---|---|
| src/main/java/one/ancraft/bridge/core | Model、Ports、Engine、Identity、Template、ConfigLoader、SnapshotRegistry、State、StateCodec | 核心只認抽象事件、端點、操作及時間。不能 import 平台 SDK、直接連網或讀實體時鐘。資料格式變動須做相容性測試 |
| src/test 下的 sitl、reports | 虛擬時鐘、回放、故障注入、狀態快照、排序與長跑 | 驗證可見結果、訊息 ID 和生命週期，不能只看函式呼叫次數 |
| paper/src/main/java/one/ancraft/bridge/paper | 下列 Paper 類別共同的根目錄 | 實際事件、主執行緒、密鑰、網路和平台語意都留在這層 |
| BridgePlugin、ChatStyle、Settings、YamlConfig | 事件、主執行緒顯示、指令及 Tab、設定轉規則 | 名字、檔名和玩家正文視為字面文字。只有服主模板解析顏色。Bukkit 玩家資料回主執行緒讀取 |
| BridgeService、Gateway、GatewayLink、HistoryRecovery | 連線、事件排程、指令同步、補訊息、個人資料 | 區分即時事件與補歷史。補歷史不執行綁定及自動回覆。群資料缺欄位保留，明確 null 清除 |
| BotSetup、DiscordTransport、DiscordRest、RateLimiter、AsyncMutations | 解析目的地、管理 Webhook、發送及編輯、限流和非同步執行 | 只重用同頻道、同擁有者、名為 PlayerMeet 的 Webhook。同目的地維持順序，互不相干的目的地可並行 |
| LinkRegistry、MentionDirectory、FileCheckpoint | 驗證碼、穩定 ID、暱稱查找及可靠儲存 | 一次性碼只在記憶體。名稱可變，連結使用 UUID 和 Discord ID。不要讓舊帳號快照蓋掉解綁 |
| VaultSnapshot、PlayerMeetApi | 主線程分批讀取、提供排行快照及自訂提供者 | Vault 無通用全量帳號清單。Bukkit 已知玩家只代表部分資料。量測 getOfflinePlayers 和單筆慢查詢 |
| paper/offline-api、paper/debug、paper/src/test | 模擬 API、功能 CLI、本機 HTTP/WebSocket、升級與官方 API 測試 | 不得將替身、debug 類別或測試入口封進正式 JAR |

**典型訊息流程**　Paper 事件 → BridgeService → Engine 按規則拆分 → checkpoint → 非同步傳送 → 確認遠端 ID → 更新狀態。反向由 Gateway 收進 Discord 訊息，辨認來源、對象和附件，再由 ChatStyle 在 MC 呈現。允許固定歷史、聊天尾端聚合、臨時通知同時存在。固定排行與歷史有自己的引用，真人插話只切斷尾端式聚合。

**失敗語意**　外部 API 與磁碟無法形成單一交易。落盤前的入口事件有遺失風險。送出後結果未知時不可盲目再送，先查 `queue`、實際頻道與紀錄，再做 `retry` 核對。只有確認要放棄的單一操作才用 `abandon op-數字 confirm`，它不會重發。重啟保守關閉舊尾端群組。詳見 [RELIABILITY](paper/RELIABILITY.md)。

## 服主已經遇過的問題

| 現象 | 已改動及本地觀察 | 下次驗收 |
|---|---|---|
| 同一句 hi 在 DC 出現兩次。DiscordSRV 顯示玩家名和獨立正文，PlayerMeet 顯示 Bot 加 [POTOCO76] hi，status 為 webhook=off | 兩個橋接共存會造成重複。off 與 HTTP 403 要分開查。新設定與舊設定缺開關時預設自管，明確 false 仍關閉。無法從舊截圖判斷當時設定原因 | 測試服只開一條轉發路徑。查 ready、managed、Webhook 所有者、作者、頭像和正文。權限降級不可當成通過 |
| MC 舊顯示為粉色 [DC] 名字及 [@]，與 ANCRAFT 不合 | 現行目標取自使用者原設定。白色分隔線和正文、藍灰暱稱，點名字提及。舊預設可轉換，自訂模板優先 | 與原服並排截圖。前綴若由 EssentialsChat 等最後階段插入，displayName 可能拿不到，需實測後決定格式來源 |
| 長數字難抄，期望像點超連結一樣操作 | 亮色文字使用 copyToClipboard，複製完整 /link XXXXX，五位 Base36。沒有外部網址。原生 slash 的 code 可收五碼或整行 | 真實客戶端測複製、貼上、失效和是否被其他橋接轉送。普通文字會在 DC 公開可見，優先使用原生斜線指令 |
| 根指令、help、reload、Tab 體驗差 | 空設定可查說明、修正後重載。say/help 錯誤語法已修，unlink 多參數不再誤解綁 | 測真實權限、全域 help、別名衝突、客戶端補全與中文排版，不能只跑假玩家 |

## 設定與資料界線

- 新裝讀 `plugins/PlayerMeet/config.yml`、`messages.yml`。只有舊 `bridge.properties` 時回退。選配 `policies.yml` 或 `policies.json` 會取代預設路由。兩格縮排、有限 YAML 子集。參閱 [設定](paper/OPERATIONS-v06.md) 和 [自訂](paper/CUSTOMIZATION.md)。
- 外層 private-reference 是舊版無 Token 的 ANCRAFT 設定參考，包含原聊天頻道、邀請及四則回覆。**禁止提交或直接用於隔離測試**。不含原 DiscordSRV 密鑰、正式狀態、玩家資料、伺服器或舊插件。新舊模板逐項比對，不要整份覆寫。曾分享過的 Token 應在正式使用前重設，未確認已輪換。
- 目前私人配置沒有指定 events 和 alerts，兩條獨立路由沒有啟用。rankings 空值回聊天室。若要啟用 60 秒死亡通知，在首次建立測試狀態前指定 alerts。已有狀態改目的地會被拒絕，先設計和測試遷移。
- 只需一組 Bot Token 作為密鑰。環境變數 ANCRAFT_DISCORD_TOKEN 優先。單一 guild 且唯一 #playermeet 普通文字頻道可自動探索，已有頻道可只填 chat。多群或歧義須明示目的地，不能猜測玩家公開範圍。
- 不要把舊 VM 的限制當成專案限制。原 VM 僅 Java 21，無 Maven、JDK 25、Purpur JAR，SSH DNS 失敗且下載站逾時。先前其他插件在 build 2592 的實驗不能證明本插件在 2591 可用。

## 接手後的交付紀律

每次修正更新 TODO、測試和必要的 README。回報要列 commit、實際命令及退出碼、環境、失敗項、證據路徑和下一步。若需推送，先在有 SSH 權限的本機比對遠端，僅推送已授權的分支，不 force push。不要為了通過而整批停用檢查、調低權限要求或覆寫正式設定。
