import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val debugApiUrl = providers.gradleProperty("API_URL").orElse("http://localhost:5295").get()
val debugPhotosUrl = providers.gradleProperty("PHOTOS_URL").orElse("http://localhost:10000/devstoreaccount1/marker-photos").get()
val releaseApiUrl = providers.gradleProperty("API_URL").orElse("https://api.lahistoricalmarkers.com").get()
val releasePhotosUrl = providers.gradleProperty("PHOTOS_URL").orElse("https://photos.lahistoricalmarkers.com/marker-photos").get()
val appLinkHost = providers.gradleProperty("APP_LINK_HOST").orElse("api.lahistoricalmarkers.com").get()
val websiteUrl = providers.gradleProperty("WEBSITE_URL").orElse("https://lahistoricalmarkers.com").get()
val privacyPolicyUrl = providers.gradleProperty("PRIVACY_POLICY_URL").orElse("https://lahistoricalmarkers.com/privacy-policy/").get()
val githubUrl = providers.gradleProperty("GITHUB_URL").orElse("https://github.com/awebre/la-historical-markers").get()
val googleMapsApiKey = providers.gradleProperty("GOOGLE_MAPS_API_KEY")
    .orElse(providers.environmentVariable("GOOGLE_MAPS_API_KEY"))
    .orElse("")
    .get()

val appVersionCode = providers.gradleProperty("VERSION_CODE")
    .orElse(providers.environmentVariable("VERSION_CODE"))
    .map { it.toInt() }
    .orElse(46)
    .get()
val appVersionName = providers.gradleProperty("VERSION_NAME")
    .orElse(providers.environmentVariable("VERSION_NAME"))
    .orElse("2.0")
    .get()

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val keystorePath = (keystoreProps.getProperty("storeFile") ?: System.getenv("ANDROID_KEYSTORE_PATH")).orEmpty()
val keystoreFile = keystorePath.takeIf { it.isNotBlank() }?.let { path ->
    val direct = file(path)
    if (direct.isAbsolute) direct else rootProject.file(path)
}
val keystorePassword = (keystoreProps.getProperty("storePassword") ?: System.getenv("ANDROID_KEYSTORE_PASSWORD")).orEmpty()
val keyAliasValue = (keystoreProps.getProperty("keyAlias") ?: System.getenv("ANDROID_KEY_ALIAS")).orEmpty()
val keyPasswordValue = (keystoreProps.getProperty("keyPassword") ?: System.getenv("ANDROID_KEY_PASSWORD")).orEmpty()
val hasReleaseSigning = keystoreFile != null &&
    keystoreFile.exists() &&
    keystorePassword.isNotBlank() &&
    keyAliasValue.isNotBlank() &&
    keyPasswordValue.isNotBlank()

android {
    namespace = "com.austinwebre.lahistoricalmarkers"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.austinwebre.lahistoricalmarkers.v2"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName

        buildConfigField("String", "WEBSITE_URL", "\"$websiteUrl\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"$privacyPolicyUrl\"")
        buildConfigField("String", "GITHUB_URL", "\"$githubUrl\"")
        manifestPlaceholders["GOOGLE_MAPS_API_KEY"] = googleMapsApiKey
        manifestPlaceholders["APP_LINK_HOST"] = appLinkHost
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_URL", "\"$debugApiUrl\"")
            buildConfigField("String", "PHOTOS_URL", "\"$debugPhotosUrl\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("String", "API_URL", "\"$releaseApiUrl\"")
            buildConfigField("String", "PHOTOS_URL", "\"$releasePhotosUrl\"")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.browser)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.maps.compose)
    implementation(libs.maplibre.android)
    implementation(libs.play.services.maps)
    implementation(libs.play.services.location)
    implementation(libs.play.services.mlkit.text.recognition)
    implementation(libs.mlkit.genai.prompt)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
}
