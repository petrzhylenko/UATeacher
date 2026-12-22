// The Spring Boot application: wiring, configuration files, integration tests over the whole stack.
apply(plugin = "org.springframework.boot")

dependencies {
    implementation(project(":api"))
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.awaitility:awaitility")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-mongodb")
    testImplementation("org.testcontainers:testcontainers-rabbitmq")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testImplementation("org.apache.pdfbox:pdfbox")
    testImplementation("com.networknt:json-schema-validator")
    testImplementation("tools.jackson.dataformat:jackson-dataformat-yaml")
    testRuntimeOnly("com.github.jai-imageio:jai-imageio-jpeg2000")
    testRuntimeOnly("org.apache.pdfbox:jbig2-imageio")
}

// bootRun picks up the local development secrets (repo-root .env and deploy/dev/.env, both git-ignored).
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    listOf("../.env", "../deploy/dev/.env").map { rootProject.file(it) }.filter { it.exists() }.forEach { envFile ->
        envFile.readLines().map { it.trim().removePrefix("export ") }
            .filter { it.isNotBlank() && !it.startsWith("#") && it.contains("=") }
            .forEach {
                val (k, v) = it.split("=", limit = 2)
                environment(k.trim(), v.trim().removeSurrounding("\"").removeSurrounding("'"))
            }
    }
}
