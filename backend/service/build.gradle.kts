// Business logic: services (transactions), MapStruct mappers entity → DTO, prompt registry, schemas.
dependencies {
    api(project(":contract"))
    api(project(":persistence"))
    api(project(":integration"))
    api(project(":messaging"))
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.mapstruct:mapstruct")
    implementation("com.networknt:json-schema-validator")
}

// Cross-process contracts (D-24) are the source of truth at the repository root; ship them on the classpath.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("../contracts")) { into("contracts") }
}
