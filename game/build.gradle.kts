plugins {
  id("org.jetbrains.kotlin.multiplatform")
  id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
  jvmToolchain(25)
  jvm()

  sourceSets {
    commonMain.dependencies {
      implementation("com.akuleshov7:ktoml-core:0.7.1")
      implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.9.0")
    }
  }
}