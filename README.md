# PlayerMeet

**本地開發交接**　從 [HANDOFF.md](HANDOFF.md) 開始，逐項核對 [完整 TODO](TODO.md) 與 [實機驗收手冊](docs/STAGING.md)。本分支尚未通過正式服驗收。

**PlayerMeet**（原 ANCRAFT Bridge）是一個跨平台、事件驅動的社群訊息與互動核心。第一個預定交付是 Minecraft Paper × Discord 整合插件，但核心不知道這兩個平台的存在。以可自動回歸測試的 Software-in-the-Loop (SITL) 實現作為第一階段交付門檻，而非依靠人工開服測試。

> 此分支（paper）在原本 Java 21 核心上新增 Paper／Purpur 26.x 與 Discord 外殼。原 plan、dev/core 分支完整保留；目前為 v0.6.4-SNAPSHOT 開發中，未發行。隔離 Purpur 26.1.2 build 2591 已驗證[玩家協議指令](paper/debug/client/RESULT.md)與 [Vault + EssentialsX 餘額讀取](paper/reports/g4-economy.md)。官方客戶端畫面和真實 Discord 尚待驗證。

## 0.6 安裝與遊戲指令

請先看 [設定與切換手冊](paper/OPERATIONS-v06.md)。新版使用 `config.yml`、`messages.yml`。指定既有聊天頻道後，只需提供 Bot Token 這一組密鑰。遊戲內輸入 `/playermeet` 可開啟互動選單，按 Tab 列出有權限的子指令，管理員另有 `/playermeet help admin`。

### 指令驗收

進入實機測試前，先在完整 Git 歷史的獨立副本以 JDK 21 執行 `bash paper/debug/offline-gate.sh`。它會執行主套件、額外檢查、驗證重播結果，再用四個舊版本測試升級和回滾。退出碼 0 且摘要末行為 `PASS offline gate` 才算通過。詳見 [G0 驗收順序](docs/STAGING.md)。

每次 `./paper/build-offline.sh` 均會用空白資料目錄測試候選 JAR。單獨執行 `./paper/debug.sh commands` 可重現玩家、管理員與主控台操作，詳細紀錄在 [command-smoke.txt](paper/reports/command-smoke.txt)。離線測試從 JAR 讀取 plugin.yml，透過模擬命令分派呼叫實際處理函式。主控台 `/help` 見 [G1](docs/STAGING.md)，客戶端渲染待驗。

遊戲聊天只在發言者有聊天權限、事件未取消且所有線上玩家都在收件名單內時轉發。若聊天插件的私有頻道未反映在收件名單，請先關閉 `chat.mc-to-discord`，在隔離服驗證後再啟用。詳見 [收件範圍限制](docs/adr/008-chat-viewers.md)。

## 名稱變更與相容性

- 專案與插件名稱統一為 **PlayerMeet**（以 ANCRAFT 為作者）；Java 內部命名空間維持原樣。
- 保留 `/bridge` 指令、既有權限節點 `ancraftbridge.*` 以及 `ANCRAFT_DISCORD_TOKEN` 設定，另提供 `/playermeet` 指令別名。
- Paper 資料目錄變為 `plugins/PlayerMeet/`。若使用過舊候選版，請停服後移除舊 JAR，備份並移動原 `plugins/AncraftBridge/` 目錄；不會自動遷移。
- 歷史 plan、dev/core 分支及其原始封存檔保留原名稱。

## 一、歷史開發封存檔

以下是舊版封存檔。0.6.4 尚未發行，請勿使用離線測試 JAR 替換正式服插件。

| 交付物 | 說明 |
|---|---|
| `playermeet-paper.zip` | 完整工程：原始碼、Git 歷史、設定檔、建置腳本、實際測試報告及候選 JAR |
| `playermeet-paper.bundle` | Git Repository，保留全部四個分支，可直接 clone |
| `PlayerMeet-OFFLINE-CANDIDATE.jar` | 已編譯、通過離線測試的候選插件，尚未經真實 Paper 26.x 伺服器載入驗證 |

從 Bundle 取得完整工程：

```bash
git clone -b paper playermeet-paper.bundle playermeet-paper
cd playermeet-paper
```

正式建置需要 Java 25 JDK、Maven 3.9+ 和官方 Paper API 依賴：

```bash
./paper/build.sh
# 產物：paper/target/PlayerMeet.jar
```

離線候選建置及測試：`./paper/build-offline.sh`。完整安裝、Discord Bot 設定與部署驗證參閱 [Paper 使用手冊](paper/README.md)。

