import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// CI 가 -Pweltax.versionName=1.2.3 -Pweltax.versionCode=45 로 덮어쓴다.
val appVersionName = providers.gradleProperty("weltax.versionName").orElse("1.0.0")
val appVersionCode = providers.gradleProperty("weltax.versionCode").map { it.toInt() }.orElse(1)

android {
    namespace = "com.weltax.downloader"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.weltax.downloader"
        // MediaStore 로 Music/Movies 에 직접 저장(Android 10+, 저장소 권한 불필요).
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode.get()
        versionName = appVersionName.get()
    }

    signingConfigs {
        create("weltax") {
            // 환경변수가 있으면 개인 릴리스 키로, 없으면 저장소에 포함된 "공개" 빌드 키로 서명한다.
            // 공개 키로 서명한 APK 는 개인 sideload 용이다. (README 의 서명 절 참고)
            val externalStore = System.getenv("WELTAX_KEYSTORE_FILE")
            if (!externalStore.isNullOrBlank()) {
                storeFile = file(externalStore)
                storePassword = System.getenv("WELTAX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WELTAX_KEY_ALIAS")
                keyPassword = System.getenv("WELTAX_KEY_PASSWORD")
            } else {
                storeFile = file("weltax-public.keystore")
                storePassword = "weltax-public"
                keyAlias = "weltax"
                keyPassword = "weltax-public"
            }
        }
    }

    buildTypes {
        release {
            // 용량의 대부분은 Python/ffmpeg 네이티브 라이브러리다. R8 은 리플렉션(Jackson 등)을
            // 쓰는 youtubedl-android 와 충돌할 위험이 크고 얻는 이득이 작아 끈다.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("weltax")
        }
    }

    // 기기별 APK 를 따로 만들어 용량을 줄인다. (대부분의 최신 폰은 arm64-v8a)
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        jniLibs {
            // youtubedl-android 는 Python/ffmpeg 바이너리를 nativeLibraryDir 에서 직접 실행한다.
            useLegacyPackaging = true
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
    // JVM 단위 테스트에는 android.jar 의 org.json 스텁이 동작하지 않으므로 실제 구현을 넣는다.
    testImplementation(libs.orgjson)
}
