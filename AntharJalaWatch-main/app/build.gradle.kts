plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.antharjala.watch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.antharjala.watch"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }
}

kotlin {
    jvmToolchain(17)
}
