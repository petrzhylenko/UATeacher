// Outbound adapters: LLM providers (Anthropic SDK), PDF parsing (PDFBox), S3 client.
dependencies {
    api(project(":common"))
    api("org.springframework.boot:spring-boot-autoconfigure")
    api("software.amazon.awssdk:s3")
    implementation("com.anthropic:anthropic-java")
    implementation("org.apache.pdfbox:pdfbox")
    // JPEG2000 / JBIG2 images inside real textbooks (D-85)
    runtimeOnly("com.github.jai-imageio:jai-imageio-jpeg2000")
    runtimeOnly("org.apache.pdfbox:jbig2-imageio")
}
