# 配置

核心接受 typed configuration，檔案語法由 config module 解析。見 examples/policies.json：平台無關示例。部署時 Adapter 自己配置平台 token、channel mapping，不得存入核心策略。
配置階層：global defaults -> profile -> route/panel override。每個規則有穩定 ruleId、revision、enabled。禁用功能時停止相關未發送 intent/refresh，已創建消息是否刪除須明示 retention policy；不可刪除未管理的訊息。

必須可調：路由目標、事件類型、名稱/頭像來源、呈現格式、互動/附件策略、輸出模式、TTL、刷新間隔、邊界、聚合相容性、大小、筆數、最大年齡、debounce、輪替、重建政策、權限與限額。

配置驗證：
- 拒絕重複 key、未知 critical 欄位、無效 duration、矛盾 TTL、不可用能力、缺少 provider schema、無效 route scope、環狀無循環抑制設定。
- 建議 default deny mention broadcast、最小權限、有限 queue、輸入長度上限。
- 讀入整份原子新 revision，驗證成功才 swap；失敗保留舊配置並告警。
- 已入列事件用明確 config revision；pending 與 job 必須在重載時採明示 drain/cancel/migrate 方案；不可無聲混用 policy。
- 面板 logicalKey、既有 ID 不因改顯示模板而無故重新建立。
- 每日輪替明確 timezone；持久時間用 UTC。
