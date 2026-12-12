plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// Só o Windows ainda leva o catálogo no binário (src/main/resources). Os apps de celular usam o remoto (Decisão 177).

application {
    mainClass.set("com.lagcheck.enginehost.MainKt")
}

dependencies {
    // Reuso deliberado: sessão, catálogo, UDP, carga e a biblioteca existente continuam Kotlin.
    implementation(project(":core:domain"))
    implementation(project(":core:session"))
    implementation(project(":desktop"))
    // LibraryRepository expõe SnapshotStateList; o host lê somente seu conteúdo projetado.
    implementation("org.jetbrains.compose.runtime:runtime:1.7.0")
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
}
