# PlayerMeet 接手驗收手冊

在獨立目錄操作。每個 G 都要留環境、commit、命令、結果和脫敏證據。先排除能本地測的問題。原服目前不需停機。G1 已有隔離服紀錄，G2–G6 仍有未驗項目。

## G0　重現已知基線

`20eaee8`：151 項或情境組，P33 驗證預設 `events.adaptive` 上下線內嵌卡片、公開名單與重啟後移動。另以 Java 25 官方 API 執行 `AdventureSmoke`、`EventTextSmoke` 通過。實測聊天頻道需授予 Bot「嵌入連結」；自訂 policies 不會自動拆出 presence 規則。`presence-<頻道 ID>.id` 記錄上次卡片，備份時一併保留。若舊名單已清除但新卡發送失敗，可能暫無名單；遠端建立結果不明時需核對實際訊息。

**先離線，再實機。** 在完整 Git 歷史的乾淨副本，用 JDK 21 執行 `bash paper/debug/offline-gate.sh`。退出碼必須為 0，且當次 `paper/reports/offline-gate.txt` 必須以 `PASS offline gate` 結束。若失敗、缺少舊提交、或最新程式尚未跑過，先排除問題，暫停後續實機測試。CI 的 `official-api` 也依賴這個檢查。

此腳本會依次執行以下離線套件、ExtraAudit、sample 時間點與附件斷言，以及 `d4a6fe5`、`dbccabc`、`b15449e`、`7577f71` 四個歷史版本的合成升級及回滾。只從 Git 匯出舊版原始碼與資源，以 JDK 21 重建測試 JAR。需要 Bash、Git、tar、awk、diff、coreutils。以下分步命令供定位失敗使用。

從 repo 根目錄在 Bash 執行。測試會重新產生受版本控制的 reports，建議在獨立 clone 跑，檢閱差異後僅提交有意保留的結果。建議 Linux、Git、Python 3、curl、coreutils、JDK 21。正式建置另用 JDK 25。

```bash
set -euo pipefail
unset ANCRAFT_DISCORD_TOKEN
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac  # Windows Git Bash needs ';'
git status -sb
git log -1 --oneline
java -version
./paper/build-offline.sh 2>&1 | tee ../offline.log
./paper/debug.sh commands
./paper/debug.sh list
./paper/debug.sh call BridgePlugin.onCommand bob /playermeet
./paper/debug.sh script paper/debug/scenarios/sample.cli
java -ea -cp "paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/stubs${sep}paper/build/debug" one.ancraft.bridge.paper.ExtraAudit
```

- 基線 `7577f71` 共 16 行 RESULT、139 項或情境組，CLI 6 組已包含在內。ExtraAudit A1–A3 另計。詳見 paper/reports/requirements-audit.txt、style-smoke.txt、link-smoke.txt、command-smoke.txt 及 upgrade-matrix.txt。測試數量不代表覆蓋率。迭代新增測試後應更新統計。
- `ca855f3` 乾淨副本：145 項或情境組。`5c04488` 起主套件加入 [P28–P32](../paper/reports/paper-fixture-tests.txt)，共 150 項或情境組（含 32 組 Paper fixture）。ExtraAudit、sample 和跨版本驗收分開記錄，避免重複加總 U1–U4。三個未收到協議回包的 Tab 請求另在 [CLI03](../paper/reports/command-smoke.txt) 核對插件回傳空清單；不能據此聲稱客戶端收到空封包。
- Windows Git Bash：`5c04488` 初次整合驗收在舊版 seed 階段 exit 1（`NoClassDefFoundError: GatewayLink`），確認 JAR 內有該類別，但 `;` 分隔的 classpath 未轉換 POSIX 絕對路徑。`ed19602` 使用 `cygpath -am` 修正。另在獨立副本注入建置失敗 exit 23，驗證腳本原樣傳回 23、寫入 FAIL 且不執行後續步驟。
- 交接時在乾淨 clone 重跑。見 paper/reports/handoff-sample.txt。虛擬 5、60、65 秒時臨時通知剩 3、2、0 則，固定歷史一直是 1 則。MC 顯示「丨 小明 丨↣ 看我蓋的房子 [house.png]」。這個 sample 使用 DebugWorld 的舊 properties，刻意設 webhook.enabled=false。要看自建與重用請跑 StyleSmoke、P21、P23、ExtraAudit。不可拿 sample 的 off 推斷 YAML 預設。
- `./paper/debug.sh shell` 可持續注入事件。其他入口見 paper/debug/README.md。測試替身只有本機連線。輸出檔可能含合成 ID，實服採樣要另行脫敏。
- 升級測試先在舊 commit 的獨立 clone 執行 build-offline.sh，再回新 clone 執行 `./paper/debug/upgrade.sh /absolute/path/to/old.jar`。依次用 d4a6fe5、dbccabc、b15449e。原紀錄的 0.6.3 使用當時封存的 JAR，重建不保證逐位元相同。測試會執行舊程式，只用可信本地建置。合成檔案不可取代真實資料副本演練。

## G1　正式建置及載入

