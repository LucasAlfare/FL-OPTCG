plugins {
  id("org.jetbrains.kotlin.multiplatform") version "2.5.0" apply false
  id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}

subprojects {
  group = "com.lucasalfare"
  version = "1.0-SNAPSHOT"

  repositories {
    google()
    mavenCentral()
  }
}