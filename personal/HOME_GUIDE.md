# 個人版首頁完整說明

整理到首頁 4.6-up-to-clock（versionCode 43）與首頁小幫手 1.3（versionCode 4）。這份是總覽，也是之後把 Sony 改成同樣樣式的施工清單。

細節在各自的說明：[Chromecast 個人版](chromecast-font-home/README.md)、[首頁小幫手](home-helper/README.md)、[Sony 個人版](sony-video-home/README.md)、[設定備份](device-profiles/README.md)、[自動驗證](verification/README.md)。

## 兩台的現況

| | Chromecast 4K（Android 14） | Sony KM-55X85L（Android 12） |
|---|---|---|
| 電視上的版本 | 4.6-up-to-clock（43） | 3.6-video（25），舊樣式 |
| 新樣式 | 全部已裝 | 還沒搬 |
| 專屬功能 | 無 | 六個影音快捷鍵、HDMI／訊號源入口 |

## 功能一覽

| 功能 | 操作 | 主要檔案 |
|---|---|---|
| 圓形按鈕 | 右上角：Wi-Fi、VPN、設定、多工。Wi-Fi 和 VPN 選到時展開成有名稱的膠囊；設定和多工只變白，不顯示文字 | `TopButtons` |
| 設定鈕 | 短按進桌面設定，長按進系統設定 | `FontHomeActivity.holdSettings` |
| Wi-Fi 選單 | 列出附近網路；選了會開系統 Wi-Fi 頁（Android 不讓一般 App 直接切換） | `NearbyWifi`、`WifiSignal`、`GlassMenu` |
| VPN 選單 | 切換 AdGuard 與 Tailscale，圖示分辨目前開哪個 | `VpnKind`、`VpnSwitch` |
| 多工 | 左右切換、確定開啟、上鍵關閉、下鍵選關閉全部 | 小幫手 `TasksActivity`、`CloseService` |
| 焦點日暈 | 選到的 App 外圈有光；可改回細框 | `HaloView`、`GlassView` |
| 玻璃時鐘 | 首頁左上角 | `GlassClock` |
| 天氣 | 時鐘下方膠囊，結果保留 30 分鐘 | `WeatherCapsule`、小幫手 |
| 捲動 | 往釘選列下方移動時，時鐘和按鈕一起離開畫面 | `MainActivity.headerScrollsAway` |
| 桌面設定 | 左邊分類、右邊選項的玻璃面板；選到的項目說明顯示在最下面一行 | `FontSettingsActivity`、`FrostedPage`、`GlassPanel` |
| 桌布管理 | 縮圖、預覽、套用、刪除 | `WallpaperGalleryActivity`、`WallpaperInbox` |
| 手機傳檔 | 掃 QR Code，同一個 Wi-Fi；桌布進首頁，其他進「下載」 | 小幫手 `TransferActivity` |
| 頂端再按上鍵 | 在右上按鈕列再按一次上鍵：可設為關閉、全螢幕桌布或待機時鐘 | `WallpaperPlayer` |
| 待機時鐘 | 首頁閒置 2 分鐘，或在頂端再按上鍵時出現，按任何鍵往上滑開回首頁；看影片時不會出現。「時鐘 → 待機樣式」可選清楚桌布（玻璃膠囊）或模糊加大時鐘 | `IdleScreen`、`FontHomeActivity.showIdleClock` |

待機時鐘直接疊在首頁上，桌布不會重新載入，每分鐘換一次位置。有選單或對話框開著時，改用原本獨立的時鐘畫面。

### 4.3 與 4.4 移除的功能

- 每週壁紙組合：整個刪除。
- 影片背景：Chromecast 版不再打包。程式留在 `shared-home`，因為 Sony 目前的首頁還以它為基底。
- 桌面設定裡的「選擇預設主畫面」「跟隨主題」「Git 備份狀態」「進階效果」，以及古英文字體。Mac 上的 Git 設定同步工具仍可使用。
- 舊的設定備份若含 `weekly_wallpaper_mode`、`wallpaper_depth` 或 `advanced_effects` 仍可還原，這三項會略過；選過古英文字體的會變回原本字體。

## 樣式規則

新畫面照這些做，兩台才會一致。

- **背景**：`FrostedPage.background()`，把釘選列那張模糊桌布再糊一次並加暗。沒有桌布或關閉磨砂時，退回深藍漸層。
- **面板**：`GlassPanel`，圓角 22（選單 24），一層漸層加一圈亮邊。
- **選到的項目**：半透明白底、白色外框、白字。不要用白底白字。
- **已選的值**：白色膠囊、深色字。
- **文字**：選單不放說明文字；設定頁的說明只在底部顯示一行。
- **按鈕**：平常都是透明玻璃，不用黑底。
- **語言**：只做繁體中文、英文、日文。

### 效能

這兩台的瓶頸是顯示晶片填色，不是處理器：

- 不要疊兩層以上的大面積半透明，合成一層漸層再畫。
- 不要對大面積使用圓角裁切；改成把內容往內縮 8dp。
- 整塊淡入要加 `withLayer()`。
- 光暈和模糊都先畫成小圖，不即時運算；靜止時不重畫。

4.3 在 Chromecast 上以遙控按鍵量測（`dumpsys gfxinfo`）：

| 畫面 | 掉幀 |
|---|---|
| 首頁移動 14 次 | 0 到 0.23%（約 435 幀） |
| 桌面設定 | 約 12%（145 幀），集中在切換分類的瞬間，每次約 2 幀 |
| 首頁靜止 15 秒 | 沒有重畫 |

