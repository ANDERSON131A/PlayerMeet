# 身分、顯示與互動

## Identity

Canonical actor ID 不是某平台的帳號名稱。顯示資料與識別資料分離，保存 verified external refs、profile snapshot、來源優先級、lastUpdated、必要授權資訊。綁定/解綁由授權流程提交，必須驗證兩端控制權、一次性短效 challenge、防重放、原子唯一性與審核；具體登入/命令由 Adapter 完成。

每路由可定義優先順序：
- 顯示名稱：受群組限制的 profile label > 全域 label > 原來源 username。
- 頭像：外群組 profile avatar > 全域 avatar > 原來源 avatar > default。
- 未綁定/無頭像/讀取失敗可 fallback；快取過期刷新不阻塞事件捕捉。
- 名稱重複時仍以 ID 解析；輸出可加來源 badge，hover 可顯示原帳號。不能從中文名稱直接猜測實際目標。
- 變更名稱/頭像後，舊消息保持歷史，後續輸出採最新 profile；不同 identity presentation key 不可 merge。

## 語意聊天

入站 adapter 抽取文字、mention ID、附件 metadata、reply refs，保存語意模型。核心不解析特定平台 markdown 或原始命令。輸出端依能力 render：
- 顯示名字可點擊：產生提及草稿/提示命令；再次送出時驗證 ID 與可見範圍。
- 快速 ping 選用 action，預設關閉；每次執行重新做權限、rate limit、expiration、scope 檢查。
- 重名時可用明確互動/候選清單選定，不將普通 @text 自動當成可信 ID。
- 附件採 filename label + click link；hover 顯示大小、類型。URL 不直接顯示，若目的端無 click 能力，退化為附件名和原消息參考。
- CDN 或平台附件可能過期。linkResolverKey 可刷新；點擊 callback 返回最新 link 或原文入口；不承諾舊文字中的靜態網址永遠可用。驗證 URL scheme 和來源，避免任意內網存取、命令注入。
- ReplyReference 可保留原訊息跨端映射；不存取無權限的原文，刪除或過期則清楚降級。
- 玩家發送普通文字裡的 markup、mention、指令應視為文字，不自動執行。允許的 mention 必須精確白名單化，不向所有人/群組廣播。

## 路由

Route 依來源、scope 和 event kind 匹配目標。多路由 fan-out 以不同 idempotencyKey 跟踪。不允許公開端輸出私密訊息；資料 provider、來源及目的端都需 auth check。預設禁止循環橋接，使用 provenance trace 和 own-delivery observation 去重。
