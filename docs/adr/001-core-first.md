# ADR-001：核心先行
Status: Accepted（使用者明確要求）

不以 Paper plugin 或 Discord Bot 為核心，選擇獨立平台中立 repository。端點和外部資料用 Ports，SITL 使用正式 core 加虛擬 adapters，先完成可回歸測試，再製作真實平台包裝。取捨：前期需定義契約和虛擬時間，收益是可離線回歸及替換 Adapter。驗證 T01/T02/T31。
