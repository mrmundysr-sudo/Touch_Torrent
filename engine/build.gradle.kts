plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.mundymorning.touchtorrent.engine"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Engine module: libtorrent4j only. No UI, no search, no media code here.
    api(libs.libtorrent4j)
    implementation(libs.libtorrent4j.android.arm)
    implementation(libs.libtorrent4j.android.arm64)
    implementation(libs.libtorrent4j.android.x86.64)
    implementation(libs.kotlinx.coroutines.android)
}
