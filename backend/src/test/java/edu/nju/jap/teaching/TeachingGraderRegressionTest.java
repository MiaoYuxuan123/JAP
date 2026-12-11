package edu.nju.jap.teaching;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TeachingGraderRegressionTest {

    private Map<String, Object> prop(String id, int start, int end, String text, String tag) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("propId", id);
        m.put("startPos", start);
        m.put("endPos", end);
        m.put("text", text);
        m.put("tag", tag);
        return m;
    }

    private Map<String, Object> rel(String id, String type, List<String> members) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("relId", id);
        m.put("type", type);
        m.put("members", members);
        return m;
    }

    @Test
    @SuppressWarnings("unchecked")
    void relationModeTreatsWrongArityGuessAsIncorrectInsteadOf400() {
        String body = "事实一发生。事实二发生。事实三发生。结论成立。";
        List<Map<String, Object>> props = List.of(
            prop("P1", 0, 5, "事实一发生", "SF"),
            prop("P2", 6, 11, "事实二发生", "SF"),
            prop("P3", 12, 17, "事实三发生", "SF"),
            prop("P4", 18, 22, "结论成立", "SM")
        );
        Map<String, Object> standard = Map.of(
            "propositions", props,
            "relations", List.of(
                rel("R1", "J", List.of("P1", "P2", "P3")),
                rel("R2", "S", List.of("R1", "P4"))
            )
        );

        for (String wrongType : List.of("S", "A", "M")) {
            Map<String, Object> answer = Map.of(
                "propositions", props,
                "relations", List.of(
                    rel("R1", wrongType, List.of("P1", "P2", "P3")),
                    rel("R2", "S", List.of("R1", "P4"))
                )
            );
            Map<String, Object> report = assertDoesNotThrow(() -> TeachingGrader.grade("RELATION", body, standard, answer));
            assertEquals(50, report.get("totalScore"));
            List<Map<String, Object>> issues = (List<Map<String, Object>>) report.get("issues");
            assertEquals(1, issues.size());
            assertEquals("REL-R1", issues.get(0).get("key"));
            assertTrue(String.valueOf(issues.get(0).get("studentAnswer")).startsWith(wrongType));
        }
    }

    @Test
    void validateStandardAcceptsMutablePropositionsAndNestedRelations() {
        String body = "原告主张违约。被告未按期付款。民法典第五百七十七条规定违约担责。";
        List<Map<String, Object>> props = new ArrayList<>();
        props.add(prop("P1", 0, 6, "", "SF"));
        props.add(prop("P2", 7, 14, "", "SF"));
        props.add(prop("P3", 15, 31, "", "GM-L"));
        List<Map<String, Object>> rels = List.of(
            rel("R1", "J", List.of("P1", "P2")),
            rel("R2", "M", List.of("R1", "P3"))
        );
        Map<String, Object> standard = new LinkedHashMap<>();
        standard.put("propositions", props);
        standard.put("relations", rels);

        assertDoesNotThrow(() -> TeachingGrader.validateStandard(body, standard));
        assertEquals("原告主张违约", props.get(0).get("text"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void fullGraphWithNoStandardRelationsScoresApplicableDimensions() {
        String body = "原告主张违约。民法典规定违约担责。";
        List<Map<String, Object>> props = List.of(
            prop("P1", 0, 6, "原告主张违约", "SF"),
            prop("P2", 7, 16, "民法典规定违约担责", "GM")
        );
        Map<String, Object> standard = Map.of("propositions", props, "relations", List.of());

        Map<String, Object> perfectAnswer = Map.of("propositions", props, "relations", List.of());
        Map<String, Object> perfectReport = TeachingGrader.grade("FULL_GRAPH", body, standard, perfectAnswer);
        assertEquals(100, perfectReport.get("totalScore"));
        assertTrue(((List<?>) perfectReport.get("issues")).isEmpty());

        Map<String, Object> extraRelAnswer = Map.of(
            "propositions", props,
            "relations", List.of(rel("R1", "S", List.of("P1", "P2")))
        );
        Map<String, Object> extraReport = TeachingGrader.grade("FULL_GRAPH", body, standard, extraRelAnswer);
        assertEquals(60, extraReport.get("totalScore"));
        assertEquals(1, ((List<?>) extraReport.get("issues")).size());

        Map<String, Object> labelReport = TeachingGrader.grade("LABEL", body, standard, perfectAnswer);
        assertEquals(100, labelReport.get("totalScore"));
        assertEquals(0, labelReport.get("relationScore"));
    }
}
