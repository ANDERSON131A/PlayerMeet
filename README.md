# ANCRAFT Bridge Core

跨平台、事件驅動的社群訊息與互動核心。第一個預定交付是 Minecraft Paper × Discord 整合插件，但核心不知道這兩個平台的存在。以可自動回歸測試的 Software-in-the-Loop (SITL) 實現作為第一階段交付門檻，而非依靠人工開服測試。

> 此分支（dev/core）是 Java 21 核心實作與 SITL 交付；原 plan 分支仍保留規劃基線。未包含真實平台 Adapter 或生產部署。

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
- 避免 overengineering：第一版不做通用工作流節點編輯器、真實 Bot、Paper JAR 或網頁後台。

## Git 工作方式

`main` 僅初始化；`plan` 是本次規劃基線。建議本地 Agent 從 plan 建立 `dev/core`，將實作與規劃變更分別提交。待設計決策定稿與驗收後再合併。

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

需要 Java 21（JDK 或包含 jdk.compiler、jdk.jartool 的 runtime image）。無外部依賴；不需要帳號、網路、伺服器或 Gradle。編譯產物為 `build/ancraft-bridge-core.jar`。測試報告在 reports/，示例設定檔和場景均可執行。

```bash
java -ea -cp build/classes:build/test-classes one.ancraft.bridge.sitl.ScenarioRunner examples/scenarios.json
java -cp build/classes:build/test-classes one.ancraft.bridge.sitl.Demo
```

使用方式、實作範圍及剩餘限制見 [IMPLEMENTATION.md](docs/IMPLEMENTATION.md)。

## v0.4 Customization

Safe route templates preserve semantic message parts; metric panels and the bounded push SnapshotRegistry are available without any platform dependency. Checkpoint v2 reads the v1 fixture from v0.3. See docs/adr/006-customization.md and reports/customization-tests.txt. The Paper branch runs the same core tests.

## v0.5 async transport and virtual soak

The optional AsyncTransport port maintains one outstanding mutation per destination, with write-ahead uncertainty across unrelated checkpoints. The deterministic synchronous transport stays supported. See ADR 007 and the async/soak test suites, which are also run on the Paper branch.
