plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.pendock.ui"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.min.sdk.get().toInt()
    }
}

dependencies {
    implementation(project(":core"))
}
