# SITL：Software-in-the-Loop

## 目標

核心真實程式碼在虛擬外部設備閉環運行，不連真實平台，不需要任何帳號、token、伺服器或 sleep。這比只 mock 一個函數更接近實際系統：兩個虛擬端點、真實事件調度/策略、虛擬 transport 的可見消息、自己的送出回聲、儲存與重啟。

```mermaid
flowchart LR
  A[Scenario Runner / Virtual Users] --> B[Virtual Endpoint A]
  B --> C[Production Core]
  C --> D[Virtual Endpoint B]
  D --> C
  D --> A
  E[Virtual Clock Scheduler] --> C
  F[Fault Controller] --> D
  G[Snapshot Store] <--> C
  H[Fake Data Provider] --> C
  C --> I[Trace / Assertions]
```

虛擬端點 namespace 用 alpha、beta 測試，而非特定平台名稱。同一 runner 可新增 gamma，以證明沒有二端假設。

## 仿真元件

- FakeTransport：維護每端點有序 message list、作者/owner/版本、可刪除、編輯不改排序；create 返回穩定 ID；可注入 human / other system / own echo；支持可配 payload limit/capability。
- VirtualClock：單調前進的虛擬時間，事件發生時間與觀測順序可分離。禁止真實 sleep；advanceBy / advanceTo 觸發所有到期 job（固定 deterministic tie-break）。
- VirtualScheduler：具 id/generation、cancel、duplicate fire、延遲、重啟還原能力；防止零間隔無限迴路。
- MemoryStore：交易快照、dedup、jobs、outbox、崩潰點；測試可保存 snapshot 並用新 core instance resume。
- FakeProvider：資料快照版本、部分/完整、invalid records、timeout、revision。
- VirtualAuthorization：明示 allow/deny、權限撤回、scope boundary。
- Fault injection：RateLimited、TransientFailure、UnknownOutcome(before/after remote commit)、401/403 映射 Forbidden、NotFound、分區、重複/亂序觀測、消息丟失、storage commit failure。
- Trace/Oracle：捕獲 ingress seq、virtual time、intent key、operation、result、ref、version、decision reason、queue/job 狀態。不含 token 或不必要的文字隱私資料。

## Scenario DSL（草案）

見 examples/scenarios.json。支持 initialize, observe, emit, command, setProvider, advance, injectFault, disconnect, reconnect, restart, assert。
runner 以穩定 action index 執行，drain quiescence（有界步數），所有結果可重播。fail 保存 seed、完整 scenario、minimal failing prefix、trace 和 state diff。不得以只驗證呼叫次數代替可見消息狀態。

## 測試層次

1. Unit：resolver、policy matching、dedup keys、ranking、size/ttl 决策。
2. Contract：fake及未來真實 Adapter 都符合 Port 行為；能力降級驗證。
3. SITL scenario：實際 production core 完整路徑。
4. Property / model-based：隨機事件序列、複製、重啟、延遲，對照簡單 reference model；在無外部 race 時驗證 append 不跨人類邊界、不同 actor 不混合、已確認事件不重複。
5. Regression：每次 bug 修正新增固定 seed scenario，CI 自動跑。
6. 真實 E2E 是後續 Adapter 里程碑，不以 SITL 聲稱平台功能已實機驗證。

## 輸出

每輪建置至少產生 machine-readable test result、scenario summary、trace on failure。建議 JUnit XML + JSON traces；依選定工具鏈落實。可選 CLI 演示先送出 H1/E1/E2/H2/E3、前進時鐘、修改排行、重啟，輸出虛擬訊息列表與變更事件。
