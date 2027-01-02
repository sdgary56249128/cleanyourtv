# 個人版首頁完整說明

整理到首頁 5.11（versionCode 55）與首頁小幫手 1.8（versionCode 12）。這份是總覽，也是 Sony 的安裝清單。

數值與樣式見[介面設計規範](DESIGN_GUIDE.md)。細節在各自的說明：[Chromecast 個人版](chromecast-font-home/README.md)、[首頁小幫手](home-helper/README.md)、[Sony 個人版](sony-video-home/README.md)、[設定備份](device-profiles/README.md)、[自動驗證](verification/README.md)。

## 兩台的現況

| | Chromecast 4K（Android 14） | Sony KM-55X85L（Android 12） |
|---|---|---|
| 電視上的版本 | 5.11-shared（55）、小幫手 12 | 5.11-sony（55）、小幫手 12 |
| 專屬功能 | 無 | 六個影音快捷鍵、HDMI／訊號源按鈕 |

### 程式放在哪裡

| 資料夾 | 內容 |
|---|---|
| `shared-home` | 兩台共用的程式、圖示、三種語言字串、測試 |
| `shared-home/glass-home.gradle` | 兩台共用的建置：原始碼修補、權限、元件 |
| `shared-home/src/release/res/values/top_bar.xml` | 兩台共用的右上按鈕開關 |
| `chromecast-font-home` | 版本號、VPN App |
| `sony-video-home` | 版本號、VPN App、六個快捷鍵、訊號源按鈕開關 |

改樣式只要改 `shared-home` 一次，兩個版本都要重新建置。

## 功能一覽

