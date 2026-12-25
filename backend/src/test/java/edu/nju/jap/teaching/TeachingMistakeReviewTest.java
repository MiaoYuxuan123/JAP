package edu.nju.jap.teaching;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.training.TrainingService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TeachingMistakeReviewTest {
    @Test
    void reviewCenterReturnsCaseContextsAndPersistsIndependentReviewProgress() throws Exception {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:teaching_mistake_review;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var ignored = source.getConnection()) {
            var json = new ObjectMapper();
            var schema = new TeachingSchema(source, mock(TrainingService.class), json);
            schema.run(null);

            var db = new JdbcTemplate(source);
            var store = new TeachingStore(db, json);
            var classes = new TeachingClassService(store);
            var assignments = new TeachingAssignmentService(store, classes, null, mock(edu.nju.jap.service.MessageService.class), null);

            String body = "本案中，崔某熙与七某传媒公司签订了《合作协议》。据此，本院认定双方之间存在劳动关系。";
            String snap = json.writeValueAsString(Map.of(
                "title", "劳动关系认定案",
                "body", body,
                "standard", Map.of(
                    "propositions", List.of(
                        Map.of("propId", "P1", "startPos", 0, "endPos", 24, "text", body.substring(0, 24), "tag", "SF"),
                        Map.of("propId", "P2", "startPos", 24, "endPos", body.length(), "text", body.substring(24), "tag", "SM")
                    ),
                    "relations", List.of(
                        Map.of("relId", "R1", "type", "S", "members", List.of("P1", "P2"))
                    )
                )
            ));
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code) VALUES(1,'法学一班',1,'LAW001')");
            db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(1,2)");
            db.update("INSERT INTO teaching_assignment(id,owner_id,class_id,material_id,title,mode,allow_retry,snapshot_json) VALUES(10,1,1,100,'劳动法实训','FULL_GRAPH',1,?)", snap);
            db.update("INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json) VALUES(50,10,100,0,?)", snap);
            db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(10,2)");

            var student = new User(2, "stu1", "", "学生甲", "user", false, "active");
            var outsider = new User(3, "stu2", "", "学生乙", "user", false, "active");

            // Submit an answer with one wrong tag (P2 -> SF instead of SM) and missing R1
            var sub = assignments.submit(student, 10, Map.of(
                "requestKey", "req-review-1",
                "assignmentCaseId", 50,
                "answer", Map.of(
                    "propositions", List.of(
                        Map.of("propId", "P1", "startPos", 0, "endPos", 24, "text", body.substring(0, 24), "tag", "SF"),
                        Map.of("propId", "P2", "startPos", 24, "endPos", body.length(), "text", body.substring(24), "tag", "SF")
                    ),
                    "relations", List.of()
                )
            ));
            int originalScore = ((Number) sub.get("totalScore")).intValue();

            var center = assignments.reviewCenter(student);
            @SuppressWarnings("unchecked")
            var cases = (List<Map<String, Object>>) center.get("cases");
            assertEquals(1, cases.size());
            assertEquals("劳动关系认定案", cases.get(0).get("caseTitle"));
            assertEquals(sub.get("id"), cases.get(0).get("latestSubmissionId"));
            assertEquals(body, cases.get(0).get("body"));

            // Record one failed review then one passed review
            var failRes = assignments.recordMistakeReview(student, Map.of(
                "assignmentId", 10,
                "assignmentCaseId", 50,
                "diagnosticKey", "LABEL-P2",
                "topic", "label",
                "passed", false
            ));
            assertEquals(1L, failRes.get("attemptCount"));
            assertEquals(0L, failRes.get("passCount"));
            assertEquals(false, failRes.get("lastPassed"));

            var passRes = assignments.recordMistakeReview(student, Map.of(
                "assignmentId", 10,
                "assignmentCaseId", 50,
                "diagnosticKey", "LABEL-P2",
                "topic", "label",
                "passed", true
            ));
            assertEquals(2L, passRes.get("attemptCount"));
            assertEquals(1L, passRes.get("passCount"));
            assertEquals(true, passRes.get("lastPassed"));

            // Formal submission score remains completely untouched
            int afterScore = db.queryForObject("SELECT total_score FROM teaching_submission WHERE id=?", Integer.class, sub.get("id"));
            assertEquals(originalScore, afterScore);

            // Review map returned by reviewCenter reflects saved state bound to submission 1
            var centerAfter = assignments.reviewCenter(student);
            @SuppressWarnings("unchecked")
            var reviews = (Map<String, Map<String, Object>>) centerAfter.get("reviews");
            assertTrue(reviews.containsKey("10:50:LABEL-P2"));
            assertEquals(true, reviews.get("10:50:LABEL-P2").get("lastPassed"));
            assertEquals(((Number) sub.get("id")).longValue(), ((Number) reviews.get("10:50:LABEL-P2").get("submissionId")).longValue());

            // Resubmitting with the SAME mistake resets lastPassed so the student must review again
            var sub2 = assignments.submit(student, 10, Map.of(
                "requestKey", "req-review-2",
                "assignmentCaseId", 50,
                "answer", Map.of(
                    "propositions", List.of(
                        Map.of("propId", "P1", "startPos", 0, "endPos", 24, "text", body.substring(0, 24), "tag", "SF"),
                        Map.of("propId", "P2", "startPos", 24, "endPos", body.length(), "text", body.substring(24), "tag", "SF")
                    ),
                    "relations", List.of()
                )
            ));
            assertNotEquals(sub.get("id"), sub2.get("id"));
            var centerAfterRepeat = assignments.reviewCenter(student);
            @SuppressWarnings("unchecked")
            var reviewsAfterRepeat = (Map<String, Map<String, Object>>) centerAfterRepeat.get("reviews");
            assertEquals(false, reviewsAfterRepeat.get("10:50:LABEL-P2").get("lastPassed"));
            assertEquals(2L, reviewsAfterRepeat.get("10:50:LABEL-P2").get("attemptCount"));
            assertEquals(1L, reviewsAfterRepeat.get("10:50:LABEL-P2").get("passCount"));

            // Unauthorized student cannot record review for unassigned task
            assertThrows(ResponseStatusException.class, () -> assignments.recordMistakeReview(outsider, Map.of(
                "assignmentId", 10,
                "assignmentCaseId", 50,
                "diagnosticKey", "LABEL-P2",
                "topic", "label",
                "passed", true
            )));
        }
    }
}
