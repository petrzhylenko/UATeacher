// API contracts, generated at build time (API-first, D-99): contracts/openapi/parent-api.yaml gives DTO records
// (ua.uateacher.contract.model) and Spring API interfaces (ua.uateacher.contract.api); student-api.yaml gives
// ua.uateacher.contract.student.model / .api. The controllers in :api implement the interfaces. Nothing here is written by hand; enum schemas map onto ua.uateacher.common.domain.
apply(plugin = "org.openapi.generator")

val spec = rootProject.file("../contracts/openapi/parent-api.yaml")
val studentSpec = rootProject.file("../contracts/openapi/student-api.yaml")
val generatedDir = layout.buildDirectory.dir("generated/openapi")

val domainEnums = listOf(
    "DocType", "DocumentVersionStatus", "ProposalType", "ProposalStatus", "PageSource", "ExtractionKind",
    "RunStatus", "MaterialKind", "MaterialStatus", "CurriculumKind", "CurriculumVersionStatus", "NodeType",
    "DependencyOrigin", "DeadLetterStatus", "OnboardingRunStatus", "OnboardingStepStatus", "ConsentType",
    "AvailabilityKind", "EnrollmentStatus", "TaskStatus", "TaskType", "TaskMode", "TaskOrigin", "ItemType",
    "CheckMode", "TaskGenerationStatus", "AttemptStatus", "EvaluationStatus", "EvaluationKind", "EvaluationOutcome",
    "NextAction", "ScoringMode", "ErrorSeverity", "MasteryLevel", "EvidenceSource", "EvidenceStatus",
    "MasteryChangeCause", "PlanTrigger", "PlanRunStatus", "ScheduleItemType", "ScheduleItemStatus", "DiagnosticStatus",
    "BindingStatus", "NotificationStatus", "NotificationType", "ReportType", "ReportStatus",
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

fun org.openapitools.generator.gradle.plugin.tasks.GenerateTask.contract(file: File, packageBase: String, out: String) {
    generatorName = "spring"
    inputSpec = layout.projectDirectory.file(file.absolutePath)
    outputDir = generatedDir.map { it.dir(out) }
    apiPackage = "$packageBase.api"
    modelPackage = "$packageBase.model"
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
        "invokerPackage" to packageBase,
    )
    inputs.file(file)
}

tasks.named<org.openapitools.generator.gradle.plugin.tasks.GenerateTask>("openApiGenerate") {
    contract(spec, "ua.uateacher.contract", "parent")
}
val openApiGenerateStudent by tasks.registering(org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
    contract(studentSpec, "ua.uateacher.contract.student", "student")
}

extensions.configure<JavaPluginExtension> {
    sourceSets["main"].java.srcDir(generatedDir.map { it.dir("parent/src/main/java") })
    sourceSets["main"].java.srcDir(generatedDir.map { it.dir("student/src/main/java") })
}
tasks.named("compileJava") { dependsOn("openApiGenerate", openApiGenerateStudent) }

dependencies {
    testImplementation("tools.jackson.dataformat:jackson-dataformat-yaml")
    testImplementation("org.junit.jupiter:junit-jupiter-params")
}
