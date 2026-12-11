// The shared look (Apache-2.0, see LICENSE and NOTICE here). A copy: see ../tools/sync-plait-design.sh
plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "app.plait.design"
  compileSdk = 36
  defaultConfig { minSdk = 24 }
  buildFeatures { compose = true }
}

dependencies {
  api(platform(libs.androidx.compose.bom))
  api(libs.androidx.compose.ui)
  api(libs.androidx.compose.material3)
  implementation(libs.androidx.core.ktx)
}
