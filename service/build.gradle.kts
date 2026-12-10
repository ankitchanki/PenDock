plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.pendock.service"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.min.sdk.get().toInt()
    }
}

dependencies {
    implementation(project(":storage"))
    implementation(libs.coroutines.android)
    implementation(project(":core"))
    testImplementation(libs.junit)
}