設定頁最初的寫法掉幀約 50%，照上面幾條修改後降到約 12%。

## 安裝與權限

1. 建置並安裝首頁與小幫手，兩個要用同一把簽章：

   ```bash
   export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
   export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
   cd personal/home-helper && ./gradlew --no-daemon --no-watch-fs --max-workers=2 testReleaseUnitTest lintRelease assembleRelease
   cd ../chromecast-font-home && ./gradlew --no-daemon --no-watch-fs --max-workers=2 testReleaseUnitTest lintRelease assembleRelease
   adb -s <電視> install -r app/build/outputs/apk/release/app-release.apk
   adb -s <電視> shell am start -n com.gathin.tvhome/.MainActivity
   ```

2. 多工需要三個授權和一個無障礙服務，見[小幫手說明](home-helper/README.md#多工畫面)。
3. 主畫面鍵靠無障礙服務 `HomeKeyService`，要保持開啟。
4. VPN 切換：Tailscale 先登入並允許 VPN；AdGuard 在「設定 → 一般 → 進階 → 自動化」開啟自動化，再把密碼填進「桌面設定 → App 與排列」。

### 不要做的事

- 不要 `am force-stop com.gathin.tvhome`：會關掉主畫面鍵服務，跳回 Google 首頁。
- 不要直接推 `config.json`：首頁會當成換主題，清掉每排數量等個人設定。
- 不要停用 Google 首頁（launcherx）或設定精靈（setupwraith）。
- 不要用 adb 送 HOME 來測主畫面鍵：它不經過無障礙服務。

## 搬到 Sony

樣式可以全部沿用。以下是還沒做的工作。

### 會不一樣的地方

- 保留六個影音快捷鍵：`KeyLearningActivity`、Sony 的 `HomeKeyService` 與設定頁的「遙控器」分類。
- 保留 HDMI／訊號源按鈕，放進右上角同一排，做成圓形。
- VPN 選單只列出 Sony 上有安裝的 App。

### 步驟

1. 先備份 Sony：首頁 APK、設定、App 排序、無障礙服務清單、停用清單。
2. 把 `chromecast-font-home` 裡通用的類別、圖示和三種語言字串移到 `shared-home`：`TopButtons`、`GlassMenu`、`GlassPanel`、`FrostedPage`、`HaloView`、`GlassClock`、`WeatherCapsule`、`NearbyWifi`、`WifiSignal`、`VpnKind`、`VpnSwitch`、`IdleScreen`、`WallpaperGalleryActivity`、`WallpaperInbox`、`SystemInfoActivity`、`FontChoice`、`HomeProfile`、`ProfileProvider`。
3. 把 `FontHomeActivity` 和 `FontSettingsActivity` 的共用部分做成基底類別，Sony 只加訊號源和六個快捷鍵。
4. Sony 的 `build.gradle` 補上 Chromecast 那幾項：原始碼修補（桌布張數、大小、像素）、`CHANGE_WIFI_STATE` 權限、小幫手查詢、桌布管理／系統資訊／設定備份的元件，以及 `top_bar.xml` 的圓形按鈕開關。
5. 移除影片背景：Sony 首頁改為不繼承 `VideoHomeActivity`，刪掉 `Video*` 類別、字串與匯入說明，`HomeKeyService` 的首頁名稱跟著改。
6. `verification/verify.py` 的 Sony 頁面改成新的設定頁走法。
7. versionCode 要大於電視上的 25，目前原始碼是 27。
8. 安裝首頁與小幫手，重做上面的授權，再跑 `verify.sh --device sony --install`。

### 裝好後要在 Sony 實測

- 六個實體快捷鍵的短按與長按、主畫面鍵、HDMI 切換。adb 送的按鍵不算數。
- 小幫手「關閉 App」按的是系統設定頁的按鈕，Sony 的頁面版面和按鈕名稱可能不同。
- 首頁與設定頁的掉幀。Sony 晶片較快、記憶體較多，但還沒有量過。
- 右上按鈕多一顆時，不能和時鐘重疊。

## 還原

- 焦點、磨砂、天氣、待機時鐘都能在桌面設定單獨關閉。
- 首頁退回舊版：以較高的 versionCode 重新建置舊版再覆蓋安裝。直接裝回舊 APK 要先解除安裝，會清掉首頁設定，之後要重新開啟無障礙服務。
- 移除小幫手只會少掉天氣、傳檔和多工。
- 安裝前的 APK 在這台 Mac 的 `backup/before-v37/`（首頁 36、小幫手 1.2）與 `backup/verification-*/`。備份不進 Git。

## 還沒做或還沒測

- AdGuard 與 Tailscale 的實際切換。
- 用真的手機掃 QR Code 傳檔。
- 用實體遙控器從待機畫面按主畫面鍵與 App 快捷鍵（adb 只測過確定鍵和返回鍵）。
- 影片播放速度，見下方。

### 影片播放速度

Android 沒有「整台電視加速」的開關。首頁可以透過通知存取權找到正在播放的 App，送出調速要求（`setPlaybackSpeed`），但只有該 App 自己支援才有效。

- SmartTube、VLC、MX Player：本身就有速度選單，直接用最穩。
- Netflix：官方說明只提到瀏覽器、手機和平板，沒有提到電視。
- HBO Max、動畫瘋：還沒查證。

下一步是在每個 App 播放影片時讀 `dumpsys media_session`，看 `actions` 是否含調速（4194304），有才值得做按鈕。
