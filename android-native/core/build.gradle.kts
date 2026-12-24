plugins { kotlin("jvm"); kotlin("plugin.serialization") }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    testImplementation(kotlin("test"))
    testImplementation("com.squareup.okhttp3:okhttp-tls:5.4.0")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.4.0")
}
tasks.test {
    useJUnitPlatform()
    environment("PORTIST_REPO", rootProject.projectDir.parentFile.absolutePath)
    testLogging { events("passed", "failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