```bash
set -euo pipefail
unset ANCRAFT_DISCORD_TOKEN
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac  # Windows Git Bash needs ';'
java -version
mvn -version
./paper/build.sh
jar tf paper/target/PlayerMeet.jar > ../jar-entries.txt
grep -Fx plugin.yml ../jar-entries.txt
grep -Fx one/ancraft/bridge/paper/BridgePlugin.class ../jar-entries.txt
if grep -Eq '^(org/bukkit|net/kyori|io/papermc)/|DebugCli.class|Fixture.class|MockDiscord.class' ../jar-entries.txt; then exit 1; fi
sha256sum paper/target/PlayerMeet.jar
export RUNNER_TEMP="$(mktemp -d)"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) RUNNER_TEMP="$(cygpath -m "$RUNNER_TEMP")";; esac
mvn -B -f paper/pom.xml dependency:build-classpath -Dmdep.outputFile="$RUNNER_TEMP/api.txt"
cp="paper/target/PlayerMeet.jar${sep}$(cat "$RUNNER_TEMP/api.txt")"
javac -proc:none -encoding UTF-8 -cp "$cp" -d "$RUNNER_TEMP" paper/debug/official/AdventureSmoke.java
java -ea -cp "$cp${sep}$RUNNER_TEMP" one.ancraft.bridge.paper.AdventureSmoke
./paper/debug/purpur-smoke.sh --accept-eula
```

- Maven 3.9+ 必須實際使用 JDK 25，POM 固定 Paper API 26.1.2.build.74-stable，已於 2026-12-19 在 Windows（JDK 25.0.5.1、Maven 3.9.16）解析成功。注意：本機 `.m2` 若有 `install:install-file` 裝入的空殼 kyori POM 會遮蔽 Central 並造成 `Namespaced/Examinable not found`，刪除對應版本目錄重下即可。build.sh 跳過 Maven 測試，須另跑 G0 與上方 Adventure 檢查。
- 服主已明確同意 Minecraft EULA，僅授權 PlayerMeet 隔離測試設 eula=true。腳本下載 26.1.2/2591，核對已記錄的 MD5（dcb329eabfabbf621c6eede675c1eae6）並列印 SHA256（2026-12-19 實測 2e5dc42c32c138aabfda5387b3ca3960a34ec82f46b35a4c311eb199626831e1）。綁定 127.0.0.1:25591，腳本啟動前會自行檢查該埠。自動測試在暫存目錄，結束時清除，日誌另存。若已備好同版 server JAR，使用 paper/debug/real-server-smoke.py 的 --server-jar、--plugin-jar、--accept-eula、--timeout 300。
- 已於 2026-12-19 通過：插件啟用且 help、bukkit:help bridge、playermeet、discord help admin、bridge reload、playermeet status 逐項正確回覆，無載入錯誤且正常關服。無 Token 的 smoke 只驗證未設定時的路徑。Windows 主控台輸出需以 UTF-8 啟動（腳本已加 -Dstdout.encoding=UTF-8），比對器對非 UTF-8 位元組採容錯解碼。
- 本機可直接執行，不需 GitHub App。CI 對照 .github/workflows/paper.yml，Purpur 工作僅在手動派送且選擇接受 EULA 時執行。

## G2　另建可保留的隔離服

2026-12-19：[84c4dae 本機驗收](../paper/reports/g2-local.md) 已完成 16 項無 Token 主控台檢查，含命名空間、錯誤語法及故意破壞 YAML 後恢復。下列真實玩家和外部服務流程仍待驗。

1. 用 G1 的同一個 JAR、同一 SHA。另建空白世界、獨立資料目錄、測試 Bot 及測試 guild，禁止使用私人參考的正式頻道。先只載 PlayerMeet，再逐批加入 Vault、真實經濟 provider、LuckPerms、EssentialsChat 及原服相關插件。記錄實際版本。避免 DiscordSRV 同路徑雙重發送。
2. 以 console、一般玩家、無權限玩家、OP 各測根指令與支援的別名。查看全域 /help、/bukkit:help bridge、/playermeet help、/playermeet ?、help admin、/playermeet:bridge。檢查真實 Tab 是否洩漏管理指令。故意加入別名衝突並驗證替代入口。主控台不能操作玩家專屬指令。
3. 先以空設定驗證說明及 status。填妥測試設定後 reload 能啟動。再測錯 YAML、錯 Token、錯頻道、權限不足、連續 reload、排隊時 reload、未知指令、say invalid hello、help invalid、unlink typo。檢查保留舊服務、不重複監聽或註冊計時器。環境變數優先於檔案，重啟程序才能換掉既有環境變數。
4. 檢查 ancraftbridge.chat、ancraftbridge.link、ancraftbridge.admin。至少兩位玩家分區：全服發言只轉一次，限區發言和同步取消的發言均不得抵達 Discord。再讓兩人同區測私頻，確認插件是否另有頻道語意未反映在 `viewers`（[ADR 008](adr/008-chat-viewers.md)）。測隱身玩家，如 list 會洩露人員，先把 list.trigger 清空，保留缺陷紀錄。

## G3　Discord 與玩家真實流程

