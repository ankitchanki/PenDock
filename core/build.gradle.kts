plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.pendock.core"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.min.sdk.get().toInt()
    }
}

dependencies {
    testImplementation(libs.junit)
}
