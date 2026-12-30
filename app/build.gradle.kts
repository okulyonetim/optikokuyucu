import java.io.File
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val notoSansCommit = "5e35378e6bda803962ee6fd257e444a7d459660d"
val notoSansGitBlobSha = "75575046c015ff623a848096a15779867ba71453"
val notoSansUrl = "https://raw.githubusercontent.com/google/fonts/$notoSansCommit/ofl/notosans/NotoSans%5Bwdth%2Cwght%5D.ttf"
val generatedNotoFontResDir = layout.buildDirectory.dir("generated/noto-font/res")
val generatedNotoFontResFile = generatedNotoFontResDir.get().asFile

val prepareNotoSansFont = tasks.register("prepareNotoSansFont") {
    val outputFile = generatedNotoFontResDir.map { it.file("font/noto_sans.ttf") }
    outputs.file(outputFile)

    doLast {
        fun gitBlobSha(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-1")
            digest.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
            digest.update(bytes)
            return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        }

        val target = outputFile.get().asFile
        if (target.exists()) {
            val existing = target.readBytes()
            if (gitBlobSha(existing) == notoSansGitBlobSha) return@doLast
        }

        val bytes = URI(notoSansUrl).toURL().openStream().use { input -> input.readBytes() }
        val actualSha = gitBlobSha(bytes)
        check(actualSha == notoSansGitBlobSha) {
            "Noto Sans integrity check failed. Expected $notoSansGitBlobSha but received $actualSha."
        }
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
    }
}

// CI her başarılı APK'ya artan bir versionCode verir. Böylece eski APK'nın
// üzerine yeni APK kurulumu Android tarafından sürüm düşürme olarak reddedilmez.
val ciBuildNumber = providers.environmentVariable("GITHUB_RUN_NUMBER")
    .orNull?.toIntOrNull()
val appBuildNumber = ciBuildNumber?.let { 100_000 + it } ?: 100_128
val appVersionName = ciBuildNumber?.let { "0.20.$it" } ?: "0.20.128"

// Kalıcı imza anahtarı: CI, GitHub secret'ından çözdüğü keystore'u OPTIK_KEYSTORE_PATH ile
// verir. Android bir uygulamayı yalnızca AYNI anahtarla imzalı APK ile günceller; anahtar her
// derlemede değişirse "paket mevcut bir paketle çakışıyor" hatası alınır. Anahtar verilmezse
// (yerel derleme, fork PR) Android'in varsayılan debug anahtarı kullanılır; CI bu APK'yı yayımlamaz.
val optikKeystoreFile = providers.environmentVariable("OPTIK_KEYSTORE_PATH")
    .orNull?.takeIf { it.isNotBlank() }?.let { File(it) }
val optikKeystorePassword = providers.environmentVariable("OPTIK_KEYSTORE_PASSWORD")
    .orNull?.takeIf { it.isNotBlank() }
val useOptikSigning = optikKeystoreFile != null && optikKeystorePassword != null

android {
    namespace = "com.okulyonetim.optikokuyucu"
    compileSdk {
        version = release(37) { minorApiLevel = 0 }
    }
    defaultConfig {
        applicationId = "com.okulyonetim.optikokuyucu"
        minSdk = 26
        targetSdk = 36
        versionCode = appBuildNumber
        versionName = appVersionName
        vectorDrawables { useSupportLibrary = true }
        // Okul telefonları ARM'dir. x86/x86_64 kütüphaneleri (OpenCV, ML Kit) APK'yı yaklaşık
        // iki katına çıkarıyor ve yalnızca emülatörde işe yarıyor.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    signingConfigs {
        if (useOptikSigning) {
            create("optik") {
                storeFile = optikKeystoreFile
                storePassword = optikKeystorePassword
                keyAlias = "optikokuyucu"
                keyPassword = optikKeystorePassword
            }
        }
    }
    buildTypes {
        debug {
            if (useOptikSigning) signingConfig = signingConfigs.getByName("optik")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Anahtar yoksa (fork PR, yerel derleme) imzasız APK yerine debug anahtarı kullanılır;
            // CI bu APK'yı yayımlamaz.
            signingConfig = signingConfigs.getByName(if (useOptikSigning) "optik" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        getByName("main") { res.srcDir(generatedNotoFontResFile) }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // PDFBox'ın getirdiği şifreleme kütüphanesinin kuantum sonrası tabloları; hiçbir PDF bunları kullanmaz.
            excludes += "/org/bouncycastle/pqc/**"
        }
        // Güncellemeler uygulamanın içinden iner: sıkıştırılmış kütüphaneler indirmeyi yaklaşık yarıya düşürür.
        jniLibs { useLegacyPackaging = true }
    }
}

tasks.named("preBuild").configure { dependsOn(prepareNotoSansFont) }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.opencv)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0-beta1")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("net.sourceforge.jexcelapi:jxl:2.6.12")
    testImplementation(libs.junit4)
    // Android's own org.json is a stub in local unit tests; the real implementation lets us test JSON code.
    testImplementation("org.json:json:20250107")
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}