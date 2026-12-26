plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val matchWebsiteAssetsDir = layout.buildDirectory.dir("generated/matchWebsiteAssets")

android {
    namespace = "com.beyondthebinary.match"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.beyondthebinary.match"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        buildConfigField("String", "SUPABASE_URL", "\"https://rxbdmgzmwhjnkcclyrcq.supabase.co\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_5OirCcmy8L5n3isPvi-P0w_Dgeb13U_\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets.getByName("main").assets.srcDir(matchWebsiteAssetsDir)
}

val copyMatchWebsiteAssets by tasks.registering(Copy::class) {
    val websiteBundle = rootProject.projectDir.parentFile.resolve("www")
    from(websiteBundle)
    into(matchWebsiteAssetsDir)
    doFirst {
        require(websiteBundle.resolve("index.html").isFile) {
            "The Match website bundle is missing. Run node copy-web.js from the repository root first."
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(copyMatchWebsiteAssets)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.onesignal:OneSignal:5.9.2")
    implementation("io.coil-kt:coil-compose:2.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