使用測試 Bot 的 bot 與 applications.commands 授權、Message Content Intent、檢視頻道、發送、讀歷史、管理 Webhook。無需管理員全權。首次啟動前決定 chat、events、alerts、rankings，均為同 guild 一般文字頻道。以下測試只在隔離頻道執行。

| 驗收 | 必須觀察到的結果 |
|---|---|
| 自動管理 | 空 Webhook 起步，status 到 ready 與 webhook=managed。重啟重用同 ID，不接管別人的同名 Hook。撤權出現可診斷降級，恢復後 reload 或等待重試。刪除測試 Hook 後驗證 404 修復和無重複 |
| MC → DC | 未綁定玩家只打一次 hi，正文精確為 hi，作者如 [一般玩家]POTOCO76 且有 MC 頭像。綁定後再打一次，確認 DC 群暱稱和頭像，切換名稱與頭像開關分別驗證。兩人交錯不能串名 |
| DC → MC | 驗證藍灰 #6283A0 名字、白色分隔線與正文。名字點選填入 /playermeet say 加指定 ID，送出才提及。測同名、中文空格、@everyone、無權限、純圖、多附件、超長文字、非信任網址及失效連結。禁止迴圈及未授權 ping |
| 綁定 | /playermeet link 產生五位碼，點一次剪貼簿得到完整 /link XXXXX。原生 code 接五碼及整行。測普通文字貼上、大小寫混合、過期、重發、重放、跨群、非目標頻道、兩帳號競爭、解除、重啟。其他 Bot 指令不得被覆寫 |
| 既有服務 | 驗證 list、邀請、四組原自動回覆只回一次，補歷史不再觸發。比對 MC 與 DC 兩側截圖。另查是否需要 DiscordSRV 舊綁定遷移，未驗證前不要直接匯入 |

## G4　生命週期與經濟

2026-12-19：[Vault + EssentialsX 實服讀取與合成回滾](../paper/reports/g4-economy.md)。`03188c2` 已驗證離線帳號、同額、變更餘額、無帳號和掃描中撤銷服務；以下 Discord 端仍須連線驗證。

- 連續死亡、成就、加入、退出，核對聊天室 code block 在允許範圍內編輯同一 ID。真人插話後新開。另驗證上限、不同作者、其他 Bot、目標刪除與重啟。專用 events 固定歷史僅收死亡和成就。實測中文死亡、成就是否成為翻譯鍵。
- 指定 alerts 且開啟 temporary-death，確認一則死亡可同時出現在聊天室、固定歷史、臨時通知。記錄實際發送、到期與刪除時間，測中途重啟。不要把虛擬毫秒精度當成真實 API 延遲保證。
- 用真實 Vault provider 建立可核對餘額的帳號，含同額、離線和無帳號玩家。Discord /topmoney 限獲准者建立，調整餘額後等兩個週期，核對排序、限制、同 ID 更新、重開機、panel list/refresh/stop、失去 provider 和刪除面板的行為。不得聲稱涵蓋所有經濟帳戶。

## G5　復原、長跑及升級

- 在隔離環境測斷網、重連補漏、延遲重複、403、429、5xx、寫入失敗、檔案毀損、同資料夾雙啟動及程序意外中斷。故障優先注入 mock，不以大量請求轟炸 Discord。history 超過 500 筆缺口時核對拒絕及游標。觀察 status、diagnose、metrics、queue、recover-history、retry。未知送出結果先人工核對。
- 關閉隔離服後備份整份插件資料與原版 JAR，至少包含 config.yml 或 bridge.properties、messages.yml、選用規則、account-links.properties、runtime-state.bin、history.cursor。資料包含隱私，不進 Git。驗證升級、第二次重啟、還原原 JAR 和匹配的完整舊資料。換目的地前規劃遷移，絕不直接刪狀態或跳過 scope 校驗。
- 工程建議以實際 24 小時持續運作為長跑門檻。記錄開服、尖峰、穩定段和斷線恢復的 TPS/MSPT、主執行緒耗時、記憶體、工作佇列、丟棄、未知操作數及 Vault 掃描成本。逐項解釋異常與可接受範圍。既有虛擬 24 小時只覆蓋核心。

## G6　交付及回滾

1. 每例留下測試編號、對應 U、commit、JAR SHA256、環境、操作、期望、實際、退出碼、脫敏證據、修正提交、複測與剩餘風險。保存遊戲與 DC 兩側畫面及同訊息 ID 證據。失敗或未測清楚標注。
2. 閱讀 TODO，未達服主明確需求先修復。實機通過後才整理正式 JAR、版本、checksum、無密鑰範本、設定差異、權限表、切換及還原手冊。Git 推送前先檢查 staged diff 及遠端差異。
3. 正式切換須由服主排程。先備份舊 JAR、舊設定與狀態，關閉舊橋接路徑，保留原資料。啟動新版後核對 ready、managed、雙向各一則、權限與綁定。出現重送、錯頻道、資料不符或啟動失敗時停止新橋接、還原匹配的舊 JAR 和資料、核對 Token 與單一轉發。先查已送出的遠端訊息，不盲目重播。
