# 雙北停車空位 (TaipeiParkingApp)

整合臺北市與新北市即時路外停車場剩餘車位的 Android App（Kotlin + Jetpack Compose）。

## 主要功能

- **整合雙北官網即時車位**
  - 新北市：直連新北市民眾停車資訊網即時 API（`ntpcparking.ntpc.gov.tw`）並結合靜態費率資料。
  - 臺北市：直連北市好停車即時 API（`itaipeiparking.pma.gov.taipei`）取得最新公營與民營路外停車場剩餘車位。
- **附近車位排序**：自動取得 GPS 定位，由近到遠排列最多 20 筆附近停車場。
- **常用與自訂順序**：可收藏常用停車場，並透過 ▲ / ▼ 按鈕自由調整先後順序，自動儲存於手機。
- **遠方關鍵字搜尋**：支援搜尋雙北全部停車場（相容「台／臺」與多關鍵字），並即時抓回最新車位。
- **汽車專用費率解析**：主標題只呈現汽車計時／計次費率，並將詳細時段、機車與月租規則整理於下方費率說明。
- **狀態色塊與 6 種溫和護眼配色**：
  - 已滿（0）：暗紅／柔和紅
  - 剩餘 ≤10：暗橙／柔和橙
  - 剩餘 ≥11：暗綠或柔和藍
  - 支援 6 種低飽和溫和配色一鍵切換並記憶偏好。
- **Android Auto 車機版支援（v1.2）**：
  - 採用 Android for Cars App Library（`androidx.car.app`）POI 地圖列表模板，支援車機地圖標記、附近／常用即時切換與一鍵啟動車機 Google Maps 導航。
  - 側載安裝需於手機 Android Auto 開發人員設定勾選「未知的來源」。

## 建置方式

使用 Android Studio 開啟 `TaipeiParkingApp` 目錄，或在終端機執行：

```bash
gradle testDebugUnitTest assembleDebug
```
