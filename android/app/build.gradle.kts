plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.kapt"); id("com.google.dagger.hilt.android") }
android {
 namespace = "com.qenglish.app"
 compileSdk = 35
 defaultConfig { applicationId = "com.qenglish.work"; minSdk = 26; targetSdk = 35; versionCode = 41; versionName = "0.33.3-azverba"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"; manifestPlaceholders["appLabel"] = "Azverba"
  // The API base is a build input so one source tree can be built against production or against a
  // backend running beside the test device. Absent the property the build is exactly what it was.
  val apiBase = (project.findProperty("apiBase") as String?) ?: "https://qenglish-api.onrender.com/"
  buildConfigField("String", "API_BASE", "\"$apiBase\"")
 }
 sourceSets.getByName("main").assets.srcDir(rootProject.file("../backend/app/content"))
 sourceSets.getByName("test").resources.srcDir(rootProject.file("../backend/app/content"))
 sourceSets.getByName("test").resources.srcDir(rootProject.file("../qa"))
 // Signing material is supplied privately at build time, never stored in this source tree.
 val storePath = providers.environmentVariable("QE_ANDROID_KEYSTORE").orNull
 val passwordPath = providers.environmentVariable("QE_ANDROID_PASSWORD_FILE").orNull
 signingConfigs {
  if (!storePath.isNullOrBlank() && !passwordPath.isNullOrBlank()) {
   create("retainedRelease") {
    storeFile = file(storePath)
    storePassword = file(passwordPath).readText().trimEnd()
    keyAlias = "qenglish-work"
    keyPassword = file(passwordPath).readText().trimEnd()
    enableV1Signing = true
    enableV2Signing = true
    enableV3Signing = true
   }
  }
 }
 buildTypes {
  getByName("release") {
   isMinifyEnabled = true
   isShrinkResources = true
   isDebuggable = false
   proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
   if (signingConfigs.findByName("retainedRelease") != null) {
    signingConfig = signingConfigs.getByName("retainedRelease")
   }
  }
  // A side-by-side build for a smoke test of the minified code: same sources, same
  // minify and shrink settings, but its own applicationId so it installs next to the
  // learner's copy and touches none of its data. It is deliberately unsigned here -
  // CI signs it with a throwaway key - and it never carries the retained release key.
  create("smoke") {
   initWith(getByName("release"))
   applicationIdSuffix = ".smoke"
   versionNameSuffix = "-smoke"
   manifestPlaceholders["appLabel"] = "Azverba Smoke"
   signingConfig = null
  }
  // The gate's own build: the same sources and the same minify/shrink as release, plus a manifest
  // overlay that allows cleartext to the emulator's host alias only (android/app/src/gate). It is a
  // build type rather than a product flavor so that assembleRelease keeps its name and its output
  // path, and so no existing variant is renamed by this change.
  create("gate") {
   initWith(getByName("release"))
  }
 }
 buildFeatures { compose = true; buildConfig = true }
 composeOptions { kotlinCompilerExtensionVersion = "1.5.15" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 testOptions { unitTests.isIncludeAndroidResources = true }
 // This build box has ~2GB RAM: keep the forked Robolectric test JVM small so the
 // Gradle JVM and the test JVM fit together. CI has more memory and runs the
 // suite in chunks, so it overrides both through -P flags (see
 // .github/workflows/android.yml): -PqeTestHeap, -PqeTestMetaspace, -PqeForkEvery.
 val qeTestHeap = (findProperty("qeTestHeap") as String?) ?: "512m"
 val qeTestMetaspace = (findProperty("qeTestMetaspace") as String?) ?: "256m"
 val qeForkEvery = (findProperty("qeForkEvery") as String?)?.toInt() ?: 0
 tasks.withType<Test>().configureEach {
  maxHeapSize = qeTestHeap
  jvmArgs("-XX:MaxMetaspaceSize=$qeTestMetaspace")
  if (qeForkEvery > 0) forkEvery = qeForkEvery.toLong()
 }
 packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("androidx.datastore:datastore-preferences:1.1.1")
 implementation("androidx.room:room-runtime:2.6.1")
 implementation("androidx.room:room-ktx:2.6.1")
 kapt("androidx.room:room-compiler:2.6.1")
 implementation("com.squareup.retrofit2:retrofit:2.11.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("com.google.dagger:hilt-android:2.52")
 kapt("com.google.dagger:hilt-compiler:2.52")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.robolectric:robolectric:4.14.1")
 testImplementation("androidx.test:core:1.6.1")
 testImplementation("androidx.compose.ui:ui-test-junit4")
 debugImplementation("androidx.compose.ui:ui-test-manifest")
 testImplementation("org.json:json:20240303")
 testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
kapt { correctErrorTypes = true }
