# PlayerMeet｜目前進度與下一步

更新：2026-12-19，`paper` 分支，0.6.4-SNAPSHOT。這是換對話或換 Agent 時先看的進度摘要；歷史交接文件內的舊版本號不是目前進度。

## 從這裡接續

**服主正在隔離測試 `bc2b735`（簡稱 735）。最新交付是 `2f48cfe`，未確認服主已換版。現在等實測回報，尚未批准正式替換 DiscordSRV。** 不要自行換服、重啟、推送遠端或開發熱更新平台。

1. 工作目錄 `C:\Users\131\Desktop\PlayerMeet`，不是 `PlayerMeet-g0`、`PlayerMeet-g1` 或交接壓縮檔。先看 `git status -sb`、`git log -5 --oneline`。以本機 `paper` 為準；文件提交可能比 JAR 版本新。
2. 收到問題先記錄「測試版本、操作、預期、實際、證據」。只說「735」就是 `bc2b735`。先比對後續版本是否已修，避免在舊分支重做或混用驗收結果。
3. 新缺陷先重現並加離線回歸，修正後在完整歷史的乾淨副本執行 [G0](docs/STAGING.md)。離線通過才進實機。服主偏好自主完成可做的測試，回報使用繁中、操作清單每項幾句即可。
4. 測完 735 後，建議在同一隔離環境只換一次到最新累積版，先備份插件資料，`plugins` 僅保留一個 PlayerMeet JAR。用桌面 `PlayerMeet-實測清單.md` 和 `PlayerMeet-Hooks-實測.md`；後者原為 7653538 編寫，最新版仍含 Hooks。

## 版本對照

桌面交付資料夾 `PlayerMeet丨測試與交付`：`01丨最新修正版` 放 `2f48cfe`，`02丨實測與對照` 放 `bc2b735` 和 `7653538`，`03丨操作手冊` 放兩份實測清單，`04丨測試紀錄` 放 g0、g1，`05丨舊交接包` 放 `_pm_zip_extract`。JAR 檔名 `PlayerMeet-0.6.4-<提交>.jar`。各版測試數包含前版，不相加。

| 程式提交 | 離線項目／情境組 | 內容 |
|---|---:|---|
| `bc2b735` | 155 | 服主最後明確回報的測試版。包含品牌選單、繁中事件、Webhook Skin、綁定、list、鑽石與上下線視窗。 |
| `7653538` | 158 | 增加 `hooks.yml`、多視窗、方塊掉落、擊殺、釣魚、`custom.*` API、採集合計。 |
| `2f48cfe` | 159 | 包含以上功能，另修 735 回報的 `list` 人數上限與程式碼區塊。報告提交 `79befb6`，之後截至 `a26e001` 為熱更新規劃文件。 |

最新桌面 JAR SHA-256：`74ED7AD9E3483C41CD3804E088EE1E3E9071A8EDFD0CD1A51D29E097EEF00A7D`。只交付 Maven 的 `paper/target/PlayerMeet.jar`；禁止部署 `OFFLINE-CANDIDATE`。

## 服主回報與實作狀態

以下為已實作、仍需服主確認的行為。對話內的畫面推演不算 Discord 實測。

- **735 回報：`list` 格式錯誤。** `2f48cfe` 已修，`P41` 比對了下方完整文案、上限由 91 改為 120、過長名單不截斷結尾。`91` 來自 `Bukkit.getMaxPlayers()`；分子只算可公開的玩家。735 預設模板自動辨識，不要刪自訂 `messages.yml`。預期 Discord 原文：

````text
**正在公開顯示的線上玩家有 〖`✔`〗⫸1/91 》**
```
丨✅丨《[一般玩家]POTOCO76》丨
```
````

