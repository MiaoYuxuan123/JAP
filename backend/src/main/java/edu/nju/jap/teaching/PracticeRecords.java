package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import edu.nju.jap.training.TrainingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class PracticeRecords {
    private final TeachingStore store;

    private final TrainingService training;

    public PracticeRecords(TeachingStore store, TrainingService training) {
        this.training = training;
        this.store = store;
    }

    public Map<String,Object> center(User user) {
        var cases = store.list("""
            SELECT 'MATERIAL' origin, p.id, p.title, p.mode, p.version, p.material_id, p.body,
                   p.standard_json, p.answer_json, p.report_json, p.total_score, m.published, m.archived
              FROM practice_attempt p LEFT JOIN teaching_material m ON m.id=p.material_id
             WHERE p.user_id=? AND p.id IN (
                SELECT MAX(id) FROM practice_attempt WHERE user_id=? GROUP BY material_id,mode)
             ORDER BY p.id DESC
            """, user.id,user.id);
        cases.addAll(store.list("""
            SELECT 'TRAINING' origin, a.id, g.title, a.training_mode AS mode, a.attempt_no AS version,
                   a.case_code, g.extracted_text body, a.student_payload_json AS answer_json,
                   a.diff_report_json AS report_json, a.total_score, 1 published, 0 archived
              FROM training_attempt a %s JOIN global_document g ON g.id=m.global_doc_id
             WHERE a.user_id=? AND a.id IN (
                SELECT MAX(id) FROM training_attempt WHERE user_id=? GROUP BY case_code,training_mode)
             ORDER BY a.id DESC
            """.formatted(TrainingService.ATTEMPT_CASE_JOIN), user.id,user.id));
        Map<String,Map<String,Object>> standards = new HashMap<>();
        for (var row : cases) {
            row.put("standard",row.containsKey("standardJson") ? store.map(row.remove("standardJson"))
                : standards.computeIfAbsent(str(row,"caseCode"),training::reviewStandard));
            row.put("answer",store.map(row.remove("answerJson")));
            var report = store.map(row.remove("reportJson"));
            row.put("issues", num(row.get("totalScore")) == 100 ? List.of()
                : "TRAINING".equals(row.get("origin"))
                ? legacyIssues(report,str(row,"mode")) : report.get("issues"));
            row.put("available",yes(row.remove("published")) && !yes(row.remove("archived")));
        }
        markCorrections(user, cases, "MATERIAL", """
            SELECT latest.latest_id, p.report_json
              FROM practice_attempt p JOIN (
                SELECT material_id, mode, MAX(id) latest_id FROM practice_attempt
                 WHERE user_id=? GROUP BY material_id, mode
              ) latest ON latest.material_id=p.material_id AND latest.mode=p.mode
             WHERE p.user_id=? AND p.id < latest.latest_id AND p.total_score < 100
            """);
        markCorrections(user, cases, "TRAINING", """
            SELECT latest.latest_id, a.diff_report_json report_json
              FROM training_attempt a JOIN (
                SELECT case_code, training_mode, MAX(id) latest_id FROM training_attempt
                 WHERE user_id=? GROUP BY case_code, training_mode
              ) latest ON latest.case_code=a.case_code AND latest.training_mode=a.training_mode
             WHERE a.user_id=? AND a.id < latest.latest_id AND a.total_score < 100
            """);
        var reviews = store.list("SELECT * FROM practice_review WHERE user_id=?",user.id);
        return Map.of("cases",cases,"reviews",reviews);
    }

    // 只在同一案例、同一模式的旧答卷确实出现过错题时，才将全对的最新答卷计为订正。
    private void markCorrections(User user, List<Map<String,Object>> cases, String origin, String sql) {
        Map<Long, Map<String,Object>> clear = new HashMap<>();
        for (var row : cases) {
            if (origin.equals(row.get("origin")) && row.get("issues") instanceof List<?> issues && issues.isEmpty())
                clear.put(num(row.get("id")), row);
        }
        if (clear.isEmpty()) return;
        for (var old : store.list(sql, user.id, user.id)) {
            long id = num(old.get("latestId"));
            var row = clear.get(id);
            if (row == null) continue;
            var report = store.map(old.get("reportJson"));
            var issues = "TRAINING".equals(origin) ? legacyIssues(report, str(row,"mode"))
                : TeachingGrader.rows(report.get("issues"));
            if (!issues.isEmpty()) {
                row.put("previouslyIncorrect", true);
                clear.remove(id);
                if (clear.isEmpty()) break;
            }
        }
    }

    // 按原批改结果转换错题，避免重新评分改变历史答卷的判断。
    private List<Map<String,Object>> legacyIssues(Map<String,Object> report, String mode) {
        List<Map<String,Object>> issues = new ArrayList<>();
        if (!"RELATION_PUZZLE".equals(mode)) {
            for (var p : TeachingGrader.rows(report.get("propositionDiffs"))) {
                String key = switch (str(p,"status")) {
                    case "wrong" -> "LABEL-"+p.get("goldPropId");
                    case "missing" -> ("ELEMENT_QUIZ".equals(mode) ? "LABEL-" : "SEG-")+p.get("goldPropId");
                    case "extra" -> "SEG-EXTRA-"+p.get("studentPropId");
                    default -> null;
                };
                if (key != null) TeachingGrader.issue(issues,key,key.startsWith("LABEL")?"标签":"切割",
                    str(p,"text"),str(p,"studentTag"),str(p,"goldTag"),str(p,"reason"));
            }
        }
        if ("FULL_GRAPH".equals(mode) || "RELATION_PUZZLE".equals(mode)) {
            for (var r : TeachingGrader.rows(report.get("relationDiffs"))) {
                if ("correct".equals(r.get("status"))) continue;
                if (r.get("goldRelId") != null)
                    TeachingGrader.issue(issues,"REL-"+r.get("goldRelId"),"图示",str(r,"goldRelId"),
                        str(r,"studentFormula"),str(r,"goldFormula"),str(r,"reason"));
                if (r.get("studentRelId") != null)
                    TeachingGrader.issue(issues,"REL-EXTRA-"+r.get("studentRelId"),"图示",str(r,"studentRelId"),
                        str(r,"studentFormula"),str(r,"goldFormula"),str(r,"reason"));
            }
        }
        return issues;
    }

    public Map<String,Object> detail(User user,long id) {
        var row=store.one("SELECT title,mode,version,submitted_at,answer_json,report_json FROM practice_attempt WHERE user_id=? AND id=?",user.id,id);
        row.put("answer",store.map(row.remove("answerJson")));
        row.put("report",store.map(row.remove("reportJson")));
        return row;
    }

    @Transactional(readOnly = true)
    public Map<String,Object> history(User user, int page) {
        final int size = 10;
        // 仅合并数字和时间列，避免跨表标题、模式的 MySQL 排序规则冲突。
        String keys = """
            SELECT 0 src, id, submitted_at, NULL doc_id FROM practice_attempt WHERE user_id=?
            UNION ALL
            SELECT 1 src, a.id, a.submitted_at, g.id doc_id FROM training_attempt a %s
              JOIN global_document g ON g.id=m.global_doc_id WHERE a.user_id=?
            """.formatted(TrainingService.ATTEMPT_CASE_JOIN);
        long total = num(store.one("SELECT COUNT(*) cnt FROM (" + keys + ") attempts",user.id,user.id).get("cnt"));
        long current = Math.max(1, Math.min(page, (total+size-1)/size));
        var rows = store.list("""
            SELECT k.id,k.submitted_at,k.src,p.title,p.mode,p.version,p.total_score,
                   g.title training_title,a.training_mode,a.attempt_no,a.total_score training_score,a.task_id
              FROM (%s ORDER BY submitted_at DESC,id DESC,src LIMIT ? OFFSET ?) k
              LEFT JOIN practice_attempt p ON k.src=0 AND p.id=k.id
              LEFT JOIN training_attempt a ON k.src=1 AND a.id=k.id
              LEFT JOIN global_document g ON g.id=k.doc_id
             ORDER BY k.submitted_at DESC,k.id DESC,k.src
            """.formatted(keys), user.id,user.id,size,(current-1)*size);
        for (var row : rows) {
            boolean training = num(row.remove("src")) == 1;
            row.put("origin", training ? "TRAINING" : "MATERIAL");
            if (training) {
                row.put("title",row.remove("trainingTitle"));
                row.put("mode",row.remove("trainingMode"));
                row.put("version",row.remove("attemptNo"));
                row.put("totalScore",row.remove("trainingScore"));
            }
        }
        return Map.of("rows",rows,"total",total,"page",current,"pageSize",size);
    }

    @Transactional(readOnly = true)
    public List<Map<String,Object>> trend(User user) {
        var attempts = new ArrayList<Map<String,Object>>();
        for (String source : List.of("""
                SELECT 'MATERIAL' origin,id,title,mode,version,total_score,
                       label_score,relation_score,segment_score,submitted_at FROM practice_attempt WHERE user_id=?
            """, """
                SELECT 'TRAINING' origin,a.id,g.title,a.training_mode AS mode,a.attempt_no AS version,a.total_score,
                       a.element_score AS label_score,a.relation_score,a.structure_score AS segment_score,a.submitted_at
                  FROM training_attempt a %s JOIN global_document g ON g.id=m.global_doc_id WHERE a.user_id=?
            """.formatted(TrainingService.ATTEMPT_CASE_JOIN), """
                SELECT 'TEACHING' origin,s.id,a.title,a.mode,s.version,s.total_score,
                       s.label_score,s.relation_score,s.segment_score,s.submitted_at
                  FROM teaching_submission s JOIN teaching_assignment a ON a.id=s.assignment_id WHERE s.user_id=?
            """)) {
            attempts.addAll(store.list("""
                SELECT * FROM (
                    SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.mode ORDER BY t.submitted_at DESC,t.id DESC) AS seq
                    FROM (%s) t
                ) ranked WHERE seq <= 10
                """.formatted(source),user.id));
        }
        attempts.sort(Comparator.comparing(PracticeRecords::submissionTime,
                Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Comparator.comparingLong((Map<String,Object> row) -> num(row.get("id"))).reversed())
            .thenComparing(row -> str(row,"origin")));
        return attempts;
    }

    private static java.time.LocalDateTime submissionTime(Map<String,Object> row) {
        Object value=row.get("submittedAt");
        return value instanceof java.sql.Timestamp timestamp ? timestamp.toLocalDateTime() : (java.time.LocalDateTime) value;
    }

    @Transactional
    public Map<String,Object> review(User user,Map<String,Object> body) {
        if (teacher(user)) throw error(403,"请使用学生账号复习");
        String origin=required(body,"origin",16);
        long id=num(body.get("attemptId"));
        String key=required(body,"diagnosticKey",128);
        String topic=required(body,"topic",32);
        if (!Set.of("label","source","relation","segment").contains(topic)) throw error(400,"复习主题无效");
        String query=switch(origin) {
            case "TRAINING" -> "SELECT id FROM training_attempt WHERE user_id=? AND id=? FOR UPDATE";
            case "MATERIAL" -> "SELECT id FROM practice_attempt WHERE user_id=? AND id=? FOR UPDATE";
            default -> throw error(400,"无效的练习来源");
        };
        store.one(query,user.id,id);
        int pass=yes(body.get("passed")) ? 1 : 0;
        int updated=store.db.update("""
            UPDATE practice_review SET attempt_count=attempt_count+1,pass_count=pass_count+?,
                last_passed=?,last_reviewed_at=CURRENT_TIMESTAMP
            WHERE user_id=? AND origin=? AND attempt_id=? AND diagnostic_key=?
            """,pass,pass,user.id,origin,id,key);
        if (updated==0) store.db.update("""
            INSERT INTO practice_review(user_id,origin,attempt_id,diagnostic_key,topic,attempt_count,pass_count,last_passed)
            VALUES(?,?,?,?,?,1,?,?)
            """,user.id,origin,id,key,topic,pass,pass);
        var result=store.one("SELECT * FROM practice_review WHERE user_id=? AND origin=? AND attempt_id=? AND diagnostic_key=?",user.id,origin,id,key);
        result.put("lastPassed",yes(result.get("lastPassed")));
        return result;
    }
}
