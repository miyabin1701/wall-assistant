import java.util.Properties
import java.time.LocalDate

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
}

// ラジオ本体（src/radio）は公開しない。フォルダが無い時は src/noradio の代替でビルドする
val hasRadio = file("src/radio/java").isDirectory

// PJSIP（Android 向けにビルドした pjproject）の場所。local.properties の pjsip.dir か、環境変数 PJSIP_DIR で指定する
val pjsipDir: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { props.load(it) }
    (props.getProperty("pjsip.dir") ?: System.getenv("PJSIP_DIR") ?: "").trim().replace('\\', '/')
}

// どの版からビルドしたか（設定画面に出す）。報告された不具合が元の版か改造版かを見分けるため
fun gitOut(vararg args: String): String? = try {
    val p = ProcessBuilder("git", *args).directory(rootDir).redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText().trim()
    if (p.waitFor() == 0) out else null
} catch (e: Exception) { null }
val gitCommit = gitOut("rev-parse", "--short", "HEAD") ?: "unknown"
// コミットしていない変更があれば「改造版」（git が無い・zip で取った場合も、元の版か分からないので改造版扱い）
val gitModified = gitOut("status", "--porcelain")?.isNotEmpty() ?: true
val buildDate = LocalDate.now().toString()

android {
    namespace = "com.radikkoplayer"
    compileSdk = 35

    defaultConfig {
        // 端末上のアプリの名前（録音の保存先 Android/data/<これ>/ にもなる）。ソースのパッケージ（namespace）は JNI の関数名に入っているので変えない
        applicationId = "com.wallassistant"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("boolean", "HAS_RADIO", hasRadio.toString())
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
        buildConfigField("boolean", "GIT_MODIFIED", gitModified.toString())
        buildConfigField("String", "BUILD_DATE", "\"$buildDate\"")
        // ラジオを画面の切り替えメニューに出すか。今は組み込んだまま出さない（画面写真・説明書づくりの間）。出す時は true
        buildConfigField("boolean", "SHOW_RADIO", "true")
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DPJ_ROOT=$pjsipDir"
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.11"   // ← これが最重要
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
            java.srcDir(if (hasRadio) "src/radio/java" else "src/noradio/java")
        }
    }

    // PJSIP JNIブリッジ（src/main/cpp）をビルドごとにコンパイルする
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

}

dependencies {

    // ---------------------------------------------------------
    // Compose (必要最小限)
    // ---------------------------------------------------------
    implementation(platform("androidx.compose:compose-bom:2024.04.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation(libs.androidx.compose.ui.unit)
    debugImplementation("androidx.compose.ui:ui-tooling")

    // activity-compose
//    implementation("androidx.activity:activity-compose:1.7.2")
    implementation("androidx.activity:activity-compose:1.9.3")

//    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    // lifecycle compose
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    // ---------------------------------------------------------
    // ラジオ 再生に必要
    // ---------------------------------------------------------
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // PC のブラウザから電話を操作する LAN 内の小さな Web サーバー（RemoteControl）
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    testImplementation("junit:junit:4.13.2")
    // 防犯: 異常音を検知したら録画する（SecurityRecorder）
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-video:1.3.4")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.media3:media3-extractor:1.4.1")

    // ---------------------------------------------------------
    // 番組表取得（Retrofit）
    // ---------------------------------------------------------
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")

    // ---------------------------------------------------------
    // JSON 処理
    // ---------------------------------------------------------
    implementation("org.json:json:20231013")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    // ---------------------------------------------------------
    // 設定保存（DataStore）
    // ---------------------------------------------------------
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // ---------------------------------------------------------
    // Coroutines
    // ---------------------------------------------------------
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // ---------------------------------------------------------
    // 認証機能
    // ---------------------------------------------------------
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    implementation("androidx.fragment:fragment-ktx:1.6.2")

    // ---------------------------------------------------------
    //
    // ---------------------------------------------------------
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.compose.runtime:runtime:1.5.1")
    implementation("androidx.compose.ui:ui:1.5.1")
    implementation("androidx.compose.foundation:foundation:1.5.1")
    implementation("androidx.compose.material3:material3:1.1.1")

    // ---------------------------------------------------------
    // RadarMapRenderer
    // ---------------------------------------------------------
    implementation("com.google.android.gms:play-services-location:21.0.1")
    implementation("io.coil-kt:coil-compose:2.5.0")

    // ---------------------------------------------------------
    // UnifiedPlaybackUI 画像読み込み（雨雲レーダーで使用）
    // ---------------------------------------------------------
    implementation("com.google.android.gms:play-services-location:21.0.1")
    implementation("io.coil-kt:coil-compose:2.5.0")

    // ---------------------------------------------------------
    //
    // ---------------------------------------------------------
    implementation("com.google.android.gms:play-services-location:21.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.6.4")

    // ---------------------------------------------------------
    //
    // ---------------------------------------------------------
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.6.2")
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.0")

}
