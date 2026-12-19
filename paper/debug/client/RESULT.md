# G2 / U16、U18｜Java Edition 協議驗收

## 最新複測：03188c2

2026-12-19，同一份 Maven JAR 分別啟動兩個獨立暫存服，兩次均為 client 0、server 0。SHA-256 見下列實跑摘要。

- [單插件](standard.txt)：24 次指令、12 次明確 Tab 回覆符合預期。一般玩家另有 3 次未回包，列為未確認。
- [別名衝突及撤權](conflict.txt)：13 次指令、6 次 Tab 回覆符合預期。三名玩家的 `/discord` 均由 G2Conflict 接管；`/playermeet:bridge` 仍可使用。G2Limited 兩個入口的根補全均只顯示 `help`，綁定、解除、提及、發言及 reload 均被拒絕。

此次驗證的是協議封包，未實際操作官方 GUI、點擊或系統剪貼簿。

**後續離線回歸**：`5c04488` 在 CLI03 對 `/bridge help `、`/discord panel ` 和 `/playermeet re` 直接核對一般玩家的 `onTabComplete`，三者均回傳 `[]`，見 [command-smoke.txt](../../reports/command-smoke.txt)。協議層的「未回包」仍單獨記錄。

## 初次驗收：84c4dae

2026-12-19，Windows。`84c4dae` 建置的 PlayerMeet 0.6.4-SNAPSHOT，依
[G2 紀錄](../../reports/g2-local.md) 核對兩個 JAR 的 SHA-256。測試前先複製
`paper/target/PlayerMeet.jar`，以 `--plugin` 指向這份快照。重現時以 `--sha256` 指定待驗的 Maven 建置雜湊。

**第三次實跑 exit 0，client 0、server 0**。[完整協議摘要](protocol.txt)。
兩位合成玩家均透過 TCP 進入 PLAY；24 次指令、12 次明確 Tab 回覆符合預期，
另有 3 次一般玩家補全未回包。

| 驗收 | G2Guest | G2Admin（OP 4） |
|---|---|---|
| `/playermeet`、`help`、`?`、`/bridge`、`/discord`、`/playermeet:bridge` | 中文玩家選單，無管理入口 | 玩家選單含管理入口 |
| `/discord help admin`、`/bridge status`、`/playermeet reload` | 全數拒絕 | 管理選單、未設定、未設定 |
| `/playermeet link` | 尚未就緒 | 未設定 |
| `/help`、`/bukkit:help bridge` | 索引有 PlayerMeet，說明有兩個別名 | 同左 |
| 四入口根 Tab | 只有 help、link、say、tag、unlink；`l` 補 link | 同五項加九個管理項 |
| `/bridge help `、`/discord panel `、`/playermeet re` | 未回包，未觀察到管理候選 | admin；list/refresh/stop；recover-history/reload/retry |

初次驗收使用 `python -u paper/debug/client/run.py --accept-eula --plugin <快照>`，當時腳本固定比對 `84c4dae` 建置雜湊。

從 repo 根目錄執行（PowerShell、Python 3.14、Node 24、npm、Corretto 25）：

```powershell
$env:PYTHONUTF8 = '1'
$sha = (Get-FileHash paper/target/PlayerMeet.jar).Hash
python -u paper/debug/client/run.py --accept-eula --sha256 $sha
python -u paper/debug/client/run.py --accept-eula --sha256 $sha --conflict-classpath "$env:RUNNER_TEMP/api.txt"
```

需有 `~/tools/jdk25.0.5_1/bin/java.exe`、`$env:TEMP/opencode/pm-g2-purpur2591.jar`，
以及 npm 與 Paperclip 下載所需的網路。腳本在新的暫存目錄內安裝依賴、產生白名單與
OP 清單，只啟動 `127.0.0.1:25593`。兩個合成帳號用離線模式，子程序移除
`ANCRAFT_DISCORD_TOKEN`。完成後以該程序 stdin 關服、清理暫存目錄。第二條命令使用 G1 的 Maven classpath，臨時建置 G2Conflict 測試插件，讓第三位玩家 G2Limited 無法使用聊天和綁定指令。

`probe.cjs` 用 26.1 協議 775 連接 26.1.2，從 `system_chat` 解析 NBT，
比對指令回覆及選單的 `suggest_command`、懸浮提示。Tab 逐筆核對交易編號與完整候選集合。
只涵蓋無 Token、單插件、預設玩家權限及 OP。未驗證官方 GUI 排版、實際點擊或剪貼簿、
取消預設權限的角色、其他插件別名衝突、Discord 或 Vault。

## 過程及限制

- 第一次 exit 1（server 0）：一般玩家四個根 Tab 均正確；`/bridge help ` 等不到封包而逾時。
  在隔離目錄對 Paperclip 產生的 2591 版本 JAR 執行
  `javap -p -c -classpath <jar> net.minecraft.server.network.ServerGamePacketListenerImpl`，
  看到 `Suggestions.isEmpty()` 傳給 `AsyncPlayerSendSuggestionsEvent.setCancelled`，
  `callEvent()` 為假便跳過 `ClientboundCommandSuggestionsPacket`。改持續監聽這類請求到登出，
  加送 `/playermeet l` 確認可取得 `link`。若收到非空結果會失敗；無回包單列，不算明確空集合。
- 第二次 exit 1（server 0）：`/bukkit:help bridge` 首包只有 `Help:` 標題。
  改從首包持續收集至下一個 `update_time`，再檢查內容。