- **未綁定頭像變 Steve**：735 起先取 Paper 當前 Skin 紋理，再依離線名稱或正版 UUID 回退；已綁定優先 Discord 暱稱與頭像。待核對原服 Skin 插件、換皮及實際 Discord 顯示。
- **死亡訊息英文**：`EventText` 依 Adventure 翻譯鍵轉繁中，含生物、道具、成就。其他插件若先轉成英文純文字，仍會原樣顯示。待用流髑持弓案例核對。
- **ANCRAFT 文字學**：品牌 `#6283A0`、上線綠 `#00A163`、離線桃紅 `#ED1E79`、操作藍 `#0071BC`、白色正文、`丨`、`囗`。保留聊天前綴、玩家稱號、可點暱稱和附件檔名。
- **綁定不 Ping**：上下線同一行顯示 Discord 帳號，限制 `allowed_mentions`。`list.embed` 預設 false。新版程式碼區塊內 `@暱稱` 為純文字，查無快取時顯示 ID。待由收件人確認沒有通知。
- **活動視窗**：挖礦只編輯既有訊息；有人插話後遇到上下線，才將近期紀錄帶到下方，舊卡移除線上名單。測同位置更新、重啟、名單可見性和訊息 ID。預設 `events.adaptive: true`，Bot 需嵌入連結權限。
- **Hooks（735 尚無通用版）**：預設只開鑽石；其他範例在 [hooks.yml](paper/src/main/resources/hooks.yml) 分別啟用。`batch-ticks: 100` 約五秒合計，預設 0。見 [設定說明](docs/CONFIG-OPTIONS.md)。自訂 policies 取代預設路由。交易、跨世界等討論過的來源未實作。

## 驗證證據與未完成事項

- [最近離線報告](paper/reports/offline-gate.txt)：`2f48cfe`，16 行 RESULT 共 159 項／組，ExtraAudit、sample、四個舊版合成升級與配對回滾另計，末行 `PASS offline gate`。另跑 `bc2b735` → `2f48cfe` 合成升級與回滾 U1–U5 通過。新案例見 [P33–P41](paper/reports/paper-fixture-tests.txt)。
- **環境差異待補驗**：上述最新報告實際為 Corretto **26.0.1**，不是指定的 JDK 21。先前暫存 JDK 21 路徑已失效。下一輪先確認 `java -version`、`javac -version`，用 JDK 21 乾淨副本重跑 `bash paper/debug/offline-gate.sh`，確認退出碼 0 和報告末行。正式建置走 JDK 25 + Maven `./paper/build.sh`，最新版建置紀錄為 `BUILD SUCCESS`、`release 25`。
- 早期隔離 Purpur 26.1.2 build 2591、Vault + EssentialsX 和協議客戶端有 [經濟測試](paper/reports/g4-economy.md) 與 [指令紀錄](paper/debug/client/RESULT.md)。不等於最新版實服驗收。3 個 Tab 未收封包，僅插件層驗證回傳空清單。
- 未結案：最新版真實 Discord 雙向聊天、綁定與靜音、官方客戶端點擊／剪貼簿、通知與排行、隱身插件、實際 24 小時長跑、真實配對備份回滾及同一遠端的重複送達核對。虛擬長跑、模擬 Discord 不能代替這些。詳細見 [TODO](TODO.md) 與 [STAGING](docs/STAGING.md)。
- 本機既有未提交報告：`paper/reports/checkpoint-process-tests.txt`、`paper/reports/upgrade-smoke.txt`、`reports/soak-tests.txt`。不要直接清除、覆寫或順手提交。不得記錄 Token、使用正式頻道做測試。

## 已分出的獨立計畫

2026-12-19 已在桌面建立獨立 Git Repo `插件包管理平台`（暫名，`main`，初始提交 `b45a87f`）。接續平台設計請讀該 Repo 的 `CURRENT.md`、`PLAN.md` 和 `PLAN-HOT-UPDATE.md`。本地 [原始構想](PLAN-HOT-UPDATE.md) 僅作歷史參考。PlayerMeet 是預定試點，尚未接入；`/playermeet reload` 只重載設定。服主測試與缺陷追蹤仍在本 Repo。

## 更新本頁的時機

收到新回報、交付新 JAR、完成實測或切換話題前，更新本頁的「正在測的版本／最新交付／證據／下一步」。服主確認換版後才改正在測的版本；不要因新建置成功就勾選實測通過。
