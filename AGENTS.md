# AGENTS.md — AI コーディングツール向けの引き継ぎ資料

このファイルは、Claude Code・ChatGPT（Codex）などの AI がこのリポジトリを改造・修正する時に最初に読むための資料です。人向けの説明は [README.md](README.md) と [docs/](docs/) にあります。

## このアプリ

ウォールアシスタント: 壁に掛けた Android タブレットで、時計・天気・雨雲レーダー、SIP 電話（ひかり電話・FreePBX・IP 電話）、迷惑電話の判定、防犯の見張り、エアコンの自動運転、Home Assistant の操作をこなすアプリ。ユーザーは日本語話者。**画面の文字・コメント・説明書は日本語**で書く。

## ビルド

- JDK 21（Android Studio 同梱の JBR で可）。`JAVA_HOME` を JDK 21 にしてから:
  - ビルド: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
  - 単体テスト: `./gradlew testDebugUnitTest`
  - 実機に入れる: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- `compileSdk 35` / `minSdk 30` / `targetSdk 36`、Kotlin・Jetpack Compose（Material3）、Java/Kotlin のターゲットは 17、ABI は `arm64-v8a` だけ。
- **PJSIP（pjproject 2.15 系）を先にビルドしておく必要がある。** 場所は `local.properties` の `pjsip.dir=`（または環境変数 `PJSIP_DIR`）で指定し、`app/build.gradle.kts` が CMake に `-DPJ_ROOT=` で渡す。未指定・ライブラリが無い時は CMake が FATAL_ERROR で止まる。
- PJSIP のビルド手順（作者の実績: Windows の Git Bash、NDK 29.0.14206865、pjproject `2.15-227-g55964d8e8`、`config_site.h` は空）:
  ```bash
  export ANDROID_NDK_ROOT=<Android SDK>/ndk/29.0.14206865
  TARGET_ABI=arm64-v8a ./configure-android     # 内部で ./aconfigure --host=aarch64-linux-android、APP_PLATFORM は 21 になった
  make dep && make
  ```
  できる物: `pjlib/lib`・`pjlib-util/lib`・`pjnath/lib`・`pjmedia/lib`・`pjsip/lib`・`third_party/lib` の `*-aarch64-unknown-linux-android.a`。`CMakeLists.txt` はこれらを静的リンクして `libpjsip_bridge.so`（`sip_jni.cpp`・`native-lib.cpp`・`pj_android_jni_dev.c`）を作る。OpenSSL なしなので TLS は使えない（SRTP は使える）。PJSIP の版を上げる時は、リンクするライブラリ名の増減と `pjsua` の API の変化に注意。
- `local.properties`（`sdk.dir`・`pjsip.dir`）は各自の環境で作る。コミットしない。

## 構成

- `applicationId` は `com.wallassistant`、ソースのパッケージ（`namespace`）は `com.radikkoplayer`。**namespace は変えないこと**（JNI の関数名 `Java_com_radikkoplayer_...` に入っている）。
- ラジオ機能は公開していない。`app/build.gradle.kts` の `hasRadio` は `src/radio/java` があるかで決まり、公開版では無いので `src/noradio/java/.../RadioStub.kt`（入口だけの代替）が使われる。`BuildConfig.HAS_RADIO` で分岐できる。ラジオの部分を作り直したり、ラジオ配信サービスの非公開 API を使うコードを足したりしないこと。
- 主なファイル（`app/src/main/java/com/radikkoplayer/`）:
  - `MainActivity.kt` 起動・権限・各機能の開始。`UnifiedPlaybackUI.kt` 上の「画面:」メニューと画面の切り替え
  - 時計・天気: `WeatherApiClient.kt`（気象庁）、`JmaNowcastTiles.kt`・`RadarMapRenderer.kt`（雨雲レーダー。観測だけで予報は読まない）
  - 電話: `sip/`（`SipManager.kt` が中心、`SipSettingsScreen.kt` 設定、`CallFilter.kt` 迷惑判定、`IncomingCallInspector.kt`、`SipConnectionService.kt`（Android の Telecom 連携、ヘッドセットのボタン））、ネイティブは `app/src/main/cpp/`（`sip_jni.cpp` など）
  - 着信履歴・リスト: `CallManagerScreen.kt`、`CallDatabaseHelper.kt`
  - Home Assistant: `data/weather/HomeAssistant.kt`（REST API の呼び出しはここに集める）、`HaPanelPane.kt`、`HomeAssistantSettingsPane.kt`
  - エアコン: `climate/`、防犯: `security/`
  - PC から操作: `remote/RemoteControlServer.kt`（NanoHTTPD、ポート 8765）、画面は `app/src/main/assets/remote/index.html`
  - 時刻再生: `TimedPlaybackPane.kt`（Documents/play/timed/HH_MM の音声を鳴らす）
  - 通常再生: `NormalPlaybackPane.kt`。かるた練習（払いで一時停止・リモコン/手拍子/自動で再開・曲間の待ち）は `practice/`（判定 `TapDetector.kt` は単体テストあり、リモコンは `MainActivity.dispatchKeyEvent` から `KarutaRemote`）
- 設定は SharedPreferences（`home_assistant`・`sip_connection`・`security`・`auto_climate`・`remote_control` など）。新しい設定もこの形で、画面から変えられるようにする。

## 決まりごと

- 壁に掛けて**何か月も付けっぱなし**で動かすアプリ。止まらないこと・勝手に戻ること（再起動後の自動起動、通信が切れた後の再接続）を優先する。メモリやハンドルを増やし続けない。
- 着信を取りこぼさないことが一番大事。電話まわりの変更は、着信・応答・切断・保留・ヘッドセットのボタンを実機で確かめるまで「できた」と言わない。
- ネットワーク処理は IO スレッドで（`withContext(Dispatchers.IO)`）。Compose の画面から直接通信しない。
- 既存のファイルの書き方（日本語のコメント、命名）に合わせる。
- 変更したら少なくとも `./gradlew assembleDebug testDebugUnitTest` が通ることを確かめる。判定ロジック（`CallFilter` など）を変えたら `app/src/test` に単体テストを足す。

## 安全のこと（変えないで）

- **PC から操作の窓口は家の LAN からだけ受け付ける**（`isLanAddress`）。合言葉（トークン）が無い要求は断る。外からつながるようにする変更はしない。
- **鍵の解錠はタブレットごとの許可（既定は不可）がある時だけ**（`HomeAssistant.unlockAllowed`）。この確認を外さない。
- Home Assistant のトークン・SIP のパスワードを、ログ・画面・PC 操作の API・エクスポートに出さない。
- 設定画面の暗証番号（`SettingsPin`）を迂回する入口を作らない。
- 防犯の検知中は画面を点けない・前に出さない（光ると場所が分かるため）。
- **アプリの版の表示（`AppVersionInfo`、「時計・HA設定」の一番下）と「改造版」の印を消さない・ごまかさない。** コミットしていない変更があると `build.gradle.kts` が `GIT_MODIFIED` を立てる。報告された不具合が元の版か改造版かを作者が見分けるためのもの。見た目を変える時も残す。
- 実在の個人の電話番号・住所・家の IP・アカウント名をソースや説明書に書かない。例は `1001`、`192.168.0.20`、東京駅の座標などを使う。

## 説明書

画面や動きを変えたら、`README.md`・`docs/usage.md`・`docs/home_assistant.md` の該当箇所も直す。スクリーンショットは `screenshots/` に置き、個人情報（番号・名前・家の位置）が写っていないか確かめる。
