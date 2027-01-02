# NASCA
スマホをNAS化。microSDの家族写真・動画を閲覧するAndroidサーバー。

## 正式版の配信（v0.3.1〜）
- 初回のみ、非公開の固定署名鍵の JSON を Settings → Secrets and variables → Actions の repository secret **NASCA_SIGNING_BUNDLE** に登録。鍵の内容をコミットしないこと。別途安全にバックアップする。
- Actions → Build NASCA APK → Run workflow（main）→ publish を有効化し、notes に更新内容を入力。ビルドとブラウザテストの成功後、固定署名を検証して Releases に APK と更新情報を公開する。通常の push はテスト版のみ。
- 初回は正式署名APKをサーバー機にインストール。旧デバッグ署名版は上書き不可の場合があり、設定と途中送信は引き継げない。microSD の写真・動画は削除しない。以後は NASCA の「更新」から確認・インストール。初回のみ Android のインストール元許可が必要。システムの確認画面は省略しない。
- 更新中は転送を止め、未完了送信がある場合は更新しない。サーバー再開は OS と Tailscale の状態に依存する。再開できない場合は NASCA を開いて起動する。
