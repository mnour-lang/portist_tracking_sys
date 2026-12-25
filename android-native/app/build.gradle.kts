plugins { id("com.android.application"); kotlin("android"); kotlin("plugin.compose"); id("io.github.takahirom.roborazzi") }
fun env(k: String) = System.getenv(k)?.takeIf { it.isNotBlank() }
android {
    namespace = "com.portist.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.portist.app"
        minSdk = 26
        targetSdk = 36
        versionCode = (env("APP_VERSION_CODE") ?: "1").toInt()
        versionName = "1.0.${env("APP_VERSION_CODE") ?: "1"}"
        buildConfigField("String", "API_URL", "\"${env("API_URL") ?: "https://portisttrackingsys.vercel.app/api"}\"")
        // HTTP مسموح فقط عند البناء لخادم محلي للاختبار
        manifestPlaceholders["cleartext"] = (env("API_URL")?.startsWith("http://localhost") == true).toString()
        resourceConfigurations += listOf("ar", "en", "tr")
    }
    buildFeatures { compose = true; buildConfig = true }
    signingConfigs {
        if (env("KEYSTORE_PATH") != null) create("release") {
            storeFile = file(env("KEYSTORE_PATH")!!); storePassword = env("KEYSTORE_PASSWORD"); keyAlias = env("KEY_ALIAS"); keyPassword = env("KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug { applicationIdSuffix = ".debug" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxParallelForks = 3; it.setForkEvery(1); it.maxHeapSize = "2g"; it.systemProperty("ui.lang", (findProperty("uiLang") ?: "").toString()) } } }
    packaging { resources.excludes += "META-INF/{AL2.0,LGPL2.1}" }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("androidx.exifinterface:exifinterface:1.4.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.work:work-testing:2.10.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.46.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.46.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
