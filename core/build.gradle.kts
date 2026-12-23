import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    api(libs.serialization.json)
    testImplementation(libs.junit)
    testRuntimeOnly(libs.junit.launcher)
}

// HttpURLConnection ignore l'en-tête « Origin » sur un PC, sauf avec cette option (sans objet sur Android).
val restrictedHeaders = "-Dsun.net.http.allowRestrictedHeaders=true"

tasks.test {
    useJUnitPlatform()
    jvmArgs(restrictedHeaders)
}

fun registerTool(name: String, main: String, about: String) = tasks.register<JavaExec>(name) {
    group = "poêle"
    description = about
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "fr.vincent.monpoele.core.$main"
    jvmArgs(restrictedHeaders)
    workingDir = rootDir
}
registerTool("fakeCloud", "FakeCloudKt", "Faux serveur MCZ sur le port 8098, pour essayer l'appli sans le vrai poêle")
registerTool("liveCheck", "LiveCheckKt", "Lit l'état du vrai poêle (lecture seule), avec les identifiants de config.json")
