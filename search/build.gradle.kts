plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.mundymorning.touchtorrent.search"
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
    // Search module: providers, result model and the search manager. No UI, no torrent engine code here.
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.jsoup:jsoup:1.24.1")
    testImplementation("org.json:json:20240303")
    testImplementation(libs.junit)
}
