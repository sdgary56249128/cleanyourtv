# Sony 個人版

與 Chromecast 共用同一套首頁、設定頁、選單和待機時鐘，程式在 `personal/shared-home`。功能與樣式規則見[完整說明](../HOME_GUIDE.md)。資料夾名稱沿用最早的影片版，影片背景已經移除。

這裡只放 Sony 自己的部分：

| 檔案 | 內容 |
|---|---|
| `HomeKeyService` | 攔截六個影音快捷鍵與主畫面鍵，其他按鍵交給 Sony |
| `KeyLearningActivity` | 記錄遙控器上的按鈕 |
| `SonySettingsActivity` | 「桌面設定 → 遙控器」的六個快捷鍵 |
| `src/release/res/values/top_bar.xml` | 顯示圓形的訊號源按鈕；沒有 VPN 時仍保留 VPN 按鈕（Tailscale） |

## 六個影音快捷鍵

「桌面設定 → 遙控器」列出六顆按鈕。選一顆可以記錄實體按鈕、改名稱、指定短按與長按開啟的 App，或清除選擇、回到主題預設。YouTube 與 myVideo 的 Sony 按鍵碼已預填，其餘四顆由使用者記錄。名稱留空會恢復原本的名稱。原先設定過的按鍵、名稱和 App 在更新後沿用。

音量、靜音、麥克風、電源、訊號來源與方向鍵都由系統處理。請只啟用 HomeKeyService，保留 InputKeyService 關閉。

## 訊號源

右上角第一顆按鈕，列出 HDMI、AV 和電視節目。名稱取自 Sony 的輸入設定。

## 主題庫

不再打包離線主題庫。更新後第一次開啟首頁時，如果正在用主題庫的主題，會改回自己的桌面，並清掉主題素材的快取；自己的桌布、App 排序和快捷鍵不受影響。

## VLC 與 NAS

VLC 是獨立的 App，收藏與登入存在 VLC 裡，更新首頁不會動到。「系統資訊」頁有開啟 VLC 的捷徑。

## 建置

```bash
cd personal/sony-video-home
./gradlew --no-daemon --no-watch-fs --max-workers=2 testReleaseUnitTest lintRelease assembleRelease
```

輸出為 `app/build/outputs/apk/release/app-release.apk`，套件 `com.gathin.tvhome`，versionName 5.11-sony，versionCode 55。用同一台電腦的 debug 簽章，可直接覆蓋舊版並保留設定。

## 驗證

用[自動驗證腳本](../verification/README.md)的 `--device sony`。實體快捷鍵、主畫面鍵、語音和 HDMI 切換要用真的遙控器確認。
