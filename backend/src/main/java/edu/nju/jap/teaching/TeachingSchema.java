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
        db.update("INSERT INTO teaching_assignment_case(assignment_id, material_id, sort_order, snapshot_json) SELECT a.id, a.material_id, 0, a.snapshot_json FROM teaching_assignment a WHERE NOT EXISTS (SELECT 1 FROM teaching_assignment_case c WHERE c.assignment_id=a.id)");
        if (!isMySql()) {
            upgradeH2(db);
            db.execute("ALTER TABLE teaching_assignment ADD COLUMN IF NOT EXISTS guide_version_id BIGINT NULL");
            db.execute("ALTER TABLE teaching_assignment ADD COLUMN IF NOT EXISTS guide_snapshot_json LONGTEXT NULL");
            db.execute("ALTER TABLE teaching_assignment ADD COLUMN IF NOT EXISTS guide_attachment_key VARCHAR(36) NULL");
        } else {
            addColumn(db, "teaching_assignment", "guide_version_id", "ALTER TABLE teaching_assignment ADD COLUMN guide_version_id BIGINT NULL");
            addColumn(db, "teaching_assignment", "guide_snapshot_json", "ALTER TABLE teaching_assignment ADD COLUMN guide_snapshot_json LONGTEXT NULL");
            addColumn(db, "teaching_assignment", "guide_attachment_key", "ALTER TABLE teaching_assignment ADD COLUMN guide_attachment_key VARCHAR(36) NULL");
            addColumn(db, "teaching_material", "gold_task_id", "ALTER TABLE teaching_material ADD COLUMN gold_task_id BIGINT NULL");
            addColumn(db, "teaching_material", "gold_document_id", "ALTER TABLE teaching_material ADD COLUMN gold_document_id BIGINT NULL");
            addColumn(db, "teaching_submission", "assignment_case_id", "ALTER TABLE teaching_submission ADD COLUMN assignment_case_id BIGINT NULL");
            addColumn(db, "teaching_draft", "assignment_case_id", "ALTER TABLE teaching_draft ADD COLUMN assignment_case_id BIGINT NOT NULL DEFAULT 0");
            addColumn(db, "teaching_mistake", "assignment_case_id", "ALTER TABLE teaching_mistake ADD COLUMN assignment_case_id BIGINT NOT NULL DEFAULT 0");
            addColumn(db, "teaching_mistake_review", "submission_id", "ALTER TABLE teaching_mistake_review ADD COLUMN submission_id BIGINT NOT NULL DEFAULT 0");
            if (count(db, "SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='teaching_draft' AND INDEX_NAME='PRIMARY' AND COLUMN_NAME='assignment_case_id'") == 0) {
                db.execute("ALTER TABLE teaching_draft DROP PRIMARY KEY");
                db.execute("ALTER TABLE teaching_draft ADD PRIMARY KEY (assignment_id, user_id, assignment_case_id)");
            }
            retargetUnique(db, "teaching_submission", "uk_submission_request", "assignment_case_id, user_id, request_key");
            retargetUnique(db, "teaching_submission", "uk_submission_version", "assignment_case_id, user_id, version");
            retargetUnique(db, "teaching_mistake", "uk_mistake_case", "assignment_id, assignment_case_id, user_id, question_key");
        }
        backfillLegacyCaseIds(db);
    }

    private void upgradeH2(JdbcTemplate db) {
        db.execute("ALTER TABLE teaching_material ADD COLUMN IF NOT EXISTS gold_task_id BIGINT");
        db.execute("ALTER TABLE teaching_material ADD COLUMN IF NOT EXISTS gold_document_id BIGINT");
        db.execute("ALTER TABLE teaching_submission ADD COLUMN IF NOT EXISTS assignment_case_id BIGINT");
        db.execute("ALTER TABLE teaching_draft ADD COLUMN IF NOT EXISTS assignment_case_id BIGINT NOT NULL DEFAULT 0");
        db.execute("ALTER TABLE teaching_mistake ADD COLUMN IF NOT EXISTS assignment_case_id BIGINT NOT NULL DEFAULT 0");
        db.execute("ALTER TABLE teaching_mistake_review ADD COLUMN IF NOT EXISTS submission_id BIGINT NOT NULL DEFAULT 0");

        var draftKeys = h2Constraints(db, "teaching_draft", "PRIMARY KEY");
        if (draftKeys.stream().noneMatch(key -> key.getValue().equals("assignment_id,user_id,assignment_case_id"))) {
            if (!draftKeys.isEmpty()) {
                db.execute("ALTER TABLE teaching_draft DROP PRIMARY KEY");
            }
            db.execute("ALTER TABLE teaching_draft ADD PRIMARY KEY (assignment_id,user_id,assignment_case_id)");
        }
        retargetH2Unique(db, "teaching_submission", "uk_submission_request",
            "assignment_id,user_id,request_key", "assignment_case_id,user_id,request_key");
        retargetH2Unique(db, "teaching_submission", "uk_submission_version",
            "assignment_id,user_id,version", "assignment_case_id,user_id,version");
        retargetH2Unique(db, "teaching_mistake", "uk_mistake_case",
            "assignment_id,user_id,question_key", "assignment_id,assignment_case_id,user_id,question_key");
    }

    private Long originalCaseId(JdbcTemplate db, long assignmentId) {
        var ids = db.query("""
            SELECT c.id FROM teaching_assignment_case c
            JOIN teaching_assignment a ON a.id=c.assignment_id
            WHERE c.assignment_id=?
            ORDER BY CASE WHEN c.material_id=a.material_id THEN 0 ELSE 1 END, c.sort_order, c.id
            LIMIT 1
            """, (rs, rowNum) -> rs.getLong(1), assignmentId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private String uniqueLegacyRequestKey(long subId, String original, Set<String> usedKeys) {
        String base = original == null ? "" : original;
        for (int attempt = 0; attempt < 1000; attempt++) {
            String prefix = attempt == 0 ? "legacy-" + subId + "-" : "legacy-" + subId + "-" + attempt + "-";
            int remain = Math.max(0, 64 - prefix.length());
            String candidate = prefix + (base.length() > remain ? base.substring(0, remain) : base);
            if (usedKeys.add(candidate)) return candidate;
        }
        String fallback = "legacy-" + subId + "-" + UUID.randomUUID().toString().replace("-", "");
        if (fallback.length() > 64) fallback = fallback.substring(0, 64);
        usedKeys.add(fallback);
        return fallback;
    }

    private record SubmissionRef(long id, Long caseId, int version, String requestKey) {}

    private void backfillLegacyCaseIds(JdbcTemplate db) {
        var legacySubmissionGroups = db.query(
            "SELECT DISTINCT assignment_id, user_id FROM teaching_submission WHERE assignment_case_id IS NULL ORDER BY assignment_id, user_id",
            (rs, rowNum) -> new long[]{rs.getLong(1), rs.getLong(2)});
        for (var group : legacySubmissionGroups) {
            long assignmentId = group[0], userId = group[1];
            Long caseId = originalCaseId(db, assignmentId);
            if (caseId == null) continue;
            var rows = db.query("""
                SELECT id, assignment_case_id, version, request_key
                FROM teaching_submission
                WHERE assignment_id=? AND user_id=? AND (assignment_case_id IS NULL OR assignment_case_id=?)
                ORDER BY CASE WHEN assignment_case_id IS NULL THEN 0 ELSE 1 END, version ASC, id ASC
                """,
                (rs, rowNum) -> new SubmissionRef(
                    rs.getLong(1),
                    rs.getObject(2) == null ? null : rs.getLong(2),
                    rs.getInt(3),
                    rs.getString(4)),
                assignmentId, userId, caseId);
            Set<String> usedKeys = new HashSet<>();
            for (var r : rows) {
                if (r.caseId() != null) usedKeys.add(r.requestKey());
            }
            Map<Long, String> keyOverrides = new HashMap<>();
            Set<Integer> seenVersions = new HashSet<>();
            boolean versionConflict = false;
            int minVersion = 0;
            for (var r : rows) {
                minVersion = Math.min(minVersion, r.version());
                if (!seenVersions.add(r.version())) versionConflict = true;
                if (r.caseId() == null && !usedKeys.add(r.requestKey())) {
                    keyOverrides.put(r.id(), uniqueLegacyRequestKey(r.id(), r.requestKey(), usedKeys));
                }
            }
            if (!versionConflict) {
                for (var r : rows) {
                    if (r.caseId() != null) continue;
                    String newKey = keyOverrides.get(r.id());
                    if (newKey != null) {
                        db.update("UPDATE teaching_submission SET assignment_case_id=?, request_key=? WHERE id=?", caseId, newKey, r.id());
                    } else {
                        db.update("UPDATE teaching_submission SET assignment_case_id=? WHERE id=?", caseId, r.id());
                    }
                }
            } else {
                int tempVer = minVersion - 1;
                for (var r : rows) {
                    if (r.caseId() != null) {
                        db.update("UPDATE teaching_submission SET version=? WHERE id=?", tempVer--, r.id());
                    }
                }
                int nextVer = 1;
                for (var r : rows) {
                    String newKey = keyOverrides.get(r.id());
                    if (newKey != null) {
                        db.update("UPDATE teaching_submission SET assignment_case_id=?, version=?, request_key=? WHERE id=?", caseId, nextVer++, newKey, r.id());
                    } else {
                        db.update("UPDATE teaching_submission SET assignment_case_id=?, version=? WHERE id=?", caseId, nextVer++, r.id());
                    }
                }
            }
        }

        var legacyDrafts = db.query(
            "SELECT assignment_id, user_id FROM teaching_draft WHERE assignment_case_id=0",
            (rs, rowNum) -> new long[]{rs.getLong(1), rs.getLong(2)});
        for (var d : legacyDrafts) {
            long assignmentId = d[0], userId = d[1];
            Long caseId = originalCaseId(db, assignmentId);
            if (caseId == null) continue;
            Integer existing = db.queryForObject(
                "SELECT COUNT(*) FROM teaching_draft WHERE assignment_id=? AND user_id=? AND assignment_case_id=?",
                Integer.class, assignmentId, userId, caseId);
            if (existing != null && existing > 0) {
                db.update("DELETE FROM teaching_draft WHERE assignment_id=? AND user_id=? AND assignment_case_id=0", assignmentId, userId);
            } else {
                db.update("UPDATE teaching_draft SET assignment_case_id=? WHERE assignment_id=? AND user_id=? AND assignment_case_id=0", caseId, assignmentId, userId);
            }
        }

        var legacyMistakes = db.query(
            "SELECT id, assignment_id, user_id, question_key FROM teaching_mistake WHERE assignment_case_id=0",
            (rs, rowNum) -> new Object[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4)});
        for (var m : legacyMistakes) {
            long id = (Long) m[0], assignmentId = (Long) m[1], userId = (Long) m[2];
            String qKey = (String) m[3];
            Long caseId = originalCaseId(db, assignmentId);
            if (caseId == null) continue;
            Integer existing = db.queryForObject(
                "SELECT COUNT(*) FROM teaching_mistake WHERE assignment_id=? AND assignment_case_id=? AND user_id=? AND question_key=?",
                Integer.class, assignmentId, caseId, userId, qKey);
            if (existing != null && existing > 0) {
                db.update("DELETE FROM teaching_mistake WHERE id=?", id);
            } else {
                db.update("UPDATE teaching_mistake SET assignment_case_id=? WHERE id=?", caseId, id);
            }
        }
    }

    private List<Map.Entry<String, String>> h2Constraints(JdbcTemplate db, String table, String type) {
        return db.query("""
            SELECT k.CONSTRAINT_NAME, GROUP_CONCAT(LOWER(k.COLUMN_NAME) ORDER BY k.ORDINAL_POSITION)
            FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE k
            JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS t
                ON t.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND t.CONSTRAINT_NAME=k.CONSTRAINT_NAME
            WHERE k.TABLE_SCHEMA=CURRENT_SCHEMA AND LOWER(k.TABLE_NAME)=? AND t.CONSTRAINT_TYPE=?
            GROUP BY k.CONSTRAINT_NAME
            """, (rs, rowNum) -> Map.entry(rs.getString(1), rs.getString(2)), table, type);
    }

    private void retargetH2Unique(JdbcTemplate db, String table, String name, String oldColumns, String newColumns) {
        var keys = h2Constraints(db, table, "UNIQUE");
        if (keys.stream().noneMatch(key -> key.getValue().equals(newColumns))) {
            db.execute("ALTER TABLE " + table + " ADD CONSTRAINT " + name + " UNIQUE (" + newColumns + ")");
        }
        for (var key : keys) {
            if (key.getValue().equals(oldColumns)) {
                String constraint = key.getKey().replace("\"", "\"\"");
                db.execute("ALTER TABLE " + table + " DROP CONSTRAINT \"" + constraint + "\"");
            }
        }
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
