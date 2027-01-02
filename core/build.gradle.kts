// Shared code for the phone app (:app) and the Android TV app (:tv):
// API clients, models, Room library, preferences and the Admin-panel (Console) config.
plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.google.devtools.ksp)
}

/** Reads a key from .env (CI writes it from GitHub Secrets) and falls back to .env.example. */
fun envValue(key: String): String {
  for (name in listOf(".env", ".env.example")) {
    val f = rootProject.file(name)
    if (!f.exists()) continue
    f.readLines().firstOrNull { it.trim().startsWith("$key=") }
      ?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }
      ?.let { return it }
  }
  return ""
}

android {
  namespace = "com.example.core"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 21
    buildConfigField("String", "CINEPULSE_API_KEY", "\"${envValue("CINEPULSE_API_KEY")}\"")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures { buildConfig = true }
}

dependencies {
  api(libs.androidx.core.ktx)
  api(libs.androidx.datastore.preferences)
  api(libs.androidx.room.ktx)
  api(libs.androidx.room.runtime)
  api(libs.kotlinx.coroutines.android)
  api(libs.kotlinx.coroutines.core)
  api(libs.okhttp)
  // WholeFile (joins the pieces of a film): phone and TV
  api(libs.androidx.media3.exoplayer)
  // On-device subtitle translation (models download once per language): phone and TV
  api("com.google.mlkit:translate:17.0.3")
  "ksp"(libs.androidx.room.compiler)
}
