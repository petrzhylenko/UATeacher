package ua.uateacher.service.mapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;
import ua.uateacher.contract.model.AttemptResponseItem;
import ua.uateacher.contract.model.ParentAttemptResponse;
import ua.uateacher.contract.model.ParentTaskItemResponse;
import ua.uateacher.contract.model.TaskAnswerKey;
import ua.uateacher.contract.model.TaskHistoryEntryResponse;
import ua.uateacher.contract.model.TaskSummaryResponse;
import ua.uateacher.contract.student.model.AttemptSummary;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.ItemResponseView;
import ua.uateacher.contract.student.model.StudentTaskItem;
import ua.uateacher.contract.student.model.TaskCardResponse;
import ua.uateacher.persistence.jpa.entity.AttemptItemResponse;
import ua.uateacher.persistence.jpa.entity.HintEvent;
import ua.uateacher.persistence.jpa.entity.LearningTask;
import ua.uateacher.persistence.jpa.entity.TaskAttempt;
import ua.uateacher.persistence.jpa.entity.TaskItem;
import ua.uateacher.persistence.jpa.entity.TaskStatusHistory;

/** Learning work → API DTOs. Item prompts and keys are read from their stored JSON (prompt schema v1). */
@Mapper
public interface WorkMapper {
    @Mapping(target = "taskId", source = "t.id")
    @Mapping(target = "title", source = "t.titleUk")
    @Mapping(target = "subjectCode", source = "subjectCode")
    @Mapping(target = "itemCount", source = "itemCount")
    TaskSummaryResponse summary(LearningTask t, String subjectCode, int itemCount, boolean overdue);

    @Mapping(target = "taskId", source = "t.id")
    @Mapping(target = "title", source = "t.titleUk")
    @Mapping(target = "itemCount", source = "itemCount")
    TaskCardResponse card(LearningTask t, int itemCount, boolean overdue);

    @Mapping(target = "actorType", expression = "java(h.getActorType().name())")
    @Mapping(target = "reason", expression = "java(h.getReason().name())")
    TaskHistoryEntryResponse history(TaskStatusHistory h);

    List<TaskHistoryEntryResponse> history(List<TaskStatusHistory> h);

    /** What the student sees: prompt only. */
    default StudentTaskItem studentItem(TaskItem i) {
        JsonNode p = i.getPrompt();
        return new StudentTaskItem(
                i.getId(),
                i.getOrdinal(),
                i.getItemType().name(),
                p.path("text").asString(""),
                strings(p.path("options")),
                p.has("blanks") ? p.get("blanks").asInt() : null,
                i.getPoints());
    }

    List<StudentTaskItem> studentItems(List<TaskItem> i);

    /** The parent's view: prompt and answer key (OQ-31). */
    default ParentTaskItemResponse parentItem(TaskItem i) {
        JsonNode p = i.getPrompt();
        JsonNode k = i.getAnswerKey();
        TaskAnswerKey key = Objects.isNull(k)
                ? null
                : new TaskAnswerKey(
                        ints(k.path("correct")),
                        ints(k.path("order")),
                        nested(k.path("blanks")),
                        k.has("value") ? k.get("value").decimalValue() : null,
                        k.has("tolerance") ? k.get("tolerance").decimalValue() : null,
                        k.has("referenceAnswer") ? k.get("referenceAnswer").asString() : null);
        return new ParentTaskItemResponse(
                i.getId(),
                i.getOrdinal(),
                i.getItemType(),
                i.getCheckMode(),
                i.getPoints(),
                p.path("text").asString(""),
                strings(p.path("options")),
                p.has("blanks") ? p.get("blanks").asInt() : null,
                i.getSourceLabel(),
                key,
                i.getVariantNo());
    }

    List<ParentTaskItemResponse> parentItems(List<TaskItem> i);

    @Mapping(target = "attemptId", source = "id")
    AttemptSummary attemptSummary(TaskAttempt a);

    /** A stored response (only the item type's field) as the student API answer; null = unanswered. */
    default ItemAnswer studentAnswer(JsonNode r) {
        JsonNode n = Objects.requireNonNullElse(r, MissingNode.getInstance());
        return new ItemAnswer(
                ints(n.path("selectedOptions")),
                ints(n.path("order")),
                strings(n.path("blanks")),
                n.has("number") ? n.get("number").decimalValue() : null,
                n.has("text") ? n.get("text").asString() : null);
    }

    default ItemResponseView responseView(AttemptItemResponse r) {
        return new ItemResponseView(r.getTaskItemId(), studentAnswer(r.getResponse()), r.getAnsweredAt());
    }

    default ua.uateacher.contract.model.ItemAnswer parentAnswer(JsonNode r) {
        ItemAnswer a = studentAnswer(r);
        return new ua.uateacher.contract.model.ItemAnswer(
                a.selectedOptions(), a.order(), a.blanks(), a.number(), a.text());
    }

    default ParentAttemptResponse parentAttempt(
            TaskAttempt a,
            List<AttemptItemResponse> rs,
            ua.uateacher.contract.model.ParentEvaluationResponse evaluation,
            List<HintEvent> hints) {
        return new ParentAttemptResponse(
                a.getId(),
                a.getAttemptNo(),
                a.getStatus(),
                a.getStartedAt(),
                a.getSubmittedAt(),
                rs.stream()
                        .map(r -> new AttemptResponseItem(
                                r.getTaskItemId(), parentAnswer(r.getResponse()), r.getAnsweredAt()))
                        .toList(),
                evaluation,
                hints.stream()
                        .map(h -> new ua.uateacher.contract.model.HintEntryResponse(
                                h.getTaskItemId(), h.getHintLevel(), h.getContentUk(), h.getRequestedAt()))
                        .toList(),
                a.getVariantNo());
    }

    default ua.uateacher.contract.student.model.HintView hintView(HintEvent h) {
        return new ua.uateacher.contract.student.model.HintView(
                h.getId(), h.getTaskItemId(), h.getHintLevel(), h.getContentUk(), h.getRequestedAt());
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array.isArray()) array.forEach(n -> out.add(n.asString()));
        return out;
    }

    private static List<Integer> ints(JsonNode array) {
        List<Integer> out = new ArrayList<>();
        if (array.isArray()) array.forEach(n -> out.add(n.asInt()));
        return out;
    }

    private static List<List<String>> nested(JsonNode array) {
        List<List<String>> out = new ArrayList<>();
        if (array.isArray()) array.forEach(n -> out.add(strings(n)));
        return out;
    }
}
