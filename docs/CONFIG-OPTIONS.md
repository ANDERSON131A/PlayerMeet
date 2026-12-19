# PlayerMeet 可調項矩陣｜U09

2026-12-19 · paper 分支 · 對應 [TODO](../TODO.md) U09、[驗收手冊](STAGING.md) G2.3/G2.4。

「可調」以程式實際讀取為準（[Settings](../paper/src/main/java/one/ancraft/bridge/paper/Settings.java)、[ChatStyle](../paper/src/main/java/one/ancraft/bridge/paper/ChatStyle.java)、[BridgeService.configureChat](../paper/src/main/java/one/ancraft/bridge/paper/BridgeService.java)）。「變更語意」以 `BridgeService.reload` 實作為準：佇列未清空時 reload 暫緩；頻道/手動 Webhook（FileCheckpoint scope）變更一律拒絕並要求遷移；token、手動 webhook、webhook.enabled、rank.enabled、rank.scan-per-tick、chat.mc-to-discord、chat.discord-to-mc、chat.recover-history 變更拒絕並要求重啟；其餘選項熱重載生效。標注「待實服」者尚未在 G2/G3 真實環境驗證，不得宣稱完成。

## config.yml

| 鍵 | 預設 | 範圍 | 效果 | 變更語意 | 離線證據 | 實服 |
|---|---|---|---|---|---|---|
| discord.token / 環境變數 ANCRAFT_DISCORD_TOKEN | 空 | 必填 | 唯一密鑰；環境變數優先 | 需重啟 | P21、P02、CommandSmoke「重啟」拒絕 | 待實服 |
| discord.guild | 空 | ID | 單一群；空 + 唯一 #playermeet 可自動探索 | 需遷移（scope） | P21、P25 | 待實服 |
| discord.chat | 空 | ID | 雙向聊天頻道；空時自動探索 | 需遷移（scope） | P23 | 待實服 |
| discord.events | 空 | ID | 固定歷史頻道；空=停用 | 需遷移（scope） | P11、P17、UpgradeSmoke U4 | 待實服 |
| discord.alerts | 空 | ID | 臨時死亡通知頻道；空=停用 | 需遷移（scope） | P11、A2 | 待實服 |
| discord.rankings | 空 | ID | 排行面板頻道；空=回聊天頻道 | 需遷移（scope） | P10、C05 | 待實服 |
| discord.panel-admins | 空 | 逗號分隔 ID | 排行建立者白名單；空=僅 Discord 群管 | 熱重載 | P10、P02 | 待實服 |
| discord.invite | 空 | https://discord.gg/… | 根選單邀請連結 | 熱重載 | P24 | 待實服 |
| discord.chat-webhook | 空 | webhook URL 格式檢查 | 手動指定 Webhook | 需遷移（scope）＋需重啟 | S5（StyleSmoke）、Settings 校驗 | 待實服 |
| discord.webhook.enabled | true | true/false | 自管 Webhook；明確 false 改用 Bot 發話 | 需重啟 | S1–S7、P16、P21 | 待實服 |
| chat.mc-to-discord | true | true/false | MC→DC 轉發，須符合[全服收件條件](adr/008-chat-viewers.md) | 需重啟 | P03、P08、CLI07 | 待實服 |
| chat.discord-to-mc | true | true/false | DC→MC 轉發 | 需重啟 | P05、P14 | 待實服 |
| chat.recover-history | true | true/false | 啟動時補 Discord 歷史 | 需重啟 | P12、P20 | 待實服 |
| chat.aggregate-same-author | false | true/false | 同玩家聊天連發合併 | 熱重載 | P04、P06、核心聚合情境 | 待實服 |
| chat.linked-name | true | true/false | 綁定後用 DC 群暱稱 | 熱重載 | S2/S3、P16、A1 | 待實服 |
| chat.linked-avatar | true | true/false | 綁定後用 DC 頭像 | 熱重載 | S2/S3、P16、A1 | 待實服 |
| events.adaptive | true | true/false | 聊天室尾端事件彙整 | 熱重載 | P04、P06、C04 | 待實服 |
| events.codeblock | true | true/false | 事件彙整用程式碼區塊 | 熱重載 | P21、A1 | 待實服 |
| events.history | true | true/false | 固定歷史面板 | 熱重載 | P11、P17 | 待實服 |
| events.temporary-death | true | true/false | 臨時死亡通知 | 熱重載 | P11、A2 | 待實服 |
| events.ttl-seconds | 60 | 1–86400 | 新通知刪除秒數，舊通知保留原到期時間 | 熱重載 | P11、A2、CLI07（60→5 秒） | 待實服 |
| events.max-entries | 15 | 1–100 | 彙整行數上限 | 熱重載 | P04、T15–T16 情境 | 待實服 |
| events.rollover-daily | false | true/false | 固定歷史按日輪替封存 | 熱重載 | T10–T11 情境、Engine 清理邏輯 | 待實服 |
| events.timezone | Asia/Taipei | ZoneId | 輪替與日期邊界時區 | 熱重載 | T10–T11 情境 | 待實服 |
| rank.enabled | true | true/false | 排行功能總開關 | 需重啟 | P10、C05 | 待實服 |
| rank.refresh-seconds | 60 | 10–86400 | 面板更新週期 | 熱重載 | C05、P17（同 ID 更新） | 待實服 |
| rank.limit | 10 | 1–100 | 面板筆數 | 熱重載 | P10、C05 | 待實服 |
| rank.scan-per-tick | 50 | 1–200 | 每批掃描帳號數 | 需重啟 | P10（分批掃描） | 待實服 |
| identity.link-seconds | 300 | 30–900 | 綁定碼時效 | 熱重載 | P09、LinkSmoke 過期、CLI07 新提示 | 待實服 |

