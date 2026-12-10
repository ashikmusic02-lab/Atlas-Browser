import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  val smartLinkDomain = providers.gradleProperty("SMART_LINK_DOMAIN")
    .orNull
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: "sonarix.online"

  val testAdMobAppId = "ca-app-pub-3940256099942544~3347512133"
  val testAdMobBannerId = "ca-app-pub-3940256099942544/6300978111"
  val testAdMobInterstitialId = "ca-app-pub-3940256099942544/1033173712"
  val testAdMobRewardedId = "ca-app-pub-3940256099942544/5224354917"
  val testAdMobAppOpenId = "ca-app-pub-3940256099942544/9257395921"

  val admobAppIdProp = providers.gradleProperty("ADMOB_APP_ID").orNull?.trim()?.takeIf { it.isNotEmpty() }
  val admobBannerIdProp = providers.gradleProperty("ADMOB_BANNER_ID").orNull?.trim()?.takeIf { it.isNotEmpty() }
  val admobInterstitialIdProp = providers.gradleProperty("ADMOB_INTERSTITIAL_ID").orNull?.trim()?.takeIf { it.isNotEmpty() }
  val admobRewardedIdProp = providers.gradleProperty("ADMOB_REWARDED_ID").orNull?.trim()?.takeIf { it.isNotEmpty() }
  val admobAppOpenIdProp = providers.gradleProperty("ADMOB_APP_OPEN_ID").orNull?.trim()?.takeIf { it.isNotEmpty() }

  defaultConfig {
    applicationId = "com.farhadvarietiesstore.browser"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    manifestPlaceholders["SMART_LINK_DOMAIN"] = smartLinkDomain
    buildConfigField("String", "SMART_LINK_DOMAIN", "\"$smartLinkDomain\"")
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      manifestPlaceholders["ADMOB_APP_ID"] = admobAppIdProp ?: testAdMobAppId
      buildConfigField("String", "ADMOB_BANNER_ID", "\"${admobBannerIdProp ?: testAdMobBannerId}\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"${admobInterstitialIdProp ?: testAdMobInterstitialId}\"")
      buildConfigField("String", "ADMOB_REWARDED_ID", "\"${admobRewardedIdProp ?: testAdMobRewardedId}\"")
      buildConfigField("String", "ADMOB_APP_OPEN_ID", "\"${admobAppOpenIdProp ?: testAdMobAppOpenId}\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      manifestPlaceholders["ADMOB_APP_ID"] = testAdMobAppId
      buildConfigField("String", "ADMOB_BANNER_ID", "\"$testAdMobBannerId\"")
      buildConfigField("String", "ADMOB_INTERSTITIAL_ID", "\"$testAdMobInterstitialId\"")
      buildConfigField("String", "ADMOB_REWARDED_ID", "\"$testAdMobRewardedId\"")
      buildConfigField("String", "ADMOB_APP_OPEN_ID", "\"$testAdMobAppOpenId\"")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("SMART_LINK_DOMAIN")
  ignoreList.add("ADMOB_APP_ID")
  ignoreList.add("ADMOB_BANNER_ID")
  ignoreList.add("ADMOB_INTERSTITIAL_ID")
  ignoreList.add("ADMOB_REWARDED_ID")
  ignoreList.add("ADMOB_APP_OPEN_ID")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.functions)
  implementation(libs.firebase.analytics)
  implementation(libs.firebase.messaging)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.play.install.referrer)
  implementation(libs.play.services.ads)
  implementation(libs.user.messaging.platform)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
