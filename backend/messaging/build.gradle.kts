// Message envelope, outbox publisher, producers, broker topology (RabbitMQ + Spring Modulith outbox).
dependencies {
    api(project(":common"))
    api("org.springframework.boot:spring-boot-starter-rabbitmq")
    api("org.springframework.modulith:spring-modulith-events-api")
    implementation("org.springframework.modulith:spring-modulith-starter-jdbc")
    implementation("org.springframework.modulith:spring-modulith-events-amqp")
}