| 功能 | 操作 | 主要檔案 |
|---|---|---|
| 圓形按鈕 | 右上角：Wi-Fi、VPN、設定、多工。Wi-Fi 和 VPN 選到時展開成有名稱的膠囊；設定和多工只變白，不顯示文字 | `TopButtons` |
| 設定鈕 | 短按進桌面設定，長按進系統設定 | `FontHomeActivity.holdSettings` |
| Wi-Fi 選單 | 列出附近網路；選了會開系統 Wi-Fi 頁（Android 不讓一般 App 直接切換） | `NearbyWifi`、`WifiSignal`、`GlassMenu` |
| VPN 選單 | 切換 AdGuard 與 Tailscale，圖示分辨目前開哪個 | `VpnKind`、`VpnSwitch` |
| USB | 插入隨身碟或硬碟時，右上角 Wi-Fi 左邊多一顆按鈕；選單顯示剩餘空間，可用 VLC、MX Player 開啟，或進系統的儲存空間頁退出。還沒用實體隨身碟測過 | `UsbButton` |
| 多工 | 左右切換、確定開啟、上鍵關閉、下鍵選關閉全部。保留的 App（VPN、Sony 電視）預設不列出；從第一張卡再往左到左上角的數量，按確定才顯示 | 小幫手 `TasksActivity`、`CloseService` |
| 焦點日暈 | 選到的 App 外圈有光；「外觀 → 焦點光暈」可關閉 | `HaloView`、`GlassView` |
| 焦點晃動 | 「外觀 → 焦點晃動」開啟時，焦點框衝過頭約 5% 再彈回來 | `FontHomeActivity.focusSpring` |
| 玻璃時鐘 | 首頁左上角 | `GlassClock` |
| 天氣 | 時鐘下方膠囊，顯示地區、溫度、天氣、今天的降雨機率（現在到半夜最高的一小時，不算已經過去的）；有停班停課或氣象特報時用琥珀色接在後面，停班停課優先。從 Wi-Fi 再往左選到它，按確定看一週；在「今天」按確定展開接下來 12 小時的降雨機率，返回鍵收起；往上到地點名稱按確定換城市（先選地區，再選城市；同一張卡片內滑動切換，返回鍵一層一層退）。天氣來自 Open-Meteo，結果保留 30 分鐘。地點選自動時，地區名稱由 Android 的地理編碼服務查詢，查不到就用清單裡 40 公里內最近的城市 | `WeatherCapsule`、小幫手 |
| 停班停課、氣象特報 | 只在天氣地點是台灣的縣市時查詢，只顯示該縣市；其他地點不查也不顯示。特報來自中央氣象署（經 alerts.ncdr.nat.gov.tw），依每則的影響地區判斷縣市，過期就消失；地震報告、水庫放流、道路封閉不算在內。停班停課來自人事行政總處公告頁，過了半夜「明天」會改成「今天」。首頁或待機時鐘在前面時每 10 分鐘更新；抓不到時保留上次結果，最多 3 小時 | 小幫手 `TaiwanAlerts` |
| 時鐘時區 | 一律跟著天氣地點；出國時選一次城市，天氣、首頁時鐘和待機時鐘一起換。地點選自動時，用 40 公里內最近城市的時區；關閉天氣或找不到城市時用系統時區。其他 App 的時間不變 | `ClockZone` |
| 捲動 | 往釘選列下方移動時，時鐘和按鈕一起離開畫面 | `MainActivity.headerScrollsAway` |
| 桌面設定 | 左邊分類、右邊選項的玻璃面板；選到的項目說明顯示在最下面一行 | `FontSettingsActivity`、`FrostedPage`、`GlassPanel` |
| 訊號源（Sony） | 右上第一顆按鈕，列出 HDMI、AV 與電視節目 | `FontHomeActivity.showInputs` |
| 六個影音快捷鍵（Sony） | 「桌面設定 → 遙控器」：記錄、改名、短按與長按的 App | `SonySettingsActivity`、`KeyLearningActivity` |
| 桌布管理 | 縮圖、預覽、套用、刪除。縮圖第一次做好後存在快取，之後不再讀原圖；點開才讀原圖。待機時左右鍵循環換桌布，讀圖時按的鍵會記住，讀不出來的圖自動跳過 | `WallpaperGalleryActivity`、`Thumbnails`、`WallpaperInbox` |
| 桌布縮放 | 從釘選列往下滑時，桌布放大、失焦並變暗；滑回來就恢復。跟著「外觀 → 動畫」，關閉動畫就不縮放也不模糊 | `WallpaperDepth`、`WallpaperPlayer.setDepth` |
| 手機傳檔 | 掃 QR Code，同一個 Wi-Fi；桌布進首頁，其他進「下載」 | 小幫手 `TransferActivity` |
| 頂端再按上鍵 | 在右上按鈕列再按一次上鍵開啟待機時鐘，可關閉 | `WallpaperPlayer` |
| 待機時鐘 | 首頁閒置 10 分鐘（兩台相同，可在「時鐘 → 待機時鐘時間」改），或在頂端再按上鍵時出現，按任何鍵往上滑開回首頁；看影片時不會出現。「時鐘 → 待機樣式」可選清楚桌布（玻璃膠囊）或模糊加大時鐘。按左右鍵換上一張或下一張桌布，按返回就用那一張（輪播時間到仍會換） | `IdleScreen`、`FontHomeActivity.showIdleClock` |

待機時鐘直接疊在首頁上，桌布不會重新載入，預設固定不動；「時鐘 → 時鐘位移（防烙印）」開啟後每分鐘換一次位置。有選單或對話框開著時，改用原本獨立的時鐘畫面。

**待機與休眠**（2027-01-01 起，兩台相同）：系統螢幕保護程式已關閉（`settings put secure screensaver_enabled 0`，還原改成 1）。

- 在首頁：待機時鐘出現後一直留著，不會休眠。把待機時鐘設為「關閉」，首頁也會在 10 分鐘後休眠。
- 在其他 App：10 分鐘沒操作，電視直接休眠；播放器要求螢幕保持開啟時不會。
- 關閉的原因：螢幕保護會蓋掉待機時鐘，而且滿 30 分鐘時 Google 首頁會自己在底下打開，喚醒時先露出來。重新開啟的話，`ClockDream` 顯示和待機時鐘相同的畫面，並在 30 分鐘時先把我們的首頁放到上面（這一段還沒實測）。

