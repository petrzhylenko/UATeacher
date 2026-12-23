package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CandidatesTest {
    static final JsonMapper JSON = JsonMapper.shared();
    final Pages pages = new Pages(Map.of(
            1, "Розділ 1. Читання\n[3 МОВ 2.1] читає вголос правильно і виразно",
            2, "[3 МОВ 2.2] розуміє прочитаний текст і відповідає на запитання до нього",
            3, "§4. Іменник\nЗапам'ятай! Іменник означає предмет.\n12. Випиши іменники з тексту.",
            4, "13. Склади речення з іменниками.\n§5. Прикметник\nЗапам'ятай! Прикметник означає ознаку предмета."));

    @Test
    void programCandidatesVerifyQuotesGradesAndDuplicates() {
        var out = new ProgramCandidates(pages, 3, 3).from(JSON.readTree("""
                {"outcomes":[
                  {"code":"3 МОВ 2.1","nodePath":["Читання"],"outcomeText":"читає вголос правильно і виразно","grade":3,"sourcePage":1,"sourceQuote":"читає вголос правильно","issues":[],"confidence":0.9},
                  {"code":"3 МОВ 2.1","nodePath":["Читання"],"outcomeText":"Читає  вголос правильно і виразно","grade":4,"sourcePage":9,"sourceQuote":"вигадана цитата","issues":[],"confidence":0.8},
                  {"code":"","nodePath":[],"outcomeText":"   ","grade":3,"sourcePage":1,"sourceQuote":"","issues":[],"confidence":0.5}]}
                """), List.of(1, 2), UUID.randomUUID());
        assertThat(out).hasSize(2);
        assertThat(out.get(0).quoteVerified()).isTrue();
        assertThat(out.get(0).issues()).isEmpty();
        assertThat(out.get(1).issues())
                .contains("PAGE_OUT_OF_CHUNK", "QUOTE_NOT_FOUND", "AMBIGUOUS_GRADE", "DUPLICATE");
        assertThat(out.get(1).payload().get("grade"))
                .as("single-grade program fixes the grade")
                .isEqualTo(3);
        assertThat(out.get(1).sourcePage()).isEqualTo(1);
    }

    /** A program code covers several outcomes: only the same text for the same grade is a duplicate (UATCHR-0042). */
    @Test
    void outcomesSharingAProgramCodeAreNotDuplicates() {
        var out = new ProgramCandidates(pages, 3, 4).from(JSON.readTree("""
                {"outcomes":[
                  {"code":"3 МОВ 2.1","outcomeText":"читає вголос правильно і виразно","grade":3,"sourcePage":1,"sourceQuote":"читає вголос правильно","confidence":0.9},
                  {"code":"3 МОВ 2.1","outcomeText":"розуміє прочитаний текст і відповідає на запитання до нього","grade":3,"sourcePage":2,"sourceQuote":"розуміє прочитаний текст","confidence":0.9},
                  {"code":"","outcomeText":"читає вголос правильно і виразно","grade":4,"sourcePage":1,"sourceQuote":"читає вголос правильно","confidence":0.9},
                  {"code":"3 МОВ 2.2","outcomeText":"читає вголос, правильно і виразно.","grade":3,"sourcePage":1,"sourceQuote":"читає вголос правильно","confidence":0.9}]}
                """), List.of(1, 2), UUID.randomUUID());
        assertThat(out)
                .extracting(Candidate::issues)
                .as("shared code, other text / same text, other grade / same text, other code")
                .containsExactly(List.of(), List.of(), List.of(), List.of("DUPLICATE"));
    }

    /** A chunk that starts inside a section keeps that section (UATCHR-0043). */
    @Test
    void outcomesWithoutHeadingsInheritTheSectionInForce() {
        var checker = new ProgramCandidates(pages, 3, 3);
        assertThat(checker.currentPath()).isEmpty();
        var first = checker.from(JSON.readTree("""
                {"outcomes":[
                  {"code":"","nodePath":[],"outcomeText":"читає вголос правильно і виразно","grade":3,"sourcePage":1,"sourceQuote":"читає вголос","confidence":0.9},
                  {"code":"3 МОВ 2.1","nodePath":["3 клас","Читання"],"outcomeText":"читає вголос правильно","grade":3,"sourcePage":1,"sourceQuote":"читає вголос","confidence":0.9}]}
                """), List.of(1), UUID.randomUUID());
        assertThat(first.getFirst().payload().get("nodePath"))
                .as("nothing to inherit before the first heading")
                .isEqualTo(List.of());
        assertThat(checker.currentPath()).containsExactly("3 клас", "Читання");
        var next = checker.from(JSON.readTree("""
                {"outcomes":[
                  {"code":"3 МОВ 2.2","nodePath":[],"outcomeText":"розуміє прочитаний текст","grade":3,"sourcePage":2,"sourceQuote":"розуміє прочитаний текст","confidence":0.9},
                  {"code":"3 МОВ 3.1","nodePath":["3 клас","Письмо"],"outcomeText":"відповідає на запитання до нього","grade":3,"sourcePage":2,"sourceQuote":"відповідає на запитання","confidence":0.9}]}
                """), List.of(2), UUID.randomUUID());
        assertThat(next.get(0).payload().get("nodePath")).isEqualTo(List.of("3 клас", "Читання"));
        assertThat(next.get(0).issues()).containsExactly("SECTION_INHERITED");
        assertThat(next.get(1).issues()).isEmpty();
        assertThat(checker.currentPath()).containsExactly("3 клас", "Письмо");
    }

    @Test
    void textbookLessonsAreMergedAcrossChunksAndRefsMapped() {
        UUID c1 = UUID.randomUUID();
        var merger = new TextbookCandidates();
        merger.add(JSON.readTree("""
                {"lessons":[{"title":"Іменник","label":"§4","firstPage":3,"lastPage":3,
                  "materials":[{"kind":"THEORY","label":"","page":3,"summaryUk":"s","quote":"Іменник означає предмет"},
                               {"kind":"EXERCISE","label":"12","page":3,"summaryUk":"s","quote":"Випиши іменники з тексту"}],
                  "competencyRefs":["C1"],"issues":["CONTINUES_AFTER"],"confidence":0.9}]}
                """), List.of(3), null);
        merger.add(JSON.readTree("""
                {"lessons":[{"title":"Іменник","label":"§4","firstPage":4,"lastPage":4,
                  "materials":[{"kind":"EXERCISE","label":"13","page":4,"summaryUk":"s","quote":"Склади речення з іменниками"}],
                  "competencyRefs":["C1","C7"],"issues":["STARTS_BEFORE"],"confidence":0.7},
                 {"title":"Прикметник","label":"§5","firstPage":4,"lastPage":4,
                  "materials":[{"kind":"THEORY","label":"","page":4,"summaryUk":"s","quote":"не з цієї сторінки"}],
                  "competencyRefs":[],"issues":[],"confidence":0.95}]}
                """), List.of(4), null);
        var out = merger.candidates(pages, Map.of("C1", c1), 3);
        assertThat(out).hasSize(2);
        var lesson = out.getFirst();
        assertThat(lesson.payload()).containsEntry("firstPage", 3).containsEntry("lastPage", 4);
        assertThat((List<?>) lesson.payload().get("materials")).hasSize(3);
        assertThat(lesson.payload().get("competencyIds")).isEqualTo(List.of(c1.toString()));
        assertThat(lesson.issues()).containsExactly("UNKNOWN_REF");
        assertThat(lesson.confidence()).isEqualTo(0.7);
        assertThat(out.get(1).quoteVerified()).isFalse();
        assertThat(out.get(1).issues()).contains("QUOTE_NOT_FOUND");
    }

    @Test
    void aLessonKeepsAtMostThreeLinksPreferringThoseItsPartsAgreeOn() {
        Map<String, UUID> refs = new java.util.HashMap<>();
        for (int i = 1; i <= 5; i++) refs.put("C" + i, UUID.randomUUID());
        var merger = new TextbookCandidates();
        merger.add(JSON.readTree("""
                {"lessons":[{"title":"Іменник","label":"§4","firstPage":3,"lastPage":3,"materials":[],
                  "competencyRefs":["C1","C2","C3","C4"],"issues":["CONTINUES_AFTER"],"confidence":0.9}]}
                """), List.of(3), null);
        merger.add(JSON.readTree("""
                {"lessons":[{"title":"Іменник","label":"§4","firstPage":4,"lastPage":4,"materials":[],
                  "competencyRefs":["C3","C2"],"issues":["STARTS_BEFORE"],"confidence":0.9},
                 {"title":"Прикметник","label":"§5","firstPage":4,"lastPage":4,"materials":[],
                  "competencyRefs":["C5","C4","C3","C2","C1"],"issues":[],"confidence":0.9}]}
                """), List.of(4), null);
        var out = merger.candidates(pages, refs, 3);
        // both parts named C2 and C3; then the first part's order
        assertThat(out.getFirst().payload().get("competencyRefs")).isEqualTo(List.of("C2", "C3", "C1"));
        // one part: the model's order, the main outcome first
        assertThat(out.get(1).payload().get("competencyRefs")).isEqualTo(List.of("C5", "C4", "C3"));
        assertThat((List<?>) out.get(1).payload().get("competencyIds")).hasSize(3);
    }

    @Test
    void slicerCutsMaterialsBetweenQuotesKeepingNumbers() {
        Pages.Range range = pages.range(3, 4);
        var pieces = MaterialSlicer.slice(
                range,
                List.of(3, 3, 4, 4),
                List.of("Іменник означає предмет", "Випиши іменники", "Склади речення", "немає такої цитати"));
        assertThat(pieces.get(0).text()).isEqualTo("Іменник означає предмет.");
        assertThat(pieces.get(1).text()).isEqualTo("12. Випиши іменники з тексту.");
        assertThat(pieces.get(2).text()).startsWith("13. Склади речення з іменниками.");
        assertThat(pieces.get(3).text()).as("unmatched quote → its page").startsWith("13. Склади речення");
    }
}
