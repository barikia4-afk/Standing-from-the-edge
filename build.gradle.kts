// Top-level build file. All plugin versions are pinned to mutually compatible
// stable releases: AGP 8.13.2 requires Gradle 8.13+ and JDK 17, and its bundled
// R8 8.13.19 supports Kotlin 2.3.x. compileSdk 36 is the maximum supported by AGP 8.13.x.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.21" apply false
}
