plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.pendock.storage"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.min.sdk.get().toInt()
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.datastore)
    implementation(libs.coroutines.android)
}