### 4.3 與 4.4 移除的功能

- 每週壁紙組合：整個刪除。
- 離線主題庫：兩台都不再打包，Sony 從 5.0 起。
- 影片背景：4.3 從 Chromecast 移除，5.0 起 Sony 也移除，程式已刪除。
- 桌面設定裡的「選擇預設主畫面」「跟隨主題」「Git 備份狀態」「進階效果」，以及古英文字體。Mac 上的 Git 設定同步工具仍可使用。
- 5.6 拿掉「焦點樣式」（固定用日暈）、「換 App 時」換桌布，以及「釘選列下方顯示排數」（固定為 0）。
- 5.7 精簡選項：
  - 每排 App 4／5／6；釘選列 透明 30%／標準 40%／不透明 70%；待機時間 關閉／5／10／30 分；輪播 不輪播／10／30／60 分；時間格式 12／24 小時。
  - 磨砂玻璃、焦點光暈、焦點晃動、頂端再按上鍵只剩開與關。各項的「預設」選項都拿掉，畫面直接標出實際生效的值；清單裡沒有的舊值會標在最接近的一格，改動之前不會變。
  - 拿掉「字體」（固定 Outfit）、「桌布縮放」（併入動畫）、「關閉全部時保留 VPN」（一律保留）和全螢幕桌布展示。
- 5.8 拿掉「時鐘時區」設定，改成一律跟著天氣地點；也拿掉「桌布背景亮度」，桌布一律照原圖亮度顯示，主題檔的 `wallpaper_dim` 不再作用。
- 舊的設定備份若含 `weekly_wallpaper_mode`、`wallpaper_depth`、`advanced_effects`、`wallpaper_with_apps`、`personal_home_font`、`wallpaper_zoom`、`personal_up_idle`、`tasks_keep_vpn`、`clock_follows_place` 或 `wallpaper_dim` 仍可還原，這幾項會略過。還原時，主題檔裡備份沒記錄的欄位會原樣保留。

## 樣式規則

新畫面照這些做，兩台才會一致。

- **背景**：`FrostedPage.background()`，把釘選列那張模糊桌布再糊一次並加暗。沒有桌布或關閉磨砂時，退回深藍漸層。
- **面板**：`GlassPanel`，圓角 32，一層漸層加一圈亮邊；待機時鐘那片是兩端全圓、幾乎透明的 `GlassPanel(home, true)`。
- **不用擬物效果**：保持平面，不加浮起、陰影或仿真開關。
- **桌布縮放**：每一幀只畫一張全螢幕圖。桌布載入時在背景做好 11 張由清楚到模糊的小圖，滑動時依位置挑一張。實測過兩張疊畫、著色器混畫、縮小原圖，往下滑時晚到的幀都會從 0–4 個增加到 4–12 個，不要改回去。
- **對比**：白字對底色至少 4.5；太亮的桌布會先壓暗再當設定頁背景（`FrostedPage.evened`）。小字不低於 14sp。
- **選到的項目**：半透明白底、白色外框、白字。不要用白底白字。
- **已選的值**：白色膠囊、深色字。
- **文字**：選單不放說明文字；設定頁的說明只在底部顯示一行；分類頁右側不重複標題，下一層的選單才有標題。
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

5.0 的設定頁改成焦點停 0.1 秒才換頁，並且只淡入、不滑動。同樣按 10 次或連按 30 次，每輪掉幀：

| 按法 | 4.6 | 5.0 |
|---|---|---|
| 慢慢切換 10 次 | 10 到 16 幀 | 12 到 13 幀 |
| 快速連按 30 次 | 23 到 26 幀 | 8 到 10 幀 |

剩下的掉幀來自新分類第一次畫出來。完全拿掉動畫也不會變少（每次約 2 幀）。

