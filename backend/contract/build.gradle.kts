// API contract, generated at build time from contracts/openapi/parent-api.yaml (API-first, D-99):
// DTO records (ua.uateacher.contract.model) and Spring API interfaces (ua.uateacher.contract.api) that the
// controllers in :api implement. Nothing here is written by hand; enum schemas map onto ua.uateacher.common.domain.
apply(plugin = "org.openapi.generator")

val spec = rootProject.file("../contracts/openapi/parent-api.yaml")
val generatedDir = layout.buildDirectory.dir("generated/openapi")

val domainEnums = listOf(
    "DocType", "DocumentVersionStatus", "ProposalType", "ProposalStatus", "PageSource", "ExtractionKind",
    "RunStatus", "MaterialKind", "MaterialStatus", "CurriculumKind", "CurriculumVersionStatus", "NodeType",
    "DependencyOrigin", "DeadLetterStatus", "OnboardingRunStatus", "OnboardingStepStatus", "ConsentType",
    "AvailabilityKind",
)

dependencies {
    api(project(":common"))
    api("org.springframework:spring-web")
    api("org.springframework:spring-context")
    api("jakarta.validation:jakarta.validation-api")
    api("tools.jackson.core:jackson-databind")
    compileOnly("jakarta.servlet:jakarta.servlet-api")
    compileOnly("jakarta.annotation:jakarta.annotation-api")
}

tasks.named<org.openapitools.generator.gradle.plugin.tasks.GenerateTask>("openApiGenerate") {
    generatorName = "spring"
    inputSpec = layout.projectDirectory.file(spec.absolutePath)
    outputDir = generatedDir
    apiPackage = "ua.uateacher.contract.api"
    modelPackage = "ua.uateacher.contract.model"
    globalProperties = mapOf("apis" to "", "models" to "", "supportingFiles" to "ApiUtil.java")
    schemaMappings = domainEnums.associateWith { "ua.uateacher.common.domain.$it" } +
        mapOf("JsonValue" to "tools.jackson.databind.JsonNode")
    typeMappings = mapOf("DateTime" to "Instant", "date-time" to "Instant")
    importMappings = mapOf("Instant" to "java.time.Instant")
    configOptions = mapOf(
        "interfaceOnly" to "true",
        "useSpringBoot4" to "true",
        "useJackson3" to "true",
        "useRecords" to "true",
        "useTags" to "true",
        "useBeanValidation" to "true",
        "useResponseEntity" to "false",
        "openApiNullable" to "false",
        "skipDefaultInterface" to "true",
        "documentationProvider" to "none",
        "hideGenerationTimestamp" to "true",
        "generateJsonIncludeAnnotations" to "false",
        "generateJsonSetterNullsAnnotations" to "false",
        "sourceFolder" to "src/main/java",
    )
    inputs.file(spec)
}

extensions.configure<JavaPluginExtension> {
    sourceSets["main"].java.srcDir(generatedDir.map { it.dir("src/main/java") })
}
tasks.named("compileJava") { dependsOn("openApiGenerate") }

dependencies {
    testImplementation("tools.jackson.dataformat:jackson-dataformat-yaml")
    testImplementation("org.junit.jupiter:junit-jupiter-params")
}
