package edu.nju.jap.teaching;

import javax.sql.DataSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.training.TrainingService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;
import java.util.*;

@Component @Order(20) @Profile("!test")
public class TeachingSchema implements ApplicationRunner {
    private final DataSource source;
    private final TrainingService training;
    private final ObjectMapper json;
    public TeachingSchema(DataSource source, TrainingService training, ObjectMapper json) {
        this.source=source; this.training=training; this.json=json;
    }
    @Override public void run(ApplicationArguments args) throws Exception {
        ResourceDatabasePopulator populator=new ResourceDatabasePopulator(new ClassPathResource("db/teaching.sql"));
        populator.setSqlScriptEncoding("UTF-8"); populator.execute(source);
        JdbcTemplate db=new JdbcTemplate(source);
        upgrade(db);
        for (Map<String,Object> item:training.listCases(1)) {
            String code=String.valueOf(item.get("caseCode"));
            if (db.queryForObject("SELECT COUNT(*) FROM teaching_material WHERE seed_code=?",Integer.class,code)>0) continue;
            Map<String,Object> c=training.getCaseDetail(1,code,"XRAY");
            db.update("INSERT INTO teaching_material(owner_id,seed_code,title,case_no,body,tags_json,standard_json,published) VALUES(1,?,?,?,?,?,?,1)",
                code,c.get("title"),c.get("caseNo"),c.get("cleanText"),json.writeValueAsString(List.of(String.valueOf(c.getOrDefault("category","案例")))),
                json.writeValueAsString(Map.of("propositions",c.get("propositions"),"relations",c.get("relations"))));
        }
    }
    boolean isMySql() {
        try (var conn = source.getConnection()) {
            String product = String.valueOf(conn.getMetaData().getDatabaseProductName()).toLowerCase(Locale.ROOT);
            return product.contains("mysql") || product.contains("mariadb");
        } catch (Exception ignored) {
            return false;
        }
    }
    void upgrade(JdbcTemplate db) {
        if (!isMySql()) {
            db.update("INSERT INTO teaching_assignment_case(assignment_id, material_id, sort_order, snapshot_json) SELECT a.id, a.material_id, 0, a.snapshot_json FROM teaching_assignment a WHERE NOT EXISTS (SELECT 1 FROM teaching_assignment_case c WHERE c.assignment_id=a.id)");
            return;
        }
        addColumn(db, "teaching_material", "gold_task_id", "ALTER TABLE teaching_material ADD COLUMN gold_task_id BIGINT NULL");
        addColumn(db, "teaching_material", "gold_document_id", "ALTER TABLE teaching_material ADD COLUMN gold_document_id BIGINT NULL");
        addColumn(db, "teaching_submission", "assignment_case_id", "ALTER TABLE teaching_submission ADD COLUMN assignment_case_id BIGINT NULL");
        addColumn(db, "teaching_draft", "assignment_case_id", "ALTER TABLE teaching_draft ADD COLUMN assignment_case_id BIGINT NOT NULL DEFAULT 0");
        addColumn(db, "teaching_mistake", "assignment_case_id", "ALTER TABLE teaching_mistake ADD COLUMN assignment_case_id BIGINT NOT NULL DEFAULT 0");
        if (count(db, "SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='teaching_draft' AND INDEX_NAME='PRIMARY' AND COLUMN_NAME='assignment_case_id'") == 0) {
            db.execute("ALTER TABLE teaching_draft DROP PRIMARY KEY");
            db.execute("ALTER TABLE teaching_draft ADD PRIMARY KEY (assignment_id, user_id, assignment_case_id)");
        }
        retargetUnique(db, "teaching_submission", "uk_submission_request", "assignment_case_id, user_id, request_key");
        retargetUnique(db, "teaching_submission", "uk_submission_version", "assignment_case_id, user_id, version");
        retargetUnique(db, "teaching_mistake", "uk_mistake_case", "assignment_id, assignment_case_id, user_id, question_key");
        db.update("INSERT INTO teaching_assignment_case(assignment_id, material_id, sort_order, snapshot_json) SELECT a.id, a.material_id, 0, a.snapshot_json FROM teaching_assignment a WHERE NOT EXISTS (SELECT 1 FROM teaching_assignment_case c WHERE c.assignment_id=a.id)");
        db.update("UPDATE teaching_submission s JOIN teaching_assignment_case c ON c.assignment_id=s.assignment_id SET s.assignment_case_id=c.id WHERE s.assignment_case_id IS NULL");
        db.update("UPDATE teaching_draft d JOIN teaching_assignment_case c ON c.assignment_id=d.assignment_id SET d.assignment_case_id=c.id WHERE d.assignment_case_id=0");
        db.update("UPDATE teaching_mistake m JOIN teaching_assignment_case c ON c.assignment_id=m.assignment_id SET m.assignment_case_id=c.id WHERE m.assignment_case_id=0");
    }
    void addColumn(JdbcTemplate db, String table, String column, String ddl) {
        if (count(db, "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='"+table+"' AND COLUMN_NAME='"+column+"'") == 0) db.execute(ddl);
    }
    void retargetUnique(JdbcTemplate db, String table, String name, String columns) {
        var indexes = db.queryForList("SELECT INDEX_NAME, GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) cols FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND NON_UNIQUE=0 AND INDEX_NAME<>'PRIMARY' GROUP BY INDEX_NAME", table);
        boolean exists = indexes.stream().anyMatch(row -> columns.replace(" ", "").equals(String.valueOf(row.get("cols")).replace(" ", "")));
        if (exists) return;
        for (var row : indexes) {
            String cols = String.valueOf(row.get("cols"));
            if (!cols.contains("assignment_case_id")) db.execute("ALTER TABLE "+table+" DROP INDEX "+row.get("INDEX_NAME"));
        }
        db.execute("ALTER TABLE "+table+" ADD UNIQUE KEY "+name+" ("+columns+")");
    }
    int count(JdbcTemplate db, String sql) { Integer n = db.queryForObject(sql, Integer.class); return n == null ? 0 : n; }
}
