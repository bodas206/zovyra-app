plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePath: String = System.getenv("ZOVERA_KEYSTORE") ?: "${System.getProperty("user.home")}/.keys/zovyra-release.jks"
val keystorePassword: String = System.getenv("ZOVERA_KEYSTORE_PASSWORD") ?: ""
val keystoreAlias: String = System.getenv("ZOVERA_KEY_ALIAS") ?: "zovyra"

android {
    namespace = "com.zovyra.tv"
    compileSdk = 34

    defaultConfig {
        // The old Zovera is com.zovyra.app, so this one must differ or it
        // would install over it. Beta id, so both sit on the phone at once.
        applicationId = "com.zovyra.beta"
        minSdk = 21
        targetSdk = 34
        versionCode = 8
        versionName = "1.7"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // jsoup and Compose use Java 8 features Android 5 and 6 do not ship:
    // without this, every page parse throws NoClassDefFoundError on exactly the
    // phones this app now claims to support.
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "640m"
            }
        }
    }

    signingConfigs {
        create("zovyra") {
            storeFile = file(keystorePath)
            storePassword = keystorePassword
            keyAlias = keystoreAlias
            keyPassword = keystorePassword
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            // The source-count diagnostic line exists only in the build CI uses
            // to prove things: off by default, so it is never in a build that
            // reaches a phone.
            buildConfigField(
                "boolean",
                "CI_DIAGNOSTICS",
                if (project.hasProperty("ciDiagnostics")) "true" else "false"
            )
            // A build that goes to a phone is never a debuggable one: Android
            // shows its "this is a debuggable app" dialog over the app.
            isDebuggable = false
        }
        release {
            isMinifyEnabled = false
            // Signed with the key we keep, never with the debug key: an app
            // signed with a throwaway key can never be updated over itself.
            signingConfig = if (keystorePassword.isNotBlank()) signingConfigs.getByName("zovyra") else null
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    testImplementation("junit:junit:4.13.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.3")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
