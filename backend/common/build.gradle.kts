// Domain model (enums, value objects, pure rules), DTOs, exceptions, request context, utilities.
dependencies {
    api("org.springframework:spring-context")
    api("org.springframework:spring-web")          // HttpStatus in DomainException
    api("tools.jackson.core:jackson-databind")
    api("jakarta.validation:jakarta.validation-api")
    api("org.slf4j:slf4j-api")
}
