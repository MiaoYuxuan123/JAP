package edu.nju.jap.teaching;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.training.TrainingService;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import org.springframework.core.env.Environment;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TeachingSchemaMigrationTest {
    @Test
    void upgradesLegacyH2ForDashboardAndMultiCaseRecords() throws Exception {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:teaching_migration;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");

        try (var connection = source.getConnection()) {
            var db = new JdbcTemplate(source);
            db.execute("""
                CREATE TABLE teaching_draft (
                    assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL, answer_json LONGTEXT NOT NULL,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(assignment_id,user_id)
                )
                """);
            db.execute("""
                CREATE TABLE teaching_submission (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY, assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
                    request_key VARCHAR(64) NOT NULL, version INT NOT NULL, answer_json LONGTEXT NOT NULL,
                    report_json LONGTEXT NOT NULL, total_score INT NOT NULL, segment_score INT NOT NULL,
                    label_score INT NOT NULL, relation_score INT NOT NULL, teacher_comment LONGTEXT,
                    submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE(assignment_id,user_id,request_key), UNIQUE(assignment_id,user_id,version)
                )
                """);
            db.execute("""
                CREATE TABLE teaching_mistake (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY, assignment_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
                    question_key VARCHAR(96) NOT NULL, detail_json LONGTEXT NOT NULL,
                    mastered INT NOT NULL DEFAULT 0, updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE(assignment_id,user_id,question_key)
                )
                """);
            new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql")).execute(source);
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code) VALUES(1,'Class',1,'CLASS')");
            db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(1,3)");
            db.update("""
                INSERT INTO teaching_assignment(id,owner_id,class_id,material_id,title,mode,allow_retry,snapshot_json)
                VALUES(10,1,1,20,'Legacy task','SEGMENTATION',1,'{"title":"Original case"}')
                """);
            db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(10,3)");
            db.update("INSERT INTO teaching_draft(assignment_id,user_id,answer_json) VALUES(10,3,'{}')");
            db.update("""
                INSERT INTO teaching_submission(assignment_id,user_id,request_key,version,answer_json,report_json,
                    total_score,segment_score,label_score,relation_score)
                VALUES(10,3,'request',1,'{}','{}',85,85,0,0)
                """);
            db.update("""
                INSERT INTO teaching_mistake(assignment_id,user_id,question_key,detail_json)
                VALUES(10,3,'P1','{}')
                """);

            var json = new ObjectMapper();
            var schema = new TeachingSchema(source, mock(TrainingService.class), json);
            schema.run(null);

            long originalCase = db.queryForObject(
                "SELECT id FROM teaching_assignment_case WHERE assignment_id=10 AND material_id=20", Long.class);
            assertEquals(originalCase, db.queryForObject("SELECT assignment_case_id FROM teaching_submission", Long.class));
            assertEquals(originalCase, db.queryForObject("SELECT assignment_case_id FROM teaching_draft", Long.class));
            assertEquals(originalCase, db.queryForObject("SELECT assignment_case_id FROM teaching_mistake", Long.class));

            var store = new TeachingStore(db, json);
            var classes = new TeachingClassService(store);
            var dashboard = new TeachingDashboard(store, new TeachingAssignmentService(store, classes, null, null), classes);
            var student = new User(3, "student", "", "Student", "user", false, "active");
            assertEquals(1, dashboard.get(student).get("learnedCases"));

            db.update("""
                INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json)
                VALUES(100,10,21,1,'{}')
                """);
            db.update("INSERT INTO teaching_draft(assignment_id,user_id,assignment_case_id,answer_json) VALUES(10,3,100,'{}')");
            db.update("""
                INSERT INTO teaching_submission(assignment_id,user_id,assignment_case_id,request_key,version,
                    answer_json,report_json,total_score,segment_score,label_score,relation_score)
                VALUES(10,3,100,'request',1,'{}','{}',90,90,0,0)
                """);
            db.update("""
                INSERT INTO teaching_mistake(assignment_id,user_id,assignment_case_id,question_key,detail_json)
                VALUES(10,3,100,'P1','{}')
                """);
            schema.run(null);

            assertEquals(2, dashboard.get(student).get("learnedCases"));
            assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM teaching_draft", Integer.class));
            assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM teaching_mistake", Integer.class));
        }
    }

    @Test
    void legacySubmissionRetryAllocatesNextVersionAndMigrationResolvesExistingVersionConflicts() throws Exception {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:teaching_legacy_retry;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var connection = source.getConnection()) {
            var db = new JdbcTemplate(source);
            db.execute("""
                CREATE TABLE sys_user (
                    id BIGINT PRIMARY KEY, username VARCHAR(64), real_name VARCHAR(64),
                    role VARCHAR(32), can_create_task INT DEFAULT 0, is_deleted INT DEFAULT 0
                )
                """);
            new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql")).execute(source);
            db.update("INSERT INTO sys_user(id,username,real_name,role,can_create_task,is_deleted) VALUES(1,'teacher','Teacher','user',1,0)");
            db.update("INSERT INTO sys_user(id,username,real_name,role,can_create_task,is_deleted) VALUES(3,'stu1','Student1','user',0,0)");
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code) VALUES(1,'ClassA',1,'CLASSA')");
            db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(1,3)");

            String body = "原告主张被告返还借款一万元。";
            String snap = """
                {"id":20,"title":"民间借贷案","body":"原告主张被告返还借款一万元。","tags":["借贷"],
                 "standard":{"propositions":[{"propId":"P1","text":"原告主张被告返还借款一万元。","startPos":0,"endPos":14,"tag":"FACT"}],"relations":[]}}
                """;
            db.update("INSERT INTO teaching_assignment(id,owner_id,class_id,material_id,title,mode,allow_retry,snapshot_json) VALUES(10,1,1,20,'Legacy Retry','LABEL',1,?)", snap);
            db.update("INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json) VALUES(50,10,20,0,?)", snap);
            db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(10,3)");
            db.update("""
                INSERT INTO teaching_submission(assignment_id,assignment_case_id,user_id,request_key,version,answer_json,report_json,
                    total_score,segment_score,label_score,relation_score)
                VALUES(10,NULL,3,'req-v1',1,'{}','{}',60,0,60,0)
                """);

            var json = new ObjectMapper();
            var store = new TeachingStore(db, json);
            var classes = new TeachingClassService(store);
            var assignments = new TeachingAssignmentService(store, classes, null, null);
            var teacher = new User(1, "teacher", "", "Teacher", "user", true, "active");
            var student = new User(3, "stu1", "", "Student1", "user", false, "active");

            var retried = assignments.submitCase(student, 10, 50, Map.of(
                "requestKey", "req-v2",
                "propositions", List.of(Map.of("propId", "P1", "text", body, "startPos", 0, "endPos", 14, "tag", "FACT")),
                "relations", List.of()
            ));
            assertEquals(2, ((Number) retried.get("version")).intValue());
            @SuppressWarnings("unchecked")
            var roster = (List<Map<String, Object>>) assignments.detail(teacher, 10).get("roster");
            assertEquals(1, roster.size());
            assertEquals(2, ((Number) roster.get(0).get("version")).intValue());

            // Simulate pre-existing conflicting versions & duplicate request_key before startup migration
            db.update("INSERT INTO sys_user(id,username,real_name,role,can_create_task,is_deleted) VALUES(4,'stu2','Student2','user',0,0)");
            db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(10,4)");
            db.update("""
                INSERT INTO teaching_submission(assignment_id,assignment_case_id,user_id,request_key,version,answer_json,report_json,
                    total_score,segment_score,label_score,relation_score)
                VALUES(10,NULL,4,'dup-key',1,'{}','{}',50,0,50,0)
                """);
            db.update("""
                INSERT INTO teaching_submission(assignment_id,assignment_case_id,user_id,request_key,version,answer_json,report_json,
                    total_score,segment_score,label_score,relation_score)
                VALUES(10,50,4,'dup-key',1,'{}','{}',90,0,90,0)
                """);

            var schema = new TeachingSchema(source, mock(TrainingService.class), json);
            schema.run(null);

            assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM teaching_submission WHERE assignment_case_id IS NULL", Integer.class));
            var versions = db.queryForList("SELECT version FROM teaching_submission WHERE assignment_case_id=50 AND user_id=4 ORDER BY version ASC", Integer.class);
            assertEquals(List.of(1, 2), versions);
        }
    }

    @Test
    void assistantExcludesFrozenAssignmentSnapshotEvenAfterMaterialBodyChanges() throws Exception {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:teaching_assistant_snapshot;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var connection = source.getConnection()) {
            var db = new JdbcTemplate(source);
            new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql")).execute(source);
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code) VALUES(1,'ClassB',1,'CLASSB')");
            db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(1,3)");

            String originalBody = "本院认为合同双方关于违约金调整的主张应当依据民法典第585条审查。";
            String editedBody = "修改后的新案情正文涉及完全不同的侵权赔偿争议。";
            String otherBody = "另一则关于合同违约金调整与举证责任分配的参考案例。";

            // Material 10 was used to publish assignment 1, then edited afterwards; Material 11 is a public copy matching the frozen snapshot
            db.update("INSERT INTO teaching_material(id,owner_id,title,body,tags_json,standard_json,published) VALUES(10,1,'源素材',?,'[]','{}',1)", editedBody);
            db.update("INSERT INTO teaching_material(id,owner_id,title,body,tags_json,standard_json,published) VALUES(11,1,'公开同文副本',?,'[]','{}',1)", originalBody);
            db.update("INSERT INTO teaching_material(id,owner_id,title,body,tags_json,standard_json,published) VALUES(12,1,'相关参考案例',?,'[]','{}',1)", otherBody);

            String snap = """
                {"id":10,"title":"源素材（发布快照）","body":"本院认为合同双方关于违约金调整的主张应当依据民法典第585条审查。","tags":[],"standard":{"propositions":[],"relations":[]}}
                """;
            db.update("INSERT INTO teaching_assignment(id,owner_id,class_id,material_id,title,mode,allow_retry,snapshot_json) VALUES(1,1,1,10,'违约金任务','LABEL',1,?)", snap);
            db.update("INSERT INTO teaching_assignment_case(id,assignment_id,material_id,sort_order,snapshot_json) VALUES(101,1,10,0,?)", snap);
            db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(1,3)");

            var json = new ObjectMapper();
            var store = new TeachingStore(db, json);
            var classes = new TeachingClassService(store);
            var materials = new TeachingMaterialService(store);
            var tasks = new TeachingAssignmentService(store, classes, materials, null);
            var search = new TeachingSearch(materials);
            var env = mock(Environment.class);
            when(env.getProperty("jap.ai.base-url", "")).thenReturn("");
            when(env.getProperty("jap.ai.api-key", "")).thenReturn("");
            when(env.getProperty("jap.ai.model", "")).thenReturn("");
            var assistant = new TeachingAssistant(store, search, tasks, env);

            var student = new User(3, "stu1", "", "Student1", "user", false, "active");
            var res = assistant.ask(student, Map.of("assignmentId", 1, "question", "合同违约金调整民法典585条"));
            @SuppressWarnings("unchecked")
            var sources = (List<Map<String, Object>>) res.get("sources");
            assertFalse(sources.stream().anyMatch(s -> Long.valueOf(11L).equals(s.get("id")) || "11".equals(String.valueOf(s.get("id")))));
            assertTrue(sources.stream().anyMatch(s -> Long.valueOf(12L).equals(s.get("id")) || "12".equals(String.valueOf(s.get("id")))));
        }
    }

    @Test
    void partialClassArchiveDoesNotOverwriteUpdatedNameOrJoinCode() throws Exception {
        var source = new DriverManagerDataSource(
            "jdbc:h2:mem:teaching_class_archive;MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (var connection = source.getConnection()) {
            var db = new JdbcTemplate(source);
            new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql")).execute(source);
            db.update("INSERT INTO teaching_class(id,name,owner_id,join_code,archived) VALUES(1,'OldName',1,'OLDCODE1',0)");

            var store = new TeachingStore(db, new ObjectMapper());
            var classes = new TeachingClassService(store);
            var teacher = new User(1, "teacher", "", "Teacher", "user", true, "active");

            // Window A updates name and joinCode
            classes.save(teacher, 1L, Map.of("name", "NewName", "joinCode", "NEWCODE2"));
            // Window B archives using partial payload
            var archived = classes.save(teacher, 1L, Map.of("archived", true));
            assertEquals("NewName", archived.get("name"));
            assertEquals("NEWCODE2", archived.get("joinCode"));
            assertEquals(true, archived.get("archived"));

            // Window B restores using partial payload
            var restored = classes.save(teacher, 1L, Map.of("archived", false));
            assertEquals("NewName", restored.get("name"));
            assertEquals("NEWCODE2", restored.get("joinCode"));
            assertEquals(false, restored.get("archived"));
        }
    }
}