## 二、Repository 分支

```mermaid
flowchart LR
    A["main · 初始化"] --> B["plan · 開發規格"]
    B --> C["dev/core · Java core + SITL"]
    C --> D["paper · Paper + Discord adapter"]
```

| 分支 | 職責 |
|---|---|
| `main` | Repository 初始化 |
| `plan` | 完整需求、架構與開發規格 |
| `dev/core` | 平台無關 Java 核心與 SITL |
| `paper` | Paper／Purpur 26.x + Discord 外殼、Vault 整合及建置 |

當前分支：`paper`。核心程式碼獨立於所有平台 Adapter，不因外殼的增加而修改相依性。

## 三、外殼架構

```mermaid
flowchart TD
    A[Minecraft Paper / Purpur] <--> B[Paper Adapter]
    B <--> C[Java Bridge Core]
    C <--> D[Discord Transport]
    D <--> E[Discord REST API]
    F[Discord Gateway] <--> G[Discord Server]
    E <--> G
    F --> C
    H[Vault Economy] --> I[Data Provider]
    I --> C
    J[Configuration] --> B
    K[Account Links] <--> B
```

Discord 網路操作使用 Java HTTP Client 與 WebSocket，不需要另外打包 JDA。核心保持 Java 21、無第三方依賴；Paper 外殼的正式建置目標為 Java 25 / Paper 26.x。

## 四、外殼功能

| 功能 | 實作狀態 |
|---|---|
| Minecraft 與 Discord 雙向聊天 | 已實作 |
| 綁定 Discord 名稱及頭像的 Webhook | Bot 自動管理 Webhook，權限不足時以 Bot 名義發話 |
| 點擊複製五位 Base36 一次性帳號綁定指令 | 已實作 |
| 帳號綁定持久化 | 已實作 |
| MC 點擊訊息提及 Discord 使用者 | 已實作（以建議指令操作） |
| 附件顯示為可點擊檔名 | 已實作 |
| 死亡與成就彙整 | 已實作 |
| 自適應訊息聚合 | 已實作 |
| 自動刪除臨時訊息 | 已實作 |
| Vault 經濟資料提供者 | 已實作 |
| `/topmoney` 動態排行榜 | 已實作 |
| Gateway 心跳與重新連線 | 已實作 |

Vault 排行榜以伺服器已知的玩家帳號為資料來源，未保證包含經濟插件內的所有帳戶，因此明確標記為部分資料。

> 「已實作」代表已有相應程式碼，並不代表所有功能已通過真實 Minecraft、Discord 或 Vault 環境的 E2E 驗證。正式 Paper API 編譯及隔離伺服器載入已通過；核心 managed message / TTL 狀態已具備跨程序 checkpoint 持久化；不確定發送結果仍需保守復原。詳細限制見 [Paper 使用手冊](paper/README.md)。

## v0.3 Reliability

- 對外操作前後持久化 checkpoint（標準 JDK、原子替換、checksum、單一 writer lock）。
- 歷史區塊、排行榜、TTL、已接受事件、待傳送佇列、序號及有限去重狀態可跨程序恢復。
- 不明 create 結果暫停該端點，不盲目重送；管理員可 `/playermeet queue`、`retry`（僅 reconcile）、`abandon op-123 confirm`（放棄且不重送）。
- 持久化錯誤暫停投遞；損毀或與頻道範圍不相容的檔案拒絕載入，不自動清空。
- 上限：核心 pending 4096、TTL 預留 8192、去重 32768、trace 4096、profile/ping/cache 16384；互動 executor 等待佇列 128。舊 refs 僅保留狀態需要者。Vault 分批讀取、最多保存 top 100 資料列。
- 可選 `plugins/PlayerMeet/policies.json` 用核心 JSON 規則覆蓋預設路由；提供 [示例](paper/examples/policies.json)。仍需重啟套用，未開放私人頻道或任意 provider。
- Paper CI workflow 已建立，未在 GitHub 執行。真實 Java 25/Paper/Discord/Vault E2E 仍待驗證。

詳見 [Reliability 手冊](paper/RELIABILITY.md)、[ADR-005](docs/adr/005-durable-checkpoints.md)。

## 開發 Debug CLI

```bash
./paper/build-offline.sh
./paper/debug.sh list
./paper/debug.sh selftest
./paper/debug.sh shell
./paper/debug.sh script paper/debug/scenarios/sample.cli
```

