import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}

// Only restore compiler outputs. Test reports, lint, R8 and the package must
// come from this checkout even when CI restores a warm Gradle User Home.
subprojects {
    tasks.configureEach {
        if (this !is KotlinCompile && this !is JavaCompile) {
            outputs.doNotCacheIf("Only cache Java and Kotlin compilation tasks") { true }
        }
    }
}
