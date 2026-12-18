# 平台無關契約草案

以下是概念 DTO 與接口，不是承諾程式語法。實作時以不可變型別、validated constructors 建立。所有 external ID 是 opaque string，禁止假設 numeric、UUID 或 snowflake。

## 識別與事件

```text
EndpointRef = (namespace, instance, location)
ExternalActorRef = (namespace, realm, opaqueId)
ActorId = internal stable ID
MessageRef = (EndpointRef, opaqueMessageId)
EventEnvelope = (eventId, kind, source, occurredAt, observedAt,
                 actor?, scope, payload, causationId?, correlationId?,
                 ingressSequence, originTrace)
```

namespace 是外部 Adapter 設定字串，核心不以其值分支。scope 包括公開、受限、私人及來源可見性，路由預設 deny 非法傳播。時間一律 UTC instant；排序用 observation sequence，不假設事件 timestamp 有序。

EventKind 開放可註冊：
- chat.received（使用者訊息）
- endpoint.message.observed / edited / deleted（含自己的 delivery 回聲）
- endpoint.disconnected / synchronized
- actor.linked / unlinked / profile.changed
- domain.notification（含自訂 event type、typed fields）
- command.requested（命令名稱、args、requester、requestRef）
- job.due（由 scheduler 生產，含 job ID、generation）
- provider.changed（optional）

## 內容模型

```text
SemanticMessage {
  actor: ActorId?
  presentation: { label, avatarRef?, originBadge? }
  parts: [Text | Mention | Link | Attachment |
          ReplyReference | Action | LineBreak]
  scope, tags, provenance
}
Mention { target: ActorId or ExternalActorRef, displayLabel }
Link { label, validatedUri? }
Attachment { attachmentRef, filename, mediaType?, size?, linkResolverKey? }
ReplyReference { sourceMessageRef, preview? }
Action { label, actionKind, targetRef, context, expiresAt? }
PresentationMode = plain | codeblock | table | rich
```

Action 是有限語意描述，不能內嵌任意命令。Adapter 可轉成點擊回呼或建議輸入；不得把訊息文字解讀成 Action。未支援互動時退化為可理解的純文字。
每個訊息可追蹤 originTrace 以拒絕回環；transport 到自身 echo 不產生新的 chat.received。

## Intent 與 policy

```text
DeliveryIntent {
  idempotencyKey, sourceEventId, ruleId, destination, content,
  presentationMode, lifecycle, aggregationPolicy?,
  authorPresentationKey, scope, correlationId
}
Lifecycle = create | append-fixed | append-adaptive | replace-fixed
  + optional ttl and rollover
AggregationPolicy {
  groupKey, sameAuthor, compatibleKinds, boundaries,
  maxEntries?, maxAge?, maxRenderedSize?, debounce?
}
ManagedRef {
  logicalKey, messageRef?, authorKey, groupKey,
  version, state, entries, contentFingerprint, createdAt,
  expiresAt?, generation, lastConfirmedAt
}
```

TTL 是正交選項；一般獨立通知可 TTL。若指定聚合 + TTL，採明確的 whole-message TTL policy（從建立計算、不因 append 延長，除非明示 sliding），不允許 silent defaults。第一版可拒絕不支援的組合。

## Ports

| Port | 方法語意與要求 |
|---|---|
| Ingress | accept(envelope) -> accepted/duplicate/rejected；不等待外部 I/O |
| Transport | capabilities(endpoint); create(intent, operationId); edit(ref, model, operationId); delete(ref, operationId); inspectTail(endpoint); lookup(ref); reconcile(operationId)（選用） |
| Identity | resolve(externalRef), getProfile(actorId), link/unlink 原子且審核授權 |
| DataProvider | describe(key) -> schema/capabilities；snapshot(key,args) -> immutable data + version/asOf |
| Authorization | check(actor, action, scope, endpoint, target) -> allow/deny |
| Storage | transaction、CAS version、outbox、jobs、dedup、snapshot |
| Clock | now() |
| Scheduler | schedule(jobId, dueAt, generation), cancel(jobId)；至少一次觸發可重入 |
| IdGenerator | nextId()；測試時可重現 |
| Telemetry | structured event、counter、latency；禁止明文秘密 |

Transport 回傳：Confirmed(ref, observedVersion?)、NotFound、Forbidden、RateLimited(retryAt)、TransientFailure、UnknownOutcome、Unsupported。UnknownOutcome 不等於 failure；不得盲重送 create。可由 nonce、查詢、冪等鍵或有限 reconciliation 探測；無法確認時標記 uncertain / 人工介入或採明示降級政策。
Transport capabilities：create/edit/delete/readTail、supported semantic parts、max payload/character length、author override、action kinds。能力不足時降級或在 config validation 拒絕（依規則 criticality）。
平台特定內容長度、Unicode 單位、格式轉義應由 Adapter 的 pure size estimator 驗證；核心在規劃追加時接收預估，不 hardcode 平台 2000 等限制。

## 資料面板

PanelDefinition = (logicalKey, providerKey, query, projection, destination, interval, presentation, missingPolicy)
Snapshot = (asOf, revision?, records, complete?, validity)
排行榜輸出以數值降冪、穩定 actor ID tie-break，處理無資料、分頁不完整、provider timeout。Provider 必須明示是否完整涵蓋離線玩家；不可將部分結果宣稱全服。比對 fingerprint，未變更內容跳過 edit。刷新失敗保留上次好資料並標示 stale（可配置）。