設定頁最初的寫法掉幀約 50%，照上面幾條修改後降到約 12%。

5.11 把六個分類頁事先建好並留在畫面裡，切換時只換顯示哪一頁；頁面內容變動時才重建（`FontSettingsActivity.Stack`）。Chromecast 每輪慢速切換 30 次、約 1,120 幀，晚到的幀由 33 降到 13 到 15（2.9% 到約 1.3%）。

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
4. VPN 切換：Tailscale 先登入並允許 VPN；電視版 AdGuard 沒有自動化密碼頁，選它會先關 Tailscale 再打開 AdGuard，防護沒有自動開始時由小幫手按下開關，開關打開後就回首頁。實測約 6 秒回到首頁，連線在背景約 25 秒完成；這段時間右上膠囊保持展開，顯示「AdGuard 連線中…」，連上 2 秒後收起，60 秒沒連上就恢復「VPN 未開啟」。AdGuard 剛啟動時有時會自己重啟一次防護，會短暫斷線約 20 秒再接回，不是首頁造成的。選單的「關閉 VPN」對 Tailscale 送斷線要求，對 AdGuard 由小幫手按「強制停止」。

### 按鍵後的第一段動畫

- 閒置時處理器會降速，按鍵後要一點時間才升回來，前 2–3 幀容易晚到。`QuickStart` 在每次按鍵後讓一條低優先的工作忙 0.45 秒，讓它馬上升速。剛裝好時實測同樣 21 次移動，晚到的幀由 27 降到 5；已經用了一陣子時差別不明顯。
- `cmd package compile -m speed` 對目前的首頁沒有作用（Android 會忽略），不用執行。

### 主畫面鍵與輸入鍵

- 兩台都由 `HomeKeyService` 直接接下主畫面鍵（`home_long_press_home`），Google 首頁不會先閃出來；長按仍打開電視的快速面板。服務沒在跑時，按鍵照舊回 Google 首頁。
- 「桌面設定 → 遙控器 → 輸入」可指定多工或任何 App。遙控器若設成用紅外線把這顆鍵送給電視，電視棒收不到。
- 在 Mac 上可用 `uinput` 建虛擬遙控器測試，它會經過無障礙服務；`input keyevent` 不會。

### 動畫與圓角（改介面時照這套）

- 數值都在 `SettingsStyle`：移入 `MOVE_MS`、離開 `LEAVE_MS`、曲線 `CURVE`；單行的清單列、按鈕和焦點框兩端全圓（`LINE`）；大面板 `SHEET` 比它多 8，邊緣才平行；桌布縮圖等圖片用 `CARD`。
- 清單焦點用 `FocusGlide`（一個會滑動的白框），選項用 `ChoiceTrack`，右上按鈕用 `TopButtons` 一起移動；不要各自做焦點底色。
- 大面積半透明只畫一次：釘選列的磨砂和色調合成一次畫（Android 13 以上）。

### 不要做的事

- 不要 `am force-stop com.gathin.tvhome`：會關掉主畫面鍵服務，跳回 Google 首頁。
- 不要直接推 `config.json`：首頁會當成換主題，清掉每排數量等個人設定。
- 不要停用 Google 首頁（launcherx）或設定精靈（setupwraith）。
- 安裝首頁前先把多工畫面叫到前面（`verify.sh` 會做），否則安裝時首頁被關掉，Google 首頁會露出來。
- 不要用 adb 送 HOME 來測主畫面鍵：它不經過無障礙服務。

## Chromecast 的系統設定

