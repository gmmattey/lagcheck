plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// Telemetria GA4 (Decisões 116 e 195): nasce ligada e só a pessoa desliga, em Ajustes. O ID e o segredo vêm de fora
// do repositório; sem os dois não há para onde enviar.
val ga4MeasurementId = providers.gradleProperty("lagcheck.ga4.measurementId")
    .orElse(providers.environmentVariable("LAGCHECK_GA4_MEASUREMENT_ID")).orNull.orEmpty()
val ga4ApiSecret = providers.gradleProperty("lagcheck.ga4.apiSecret")
    .orElse(providers.environmentVariable("LAGCHECK_GA4_API_SECRET")).orNull.orEmpty()
val generateRuntimeConfig by tasks.registering {
    val output = layout.buildDirectory.file("generated/lagcheck-runtime/lagcheck-runtime.properties")
    inputs.property("ga4MeasurementId", ga4MeasurementId)
    inputs.property("ga4ApiSecret", ga4ApiSecret)
    outputs.file(output)
    doLast {
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(
                "analytics.enabled=${ga4MeasurementId.isNotBlank() && ga4ApiSecret.isNotBlank()}\n" +
                    "analytics.measurementId=$ga4MeasurementId\n" +
                    "analytics.apiSecret=$ga4ApiSecret\n"
            )
        }
    }
}

sourceSets {
    named("main") {
        resources.srcDir(layout.buildDirectory.dir("generated/lagcheck-runtime"))
    }
}

tasks.named("processResources") { dependsOn(generateRuntimeConfig) }

dependencies {
    // Mesmo núcleo do Android: regra, catálogo, UDP e sessão. Nada de regra duplicada aqui.
    implementation(project(":core:session"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
}