## messages.yml（全部熱重載）

| 鍵 | 預設 | 效果 | 離線證據 | 實服 |
|---|---|---|---|---|
| chat.discord-format | `&f丨 &#6283A0%name% &f丨↣ &f%message%` | DC→MC 樣式；僅伺服器模板解析色碼 | C01、S4、StyleSmoke | 待實服（含 EssentialsChat 前綴來源實測） |
| chat.tag-hover | 點擊暱稱標註對方 | 提及懸停提示 | P05、P07 | 待實服 |
| chat.attachment-hover | 開啟 {name} | 附件懸停提示 | P05、A1 | 待實服 |
| command.link-hover | 點擊複製整行指令… | 綁定碼懸停 | P09、LinkSmoke | 待實服 |
| command.link-hint | `點擊複製 丨 {ttl}內有效` | 綁定碼尾註；{ttl} 代入時效 | P09、LinkSmoke | 待實服 |
| command.invite | 加入我們的 Discord：{invite} | 根選單邀請行（連結格式正確才顯示） | P24 | 待實服 |
| command.permission-denied | 你沒有權限執行這個指令 | 權限拒絕文案 | P02、CommandSmoke | 待實服 |
| list.trigger | list | 清單觸發詞；清空可停用。排除無聊天權限、預設不可見及 `vanished=true` 的玩家 | P24 | 待實服核對隱身插件 |
| list.embed | false | `true` 使用品牌色 Discord 內嵌卡片，需「嵌入連結」權限。支援 `/playermeet reload` | P35 | 待實服 |
| list.linked / window.linked | true | 各自控制名單與新上下線紀錄的同列 Discord 帳號。禁止通知，歷史列保留事件當時的綁定。 | P36 | 待實服 |
| window.diamond | true | 公開玩家打破一般或深層鑽石礦且掉落鑽石時記錄顆數，不計絲綢之觸的礦石。 | P37 | 待實服 |
| window.codeblock | false | 內嵌卡片中使用程式碼區塊；含帳號時改用逐行行內程式碼，標註留在外側。 | P37 | 待實服 |
| list.format / list.empty | ANCRAFT 公開人數／伺服器上限、程式碼名單與無人提示 | `{count}`、`{max}`、`{players}`；735 預設自動套用新版，保留自訂模板。程式碼內已綁定帳號顯示純文字 @暱稱，無快取時用 ID。 | P24、P41 | 待實服 |
| list.player / list.separator | 丨✅丨《{displayname}》丨、`+丨 \r\n` | 遊戲顯示名稱與行間分隔，保留請求和回覆 | P24 | 待實服 |
| replies.r1–r32.trigger/text | 空 | 精確比對自動回覆；只回一次、補歷史不觸發 | P24、P12 | 待實服 |