開發 CLI 以測試專用的 Paper 行為模擬器執行正式 Plugin handlers、核心、Mock Discord HTTP，另有真實 JDK WebSocket loopback 測試。支援指定 Class/function 的白名單調用，並能擷取頻道內容、互動元件及 HTTP trace。詳見 [Debug CLI](paper/debug/README.md)。不會將 Debug CLI、模擬器或任意方法調用功能打包至插件。

## 閱讀順序

1. [PLAN.md](PLAN.md) — 里程碑、交付範圍、完成條件
2. [REQUIREMENTS.md](docs/REQUIREMENTS.md) — 使用者需求、補充建議、非目標
3. [ARCHITECTURE.md](docs/ARCHITECTURE.md) — 依賴邊界與執行流程
4. [CONTRACTS.md](docs/CONTRACTS.md) — 資料模型及 Port 契約
5. [MESSAGE-LIFECYCLE.md](docs/MESSAGE-LIFECYCLE.md) — 聚合、更新、刪除、重試與恢復
6. [IDENTITY-INTERACTION.md](docs/IDENTITY-INTERACTION.md) — 身分、語意聊天、互動
7. [CONFIGURATION.md](docs/CONFIGURATION.md) — 配置入口、驗證與重載
8. [SITL.md](docs/SITL.md) — 模擬環境、虛擬時間和故障注入
9. [ACCEPTANCE.md](docs/ACCEPTANCE.md) — 測試矩陣、需求追蹤與品質門檻
10. [ADAPTERS.md](docs/ADAPTERS.md) — 未來平台映射（核心之外）
11. [OPERATIONS.md](docs/OPERATIONS.md) — 安全、可觀測性、維運
12. [ADR](docs/adr/README.md) — 設計取捨
13. [AGENTS.md](AGENTS.md) — 開發 Agent 交接約束
14. [examples](examples/) — 平台無關策略配置與 SITL 場景草案

## 核心原則

- 平台中立：不 import 平台 SDK，不在核心內解析平台 ID 格式、不產生平台特定語法或依賴外部介面。
- 語意而非字串：消息包含身分、文字、附件、引用、提及與互動。
- 事件優先：聊天、事件通知和資料面板共享輸出基礎設施。
- 訊息亦有生命週期：新增、追加、替換、到期、封存、復原。
- 先測核心：可控時間、可重播事件、虛擬平台、故障注入；未來 Adapter 再以整合測試驗證。
- 避免 overengineering：核心第一版不包含平台 SDK、通用工作流節點編輯器或網頁後台；Paper JAR 由獨立外殼分支負責。

## Git 工作方式

`main` 僅初始化；`plan` 是規劃基線；`dev/core` 保存核心實作；`paper` 保存平台外殼。後續核心變更先在 dev/core 維護，經測試後整合到 paper。

```bash
git clone -b plan ancraft-bridge-core-plan.bundle ancraft-bridge-core
cd ancraft-bridge-core
git switch -c dev/core
```

技術選型已由使用者確認 Java 21；因環境無 Gradle，採用 JDK 標準編譯／打包工具。詳見 ADR-004。

## Java 核心運行

```bash
./build.sh
```

需要 Java 21（JDK 或包含 jdk.compiler、jdk.jartool 的 runtime image）。無外部依賴；不需要帳號、網路、伺服器或 Gradle。編譯產物為 `build/playermeet-core.jar`。測試報告在 reports/，示例設定檔和場景均可執行。

```bash
java -ea -cp build/classes:build/test-classes one.ancraft.bridge.sitl.ScenarioRunner examples/scenarios.json
java -cp build/classes:build/test-classes one.ancraft.bridge.sitl.Demo
```

使用方式、實作範圍及剩餘限制見 [IMPLEMENTATION.md](docs/IMPLEMENTATION.md)。

## v0.4 自訂規則、面板與運維

支援路由模板、每條路由的身份顯示優先順序、指標面板、線上人數、自訂資料 provider、管理員重載 policies.json、面板停止/刷新與 REST cooldown/metrics。詳見 [自訂功能手冊](paper/CUSTOMIZATION.md) 及 [設定範例](paper/examples/policies-v04.json)。v1 checkpoint 可讀取並升級為 v2；降級前須恢復備份。

## v0.5 Production Readiness

支援同目的地 FIFO、不同目的地並行寫入、Discord 聊天歷史斷線補償、名稱 Tag 與補全。新增 24 小時虛擬 soak、真正 loopback 並行 HTTP 與崩潰窗口測試。詳細限制與操作見 [v0.5 手冊](paper/OPERATIONS-v05.md)；功能檢核見 [TODO](TODO.md)。
