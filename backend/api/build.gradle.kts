// Inbound adapters: REST controllers, request filters, RabbitMQ listeners, MCP tools.
dependencies {
    api(project(":service"))
    api("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-session-jdbc")
    implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
}
