package ua.uateacher.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Enum schemas of the contract are mapped onto ua.uateacher.common.domain enums instead of being generated
 * (contract/build.gradle.kts); the values in the YAML and in Java must therefore stay identical.
 */
class DomainEnumsMatchContractTest {
    static final JsonNode SCHEMAS = YAMLMapper.shared()
            .readTree(new File("../../contracts/openapi/parent-api.yaml"))
            .path("components")
            .path("schemas");

    static Stream<String> mappedEnums() {
        return Stream.of(
                "DocType",
                "DocumentVersionStatus",
                "ProposalType",
                "ProposalStatus",
                "PageSource",
                "ExtractionKind",
                "RunStatus",
                "MaterialKind",
                "MaterialStatus",
                "CurriculumKind",
                "CurriculumVersionStatus",
                "NodeType",
                "DependencyOrigin",
                "DeadLetterStatus",
                "OnboardingRunStatus",
                "OnboardingStepStatus",
                "ConsentType",
                "AvailabilityKind",
                "EnrollmentStatus",
                "TaskStatus",
                "TaskType",
                "TaskMode",
                "TaskOrigin",
                "ItemType",
                "CheckMode",
                "TaskGenerationStatus",
                "AttemptStatus",
                "EvaluationStatus",
                "EvaluationKind",
                "EvaluationOutcome",
                "NextAction",
                "ScoringMode",
                "ErrorSeverity");
    }

    @ParameterizedTest
    @MethodSource("mappedEnums")
    void yamlValuesEqualJavaConstants(String name) throws Exception {
        List<String> yaml = SCHEMAS.path(name)
                .path("enum")
                .valueStream()
                .map(JsonNode::asString)
                .toList();
        Class<?> type = Class.forName("ua.uateacher.common.domain." + name);
        List<String> java = Arrays.stream(type.getEnumConstants())
                .map(c -> ((Enum<?>) c).name())
                .toList();
        assertThat(yaml).as(name).containsExactlyElementsOf(java);
    }
}
