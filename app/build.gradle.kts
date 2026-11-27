plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "moe.megurine.music"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "moe.megurine.music"
        minSdk = 33
        targetSdk = 37
        versionCode = 20
        versionName = "1.2.0"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    androidResources {
        localeFilters += listOf("zh-rCN")
    }

    signingConfigs {
        create("release") {
            // 签名密钥随仓库一起维护，保证任何一次构建（包括换一台机器、换一个智能体）
            // 产出的 APK 都是同一份证书，可以直接覆盖安装、不必先卸载。
            val keyFile = rootProject.file("signing/megurine-release.jks")
            if (!keyFile.exists()) {
                throw GradleException("缺少签名密钥：${keyFile.absolutePath}")
            }

            storeFile = keyFile
            storePassword = "hyper123"
            keyAlias = "hyper"
            keyPassword = "hyper123"
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = false
            enableV4Signing = false
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE"
            excludes += "/META-INF/LICENSE.txt"
            excludes += "/META-INF/NOTICE"
            excludes += "/META-INF/NOTICE.txt"

            excludes += "META-INF/**/LICENSE"
            excludes += "META-INF/**/LICENSE.txt"
            excludes += "META-INF/**/NOTICE"
            excludes += "META-INF/**/NOTICE.txt"

            excludes += "**/*.kotlin_builtins"

            excludes += "DebugProbesKt.bin"

            excludes += "META-INF/**/*.version"
            excludes += "META-INF/*.version"
            excludes += "META-INF/version-control-info.textproto"
            excludes += "META-INF/com/android/build/gradle/app-metadata.properties"

            // 不使用 Cookie；OkHttp 的公共后缀表（41KB）只服务 Cookie 域名校验。
            excludes += "okhttp3/internal/publicsuffix/**"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)

            allWarningsAsErrors.set(true)
            suppressWarnings.set(false)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = false
    }
}

composeCompiler {
    stabilityConfigurationFiles.set(listOf(project.layout.projectDirectory.file("compose-stability.conf")))
}

dependencies {

    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.activity.compose)

    implementation("androidx.compose.foundation:foundation:1.12.0")
    implementation("androidx.compose.foundation:foundation-layout:1.12.0")
    implementation("androidx.compose.animation:animation:1.12.0")
    implementation("androidx.compose.animation:animation-core:1.12.0")
    implementation("androidx.compose.ui:ui:1.12.0")
    implementation("androidx.compose.ui:ui-graphics:1.12.0")
    implementation("androidx.compose.ui:ui-text:1.12.0")
    implementation("androidx.compose.ui:ui-unit:1.12.0")
    implementation("androidx.compose.ui:ui-geometry:1.12.0")
    implementation("androidx.compose.ui:ui-util:1.12.0")

    implementation(libs.androidx.core.ktx)

    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(libs.miuix.ui)
    implementation(libs.miuix.material)
    implementation(libs.miuix.blur)
    implementation(libs.miuix.squircle)
    implementation(libs.miuix.preference)
    implementation(libs.miuix.glass)
    implementation(libs.miuix.icons)
    implementation(libs.miuix.glass.icons)
    implementation(libs.miuix.nav)

    implementation(libs.navigationevent.compose)

    implementation("androidx.media3:media3-exoplayer:1.11.0.1-melox")

    implementation("androidx.media3:media3-session:1.11.0")

    implementation("androidx.media3:media3-datasource:1.11.0")

    implementation("androidx.media3:media3-database:1.11.0")

    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation(libs.okhttp3)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