- 已經不會自己睡眠（`sleep_timeout` 為 -1）。
- 電視關機時不跟著睡：`hdmi_control_auto_device_off_enabled` 由 1 改成 0（2027-01-01）。還原：`settings put global hdmi_control_auto_device_off_enabled 1`。
- 無線偵錯關掉再開，連接埠就會換；連不上時先查新的連接埠。
- 停用 4 個程式（使用者逐一決定）：自動安裝合作 App、Cast for Education、TalkBack、日曆同步；清單在 `work/chromecast-disable-2027-01-01.txt`，還原用 `pm enable <套件>`。語音助理、文字轉語音、手機遙控器、MX Player 保留。
- NAS：在家用區網位址，出門開 Tailscale 用它的 Tailscale 位址（兩個位址都不寫在這裡）。

## 裝到 Sony

2027-01-01 已安裝首頁 5.6-sony（50）與小幫手 1.6（10），電視端完整測試見 `work/verification/verification-20270101-154622`。更新前的備份在 `backup/sony-before-5.6c/`，更早的在 `backup/sony-before-5.6/`。

### 跟 Chromecast 不一樣的地方

- 右上多一顆訊號源按鈕，設定頁的「遙控器」是六個影音快捷鍵。
- VPN 選單只列出 Sony 上有安裝的 App。
- 輪播 30 分鐘、依序。其他外觀（釘選列 40%、頂端再按上鍵進待機時鐘、12 小時制）與 Chromecast 相同。
- VLC 與 NAS 已經設定好，不用重做。`InputKeyService` 保持關閉。
- 舊的背景影片檔已刪除，備份裡還有。

### 實測結果

- 首頁 24 次移動約 1,330 幀，2 幀晚到。
- 多工「關閉 App」、AdGuard 關閉與開啟正常（約 8 秒回首頁、20 秒連上）。
- 多工不會關閉 Sony 的「電視」App（`RunningApps.locked`），HDMI 畫面也靠它。

### 停用與移除的程式（2027-01-01，使用者逐一決定）

- 停用 22 個：清單在 `work/sony-disable-2027-01-01.txt` 與 `-01b.txt`，還原用 `pm enable <套件>`。
- 移除：BROWSER、Google Play 電影；APK 備份在 `backup/sony-before-5.6/removed/`。
- 保留：Google 助理、文字轉語音、手機遙控器服務、Netflix、UEI QuickSet。
- 系統螢幕保護程式指向首頁的 `ClockDream`（原本是已停用的 `livingfit`），目前關閉，見下方「待機與休眠」。
- BRAVIA 鍵原本開「BRAVIA 通知」，現在沒有作用，由使用者自己設定。

### 還要用實體遙控器測

六個快捷鍵的短按與長按、主畫面鍵、HDMI 切換、切到 Tailscale、重開機。adb 送的按鍵不算數。

## 還原

- 焦點、磨砂、天氣、待機時鐘都能在桌面設定單獨關閉。
- 首頁退回舊版：以較高的 versionCode 重新建置舊版再覆蓋安裝。直接裝回舊 APK 要先解除安裝，會清掉首頁設定，之後要重新開啟無障礙服務。
- 移除小幫手只會少掉天氣、傳檔和多工。
- 安裝前的 APK 在這台 Mac 的 `backup/before-v37/`（首頁 36、小幫手 1.2）與 `backup/verification-*/`。備份不進 Git。

## 還沒做或還沒測

- 切換到 Tailscale 再切回來（AdGuard 的關閉與重新開啟已實測）。
- 插入實體 USB 隨身碟。
- 用實體遙控器從待機畫面按主畫面鍵與 App 快捷鍵（adb 只測過確定鍵和返回鍵）。
- 影片播放速度，見下方。

### 影片播放速度

Android 沒有「整台電視加速」的開關。首頁可以透過通知存取權找到正在播放的 App，送出調速要求（`setPlaybackSpeed`），但只有該 App 自己支援才有效。

- SmartTube、VLC、MX Player：本身就有速度選單，直接用最穩。
- Netflix：官方說明只提到瀏覽器、手機和平板，沒有提到電視。
- HBO Max、動畫瘋：還沒查證。

下一步是在每個 App 播放影片時讀 `dumpsys media_session`，看 `actions` 是否含調速（4194304），有才值得做按鈕。
