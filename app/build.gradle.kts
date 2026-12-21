plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.saan.mousepro"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.saan.mousepro"
        minSdk = 26; targetSdk = 33
        versionCode = 1; versionName = "1.0"
    }
    buildFeatures { aidl = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
    implementation("com.google.code.gson:gson:2.11.0")
}
