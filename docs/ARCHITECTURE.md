# 架構設計

## 邊界

```mermaid
flowchart LR
  A[任何來源 Adapter] --> B[Ingress Port]
  B --> C[Normalizer / Event Dispatcher]
  C --> D[Identity Resolver]
  C --> E[Chat Router]
  C --> F[Notification Projector]
  C --> G[Panel Projector]
  D --> E
  E --> H[Semantic Renderer Plan]
  F --> H
  G --> H
  H --> I[Delivery / Lifecycle Engine]
  I --> J[Transport Port]
  J --> K[任何目的端 Adapter]
  I --> L[State Store Port]
  I --> M[Scheduler / Clock Port]
  G --> N[Data Provider Port]
  C --> O[Authorization Port]
```

核心知道事件、資料、語意訊息以及端點能力，不知道平台種類。Adapter 負責將平台事件映射為核心 DTO、將語意輸出映射為平台可理解的形式。SITL 是另一種 Adapter，並非特殊的測試版業務邏輯。

## 建議模組（未定技術選型）

- core-api：純型別與 Port；不依賴其他 module。
- core-domain：identity、routing、content、policy、projection、lifecycle 純決策。
- core-runtime：orchestration、outbox、每 destination serialization、scheduler dispatch、復原；只依賴 Ports 和 domain。
- config：將文件解析為 validated typed config；解析器在 core-domain 外。
- sitl：in-memory/durable snapshot fake、虛擬時間、端點、資料源、fault runner。
- tests：unit、contract、SITL scenario、property / model-based regression。
- later adapter-X、bootstrap-X：未來加入，不納入 MVP。

## 事件處理

1. Adapter 傳入推送事件，包含穩定 eventId、origin、時間、scope。
2. Ingress 驗證、去重、拒絕禁止的可見性路由；自身輸出回聲只更新觀測，不重新進 Chat Router。
3. Dispatcher 為每規則產生 0..N intent。Identity resolver 依 policy 產生呈現資料；核心保留 canonical actor ID。
4. Intent 進入目的端佇列；根據最新尾端、能力、規則決定 create/edit/delete/no-op。
5. 寫入 durable state / outbox，發送至 Transport，收到 confirmed result 後提交引用及版本。
6. Scheduler 可產生 TTL、flush、refresh 等 intents；貫徹同一目的端序列化。

不要求跨目的端全局順序；同 destination 內依 ingress sequence 和 job 排序。不要在來源執行緒做網路 I/O。對之前已輸出的同一事件，不能因自己訊息回聲而重複產生事務。故障時端點狀態 degraded，未確認內容保留待處理；設定有界佇列、容量告警及明示丟棄政策。

## 投影概念

- Chat：自由文字、語意互動，預設逐則輸出，選用 same-author 聚合。
- Notification：事件 -> 0..N 規則 -> 可聚合、固定或獨立通知。
- Live Panel：資料快照 -> 純投影 -> 固定訊息更新。
- ManagedMessage Engine：共享 transport、持久狀態、改刪、重建、限流機制。
- 語意呈現與生命週期正交；code block/table/plain 可獨立於 append/replace/ttl。

## 持久化

至少保存 identity links、處理過的 event/route key、managed message refs、entries/projection state、outbox、jobs、tail uncertainty、config version。敏感 token、SDK raw payload 不進 core store。transaction/outbox 採單一 storage port 讓測試可模擬 partial failure；真實 storage 方案未定。
