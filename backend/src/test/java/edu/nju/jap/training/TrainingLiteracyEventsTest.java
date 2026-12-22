package edu.nju.jap.training;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.teaching.TeachingSchema;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Timestamp;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TrainingLiteracyEventsTest {

    @Test
    @SuppressWarnings("unchecked")
    void paginatesThreeSourceEventsWithoutDuplicatesOrDataLeakage() throws Exception {
        var source = new DriverManagerDataSource(
                "jdbc:h2:mem:literacy_events_p1_test;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var ignored = source.getConnection()) {
            var json = new ObjectMapper();
            var db = new JdbcTemplate(source);

            // Minimal legacy training tables
            db.execute("CREATE TABLE global_document (id BIGINT PRIMARY KEY, title VARCHAR(255), extracted_text CLOB)");
            db.execute("CREATE TABLE training_case_meta (id BIGINT PRIMARY KEY, case_code VARCHAR(64), global_doc_id BIGINT, gold_annotation_id BIGINT)");
            db.execute("CREATE TABLE relation_type (id BIGINT PRIMARY KEY, code VARCHAR(16))");
            db.execute("CREATE TABLE relation (id BIGINT PRIMARY KEY, annotation_id BIGINT, relation_type_id BIGINT)");
            db.execute("CREATE TABLE training_attempt (" +
                    "id BIGINT PRIMARY KEY, user_id BIGINT, case_code VARCHAR(64), attempt_no INT, training_mode VARCHAR(32), " +
                    "total_score INT, element_score INT, relation_score INT, structure_score INT, " +
                    "student_payload_json CLOB, diff_report_json CLOB, submitted_at TIMESTAMP)");

            // Teaching + practice_attempt schema
            var schema = new TeachingSchema(source, mock(TrainingService.class), json);
            schema.run(null);

            db.update("INSERT INTO global_document VALUES (1, '劳务合同纠纷案', '绝密全文不应出现在摘要中')");
            db.update("INSERT INTO training_case_meta VALUES (1, 'CASE-01', 1, 900)");
            db.update("INSERT INTO relation_type VALUES (1, 'S'), (2, 'A')");

            long baseMs = Timestamp.valueOf("2026-11-01 10:00:00").getTime();

            // 1. 10 built-in training attempts for user 2 (with identical timestamps to test cursor tie-breaking)
            for (int i = 1; i <= 10; i++) {
                long ts = (i <= 3) ? baseMs : baseMs + i * 60_000L;
                db.update(
                        "INSERT INTO training_attempt VALUES (?, 2, 'CASE-01', ?, 'ELEMENT_QUIZ', ?, ?, 0, 0, ?, ?, ?)",
                        i, i, 60 + i, 60 + i,
                        "{\"propositions\":[],\"relations\":[]}",
                        "{}",
                        new Timestamp(ts)
                );
            }
            // Other user's training attempt (must NOT appear)
            db.update(
                    "INSERT INTO training_attempt VALUES (999, 3, 'CASE-01', 1, 'FULL_GRAPH', 99, 99, 99, 99, '{}', '{}', ?)",
                    new Timestamp(baseMs + 999_000L)
            );

            // 2. Classroom teaching submissions (8 total, including legacy NULL assignment_case_id & attack evidence)
            String snapPlain = json.writeValueAsString(Map.of(
                    "title", "租赁押金案",
                    "body", "不应泄露的正文内容",
                    "standard", Map.of("propositions", List.of(), "relations", List.of(Map.of("type", "S")))
            ));
            String snapAttack = json.writeValueAsString(Map.of(
                    "title", "抗辩驳斥案",
                    "body", "被告辩称不应承担责任",
                    "standard", Map.of("propositions", List.of(), "relations", List.of(Map.of("type", "A")))
            ));
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code,archived) VALUES(1,'一班',1,'C001',0)");
            db.update("INSERT INTO teaching_assignment(id,owner_id,class_id,material_id,title,mode,allow_retry,snapshot_json) VALUES(10,1,1,100,'民法实训','FULL_GRAPH',1,?)", snapPlain);
            db.update("INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json) VALUES(50,10,100,0,?)", snapPlain);
            db.update("INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json) VALUES(51,10,101,1,?)", snapAttack);

            db.update("INSERT INTO teaching_submission(id,assignment_id,assignment_case_id,user_id,version,request_key,answer_json,report_json,total_score,segment_score,label_score,relation_score,submitted_at) VALUES(1,10,NULL,2,1,'rk-1','{}','{}',75,70,80,75,?)",
                    new Timestamp(baseMs + 20 * 60_000L));
            db.update("INSERT INTO teaching_submission(id,assignment_id,assignment_case_id,user_id,version,request_key,answer_json,report_json,total_score,segment_score,label_score,relation_score,submitted_at) VALUES(2,10,51,2,1,'rk-2',?,'{}',88,85,90,89,?)",
                    "{\"relations\":[{\"type\":\"A\",\"members\":[\"P1\",\"P2\"]}]}",
                    new Timestamp(baseMs + 21 * 60_000L));
            for (int i = 3; i <= 8; i++) {
                db.update("INSERT INTO teaching_submission(id,assignment_id,assignment_case_id,user_id,version,request_key,answer_json,report_json,total_score,segment_score,label_score,relation_score,submitted_at) VALUES(?,10,50,2,?,?,'{}','{}',80,80,80,80,?)",
                        i, i, "rk-" + i, new Timestamp(baseMs + (20 + i) * 60_000L));
            }
            // Other user's teaching submission (must NOT appear)
            db.update("INSERT INTO teaching_submission(id,assignment_id,assignment_case_id,user_id,version,request_key,answer_json,report_json,total_score,segment_score,label_score,relation_score,submitted_at) VALUES(888,10,50,3,1,'rk-888','{}','{}',100,100,100,100,?)",
                    new Timestamp(baseMs + 50 * 60_000L));

            // 3. Self-practice attempts on custom materials (practice_attempt, 3 for user 2 + 1 for user 3)
            db.update("INSERT INTO teaching_material(id,owner_id,seed_code,title,body,tags_json,standard_json,published) VALUES(200,1,'','自定义买卖合同案','秘密正文','[]','{}',1)");
            db.update("INSERT INTO practice_attempt(id,user_id,material_id,mode,title,version,body,standard_json,answer_json,report_json,total_score,label_score,relation_score,segment_score,submitted_at) VALUES(1,2,200,'LABEL','自定义买卖合同案',1,'秘密正文','{}','{}','{}',82,82,0,0,?)",
                    new Timestamp(baseMs + 30 * 60_000L));
            db.update("INSERT INTO practice_attempt(id,user_id,material_id,mode,title,version,body,standard_json,answer_json,report_json,total_score,label_score,relation_score,segment_score,submitted_at) VALUES(2,2,200,'FULL_GRAPH','自定义买卖合同案',1,'秘密正文',?,'{}','{}',91,92,88,93,?)",
                    "{\"relations\":[{\"type\":\"A\",\"members\":[\"P1\",\"P2\"]}]}",
                    new Timestamp(baseMs + 31 * 60_000L));
            db.update("INSERT INTO practice_attempt(id,user_id,material_id,mode,title,version,body,standard_json,answer_json,report_json,total_score,label_score,relation_score,segment_score,submitted_at) VALUES(3,2,200,'RELATION_PUZZLE','自定义买卖合同案',1,'秘密正文','{}','{}','{}',76,0,76,0,?)",
                    new Timestamp(baseMs)); // exact tie with training attempts 1..3
            // Other user's practice attempt (must NOT appear)
            db.update("INSERT INTO practice_attempt(id,user_id,material_id,mode,title,version,body,standard_json,answer_json,report_json,total_score,label_score,relation_score,segment_score,submitted_at) VALUES(777,3,200,'FULL_GRAPH','他人练习',1,'秘密','{}','{}','{}',100,100,100,100,?)",
                    new Timestamp(baseMs + 60 * 60_000L));

            var service = new TrainingService(source, json);
            var student = new User(2, "stu1", "", "学生甲", "user", false, "active");

            // Total expected = 10 + 8 + 3 = 21 events
            List<Map<String, Object>> collected = new ArrayList<>();
            Set<String> seenIds = new HashSet<>();
            String cursor = null;
            int pages = 0;
            do {
                Map<String, Object> res = service.getLiteracyEvents(student, 6, cursor);
                assertEquals(21, ((Number) res.get("totalCount")).intValue());
                Map<String, String> sources = (Map<String, String>) res.get("sources");
                assertEquals("ok", sources.get("training"));
                assertEquals("ok", sources.get("teaching"));
                assertEquals("ok", sources.get("practice"));

                List<Map<String, Object>> batch = (List<Map<String, Object>>) res.get("events");
                for (Map<String, Object> ev : batch) {
                    String eid = String.valueOf(ev.get("eventId"));
                    assertTrue(seenIds.add(eid), "Duplicate event across cursor pages: " + eid);
                    assertFalse(ev.containsKey("body"));
                    assertFalse(ev.containsKey("extracted_text"));
                    assertFalse(ev.containsKey("standard"));
                    assertFalse(ev.containsKey("standard_json"));
                    assertFalse(ev.containsKey("answer_json"));
                    assertNotEquals("TRAINING:999", eid);
                    assertNotEquals("TEACHING:888", eid);
                    assertNotEquals("PRACTICE:777", eid);
                    collected.add(ev);
                }
                cursor = (String) res.get("nextCursor");
                pages++;
                assertTrue(pages <= 6, "Pagination should terminate cleanly");
            } while (cursor != null);

            assertEquals(21, collected.size());

            // Verify legacy null assignment_case_id resolution
            Map<String, Object> legacyEv = collected.stream()
                    .filter(e -> "TEACHING:1".equals(e.get("eventId")))
                    .findFirst().orElseThrow();
            assertNull(legacyEv.get("assignmentCaseId"));
            assertEquals(50L, ((Number) legacyEv.get("effectiveAssignmentCaseId")).longValue());

            // Verify attack evidence detection in both TEACHING and PRACTICE
            Map<String, Object> teachingAttack = collected.stream()
                    .filter(e -> "TEACHING:2".equals(e.get("eventId")))
                    .findFirst().orElseThrow();
            assertTrue(((List<String>) teachingAttack.get("dimensions")).contains("evaluation"));

            Map<String, Object> practiceAttack = collected.stream()
                    .filter(e -> "PRACTICE:2".equals(e.get("eventId")))
                    .findFirst().orElseThrow();
            assertEquals("PRACTICE", practiceAttack.get("source"));
            assertEquals(200L, ((Number) practiceAttack.get("materialId")).longValue());
            assertEquals(92, ((Number) practiceAttack.get("elementScore")).intValue());
            assertEquals(88, ((Number) practiceAttack.get("relationScore")).intValue());
            assertEquals(93, ((Number) practiceAttack.get("structureScore")).intValue());
            assertTrue(((List<String>) practiceAttack.get("dimensions")).contains("evaluation"));

            // Verify descending timestamp invariant
            for (int i = 1; i < collected.size(); i++) {
                long prevMs = ((Number) collected.get(i - 1).get("submittedAtMs")).longValue();
                long curMs = ((Number) collected.get(i).get("submittedAtMs")).longValue();
                assertTrue(prevMs >= curMs, "Events must be ordered newest-first");
            }
        }
    }
}