預設路由需要 `config.yml` 的 `events.adaptive: true` 和 Bot 嵌入連結權限。視窗依 `events.max-entries` 及訊息長度保留最近紀錄。挖礦只更新既有視窗（首次或已刪除時建立）；若有新聊天，上下線會另發帶有近期紀錄的視窗，舊卡保留歷史、移除名單。自訂 policies 取代預設路由，鑽石事件名稱為 `actor.diamond`。

## hooks.yml（事件通知；熱重載）

首次啟動自動產生 [hooks.yml](../paper/src/main/resources/hooks.yml)。保留預設鑽石通知，其他範例需個別將 `enabled` 改成 `true`。執行 `/playermeet reload`；設定不合法時保留舊設定。原 `messages.yml` 的 `window.diamond: false` 仍可關閉 `diamond`。

| 來源 | 條件 | 替換欄位（另有 `{player}`、`{amount}`） |
|---|---|---|
| `block-drop` | `materials` 實際掉落物，選填 `blocks` 限制來源方塊 | `{item}` |
| `entity-kill` | `entities`，需能取得擊殺玩家 | `{entity}` |
| `fishing` | `materials`，僅成功釣起的物品 | `{item}` |
| `custom.reward` 等 `custom.*` | 其他插件在主執行緒呼叫 `PlayerMeetApi.publishEvent("custom.reward", uuid, "寶箱", 2)`，只接受已配置事件與公開在線玩家；回傳 true 代表排入工作，非 Discord 回執 | `{value}` |

`labels` 將 Bukkit 常數換成中文。規則可以複製改名，符合多條會逐條通知。`batch-ticks` 僅供 `block-drop`，預設 0 即時；設 100 時從首次掉落起算 100 ticks（正常約 5 秒），同一玩家、規則及物品合計一次。登出前提前結算；隱身、停服或撤銷規則會捨棄尚未結算的批次。最多同時 512 批。

`window` 指向 `windows` 下的名稱，訊息發往聊天頻道。`activity` 與上下線共用，保留公開名單；其他視窗各自編輯。`style` 選 `embed` 或 `codeblock`（activity 的程式碼放在卡片內）。`max-entries` 為 1–100，省略則沿用 `events.max-entries`。`refresh: edit` 固定編輯；`bring-forward: []` 永遠留在原位，或列出觸發來源，如 `["player-join", "player-quit", "entity-kill"]`，該視窗收到該類事件時才會移至下方。`player-join`、`player-quit` 只進 activity。

若已使用自訂 policies，需自行路由 `actor.diamond` 和 `hook.<規則名>`，取代預設視窗。

## policies.yml / policies.json（選配，取代預設路由；熱重載）

- 規則：id（64 字內）、source/destination（限既有端點與 mc:chat）、kinds（chat.received、actor.death/achievement/joined/left）、mode、format（PLAIN/CODEBLOCK）、ttl≤86400000、maxEntries≤100、debounce≤60000、overflow、missing、daily、timezone、name/avatar priority。入站（dc→mc）僅接受 chat.received＋CREATE＋無 TTL。
- 面板：id、command（小寫 32 字內，保留 link）、provider（economy/online/custom.*）、destination、interval≥10000ms、limit≤100、format。
- 上限：規則≤128、面板≤16、檔案≤1MB。違者 reload 失敗並保留原服務。
- 證據：C04/C05/C06、P18、AdapterTest 自訂路由與 allowlist。實服待 G3/G4。

## 環境變數

| 變數 | 效果 | 語意 |
|---|---|---|
| ANCRAFT_DISCORD_TOKEN | 覆蓋 config.yml 的 token | 程序啟動時讀取；換值需重啟程序，reload 不採新值 |

## 已知硬編碼（不計入「可調」，避免誤導）

- 提及互動冷卻與允許清單（P07）、入站路由限制（見上）、聚合年齡上限（max-age 未開放為 YAML 鍵，僅 policies 內部欄位）、Webhook 降級重試 30 秒（DiscordTransport 常數）。
- 上述如需開放，先立 ADR 再實作；不得先把硬編碼宣稱為已支援。

## 驗收方式

1. 每項熱重載選項：改值 → `/playermeet reload` → 觀察生效與回覆訊息（G2.3）。
2. 需重啟選項：改值 → reload 應被拒並保留原設定 → 重啟後生效。
3. scope 選項：先設計遷移（備份、dry run），不得直接刪 runtime-state.bin。
4. 實服逐項欄位由 G2/G3 填補；本表不因離線通過而勾選實服欄。
