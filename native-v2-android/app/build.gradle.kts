plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
android {
 namespace = "com.beyondthebinary.match"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.beyondthebinary.match"
  minSdk = 26
  targetSdk = 35
  versionCode = 8
  versionName = "1.0.6"
  buildConfigField("String", "SUPABASE_URL", "\"https://rxbdmgzmwhjnkcclyrcq.supabase.co\"")
  buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${System.getenv("SUPABASE_PUBLISHABLE_KEY") ?: ""}\"")
 }
 compileOptions {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true; buildConfig = true }
}
dependencies {
 val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
 implementation(composeBom)
 androidTestImplementation(composeBom)
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.core:core-ktx:1.15.0")
 implementation("androidx.core:core-splashscreen:1.0.1")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.navigation:navigation-compose:2.8.5")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
 debugImplementation("androidx.compose.ui:ui-tooling")
 testImplementation("junit:junit:4.13.2")
}
