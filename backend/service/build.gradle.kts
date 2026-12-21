// Business logic: services (transactions), MapStruct mappers entity → DTO, prompt registry, schemas.
dependencies {
    api(project(":contract"))
    api(project(":persistence"))
    api(project(":integration"))
    api(project(":messaging"))
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.mapstruct:mapstruct")
    implementation("com.networknt:json-schema-validator")
    // Argon2id password hashing (ARCH-05); Argon2 itself comes from Bouncy Castle
    implementation("org.springframework.security:spring-security-crypto")
    runtimeOnly("org.bouncycastle:bcprov-jdk18on:1.87") // not managed by the Boot BOM
}

// Cross-process contracts (D-24) are the source of truth at the repository root; ship them on the classpath.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("../contracts")) { into("contracts") }
}
