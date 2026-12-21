import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    id("org.springframework.boot") version "4.2.1" apply false
    id("io.spring.dependency-management") version "1.1.7" apply false
    id("com.diffplug.spotless") version "8.12.0" apply false
    id("org.openapi.generator") version "7.28.0" apply false
}

val bootVersion = "4.2.1"
val modulithVersion = "2.2.0"
val springAiVersion = "2.1.1"
val testcontainersVersion = "2.0.5"
val awsSdkVersion = "2.61.4"

subprojects {
    group = "ua.uateacher"
    version = "0.1.0-SNAPSHOT"

    apply(plugin = "java-library")
    apply(plugin = "io.spring.dependency-management")
    apply(plugin = "com.diffplug.spotless")

    repositories { mavenCentral() }

    extensions.configure<JavaPluginExtension> {
        toolchain { languageVersion = JavaLanguageVersion.of(25) }
    }

    extensions.configure<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension> {
        imports {
            mavenBom("org.springframework.boot:spring-boot-dependencies:$bootVersion")
            mavenBom("org.springframework.modulith:spring-modulith-bom:$modulithVersion")
            mavenBom("org.springframework.ai:spring-ai-bom:$springAiVersion")
            mavenBom("org.testcontainers:testcontainers-bom:$testcontainersVersion")
            mavenBom("software.amazon.awssdk:bom:$awsSdkVersion")
        }
        dependencies {
            dependency("org.mapstruct:mapstruct:1.6.3")
            dependency("org.mapstruct:mapstruct-processor:1.6.3")
            dependency("org.projectlombok:lombok-mapstruct-binding:0.2.0")
            dependency("org.apache.pdfbox:pdfbox:3.0.8")
            dependency("org.apache.pdfbox:jbig2-imageio:3.0.5")
            dependency("com.github.jai-imageio:jai-imageio-jpeg2000:1.4.0")
            dependency("com.anthropic:anthropic-java:3.25.0")
            dependency("com.networknt:json-schema-validator:3.0.9")
        }
    }

    dependencies {
        "compileOnly"("org.projectlombok:lombok")
        "annotationProcessor"("org.projectlombok:lombok")
        "annotationProcessor"("org.mapstruct:mapstruct-processor")
        "annotationProcessor"("org.projectlombok:lombok-mapstruct-binding")
        "testCompileOnly"("org.projectlombok:lombok")
        "testAnnotationProcessor"("org.projectlombok:lombok")
        "testImplementation"("org.springframework.boot:spring-boot-starter-test")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-parameters", "-Xlint:deprecation"))
    }
    // MapStruct runs on main sources only; mappers become Spring beans.
    tasks.named<JavaCompile>("compileJava") {
        options.compilerArgs.add("-Amapstruct.defaultComponentModel=spring")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform {
            val excluded = ((project.findProperty("excludeTags") as String?)?.split(",") ?: emptyList()).toMutableList()
            // Tests over the parent's real textbooks (git-ignored, app/src/test/resources/docs) run only on request.
            if (project.findProperty("realDocs") == null) excluded += "real-docs" else includeTags("real-docs")
            excludeTags(*excluded.toTypedArray())
        }
        testLogging.showStandardStreams = project.findProperty("realDocs") != null
        maxHeapSize = "2g"
        testLogging {
            events("failed")
            exceptionFormat = TestExceptionFormat.FULL
        }
    }

    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            target("src/**/*.java")
            palantirJavaFormat()
            removeUnusedImports()
            trimTrailingWhitespace()
            endWithNewline()
        }
    }
}
