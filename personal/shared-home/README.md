# 共用首頁功能

Sony 與 Chromecast 的個人版共用這裡的首頁、設定頁、選單、待機時鐘、圖示與字串，建置規則在 `glass-home.gradle`。離線主題庫預設不打包；加上 `-PbundleThemeLibrary=true` 建置時才會打包上游 `themes/` 的設定、圖片、預覽與授權。原始桌面從 Mac 管理，與離線套裝分開保存。

[共用驗證腳本](../verification/README.md)透過受 WRITE_SECURE_SETTINGS 保護的唯讀診斷入口，比對主題、桌布輪播及首頁設定與排序的指紋。
