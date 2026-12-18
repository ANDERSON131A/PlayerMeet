# ADR-002：語意模型、受管理訊息與聚合
Status: Proposed

逐功能直接調 API 難以共享 TTL、append、panel 與故障處理。選擇 semantic content + independent output policies，adaptive append 受尾端觀測限制，fixed panels 不遵循尾端邊界。與單純 timer batch 相比能保留對話順序，但依賴可信 tail、序列化及競爭處理。驗證 T05–T23。具體 policy 及預設值可在試作後調整。
