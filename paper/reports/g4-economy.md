# G4 經濟整合與 G5 合成回滾｜2026-12-19

Windows，`paper` 分支 `03188c2`，Purpur 26.1.2 build 2591，測試目錄獨立、只綁定 `127.0.0.1:25591`。使用未設定 Discord Token 的正式 Maven 建置，沒有連接 Discord。

| 檔案 | SHA-256 |
|---|---|
| Purpur 2591 | `2e5dc42c32c138aabfda5387b3ca3960a34ec82f46b35a4c311eb199626831e1` |
| PlayerMeet 0.6.4-SNAPSHOT | `b7b6169061e6b931f7bcd82da49efb012afea3fe4b3f281f45c583d9eb98f48d` |
| Vault 1.7.3-b131 | `a6b5ed97f43a5cf5bbaf00a7c8cd23c5afc9bd003f849875af8b36e6cf77d01d` |
| [EssentialsX 2.22.0](https://github.com/EssentialsX/Essentials/releases/tag/2.22.0) | `bda4685105977fca2e209820a9f0ad24275bd103390a03236f38e59bfdac58e6` |

## 實服讀取

- Corretto 25.0.5.1、Maven 3.9.16，`./paper/build.sh -o`、JAR 內容檢查及 `AdventureSmoke` 均 exit 0。測試探針未打包進插件。
- [economy-smoke.py 執行方式](../debug/README.md#vault--essentialsx)。第一次 exit 1：26.1 的 `getWorldFolder()` 是維度資料夾，改用暫存服的存檔根目錄建立離線測試資料。修正後與最終建置均 exit 0。16 項主控台檢查加 1 項探針，正常關服。
- 獨立測試插件直接呼叫已載入的 `VaultSnapshot`，主執行緒逐批讀取，各批一人。使用真實 `com.earth2me.essentials.economy.vault.VaultEconomyProvider`，以注入時鐘推進掃描間隔。非即時 60 秒週期量測。

| 動作 | PMAlpha | PMBeta | PMEmpty | 結果 |
|---|---:|---:|---|---|
| 首次掃描，兩人同額 | 125.5 | 125.5 | 無帳號 | 僅兩筆，`complete=false` |
| Vault 存入 100 後重掃 | 125.5 | 225.5 | 無帳號 | 新值正確 |
| 第一批後撤銷 provider | — | — | — | 回報不可用，不發佈殘缺資料 |
| 重新註冊並推進 30 秒 | 125.5 | 225.5 | 無帳號 | 恢復成功，未替第三人開戶 |

## 離線與回滾

- P26 修正前 exit 1：移除 Vault 會將原排行覆寫為 `No records`。修正後缺供應者、非有限餘額都保留原值且只標示一次 `[Stale data]`，恢復後同 ID 更新，同額按名稱排序。P27 確認真正空榜顯示 `No records` 而非過期。
- P24 修正前 exit 1：兩位玩家分別有隱身標記、預設不可見，仍回覆「線上 2 人　Alice、Bob」。修正後名單與計數同步排除，解除後恢復。未驗證僅使用個別 `hidePlayer` 的插件。
- Corretto 21.0.13.1 `./paper/build-offline.sh` exit 0：16 行 RESULT，145 項或情境組（含 [27 組 Paper fixture](paper-fixture-tests.txt)）。排行在 Discord 的可見內容、ID 與編輯使用模擬 HTTP 目的地。
- `./paper/debug/upgrade.sh ../pm-g2-final/paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar --rollback` exit 0：U1–U5，舊版 `84c4dae` 產生合成資料，新版讀入後驗證，再用舊 JAR 與配對備份啟動第三個 JVM。五個檔案逐位元比對、綁定名稱、待送資料、第二次重啟通過。每個 JVM 的外部訊息環境獨立，不能據此推定正式頻道回滾後不會重送。

仍待驗證：真實 Discord `/topmoney`、實際時鐘週期、服主資料副本、長跑及同一遠端目的地回滾核對。
