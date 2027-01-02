# 首頁小幫手

獨立的小 App（`com.gathin.tvhome.helper`），負責天氣、手機傳檔和多工畫面，首頁本身因此不需要網路權限。首頁與小幫手只回應相同簽章的對方，兩者要用同一把簽章建置。

## 天氣

首頁傳來約一公里精度的座標，小幫手向 [Open-Meteo](https://open-meteo.com/) 查詢，結果保留 30 分鐘。查詢失敗時沿用上一筆，超過三小時首頁就不顯示。開關與地點在「桌面設定 → 時鐘」。

天氣地點是台灣的縣市時，另外查詢中央氣象署的天氣特報（經 `alerts.ncdr.nat.gov.tw`）和人事行政總處的停班停課公告（`www.dgpa.gov.tw`），都不需要金鑰，只送出一般的網頁請求，不帶地點。

停班停課公告的解析改自[琉璃 Launcher](https://github.com/candy999/liuli-launcher) 的 `Leave` 類別，Copyright (c) 2026 candy999 and Liuli Launcher contributors，MIT 授權，全文在 [LICENSE-liuli.txt](LICENSE-liuli.txt)。

## 手機傳檔

「桌面設定 → 桌布 → 手機傳檔」顯示 QR Code。手機在同一個 Wi-Fi 掃描後，在瀏覽器選檔傳送，不需要安裝 App。

- 只在這個畫面開著時接收，每次開啟都換新的金鑰與連接埠，沒有金鑰的連線一律拒絕。區網內使用 HTTP，未加密。
- 桌布照片（JPG、PNG、WebP）直接交給首頁，保留原檔。
- 影片、APK 與其他檔案存到「下載」，可在畫面上開啟或刪除。APK 傳完會打開 Android 的安裝詢問；第一次使用要先允許這個來源。

## 多工畫面

首頁右上角的多工按鈕列出執行中的 App、各自用量與電視記憶體。左右切換，確定開啟，上鍵關閉這個，下鍵選「關閉全部」。首頁和小幫手不會列出，也不會被關閉；「App 與排列」可設定關閉全部時保留 AdGuard 與 Tailscale。

首頁 VPN 選單選 AdGuard 時，也由同一個無障礙服務打開 AdGuard；總開關超過 1.2 秒仍是關的才按一次，而且只會按成開啟。開關打開後就回首頁，連線在背景完成。12 秒內沒打開會留在 AdGuard 畫面並顯示提示。

關閉是由無障礙服務「關閉 App」到系統的應用程式頁按「強制停止」。它先核對套件名稱和確認文字才按，只能讀取系統設定，也只在多工畫面要求時動作。

讀取執行中的 App 需要用 ADB 授權一次：

```bash
adb shell pm grant com.gathin.tvhome.helper android.permission.DUMP
adb shell pm grant com.gathin.tvhome.helper android.permission.PACKAGE_USAGE_STATS
adb shell appops set com.gathin.tvhome.helper GET_USAGE_STATS allow
```

再到系統的無障礙設定開啟「關閉 App」。

## 建置

```bash
cd personal/home-helper
./gradlew --no-daemon --no-watch-fs --max-workers=2 testReleaseUnitTest lintRelease assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

解除安裝小幫手後，首頁只會少掉天氣、傳檔和多工入口。
