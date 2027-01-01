# Brave TV（Google TV Streamer 遙控伴侶 ＋ 官方一鍵更新器）

專為 **Google TV Streamer / Android TV** 打造的 Brave 官方瀏覽器 TV 遙控外掛與一鍵更新工具。

## 核心特色

1. **完整保留原版 Brave 與官方簽章**：不破壞官方 APK 簽章，完整享有內建 Brave Shields 去廣告、Brave Sync 同步電腦書籤與原版網頁相容性。
2. **TV 一鍵下載並原地無損更新官方 Brave**：
   - 自動連線 Brave 官方 GitHub Releases 正式版（`/releases/latest`）。
   - 自動偵測電視系統架構（例如 Google TV Streamer 系統為 32 位元 `armeabi-v7a`，自動抓取 `BraveMonoarm.apk`；64 位元電視盒自動抓取 `Bravearm64Universal.apk`）。
   - 原地覆蓋更新，書籤、登入狀態與阻擋廣告設定全部保留。
3. **Google TV 遙控器虛擬滑鼠與快捷列（僅在 Brave 內啟用）**：
   - 方向鍵 60 FPS 平滑加速游標 ＋ 推到螢幕頂部／底部自動捲動網頁。
   - 短按 OK 點擊、長按 OK（0.5 秒）叫出底部「Brave TV 快捷控制列」（網址列、分頁、重整、上／下捲動、切換游標／捲動／原生模式、一鍵返回檢查更新）。
   - 開啟電視螢幕鍵盤輸入網址時自動暫停攔截，打字不衝突。
   - 閒置自動隱藏游標（看影片時不遮擋畫面）。

## 在 Google TV Streamer 上安裝與首次設定

1. 將編譯好的 `BraveTV` APK 傳送到 Google TV Streamer（例如透過 `Send Files to TV` 或 `adb install`）並安裝。
2. 在 Google TV 桌面開啟 **Brave TV**，切換到左側「**權限精靈**」：
   - **步驟 1（無障礙服務）**：點選「開啟系統無障礙設定」開啟 **Brave TV 遙控游標服務**。
     - 若 Android TV 14 顯示「受限設定」，點選「開啟 App 資訊頁」→ 往下點選「**允許受限設定**」，再回無障礙設定開啟即可。
   - **步驟 2（未知來源安裝）**：點選「開啟安裝未知來源設定」允許 Brave TV 安裝更新檔。
3. 回到「**主頁與更新**」，點選「**一鍵安裝官方 Brave**」（若尚未安裝）或「**一鍵更新**」，完成後即可點選「**啟動 Brave 瀏覽器**」或直接點選下方 TV 快速書籤！

## 本機編譯指令

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

APK 產出位置：
- Debug：`app\build\outputs\apk\debug\app-debug.apk`
- Release：`app\build\outputs\apk\release\app-release.apk`
