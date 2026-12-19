# G2 本機階段紀錄｜2026-12-19

Windows、Git Bash，基線 `d4f10cd`，修正 `84c4dae`。G0 為獨立副本，G1 使用臨時目錄及 127.0.0.1:25591，清除測試程序的 `ANCRAFT_DISCORD_TOKEN`。本次無正式服或外部頻道操作。

| 驗證 | 結果 |
|---|---|
| Corretto 21.0.13.1 `./paper/build-offline.sh` | exit 0，16 行 RESULT，合計 143 項或情境組，含 [P03](paper-fixture-tests.txt)、[CLI07](command-smoke.txt)、[L6–L8](link-smoke.txt) |
| `ExtraAudit`（[G0 指令](../../docs/STAGING.md)） | exit 0，A1–A3 通過，另計 |
| `./paper/debug/upgrade.sh ../pm-g2-base/paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar` | exit 0，舊程式寫入合成資料、新程式重啟，U1–U4 通過，待送只出現一次、保留綁定、拒絕 scope 變更 |
| Corretto 25.0.5.1、Maven 3.9.16 `./paper/build.sh -o` | exit 0，官方 Paper API 26.1.2.build.74-stable；JAR 內容檢查通過，無 fixture、模擬 API 或 debug 入口 |
| G1 `AdventureSmoke` | exit 0，顏色、暱稱指令草稿、附件點擊通過 |
| `python paper/debug/real-server-smoke.py --server-jar "$PURPUR_JAR" --plugin-jar paper/target/PlayerMeet.jar --java "$JAVA_HOME/bin/java.exe" --accept-eula --timeout 300` | exit 0，Purpur 26.1.2 build 2591 啟用 PlayerMeet，16 項主控台檢查通過並正常關服 |

SHA256（本次建置識別，非發行）：

- Purpur `2e5dc42c32c138aabfda5387b3ca3960a34ec82f46b35a4c311eb199626831e1`
- PlayerMeet `821753d7f0a121a01c7c00ee329493ea9ac26f4086eb1d12be08ff7eec24426e`

## 重現與修正

- P03：原處理器在限區事件中讓 Discord 訊息從預期 1 則變為 2 則。改在同步事件確認收件人後，公開訊息保留，限區與取消均未外送。[限制與取捨](../../docs/adr/008-chat-viewers.md)。
- CLI07：原測試 exit 1，錯把 Webhook DELETE 當成通知刪除的唯一證據。改查通知 ID：4999 ms 有 3 則，5000 ms 只剩舊 2 則，60000 ms 歸零，固定歷史 ID 不變。修正測試 YAML 的頻道縮排，確認需重啟與需遷移的提示不同，拒絕後仍可送出聊天。
- L6–L8：1000 筆上限、重發替換、每人節流、忽略機器人和範圍外事件。有效碼若被其他群成員取得，可先行兌換；解綁後顯示 MC 名稱，已兌換的碼不能重用。優先使用原生斜線指令，公開貼碼及多 Bot 實測仍待驗。
- Windows 重跑 `./paper/debug.sh commands` 及 `DebugCli selftest`，指定 UTF-8 後繁中報告可讀，分別 7、25 組通過（exit 0，已含在 143 項內）。

## 主控台觀察

原六項 G1 外，加驗 `playermeet:bridge help admin`、`playermeet ?`、`discord help invalid`、`bridge unknown`、`bridge link`（拒絕）、`playermeet reload typo`；接著在暫存服寫入縮排錯誤的 YAML，`bridge reload` 和 `playermeet status` 均正確提示載入失敗。還原設定後 `discord reload` 與 `bridge status` 均回到 `Bridge not configured`。

尚未驗證：真實玩家客戶端與插件共存、測試 Discord、Vault 經濟供應者、真實資料副本升級與回滾、24 小時實際長跑。無 Token 環境不會啟動聊天服務，不能據此判定實服聊天通過。
