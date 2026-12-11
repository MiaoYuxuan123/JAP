package edu.nju.jap.teaching;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.training.TrainingService;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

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
}
