package edu.nju.jap.training;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Order(10)
@Profile("!test")
public class TrainingService implements ApplicationRunner {

    // 新旧表的案例编号排序规则可能不同。两侧按连接字符集转换，长度与 case_code 定义一致。
    public static final String ATTEMPT_CASE_JOIN =
            " JOIN training_case_meta m ON CAST(m.case_code AS CHAR(32)) = CAST(a.case_code AS CHAR(32)) ";

    private final DataSource dataSource;
    private final ObjectMapper objectMapper;

    private static final Map<String, String> TAG_NAMES = Map.of(
            "GM-L", "法律条文（大前提）",
            "GM-I", "法律解释（大前提）",
            "GM-C", "合同及解释（大前提）",
            "GM-U", "习惯与行业惯例（大前提）",
            "GM-M", "道德与公序良俗（大前提）",
            "GM-O", "其他规范判断（大前提）",
            "GM", "一般规范判断（大前提）",
            "SF", "个别事实判断（小前提）",
            "GF", "一般事实/经验法则（小前提）",
            "SM", "个别规范判断（裁判结论）"
    );

    private static final Map<String, String> REL_NAMES = Map.of(
            "S", "支持关系（理由→结论）",
            "A", "反对关系（抗辩/驳斥）",
            "J", "组合关系（多要件合取）",
            "M", "匹配关系（事实涵摄规范）",
            "I", "同一关系（语义等值重述）"
    );

    public TrainingService(DataSource dataSource, ObjectMapper objectMapper) {
        this.dataSource = dataSource;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        seedDemoAttemptsIfEmpty();
    }

    private void seedDemoAttemptsIfEmpty() {
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM training_attempt")) {
            if (rs.next() && rs.getLong(1) > 0) {
                return;
            }
        } catch (Exception ex) {
            return;
        }

        try {
            // Create a realistic V1 (74 pts) -> V2 (95 pts) revision progression on CASE-01 for student annotator1 (id=3)
            // and a V1 attempt on CASE-02 for student annotator2 (id=4) so analytics & revision timeline work immediately!
            Map<String, Object> case1 = getCaseDetailInternal("CASE-01", "XRAY");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> goldProps1 = (List<Map<String, Object>>) case1.get("propositions");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> goldRels1 = (List<Map<String, Object>>) case1.get("relations");

            // V1: confuse P4 (SM -> SF), P6 (SM -> GM-C), miss R1 J(P4,P5)
            List<Map<String, Object>> v1Props = new ArrayList<>();
            for (Map<String, Object> gp : goldProps1) {
                Map<String, Object> copy = new LinkedHashMap<>(gp);
                if ("P4".equals(gp.get("propId"))) copy.put("tag", "SF");
                if ("P6".equals(gp.get("propId"))) copy.put("tag", "GM-C");
                v1Props.add(copy);
            }
            List<Map<String, Object>> v1Rels = goldRels1.stream()
                    .filter(r -> !"R1".equals(r.get("relId")) && !"R2".equals(r.get("relId")))
                    .collect(Collectors.toList());

            User s1 = new User(3L, "annotator1", "", "林知夏（24级法本）", "user", false, "离线");
            Map<String, Object> req1 = new LinkedHashMap<>();
            req1.put("caseCode", "CASE-01");
            req1.put("taskId", 1L);
            req1.put("trainingMode", "ELEMENT_QUIZ");
            req1.put("propositions", v1Props);
            req1.put("relations", v1Rels);
            req1.put("reflectionNote", "初稿对『系劳务合同关系』到底是查明事实还是法院法律定性有些犹豫。");
            Map<String, Object> saved1 = submitAttempt(s1, req1);
            long attempt1Id = ((Number) saved1.get("attemptId")).longValue();
            saveTeacherComment(attempt1Id, "P4『系劳务合同关系』并非单纯的客观自然事实，而是法院结合证据作出的法律关系定性评价，应归入个别规范判断（SM）；请结合诊断提示完成二次订正。");

            // V2: revised and improved to 95+!
            List<Map<String, Object>> v2Props = new ArrayList<>();
            for (Map<String, Object> gp : goldProps1) {
                v2Props.add(new LinkedHashMap<>(gp));
            }
            Map<String, Object> req2 = new LinkedHashMap<>();
            req2.put("caseCode", "CASE-01");
            req2.put("taskId", 1L);
            req2.put("trainingMode", "ELEMENT_QUIZ");
            req2.put("propositions", v2Props);
            req2.put("relations", goldRels1);
            req2.put("reflectionNote", "订正说明：已区分客观履约事实（SF）与法律关系定性（SM），并补齐了劳务关系与提供劳务合取匹配《民法典》履行义务条款的推理链。");
            submitAttempt(s1, req2);

            // Student 2 attempt on CASE-02 (confuses GM-I with GM-L)
            Map<String, Object> case2 = getCaseDetailInternal("CASE-02", "XRAY");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> goldProps2 = (List<Map<String, Object>>) case2.get("propositions");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> goldRels2 = (List<Map<String, Object>>) case2.get("relations");
            List<Map<String, Object>> s2Props = new ArrayList<>();
            for (Map<String, Object> gp : goldProps2) {
                Map<String, Object> copy = new LinkedHashMap<>(gp);
                if ("P2".equals(gp.get("propId")) || "P4".equals(gp.get("propId"))) {
                    copy.put("tag", "GM-L");
                }
                s2Props.add(copy);
            }
            List<Map<String, Object>> s2Rels = goldRels2.subList(0, Math.min(4, goldRels2.size()));
            User s2 = new User(4L, "annotator2", "", "周明远（24级法本）", "user", false, "离线");
            Map<String, Object> req3 = new LinkedHashMap<>();
            req3.put("caseCode", "CASE-02");
            req3.put("taskId", 2L);
            req3.put("trainingMode", "RELATION_PUZZLE");
            req3.put("propositions", s2Props);
            req3.put("relations", s2Rels);
            req3.put("reflectionNote", "已梳理出平台控制直播账号与考勤的事实，但后半段从属性组合匹配关系还需完善。");
            submitAttempt(s2, req3);
        } catch (Exception ignored) {
        }
    }

    public List<Map<String, Object>> listCases(long userId) {
        List<Map<String, Object>> result = new ArrayList<>();
        String sql = "SELECT m.*, g.title " +
                "FROM training_case_meta m " +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "ORDER BY m.id ASC";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> item = mapCaseRow(rs);
                String code = String.valueOf(item.get("caseCode"));
                item.putAll(loadUserCaseProgress(conn, userId, code));
                result.add(item);
            }
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "加载案例库失败: " + ex.getMessage());
        }
        return result;
    }

    public Map<String, Object> getCaseDetail(long userId, String caseCode, String mode) {
        String normalizedMode = (mode == null || mode.isBlank()) ? "XRAY" : mode.trim().toUpperCase(Locale.ROOT);
        Map<String, Object> data = getCaseDetailInternal(caseCode, normalizedMode);
        try (Connection conn = dataSource.getConnection()) {
            data.putAll(loadUserCaseProgress(conn, userId, caseCode));
            data.put("recentAttempts", listUserCaseAttempts(conn, userId, caseCode));
        } catch (SQLException ignored) {
        }
        return data;
    }

    public Map<String,Object> reviewStandard(String caseCode) {
        var detail = getCaseDetailInternal(caseCode, "XRAY");
        return Map.of("propositions",detail.get("propositions"), "relations",detail.get("relations"));
    }

    private Map<String, Object> getCaseDetailInternal(String caseCode, String mode) {
        String sql = "SELECT m.*, g.title, g.extracted_text " +
                "FROM training_case_meta m " +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "WHERE m.case_code = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, caseCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到指定实训案例: " + caseCode);
                }
                Map<String, Object> detail = mapCaseRow(rs);
                detail.put("cleanText", rs.getString("extracted_text"));
                long goldAnnId = rs.getLong("gold_annotation_id");

                List<Map<String, Object>> goldProps = loadPropositions(conn, goldAnnId);
                List<Map<String, Object>> goldRels = loadRelations(conn, goldAnnId, goldProps);

                detail.put("mode", mode);
                if ("XRAY".equals(mode)) {
                    detail.put("propositions", goldProps);
                    detail.put("relations", goldRels);
                } else if ("ELEMENT_QUIZ".equals(mode)) {
                    List<Map<String, Object>> maskedProps = new ArrayList<>();
                    for (Map<String, Object> p : goldProps) {
                        Map<String, Object> m = new LinkedHashMap<>(p);
                        m.put("tag", "");
                        m.put("labelL1", "");
                        m.put("labelL2", null);
                        maskedProps.add(m);
                    }
                    detail.put("propositions", maskedProps);
                    detail.put("relations", List.of());
                } else if ("RELATION_PUZZLE".equals(mode)) {
                    detail.put("propositions", goldProps);
                    detail.put("relations", List.of());
                } else {
                    // FULL_GRAPH: pure raw text challenge!
                    detail.put("propositions", List.of());
                    detail.put("relations", List.of());
                }
                detail.put("tagDictionary", loadCorpusExemplars(conn));
                return detail;
            }
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "读取案例详情失败: " + ex.getMessage());
        }
    }

    public Map<String, Object> getDashboard(User user) {
        Map<String, Object> out = new LinkedHashMap<>();
        try (Connection conn = dataSource.getConnection()) {
            List<Map<String, Object>> cases = listCases(user.id);
            List<Map<String, Object>> tasks = listTasksWithUserStatus(conn, user.id);
            List<Map<String, Object>> myAttempts = listUserAttempts(conn, user.id, 12);

            out.put("cases", cases);
            out.put("tasks", tasks);
            out.put("myAttempts", myAttempts);
            out.put("capabilityProfile", buildCapabilityProfile(conn, user.id));
            if ("admin".equals(user.role) || user.canCreateTask) {
                out.put("teacherStats", buildTeacherStats(conn));
            }
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "加载实训总览失败: " + ex.getMessage());
        }
        return out;
    }

    /**
     * 学生本人专用的只读素养历史事件分页摘要（三源聚合：内置实训 + 课堂作业 + 自建案例自选练习）。
     * 按 (submittedAtMs DESC, source DESC, rawId DESC) 稳定排序，仅返回安全元数据，不泄露标准答案、全文或他人数据。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getLiteracyEvents(User user, int rawLimit, String cursor) {
        int limit = Math.max(1, Math.min(rawLimit <= 0 ? 60 : rawLimit, 100));
        Long cursorMs = null;
        String cursorSource = null;
        Long cursorId = null;
        if (cursor != null && !cursor.isBlank()) {
            String[] parts = cursor.trim().split("\\|", 3);
            if (parts.length == 3) {
                try {
                    cursorMs = Long.parseLong(parts[0]);
                    cursorSource = parts[1];
                    cursorId = Long.parseLong(parts[2]);
                } catch (NumberFormatException ignored) {
                    cursorMs = null;
                    cursorSource = null;
                    cursorId = null;
                }
            }
        }

        List<Map<String, Object>> combined = new ArrayList<>();
        Map<String, String> sourceStatus = new LinkedHashMap<>();
        sourceStatus.put("training", "ok");
        sourceStatus.put("teaching", "ok");
        sourceStatus.put("practice", "ok");
        ZoneId shanghai = ZoneId.of("Asia/Shanghai");

        try (Connection conn = dataSource.getConnection()) {
            // 1. Built-in seed case training attempts
            try {
                String sql = "SELECT a.id, a.case_code, a.attempt_no, a.training_mode, a.total_score, " +
                        "a.element_score, a.relation_score, a.structure_score, a.submitted_at, " +
                        "a.student_payload_json, a.diff_report_json, m.gold_annotation_id, g.title AS case_title " +
                        "FROM training_attempt a " +
                        ATTEMPT_CASE_JOIN +
                        "JOIN global_document g ON g.id = m.global_doc_id " +
                        "WHERE a.user_id = ? " +
                        "ORDER BY a.submitted_at DESC, a.id DESC";
                Map<Long, Boolean> goldAttackCache = new HashMap<>();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setLong(1, user.id);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            long id = rs.getLong("id");
                            Timestamp ts = rs.getTimestamp("submitted_at");
                            long ms = ts == null ? 0L : ts.getTime();
                            String isoTime = ts == null ? "" : Instant.ofEpochMilli(ms).atZone(shanghai).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                            String mode = String.valueOf(rs.getString("training_mode"));
                            long goldAnnId = rs.getLong("gold_annotation_id");
                            boolean hasAttack = goldAttackCache.computeIfAbsent(goldAnnId, aid -> hasGoldAttackRelation(conn, aid))
                                    || jsonContainsAttackRelation(rs.getString("student_payload_json"))
                                    || jsonContainsAttackRelation(rs.getString("diff_report_json"));

                            Map<String, Object> ev = new LinkedHashMap<>();
                            ev.put("eventId", "TRAINING:" + id);
                            ev.put("source", "TRAINING");
                            ev.put("rawId", id);
                            ev.put("attemptId", id);
                            ev.put("caseCode", rs.getString("case_code"));
                            ev.put("seedCode", rs.getString("case_code"));
                            ev.put("caseTitle", rs.getString("case_title"));
                            ev.put("trainingMode", mode);
                            ev.put("attemptNo", rs.getInt("attempt_no"));
                            ev.put("submittedAt", isoTime);
                            ev.put("submittedAtMs", ms);
                            ev.put("totalScore", rs.getInt("total_score"));
                            ev.put("elementScore", rs.getInt("element_score"));
                            ev.put("relationScore", rs.getInt("relation_score"));
                            ev.put("structureScore", rs.getInt("structure_score"));
                            ev.put("hasAttackEvidence", hasAttack);
                            ev.put("dimensions", resolveEventDimensions(mode, hasAttack));
                            ev.put("allowRetry", true);
                            ev.put("archived", false);
                            ev.put("overdue", false);
                            combined.add(ev);
                        }
                    }
                }
            } catch (SQLException ex) {
                sourceStatus.put("training", "error");
            }

            // 2. Classroom teaching submissions
            try {
                Map<Long, Long> primaryCaseCache = new HashMap<>();
                String sql = "SELECT sub.id, sub.assignment_id, sub.assignment_case_id, sub.version, " +
                        "sub.total_score, sub.segment_score, sub.label_score, sub.relation_score, sub.submitted_at, " +
                        "sub.answer_json, sub.report_json, " +
                        "a.title AS assignment_title, a.mode AS assignment_mode, a.allow_retry, a.deadline, " +
                        "a.material_id AS task_material_id, a.snapshot_json AS task_snapshot, " +
                        "ac.material_id AS case_material_id, ac.snapshot_json AS case_snapshot, " +
                        "tm.seed_code, tc.archived AS class_archived " +
                        "FROM teaching_submission sub " +
                        "JOIN teaching_assignment a ON a.id = sub.assignment_id " +
                        "LEFT JOIN teaching_class tc ON tc.id = a.class_id " +
                        "LEFT JOIN teaching_assignment_case ac ON ac.id = sub.assignment_case_id " +
                        "LEFT JOIN teaching_material tm ON tm.id = COALESCE(ac.material_id, a.material_id) " +
                        "WHERE sub.user_id = ? " +
                        "ORDER BY sub.submitted_at DESC, sub.id DESC";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setLong(1, user.id);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            long id = rs.getLong("id");
                            long assignmentId = rs.getLong("assignment_id");
                            Object rawCaseIdObj = rs.getObject("assignment_case_id");
                            Long rawCaseId = rawCaseIdObj instanceof Number n ? n.longValue() : null;
                            Long effectiveCaseId = rawCaseId != null
                                    ? rawCaseId
                                    : primaryCaseCache.computeIfAbsent(assignmentId, aid -> resolvePrimaryTeachingCaseId(conn, aid));

                            String aTitle = rs.getString("assignment_title");
                            String snapJson = rs.getString("case_snapshot");
                            if (snapJson == null || snapJson.isBlank()) snapJson = rs.getString("task_snapshot");
                            String cTitle = "";
                            if (snapJson != null && !snapJson.isBlank()) {
                                try {
                                    Map<String, Object> snap = objectMapper.readValue(snapJson, new TypeReference<>() {});
                                    cTitle = String.valueOf(snap.getOrDefault("title", ""));
                                } catch (Exception ignored) {
                                }
                            }

                            Timestamp ts = rs.getTimestamp("submitted_at");
                            long ms = ts == null ? 0L : ts.getTime();
                            String isoTime = ts == null ? "" : Instant.ofEpochMilli(ms).atZone(shanghai).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                            Timestamp deadlineTs = rs.getTimestamp("deadline");
                            boolean overdue = deadlineTs != null && deadlineTs.getTime() < System.currentTimeMillis();
                            boolean archived = rs.getObject("class_archived") instanceof Number n && n.intValue() != 0
                                    || Boolean.TRUE.equals(rs.getObject("class_archived"));
                            boolean allowRetry = rs.getObject("allow_retry") instanceof Number n ? n.intValue() != 0 : Boolean.TRUE.equals(rs.getObject("allow_retry"));
                            String mode = String.valueOf(rs.getString("assignment_mode"));
                            boolean hasAttack = jsonContainsAttackRelation(rs.getString("answer_json"))
                                    || jsonContainsAttackRelation(rs.getString("report_json"))
                                    || jsonContainsAttackRelation(snapJson);

                            Object matIdObj = rs.getObject("case_material_id");
                            if (matIdObj == null) matIdObj = rs.getObject("task_material_id");
                            Long materialId = matIdObj instanceof Number n ? n.longValue() : null;

                            Map<String, Object> ev = new LinkedHashMap<>();
                            ev.put("eventId", "TEACHING:" + id);
                            ev.put("source", "TEACHING");
                            ev.put("rawId", id);
                            ev.put("submissionId", id);
                            ev.put("assignmentId", assignmentId);
                            ev.put("assignmentCaseId", rawCaseId);
                            ev.put("effectiveAssignmentCaseId", effectiveCaseId);
                            ev.put("materialId", materialId);
                            ev.put("seedCode", rs.getString("seed_code"));
                            ev.put("caseTitle", cTitle.isBlank() ? aTitle : (aTitle + " · " + cTitle));
                            ev.put("trainingMode", mode);
                            ev.put("attemptNo", rs.getInt("version"));
                            ev.put("submittedAt", isoTime);
                            ev.put("submittedAtMs", ms);
                            ev.put("totalScore", rs.getInt("total_score"));
                            ev.put("elementScore", rs.getInt("label_score"));
                            ev.put("relationScore", rs.getInt("relation_score"));
                            ev.put("structureScore", rs.getInt("segment_score"));
                            ev.put("hasAttackEvidence", hasAttack);
                            ev.put("dimensions", resolveEventDimensions(mode, hasAttack));
                            ev.put("allowRetry", allowRetry);
                            ev.put("archived", archived);
                            ev.put("overdue", overdue);
                            combined.add(ev);
                        }
                    }
                }
            } catch (SQLException ex) {
                sourceStatus.put("teaching", "error");
            }

            // 3. Self-practice attempts on custom / library materials (practice_attempt)
            try {
                String sql = "SELECT p.id, p.material_id, p.mode, p.title, p.version, " +
                        "p.total_score, p.label_score, p.relation_score, p.segment_score, p.submitted_at, " +
                        "p.standard_json, p.answer_json, p.report_json, tm.seed_code " +
                        "FROM practice_attempt p " +
                        "LEFT JOIN teaching_material tm ON tm.id = p.material_id " +
                        "WHERE p.user_id = ? " +
                        "ORDER BY p.submitted_at DESC, p.id DESC";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setLong(1, user.id);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            long id = rs.getLong("id");
                            Timestamp ts = rs.getTimestamp("submitted_at");
                            long ms = ts == null ? 0L : ts.getTime();
                            String isoTime = ts == null ? "" : Instant.ofEpochMilli(ms).atZone(shanghai).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                            String mode = String.valueOf(rs.getString("mode"));
                            boolean hasAttack = jsonContainsAttackRelation(rs.getString("standard_json"))
                                    || jsonContainsAttackRelation(rs.getString("answer_json"))
                                    || jsonContainsAttackRelation(rs.getString("report_json"));

                            Map<String, Object> ev = new LinkedHashMap<>();
                            ev.put("eventId", "PRACTICE:" + id);
                            ev.put("source", "PRACTICE");
                            ev.put("rawId", id);
                            ev.put("attemptId", id);
                            ev.put("materialId", rs.getLong("material_id"));
                            ev.put("seedCode", rs.getString("seed_code"));
                            ev.put("caseTitle", rs.getString("title"));
                            ev.put("trainingMode", mode);
                            ev.put("attemptNo", rs.getInt("version"));
                            ev.put("submittedAt", isoTime);
                            ev.put("submittedAtMs", ms);
                            ev.put("totalScore", rs.getInt("total_score"));
                            ev.put("elementScore", rs.getInt("label_score"));
                            ev.put("relationScore", rs.getInt("relation_score"));
                            ev.put("structureScore", rs.getInt("segment_score"));
                            ev.put("hasAttackEvidence", hasAttack);
                            ev.put("dimensions", resolveEventDimensions(mode, hasAttack));
                            ev.put("allowRetry", true);
                            ev.put("archived", false);
                            ev.put("overdue", false);
                            combined.add(ev);
                        }
                    }
                }
            } catch (SQLException ex) {
                sourceStatus.put("practice", "error");
            }
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "加载素养历史事件失败: " + ex.getMessage());
        }

        // Deterministic descending sort: (submittedAtMs DESC, source DESC, rawId DESC)
        combined.sort((a, b) -> {
            int cmpMs = Long.compare((Long) b.get("submittedAtMs"), (Long) a.get("submittedAtMs"));
            if (cmpMs != 0) return cmpMs;
            int cmpSrc = String.valueOf(b.get("source")).compareTo(String.valueOf(a.get("source")));
            if (cmpSrc != 0) return cmpSrc;
            return Long.compare((Long) b.get("rawId"), (Long) a.get("rawId"));
        });

        int totalCount = combined.size();
        List<Map<String, Object>> afterCursor = new ArrayList<>();
        for (Map<String, Object> ev : combined) {
            if (cursorMs != null && cursorSource != null && cursorId != null) {
                long ms = (Long) ev.get("submittedAtMs");
                String src = String.valueOf(ev.get("source"));
                long id = (Long) ev.get("rawId");
                int cmpMs = Long.compare(ms, cursorMs);
                int cmpSrc = src.compareTo(cursorSource);
                int cmpId = Long.compare(id, cursorId);
                boolean strictlyOlder = cmpMs < 0 || (cmpMs == 0 && (cmpSrc < 0 || (cmpSrc == 0 && cmpId < 0)));
                if (!strictlyOlder) continue;
            }
            afterCursor.add(ev);
        }

        boolean hasMore = afterCursor.size() > limit;
        List<Map<String, Object>> page = hasMore ? new ArrayList<>(afterCursor.subList(0, limit)) : afterCursor;
        String nextCursor = null;
        if (hasMore && !page.isEmpty()) {
            Map<String, Object> last = page.get(page.size() - 1);
            nextCursor = last.get("submittedAtMs") + "|" + last.get("source") + "|" + last.get("rawId");
        }

        // Strip internal rawId before returning
        for (Map<String, Object> ev : page) {
            ev.remove("rawId");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("events", page);
        result.put("nextCursor", nextCursor);
        result.put("hasMore", hasMore);
        result.put("totalCount", totalCount);
        result.put("sources", sourceStatus);
        return result;
    }

    private Long resolvePrimaryTeachingCaseId(Connection conn, long assignmentId) {
        String sql = "SELECT c.id FROM teaching_assignment_case c " +
                "JOIN teaching_assignment a ON a.id = c.assignment_id " +
                "WHERE c.assignment_id = ? " +
                "ORDER BY CASE WHEN c.material_id = a.material_id THEN 0 ELSE 1 END, c.sort_order, c.id LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, assignmentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getLong(1);
            }
        } catch (SQLException ignored) {
        }
        return null;
    }

    private boolean hasGoldAttackRelation(Connection conn, long annotationId) {
        if (annotationId <= 0) return false;
        String sql = "SELECT 1 FROM relation r JOIN relation_type rt ON rt.id = r.relation_type_id " +
                "WHERE r.annotation_id = ? AND rt.code = 'A' LIMIT 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, annotationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ignored) {
            return false;
        }
    }

    private boolean jsonContainsAttackRelation(String json) {
        if (json == null || json.isBlank()) return false;
        return json.contains("\"type\":\"A\"")
                || json.contains("\"type\": \"A\"")
                || json.contains("\"A[")
                || json.contains("反对关系")
                || json.contains("反驳关系");
    }

    private List<String> resolveEventDimensions(String mode, boolean hasAttack) {
        List<String> dims = new ArrayList<>();
        String m = mode == null ? "" : mode.trim().toUpperCase(Locale.ROOT);
        if ("LABEL".equals(m) || "ELEMENT_QUIZ".equals(m)) {
            dims.add("element");
        } else if ("RELATION".equals(m) || "RELATION_PUZZLE".equals(m)) {
            dims.add("relation");
        } else if ("SEGMENTATION".equals(m)) {
            dims.add("structure");
        } else {
            dims.add("element");
            dims.add("relation");
            dims.add("structure");
        }
        if (hasAttack && !dims.contains("evaluation")) {
            dims.add("evaluation");
        }
        return dims;
    }

    public List<Map<String, Object>> getExemplars() {
        try (Connection conn = dataSource.getConnection()) {
            return loadCorpusExemplars(conn);
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "加载活体标签词典失败: " + ex.getMessage());
        }
    }

    public Map<String, Object> createTrainingTask(User creator, Map<String, Object> body) {
        if (!"admin".equals(creator.role) && !creator.canCreateTask) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅教师或管理员可发布实训任务");
        }
        String title = String.valueOf(body.getOrDefault("title", "")).trim();
        String caseCode = String.valueOf(body.getOrDefault("caseCode", "CASE-01")).trim();
        String trainingMode = String.valueOf(body.getOrDefault("trainingMode", "FULL_GRAPH")).trim();
        String courseClass = String.valueOf(body.getOrDefault("courseClass", "2024级法学本科实训班")).trim();
        String description = String.valueOf(body.getOrDefault("description", "")).trim();
        String deadline = String.valueOf(body.getOrDefault("deadline", "2026-12-30 23:59")).trim();
        if (title.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写训练任务名称");
        }
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO training_assignment_task (title, case_code, training_mode, course_class, description, deadline, allow_retry, instant_feedback, creator_id) " +
                             "VALUES (?, ?, ?, ?, ?, ?, 1, 1, ?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, title);
            ps.setString(2, caseCode);
            ps.setString(3, trainingMode);
            ps.setString(4, courseClass);
            ps.setString(5, description);
            ps.setString(6, deadline);
            ps.setLong(7, creator.id);
            ps.executeUpdate();
            long id = 0;
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) id = keys.getLong(1);
            }
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("id", id);
            res.put("title", title);
            res.put("caseCode", caseCode);
            res.put("trainingMode", trainingMode);
            return res;
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "创建实训任务失败: " + ex.getMessage());
        }
    }

    public void saveTeacherComment(long attemptId, String comment) {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE training_attempt SET teacher_comment = ? WHERE id = ?")) {
            ps.setString(1, comment == null ? "" : comment.trim());
            ps.setLong(2, attemptId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "保存教师评语失败: " + ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getAttemptDetail(User viewer, long attemptId) {
        String sql = "SELECT a.*, u.real_name, u.username, m.subtitle, m.category, m.difficulty, m.dispute_focus, m.learning_goal, m.teacher_note, m.gold_annotation_id, g.title AS case_title, g.extracted_text " +
                "FROM training_attempt a " +
                "JOIN sys_user u ON u.id = a.user_id " +
                ATTEMPT_CASE_JOIN +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "WHERE a.id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, attemptId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该次实训记录");
                }
                long ownerId = rs.getLong("user_id");
                boolean isTeacherOrAdmin = "admin".equals(viewer.role) || viewer.canCreateTask || "reviewer".equals(viewer.username);
                if (ownerId != viewer.id && !isTeacherOrAdmin) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权查看他人实训详情");
                }
                long goldAnnId = rs.getLong("gold_annotation_id");
                List<Map<String, Object>> goldProps = loadPropositions(conn, goldAnnId);
                List<Map<String, Object>> goldRels = loadRelations(conn, goldAnnId, goldProps);

                Map<String, Object> payload = objectMapper.readValue(rs.getString("student_payload_json"), new TypeReference<>() {});
                Map<String, Object> diffReport = objectMapper.readValue(rs.getString("diff_report_json"), new TypeReference<>() {});

                Map<String, Object> out = new LinkedHashMap<>();
                out.put("attemptId", rs.getLong("id"));
                out.put("userId", ownerId);
                out.put("studentName", rs.getString("real_name"));
                out.put("caseCode", rs.getString("case_code"));
                out.put("caseTitle", rs.getString("case_title"));
                out.put("subtitle", rs.getString("subtitle"));
                out.put("category", rs.getString("category"));
                out.put("difficulty", rs.getString("difficulty"));
                out.put("disputeFocus", rs.getString("dispute_focus"));
                out.put("learningGoal", rs.getString("learning_goal"));
                out.put("teacherNote", rs.getString("teacher_note"));
                out.put("cleanText", rs.getString("extracted_text"));
                out.put("trainingMode", rs.getString("training_mode"));
                out.put("attemptNo", rs.getInt("attempt_no"));
                out.put("totalScore", rs.getInt("total_score"));
                out.put("elementScore", rs.getInt("element_score"));
                out.put("relationScore", rs.getInt("relation_score"));
                out.put("structureScore", rs.getInt("structure_score"));
                out.put("reflectionNote", rs.getString("reflection_note"));
                out.put("teacherComment", rs.getString("teacher_comment"));
                out.put("submittedAt", rs.getTimestamp("submitted_at") == null ? "" : rs.getTimestamp("submitted_at").toString().substring(0, 16));
                out.put("studentPropositions", payload.getOrDefault("propositions", List.of()));
                out.put("studentRelations", payload.getOrDefault("relations", List.of()));
                out.put("goldPropositions", goldProps);
                out.put("goldRelations", goldRels);
                out.put("diffReport", diffReport);
                out.put("versionHistory", listUserCaseAttempts(conn, ownerId, rs.getString("case_code")));
                return out;
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "解析实训报告失败: " + ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> submitAttempt(User user, Map<String, Object> body) {
        String caseCode = String.valueOf(body.getOrDefault("caseCode", "")).trim();
        String mode = String.valueOf(body.getOrDefault("trainingMode", "FULL_GRAPH")).trim().toUpperCase(Locale.ROOT);
        Long taskId = body.get("taskId") instanceof Number n ? n.longValue() : null;
        String reflectionNote = body.get("reflectionNote") == null ? "" : String.valueOf(body.get("reflectionNote")).trim();

        List<Map<String, Object>> stuProps = (List<Map<String, Object>>) body.getOrDefault("propositions", List.of());
        List<Map<String, Object>> stuRels = (List<Map<String, Object>>) body.getOrDefault("relations", List.of());

        long attemptId;
        try (Connection conn = dataSource.getConnection()) {
            long goldAnnId;
            String sourceText;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT m.gold_annotation_id, g.extracted_text FROM training_case_meta m " +
                    "JOIN global_document g ON g.id=m.global_doc_id WHERE m.case_code = ?")) {
                ps.setString(1, caseCode);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "案例不存在: " + caseCode);
                    }
                    goldAnnId = rs.getLong(1);
                    sourceText = rs.getString(2);
                }
            }

            List<Map<String, Object>> goldProps = loadPropositions(conn, goldAnnId);
            List<Map<String, Object>> goldRels = loadRelations(conn, goldAnnId, goldProps);

            Map<String, Object> diffReport = computeDiagnosticDiff(mode, stuProps, stuRels, goldProps, goldRels);
            int totalScore = ((Number) diffReport.get("totalScore")).intValue();
            int elementScore = ((Number) diffReport.get("elementScore")).intValue();
            int relationScore = ((Number) diffReport.get("relationScore")).intValue();
            int structureScore = ((Number) diffReport.get("structureScore")).intValue();

            int nextAttemptNo = 1;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COALESCE(MAX(attempt_no), 0) + 1 FROM training_attempt WHERE user_id = ? AND case_code = ?")) {
                ps.setLong(1, user.id);
                ps.setString(2, caseCode);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) nextAttemptNo = rs.getInt(1);
                }
            }

            Map<String, Object> studentPayload = new LinkedHashMap<>();
            studentPayload.put("sourceText", sourceText);
            if (body.get("graphLayout") instanceof Map<?, ?> layout) studentPayload.put("graphLayout", layout);
            studentPayload.put("propositions", stuProps);
            studentPayload.put("relations", stuRels);

            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO training_attempt (user_id, task_id, case_code, training_mode, attempt_no, total_score, element_score, relation_score, structure_score, student_payload_json, diff_report_json, reflection_note) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, user.id);
                if (taskId != null) ps.setLong(2, taskId);
                else ps.setNull(2, Types.BIGINT);
                ps.setString(3, caseCode);
                ps.setString(4, mode);
                ps.setInt(5, nextAttemptNo);
                ps.setInt(6, totalScore);
                ps.setInt(7, elementScore);
                ps.setInt(8, relationScore);
                ps.setInt(9, structureScore);
                ps.setString(10, objectMapper.writeValueAsString(studentPayload));
                ps.setString(11, objectMapper.writeValueAsString(diffReport));
                ps.setString(12, reflectionNote);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    attemptId = keys.getLong(1);
                }
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "提交实训并生成诊断失败: " + ex.getMessage());
        }
        return getAttemptDetail(user, attemptId);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> computeDiagnosticDiff(
            String mode,
            List<Map<String, Object>> stuProps,
            List<Map<String, Object>> stuRels,
            List<Map<String, Object>> goldProps,
            List<Map<String, Object>> goldRels
    ) {
        // 1. Align student propositions to gold propositions (by propId if ELEMENT_QUIZ/RELATION_PUZZLE, or span IoU / text similarity in FULL_GRAPH)
        Map<String, String> stuToGoldPropId = new HashMap<>();
        Set<String> matchedGoldProps = new HashSet<>();
        List<Map<String, Object>> propDiffItems = new ArrayList<>();
        List<Map<String, String>> confusions = new ArrayList<>();

        int propCorrect = 0;
        int propWrongLabel = 0;
        int propExtra = 0;

        for (Map<String, Object> sp : stuProps) {
            String sId = String.valueOf(sp.getOrDefault("propId", ""));
            String sTag = normalizeTag(sp.get("tag"));
            int sStart = sp.get("startPos") instanceof Number n ? n.intValue() : -1;
            int sEnd = sp.get("endPos") instanceof Number n ? n.intValue() : -1;
            String sText = String.valueOf(sp.getOrDefault("text", sp.getOrDefault("selectedText", "")));

            Map<String, Object> bestGold = null;
            double bestIoU = 0.0;

            if ("ELEMENT_QUIZ".equals(mode) || "RELATION_PUZZLE".equals(mode)) {
                for (Map<String, Object> gp : goldProps) {
                    if (sId.equals(gp.get("propId"))) {
                        bestGold = gp;
                        bestIoU = 1.0;
                        break;
                    }
                }
            }
            if (bestGold == null) {
                for (Map<String, Object> gp : goldProps) {
                    String gId = String.valueOf(gp.get("propId"));
                    if (matchedGoldProps.contains(gId)) continue;
                    int gStart = ((Number) gp.get("startPos")).intValue();
                    int gEnd = ((Number) gp.get("endPos")).intValue();
                    double iou = computeSpanIoU(sStart, sEnd, gStart, gEnd);
                    if (iou == 0 && !sText.isBlank()) {
                        String gText = String.valueOf(gp.get("text"));
                        if (gText.contains(sText) || sText.contains(gText)) {
                            iou = (double) Math.min(sText.length(), gText.length()) / Math.max(1, Math.max(sText.length(), gText.length()));
                        }
                    }
                    if (iou > bestIoU) {
                        bestIoU = iou;
                        bestGold = gp;
                    }
                }
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentPropId", sId);
            item.put("text", sText);
            item.put("studentTag", sTag);
            item.put("studentTagName", TAG_NAMES.getOrDefault(sTag, sTag.isEmpty() ? "未选择标签" : sTag));

            if (bestGold != null && bestIoU >= 0.42) {
                String gId = String.valueOf(bestGold.get("propId"));
                String gTag = normalizeTag(bestGold.get("tag"));
                matchedGoldProps.add(gId);
                stuToGoldPropId.put(sId, gId);

                item.put("goldPropId", gId);
                item.put("goldText", bestGold.get("text"));
                item.put("goldTag", gTag);
                item.put("goldTagName", TAG_NAMES.getOrDefault(gTag, gTag));
                item.put("startPos", bestGold.get("startPos"));
                item.put("endPos", bestGold.get("endPos"));

                if (sTag.equalsIgnoreCase(gTag)) {
                    propCorrect++;
                    item.put("status", "correct"); // Green: 正确项
                    item.put("color", "green");
                    item.put("reason", "要素边界与法律性质判断完全准确");
                } else {
                    propWrongLabel++;
                    item.put("status", "wrong"); // Red: 错误项
                    item.put("color", "red");
                    String reason = explainTagConfusion(sTag, gTag);
                    item.put("reason", reason);
                    confusions.add(Map.of(
                            "goldPropId", gId,
                            "text", String.valueOf(bestGold.get("text")),
                            "studentTag", sTag.isEmpty() ? "未标" : sTag,
                            "goldTag", gTag,
                            "explanation", reason
                    ));
                }
            } else {
                propExtra++;
                item.put("goldPropId", null);
                item.put("startPos", sStart);
                item.put("endPos", sEnd);
                item.put("status", "extra"); // Gray: 多余项
                item.put("color", "gray");
                item.put("reason", "该片段属于背景叙述或切分粒度偏离本案核心说理单元");
            }
            propDiffItems.add(item);
        }

        int propMissing = 0;
        for (Map<String, Object> gp : goldProps) {
            String gId = String.valueOf(gp.get("propId"));
            if (!matchedGoldProps.contains(gId)) {
                propMissing++;
                String gTag = normalizeTag(gp.get("tag"));
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("studentPropId", null);
                item.put("goldPropId", gId);
                item.put("text", gp.get("text"));
                item.put("goldText", gp.get("text"));
                item.put("studentTag", "");
                item.put("goldTag", gTag);
                item.put("goldTagName", TAG_NAMES.getOrDefault(gTag, gTag));
                item.put("startPos", gp.get("startPos"));
                item.put("endPos", gp.get("endPos"));
                item.put("status", "missing"); // Yellow: 遗漏项
                item.put("color", "yellow");
                item.put("reason", gTag.startsWith("GM")
                        ? "遗漏了关键『规范大前提』，会导致后续三段论推理变成无源之水"
                        : ("SM".equals(gTag) ? "遗漏了法院阶段性或最终『规范评价结论』节点" : "遗漏了支撑推理的关键『案件事实』要素"));
                propDiffItems.add(item);
            }
        }

        // 2. Compare relations by canonical structural signature mapped into gold proposition IDs!
        Map<String, String> goldRelSigById = new HashMap<>();
        for (Map<String, Object> gr : goldRels) {
            goldRelSigById.put(String.valueOf(gr.get("relId")), buildRelSignature(gr, goldRels, Map.of()));
        }
        Map<String, Map<String, Object>> goldSigToRel = new LinkedHashMap<>();
        for (Map<String, Object> gr : goldRels) {
            String sig = goldRelSigById.get(String.valueOf(gr.get("relId")));
            goldSigToRel.put(sig, gr);
        }

        Set<String> matchedGoldRelSigs = new HashSet<>();
        List<Map<String, Object>> relDiffItems = new ArrayList<>();
        int relCorrect = 0;
        int relWrong = 0;
        int relExtra = 0;

        for (Map<String, Object> sr : stuRels) {
            String sig = buildRelSignature(sr, stuRels, stuToGoldPropId);
            String sType = String.valueOf(sr.getOrDefault("type", sr.getOrDefault("relationType", "S"))).toUpperCase(Locale.ROOT);
            String sId = String.valueOf(sr.getOrDefault("relId", ""));
            String sFormula = String.valueOf(sr.getOrDefault("formula", sr.getOrDefault("expression", sig)));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentRelId", sId);
            item.put("studentType", sType);
            item.put("studentFormula", sFormula);

            if (goldSigToRel.containsKey(sig)) {
                Map<String, Object> gr = goldSigToRel.get(sig);
                matchedGoldRelSigs.add(sig);
                relCorrect++;
                item.put("goldRelId", gr.get("relId"));
                item.put("goldType", gr.get("type"));
                item.put("goldFormula", gr.get("expression"));
                item.put("status", "correct"); // Green
                item.put("color", "green");
                item.put("reason", "论证连接与方向完全契合法学院标准图谱");
            } else {
                // Check if same leaf propositions exist in gold with a different relation type or reversed direction!
                Set<String> sLeaves = extractLeafProps(sig);
                Map<String, Object> nearGold = null;
                String nearSig = null;
                for (Map.Entry<String, Map<String, Object>> entry : goldSigToRel.entrySet()) {
                    if (matchedGoldRelSigs.contains(entry.getKey())) continue;
                    Set<String> gLeaves = extractLeafProps(entry.getKey());
                    if (!sLeaves.isEmpty() && sLeaves.equals(gLeaves)) {
                        nearGold = entry.getValue();
                        nearSig = entry.getKey();
                        break;
                    }
                }
                if (nearGold != null) {
                    matchedGoldRelSigs.add(nearSig);
                    relWrong++;
                    String gType = String.valueOf(nearGold.get("type"));
                    item.put("goldRelId", nearGold.get("relId"));
                    item.put("goldType", gType);
                    item.put("goldFormula", nearGold.get("expression"));
                    item.put("status", "wrong"); // Red
                    item.put("color", "red");
                    item.put("reason", sType.equals(gType)
                            ? "论证箭头方向颠倒：请检查『理由（源）』与『结论/规范（目标）』的指向关系"
                            : "关系性质误判：你标为 " + REL_NAMES.getOrDefault(sType, sType) + "，标准结构为 " + REL_NAMES.getOrDefault(gType, gType));
                } else {
                    relExtra++;
                    item.put("goldRelId", null);
                    item.put("status", "extra"); // Gray
                    item.put("color", "gray");
                    item.put("reason", "跨层跳步连线或冗余连接：请留意是否漏掉了中间的组合(J)或要件匹配(M)枢纽");
                }
            }
            relDiffItems.add(item);
        }

        int relMissing = 0;
        int missedJointCount = 0;
        int missedMatchCount = 0;
        int missedAttackCount = 0;
        for (Map.Entry<String, Map<String, Object>> entry : goldSigToRel.entrySet()) {
            if (!matchedGoldRelSigs.contains(entry.getKey())) {
                relMissing++;
                Map<String, Object> gr = entry.getValue();
                String gType = String.valueOf(gr.get("type"));
                if ("J".equals(gType)) missedJointCount++;
                if ("M".equals(gType)) missedMatchCount++;
                if ("A".equals(gType)) missedAttackCount++;

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("studentRelId", null);
                item.put("goldRelId", gr.get("relId"));
                item.put("goldType", gType);
                item.put("goldFormula", gr.get("expression"));
                item.put("status", "missing"); // Yellow
                item.put("color", "yellow");
                item.put("reason", explainMissingRelation(gType));
                relDiffItems.add(item);
            }
        }

        // 3. Calculate dimensions according to training mode!
        int elementScore = goldProps.isEmpty() ? 100 : (int) Math.round(100.0 * propCorrect / Math.max(1, goldProps.size() + propExtra * 0.5));
        int relationScore = "ELEMENT_QUIZ".equals(mode)
                ? elementScore
                : (goldRels.isEmpty() ? 100 : (int) Math.round(100.0 * relCorrect / Math.max(1, goldRels.size() + relExtra * 0.5)));
        int structureScore = "ELEMENT_QUIZ".equals(mode)
                ? (int) Math.round(elementScore * 0.9 + (propMissing == 0 ? 10 : 0))
                : (int) Math.round(elementScore * 0.45 + relationScore * 0.55);

        int totalScore;
        if ("ELEMENT_QUIZ".equals(mode)) {
            totalScore = elementScore;
        } else if ("RELATION_PUZZLE".equals(mode)) {
            totalScore = (int) Math.round(relationScore * 0.8 + structureScore * 0.2);
        } else {
            totalScore = (int) Math.round(elementScore * 0.4 + relationScore * 0.35 + structureScore * 0.25);
        }

        // 4. Generate high-value Legal Literacy Coaching Cards!
        List<Map<String, String>> diagnosticCards = buildDiagnosticCards(
                mode, confusions, propMissing, missedJointCount, missedMatchCount, missedAttackCount, relExtra, totalScore);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalScore", Math.max(0, Math.min(100, totalScore)));
        out.put("elementScore", Math.max(0, Math.min(100, elementScore)));
        out.put("relationScore", Math.max(0, Math.min(100, relationScore)));
        out.put("structureScore", Math.max(0, Math.min(100, structureScore)));
        out.put("propStats", Map.of(
                "correct", propCorrect,
                "wrong", propWrongLabel,
                "missing", propMissing,
                "extra", propExtra,
                "goldTotal", goldProps.size()
        ));
        out.put("relStats", Map.of(
                "correct", relCorrect,
                "wrong", relWrong,
                "missing", relMissing,
                "extra", relExtra,
                "goldTotal", goldRels.size()
        ));
        out.put("propositionDiffs", propDiffItems);
        out.put("relationDiffs", relDiffItems);
        out.put("confusions", confusions);
        out.put("diagnosticCards", diagnosticCards);
        return out;
    }

    private List<Map<String, String>> buildDiagnosticCards(
            String mode,
            List<Map<String, String>> confusions,
            int propMissing,
            int missedJointCount,
            int missedMatchCount,
            int missedAttackCount,
            int relExtra,
            int totalScore
    ) {
        List<Map<String, String>> cards = new ArrayList<>();
        if (!confusions.isEmpty()) {
            Map<String, String> first = confusions.get(0);
            cards.add(Map.of(
                    "level", "error",
                    "category", "法律概念与法源定性辨析",
                    "title", "发现 " + confusions.size() + " 处命题性质混淆（典型：" + first.get("studentTag") + " → 标准 " + first.get("goldTag") + "）",
                    "advice", first.get("explanation") + "（例句：「" + truncate(first.get("text"), 36) + "」）"
            ));
        }
        if (!"ELEMENT_QUIZ".equals(mode) && (missedJointCount > 0 || missedMatchCount > 0)) {
            cards.add(Map.of(
                    "level", "warning",
                    "category", "司法三段论严密性诊断",
                    "title", "检测到『单点跳步推理』倾向（遗漏组合 J " + missedJointCount + " 处 / 要件匹配 M " + missedMatchCount + " 处）",
                    "advice", "在严谨的裁判说理中，单一客观事实（SF）往往不能直接跳到判决结果（SM），通常需多个事实要件先合取成组合结构（⊕ J），再与一般规范大前提完成要件涵摄匹配（⊕→ M），最后支撑结论（● S）。"
            ));
        }
        if (!"ELEMENT_QUIZ".equals(mode) && missedAttackCount > 0) {
            cards.add(Map.of(
                    "level", "warning",
                    "category", "诉辩交锋与反方抗辩意识",
                    "title", "遗漏了 " + missedAttackCount + " 处『反对/驳斥关系（A）』",
                    "advice", "请核对“辩称……但未能提供证据”“本院不予采纳”等表述，用反对关系（A）标注法院驳回抗辩的理由。"
            ));
        }
        if ("FULL_GRAPH".equals(mode) && propMissing > 0) {
            cards.add(Map.of(
                    "level", "info",
                    "category", "文书阅读覆盖率提示",
                    "title", "尚有 " + propMissing + " 个标准论证要素未被提取（已在图中用黄色高亮）",
                    "advice", "建议对照标准图中的黄色遗漏节点回看原文，重点检查是否跳过了段首引用的法条大前提或过渡性中间结论。"
            ));
        }
        if (cards.isEmpty() || totalScore >= 90) {
            cards.add(Map.of(
                    "level", "success",
                    "category", "法律论证思维表现优异",
                    "title", "三段论结构完整，事实与规范区分清晰",
                    "advice", "你已准确把握本案的争议焦点与说理脉络。建议尝试更高难度的指导性案例，或在『多人协同标注』中与同学探讨复杂嵌套结构。"
            ));
        }
        return cards;
    }

    private String explainTagConfusion(String sTag, String gTag) {
        if (sTag.isEmpty()) {
            return "该要素尚未指派性质标签，标准类型为 " + TAG_NAMES.getOrDefault(gTag, gTag);
        }
        if ((sTag.equals("GM-L") && gTag.equals("GM-I")) || (sTag.equals("GM-I") && gTag.equals("GM-L"))) {
            return "法源层次混淆：『GM-L 法律条文』限于成文法条原文引用或直接复述；法官或司法文件对条文适用条件作出的推演阐释（如“据此，应当理解为…”）属于『GM-I 法律解释』";
        }
        if ((sTag.equals("SF") && gTag.equals("SM")) || (sTag.equals("SM") && gTag.equals("SF"))) {
            return "事实与规范评价混淆：『SF 个别事实』是举证查明的客观行为/事件（发生了什么）；而“构成违约”“系劳动关系”“不予支持”等含权利义务定性的判断属于『SM 个别规范判断』";
        }
        if (sTag.startsWith("GM") && (gTag.equals("SF") || gTag.equals("SM"))) {
            return "一般与个别判断混淆：『GM 一般规范』是可反复适用的抽象规则大前提，而针对本案特定当事人的具体陈述属于个别判断（" + gTag + "）";
        }
        if (gTag.equals("GM-C")) {
            return "漏识合同规范基础：当事人合同条款系约束双方的自治规范大前提，应标为『GM-C 合同及合同解释』而非普通事实";
        }
        return "性质偏差：你将该命题归为 " + TAG_NAMES.getOrDefault(sTag, sTag) + "，法学院基准定性为 " + TAG_NAMES.getOrDefault(gTag, gTag);
    }

    private String explainMissingRelation(String gType) {
        return switch (gType) {
            case "J" -> "遗漏组合关系（J）：这几个前提缺一不可，必须合取后才能共同发挥推理作用";
            case "M" -> "遗漏匹配关系（M）：缺少个案事实/评价向一般规范构成要件的涵摄对应连接";
            case "A" -> "遗漏反对关系（A）：未能标出法院理由对当事人抗辩主张的否定驳斥";
            case "I" -> "遗漏同一关系（I）：前后两个命题表达同一法律判断的重述对应";
            default -> "遗漏支持关系（S）：缺少前提理由向结论命题的有向推导连线";
        };
    }

    @SuppressWarnings("unchecked")
    private String buildRelSignature(Map<String, Object> rel, List<Map<String, Object>> allRels, Map<String, String> propAliasMap) {
        Map<String, Map<String, Object>> byId = new HashMap<>();
        for (Map<String, Object> r : allRels) {
            byId.put(String.valueOf(r.getOrDefault("relId", "")), r);
        }
        return resolveRelSigRecursive(rel, byId, propAliasMap, new HashSet<>());
    }

    @SuppressWarnings("unchecked")
    private String resolveRelSigRecursive(
            Map<String, Object> rel,
            Map<String, Map<String, Object>> byId,
            Map<String, String> propAliasMap,
            Set<String> visited
    ) {
        String type = String.valueOf(rel.getOrDefault("type", rel.getOrDefault("relationType", "S"))).toUpperCase(Locale.ROOT);
        String id = String.valueOf(rel.getOrDefault("relId", ""));
        if (!id.isEmpty() && !visited.add(id)) {
            return id;
        }
        List<String> rawMembers = new ArrayList<>();
        Object memObj = rel.get("members");
        if (memObj instanceof List<?> list && !list.isEmpty()) {
            for (Object item : list) {
                if (item instanceof String s) {
                    rawMembers.add(s);
                } else if (item instanceof Map<?, ?> m) {
                    Object t = m.get("targetId");
                    if (t != null) rawMembers.add(String.valueOf(t));
                }
            }
        } else {
            if (rel.get("source") != null) rawMembers.add(String.valueOf(rel.get("source")));
            if (rel.get("target") != null) rawMembers.add(String.valueOf(rel.get("target")));
        }

        List<String> resolved = new ArrayList<>();
        for (String m : rawMembers) {
            if (byId.containsKey(m)) {
                resolved.add(resolveRelSigRecursive(byId.get(m), byId, propAliasMap, new HashSet<>(visited)));
            } else {
                resolved.add(propAliasMap.getOrDefault(m, m));
            }
        }
        if ("J".equals(type) || "I".equals(type)) {
            Collections.sort(resolved);
        }
        return type + "(" + String.join(",", resolved) + ")";
    }

    private Set<String> extractLeafProps(String sig) {
        Set<String> out = new HashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("P\\d+").matcher(sig);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private double computeSpanIoU(int s1, int e1, int s2, int e2) {
        if (s1 < 0 || e1 <= s1 || s2 < 0 || e2 <= s2) return 0.0;
        int inter = Math.max(0, Math.min(e1, e2) - Math.max(s1, s2));
        if (inter <= 0) return 0.0;
        int union = (e1 - s1) + (e2 - s2) - inter;
        return union <= 0 ? 0.0 : (double) inter / union;
    }

    private String normalizeTag(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private Map<String, Object> mapCaseRow(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id"));
        m.put("caseCode", rs.getString("case_code"));
        m.put("globalDocId", rs.getLong("global_doc_id"));
        m.put("goldAnnotationId", rs.getLong("gold_annotation_id"));
        m.put("title", rs.getString("title"));
        m.put("subtitle", rs.getString("subtitle"));
        m.put("caseNo", rs.getString("case_no"));
        m.put("category", rs.getString("category"));
        m.put("caseType", rs.getString("case_type"));
        m.put("difficulty", rs.getString("difficulty"));
        m.put("estimatedMinutes", rs.getInt("estimated_minutes"));
        m.put("courseName", rs.getString("course_name"));
        m.put("disputeFocus", rs.getString("dispute_focus"));
        m.put("learningGoal", rs.getString("learning_goal"));
        m.put("teacherNote", rs.getString("teacher_note"));
        m.put("propositionCount", rs.getInt("proposition_count"));
        m.put("relationCount", rs.getInt("relation_count"));
        return m;
    }

    private List<Map<String, Object>> loadPropositions(Connection conn, long annotationId) throws SQLException {
        List<Map<String, Object>> list = new ArrayList<>();
        String sql = "SELECT id, display_id, sequence_no, start_pos, end_pos, selected_text, label_l1, label_l2, label_path " +
                "FROM proposition WHERE annotation_id = ? ORDER BY sequence_no ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, annotationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> p = new LinkedHashMap<>();
                    String lp = rs.getString("label_path");
                    String tag = (lp != null && !lp.isBlank()) ? lp : rs.getString("label_l1");
                    p.put("dbId", rs.getLong("id"));
                    p.put("propId", rs.getString("display_id"));
                    p.put("sequenceNo", rs.getInt("sequence_no"));
                    p.put("startPos", rs.getInt("start_pos"));
                    p.put("endPos", rs.getInt("end_pos"));
                    p.put("text", rs.getString("selected_text"));
                    p.put("selectedText", rs.getString("selected_text"));
                    p.put("tag", tag == null ? "" : tag);
                    p.put("tagName", TAG_NAMES.getOrDefault(tag == null ? "" : tag, tag == null ? "" : tag));
                    p.put("labelL1", rs.getString("label_l1"));
                    p.put("labelL2", rs.getString("label_l2"));
                    list.add(p);
                }
            }
        }
        return list;
    }

    private List<Map<String, Object>> loadRelations(Connection conn, long annotationId, List<Map<String, Object>> props) throws SQLException {
        Map<Long, String> propIdByDbId = new HashMap<>();
        for (Map<String, Object> p : props) {
            propIdByDbId.put(((Number) p.get("dbId")).longValue(), String.valueOf(p.get("propId")));
        }

        List<Map<String, Object>> rawRels = new ArrayList<>();
        Map<Long, String> relDisplayByDbId = new HashMap<>();
        String sql = "SELECT id, display_id, sequence_no, relation_type, expression FROM argument_relation WHERE annotation_id = ? ORDER BY sequence_no ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, annotationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long dbId = rs.getLong("id");
                    String disp = rs.getString("display_id");
                    relDisplayByDbId.put(dbId, disp);
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("dbId", dbId);
                    r.put("relId", disp);
                    r.put("sequenceNo", rs.getInt("sequence_no"));
                    r.put("type", rs.getString("relation_type"));
                    r.put("relationType", rs.getString("relation_type"));
                    r.put("typeName", REL_NAMES.getOrDefault(rs.getString("relation_type"), rs.getString("relation_type")));
                    r.put("expression", rs.getString("expression"));
                    r.put("formula", rs.getString("expression"));
                    rawRels.add(r);
                }
            }
        }

        String mSql = "SELECT member_type, proposition_id, child_relation_id, member_role, member_order " +
                "FROM relation_member WHERE relation_id = ? ORDER BY member_order ASC";
        for (Map<String, Object> r : rawRels) {
            long relDbId = ((Number) r.get("dbId")).longValue();
            List<String> memberIds = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(mSql)) {
                ps.setLong(1, relDbId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String mt = rs.getString("member_type");
                        if ("P".equals(mt)) {
                            String pid = propIdByDbId.get(rs.getLong("proposition_id"));
                            if (pid != null) memberIds.add(pid);
                        } else {
                            String rid = relDisplayByDbId.get(rs.getLong("child_relation_id"));
                            if (rid != null) memberIds.add(rid);
                        }
                    }
                }
            }
            r.put("members", memberIds);
            if (memberIds.size() >= 2) {
                r.put("source", memberIds.get(0));
                r.put("target", memberIds.get(1));
            }
            r.remove("dbId");
        }
        for (Map<String, Object> p : props) {
            p.remove("dbId");
        }
        return rawRels;
    }

    private Map<String, Object> loadUserCaseProgress(Connection conn, long userId, String caseCode) throws SQLException {
        Map<String, Object> p = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*), COALESCE(MAX(total_score), 0), MAX(id) FROM training_attempt WHERE user_id = ? AND case_code = ?")) {
            ps.setLong(1, userId);
            ps.setString(2, caseCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    p.put("userAttemptCount", rs.getInt(1));
                    p.put("userBestScore", rs.getInt(2));
                    p.put("latestAttemptId", rs.getObject(3));
                }
            }
        }
        return p;
    }

    private List<Map<String, Object>> listTasksWithUserStatus(Connection conn, long userId) throws SQLException {
        List<Map<String, Object>> out = new ArrayList<>();
        String sql = "SELECT t.*, g.title AS case_title, m.category, m.difficulty, m.estimated_minutes, m.proposition_count, m.relation_count " +
                "FROM training_assignment_task t " +
                "JOIN training_case_meta m ON CAST(m.case_code AS CHAR(32)) = CAST(t.case_code AS CHAR(32)) " +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "ORDER BY t.id ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> item = new LinkedHashMap<>();
                long taskId = rs.getLong("id");
                String caseCode = rs.getString("case_code");
                item.put("id", taskId);
                item.put("title", rs.getString("title"));
                item.put("caseCode", caseCode);
                item.put("caseTitle", rs.getString("case_title"));
                item.put("trainingMode", rs.getString("training_mode"));
                item.put("courseClass", rs.getString("course_class"));
                item.put("description", rs.getString("description"));
                item.put("deadline", rs.getString("deadline"));
                item.put("category", rs.getString("category"));
                item.put("difficulty", rs.getString("difficulty"));
                item.put("estimatedMinutes", rs.getInt("estimated_minutes"));
                item.put("propositionCount", rs.getInt("proposition_count"));
                item.put("relationCount", rs.getInt("relation_count"));

                // 同一案例的练习模式各自独立，是否需要再练取决于最新一次作答。
                item.put("allowRetry", rs.getBoolean("allow_retry"));
                try (PreparedStatement ups = conn.prepareStatement("""
                        SELECT id,total_score,COUNT(*) OVER () AS attempts,MAX(total_score) OVER () AS best_score
                        FROM training_attempt WHERE user_id=? AND case_code=? AND training_mode=?
                        ORDER BY id DESC LIMIT 1
                        """)) {
                    ups.setLong(1, userId);
                    ups.setString(2, caseCode);
                    ups.setString(3, rs.getString("training_mode"));
                    try (ResultSet urs = ups.executeQuery()) {
                        boolean submitted = urs.next();
                        item.put("attemptCount", submitted ? urs.getInt("attempts") : 0);
                        item.put("bestScore", submitted ? urs.getInt("best_score") : 0);
                        item.put("latestAttemptId", submitted ? urs.getLong("id") : null);
                        item.put("latestScore", submitted ? urs.getInt("total_score") : null);
                        item.put("status", submitted ? "已完成" : "待实训");
                    }
                }
                try (PreparedStatement cps = conn.prepareStatement(
                        "SELECT COUNT(*), COALESCE(AVG(total_score), 0) FROM training_attempt WHERE id IN " +
                        "(SELECT MAX(id) FROM training_attempt WHERE case_code=? AND training_mode=? GROUP BY user_id)")) {
                    cps.setString(1, caseCode);
                    cps.setString(2, rs.getString("training_mode"));
                    try (ResultSet crs = cps.executeQuery()) {
                        if (crs.next()) {
                            item.put("completedStudents", crs.getInt(1));
                            item.put("avgScore", Math.round(crs.getDouble(2)));
                        }
                    }
                }
                out.add(item);
            }
        }
        return out;
    }

    private List<Map<String, Object>> listUserCaseAttempts(Connection conn, long userId, String caseCode) throws SQLException {
        List<Map<String, Object>> list = new ArrayList<>();
        String sql = "SELECT id, attempt_no, training_mode, total_score, element_score, relation_score, structure_score, reflection_note, teacher_comment, submitted_at " +
                "FROM training_attempt WHERE user_id = ? AND case_code = ? ORDER BY attempt_no ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setString(2, caseCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("attemptId", rs.getLong("id"));
                    m.put("attemptNo", rs.getInt("attempt_no"));
                    m.put("trainingMode", rs.getString("training_mode"));
                    m.put("totalScore", rs.getInt("total_score"));
                    m.put("elementScore", rs.getInt("element_score"));
                    m.put("relationScore", rs.getInt("relation_score"));
                    m.put("structureScore", rs.getInt("structure_score"));
                    m.put("reflectionNote", rs.getString("reflection_note"));
                    m.put("teacherComment", rs.getString("teacher_comment"));
                    m.put("submittedAt", rs.getTimestamp("submitted_at") == null ? "" : rs.getTimestamp("submitted_at").toString().substring(0, 16));
                    list.add(m);
                }
            }
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listUserAttempts(Connection conn, long userId, int limit) throws SQLException {
        List<Map<String, Object>> list = new ArrayList<>();
        String sql = "SELECT a.id, a.case_code, a.attempt_no, a.training_mode, a.total_score, a.element_score, a.relation_score, a.structure_score, a.reflection_note, a.teacher_comment, a.submitted_at, g.title AS case_title " +
                "FROM training_attempt a " +
                ATTEMPT_CASE_JOIN +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "WHERE a.user_id = ? ORDER BY a.id DESC LIMIT ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("source", "TRAINING");
                    m.put("attemptId", rs.getLong("id"));
                    m.put("caseCode", rs.getString("case_code"));
                    m.put("caseTitle", rs.getString("case_title"));
                    m.put("attemptNo", rs.getInt("attempt_no"));
                    m.put("trainingMode", rs.getString("training_mode"));
                    m.put("totalScore", rs.getInt("total_score"));
                    m.put("elementScore", rs.getInt("element_score"));
                    m.put("relationScore", rs.getInt("relation_score"));
                    m.put("structureScore", rs.getInt("structure_score"));
                    m.put("reflectionNote", rs.getString("reflection_note"));
                    m.put("teacherComment", rs.getString("teacher_comment"));
                    m.put("submittedAt", rs.getTimestamp("submitted_at") == null ? "" : rs.getTimestamp("submitted_at").toString().substring(0, 16));
                    list.add(m);
                }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT sub.id, sub.assignment_id, sub.assignment_case_id, sub.version, sub.total_score, sub.segment_score, sub.label_score, sub.relation_score, sub.teacher_comment, sub.submitted_at, " +
                "a.title AS assignment_title, a.mode AS assignment_mode, ac.snapshot_json AS case_snapshot, a.snapshot_json AS task_snapshot " +
                "FROM teaching_submission sub " +
                "JOIN teaching_assignment a ON a.id = sub.assignment_id " +
                "LEFT JOIN teaching_assignment_case ac ON ac.id = sub.assignment_case_id " +
                "WHERE sub.user_id = ? ORDER BY sub.submitted_at DESC, sub.id DESC LIMIT ?")) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String aTitle = rs.getString("assignment_title");
                    String snapJson = rs.getString("case_snapshot");
                    if (snapJson == null || snapJson.isBlank()) snapJson = rs.getString("task_snapshot");
                    String cTitle = "";
                    if (snapJson != null && !snapJson.isBlank()) {
                        try {
                            Map<String, Object> snap = objectMapper.readValue(snapJson, new TypeReference<>() {});
                            cTitle = String.valueOf(snap.getOrDefault("title", ""));
                        } catch (Exception ignored) {
                        }
                    }
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("source", "TEACHING");
                    m.put("submissionId", rs.getLong("id"));
                    m.put("attemptId", rs.getLong("id"));
                    m.put("assignmentId", rs.getLong("assignment_id"));
                    m.put("assignmentCaseId", rs.getObject("assignment_case_id"));
                    m.put("caseTitle", cTitle.isBlank() ? aTitle : (aTitle + " · " + cTitle));
                    m.put("attemptNo", rs.getInt("version"));
                    m.put("trainingMode", rs.getString("assignment_mode"));
                    m.put("totalScore", rs.getInt("total_score"));
                    m.put("elementScore", rs.getInt("label_score"));
                    m.put("relationScore", rs.getInt("relation_score"));
                    m.put("structureScore", rs.getInt("segment_score"));
                    m.put("reflectionNote", "");
                    m.put("teacherComment", rs.getString("teacher_comment"));
                    m.put("submittedAt", rs.getTimestamp("submitted_at") == null ? "" : rs.getTimestamp("submitted_at").toString().substring(0, 16));
                    list.add(m);
                }
            }
        } catch (SQLException ignored) {
            // Teaching tables may not exist in minimal unit-test profiles.
        }
        list.sort((x, y) -> String.valueOf(y.getOrDefault("submittedAt", "")).compareTo(String.valueOf(x.getOrDefault("submittedAt", ""))));
        return list.size() > Math.max(limit, 20) ? list.subList(0, Math.max(limit, 20)) : list;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildCapabilityProfile(Connection conn, long userId) throws SQLException {
        double elemSum = 0, relSum = 0, structSum = 0;
        int elemCount = 0, relCount = 0, structCount = 0;
        int attemptCount = 0;
        Set<String> completedCaseKeys = new HashSet<>();
        int totalCases = 8;
        List<Map<String, Object>> mistakes = new ArrayList<>();

        try (PreparedStatement ps = conn.prepareStatement("SELECT DISTINCT case_code FROM training_attempt WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String code = rs.getString(1);
                    if (code != null && !code.isBlank()) completedCaseKeys.add("SEED:" + code);
                }
            }
        }

        String sql = "SELECT a.id, a.case_code, a.training_mode, a.element_score, a.relation_score, a.structure_score, a.diff_report_json, g.title AS case_title " +
                "FROM training_attempt a " +
                ATTEMPT_CASE_JOIN +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "WHERE a.user_id = ? ORDER BY a.id DESC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    attemptCount++;
                    String mode = rs.getString("training_mode");
                    if (!"RELATION_PUZZLE".equals(mode)) {
                        elemSum += rs.getInt("element_score"); elemCount++;
                    }
                    if (!"ELEMENT_QUIZ".equals(mode)) {
                        relSum += rs.getInt("relation_score"); relCount++;
                        structSum += rs.getInt("structure_score"); structCount++;
                    }
                    if (mistakes.size() < 8) {
                        try {
                            Map<String, Object> diff = objectMapper.readValue(rs.getString("diff_report_json"), new TypeReference<>() {});
                            List<Map<String, Object>> confs = (List<Map<String, Object>>) diff.getOrDefault("confusions", List.of());
                            for (Map<String, Object> c : confs) {
                                if (mistakes.size() >= 8) break;
                                Map<String, Object> mk = new LinkedHashMap<>(c);
                                mk.put("source", "TRAINING");
                                mk.put("caseCode", rs.getString("case_code"));
                                mk.put("caseTitle", rs.getString("case_title"));
                                mk.put("attemptId", rs.getLong("id"));
                                mistakes.add(mk);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }

        // Merge new teaching_submission and teaching_mistake records into the unified literacy profile.
        try {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM teaching_material WHERE published = 1 AND archived = 0")) {
                if (rs.next()) totalCases = Math.max(totalCases, rs.getInt(1));
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT sub.id, sub.assignment_id, sub.assignment_case_id, sub.segment_score, sub.label_score, sub.relation_score, a.mode, " +
                    "COALESCE(ac.material_id, a.material_id) AS material_id, tm.seed_code " +
                    "FROM teaching_submission sub " +
                    "JOIN teaching_assignment a ON a.id = sub.assignment_id " +
                    "LEFT JOIN teaching_assignment_case ac ON ac.id = sub.assignment_case_id " +
                    "LEFT JOIN teaching_material tm ON tm.id = COALESCE(ac.material_id, a.material_id) " +
                    "WHERE sub.user_id = ? ORDER BY sub.id DESC")) {
                ps.setLong(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        attemptCount++;
                        String seedCode = rs.getString("seed_code");
                        long matId = rs.getLong("material_id");
                        if (seedCode != null && !seedCode.isBlank()) completedCaseKeys.add("SEED:" + seedCode);
                        else if (matId > 0) completedCaseKeys.add("MAT:" + matId);
                        String mode = String.valueOf(rs.getString("mode"));
                        if ("LABEL".equals(mode) || "FULL_GRAPH".equals(mode)) {
                            elemSum += rs.getInt("label_score"); elemCount++;
                        }
                        if ("RELATION".equals(mode) || "FULL_GRAPH".equals(mode)) {
                            relSum += rs.getInt("relation_score"); relCount++;
                        }
                        if ("SEGMENTATION".equals(mode) || "FULL_GRAPH".equals(mode)) {
                            structSum += rs.getInt("segment_score"); structCount++;
                        }
                    }
                }
            }
            if (mistakes.size() < 12) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT m.id, m.assignment_id, m.assignment_case_id, m.question_key, m.detail_json, a.title AS assignment_title, a.mode AS assignment_mode, ac.snapshot_json AS case_snapshot, " +
                        "(SELECT sub.id FROM teaching_submission sub WHERE sub.assignment_id = m.assignment_id AND COALESCE(sub.assignment_case_id,0) = COALESCE(m.assignment_case_id,0) AND sub.user_id = m.user_id ORDER BY sub.version DESC, sub.id DESC LIMIT 1) AS latest_sub_id " +
                        "FROM teaching_mistake m " +
                        "JOIN teaching_assignment a ON a.id = m.assignment_id " +
                        "LEFT JOIN teaching_assignment_case ac ON ac.id = m.assignment_case_id " +
                        "WHERE m.user_id = ? AND m.mastered = 0 ORDER BY m.updated_at DESC, m.id DESC LIMIT 12")) {
                    ps.setLong(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next() && mistakes.size() < 12) {
                            try {
                                Map<String, Object> detail = objectMapper.readValue(rs.getString("detail_json"), new TypeReference<>() {});
                                String aTitle = rs.getString("assignment_title");
                                String cTitle = "";
                                String snapJson = rs.getString("case_snapshot");
                                if (snapJson != null && !snapJson.isBlank()) {
                                    Map<String, Object> snap = objectMapper.readValue(snapJson, new TypeReference<>() {});
                                    cTitle = String.valueOf(snap.getOrDefault("title", ""));
                                }
                                Map<String, Object> mk = new LinkedHashMap<>();
                                mk.put("source", "TEACHING");
                                mk.put("assignmentId", rs.getLong("assignment_id"));
                                mk.put("assignmentCaseId", rs.getLong("assignment_case_id"));
                                mk.put("assignmentMode", rs.getString("assignment_mode"));
                                mk.put("submissionId", rs.getObject("latest_sub_id"));
                                mk.put("caseTitle", cTitle.isBlank() ? aTitle : (aTitle + " · " + cTitle));
                                mk.put("goldPropId", String.valueOf(detail.getOrDefault("type", rs.getString("question_key"))));
                                mk.put("studentTag", String.valueOf(detail.getOrDefault("studentAnswer", "未作答")));
                                mk.put("goldTag", String.valueOf(detail.getOrDefault("expectedAnswer", "")));
                                mk.put("text", String.valueOf(detail.getOrDefault("prompt", "")));
                                mk.put("explanation", String.valueOf(detail.getOrDefault("reason", "")));
                                mistakes.add(mk);
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }
        } catch (SQLException ignored) {
            // Teaching tables may not exist in minimal unit-test profiles.
        }

        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT p.mode,p.material_id,m.seed_code,p.label_score,p.relation_score,p.segment_score
                FROM practice_attempt p LEFT JOIN teaching_material m ON m.id=p.material_id WHERE p.user_id=?
                """)) {
            ps.setLong(1,userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    attemptCount++;
                    String seed = rs.getString("seed_code");
                    completedCaseKeys.add(seed == null ? "MAT:" + rs.getLong("material_id") : "SEED:" + seed);
                    String mode = rs.getString("mode");
                    if ("ELEMENT_QUIZ".equals(mode) || "FULL_GRAPH".equals(mode)) {
                        elemSum += rs.getInt("label_score"); elemCount++;
                    }
                    if ("RELATION_PUZZLE".equals(mode) || "FULL_GRAPH".equals(mode)) {
                        relSum += rs.getInt("relation_score"); relCount++;
                    }
                    if ("SEGMENTATION".equals(mode) || "FULL_GRAPH".equals(mode)) {
                        structSum += rs.getInt("segment_score"); structCount++;
                    }
                }
            }
        } catch (SQLException ex) {
            if (!"42S02".equals(ex.getSQLState()) && !"42S04".equals(ex.getSQLState())) throw ex;
        }

        int elemAvg = elemCount == 0 ? 0 : (int) Math.round(elemSum / elemCount);
        int relAvg = relCount == 0 ? 0 : (int) Math.round(relSum / relCount);
        int structAvg = structCount == 0 ? 0 : (int) Math.round(structSum / structCount);
        int evalDims = (elemCount > 0 ? 1 : 0) + (relCount > 0 ? 1 : 0) + (structCount > 0 ? 1 : 0);
        int evalAvg = evalDims == 0 ? 0 : (int) Math.round((double) ((elemCount > 0 ? elemAvg : 0) + (relCount > 0 ? relAvg : 0) + (structCount > 0 ? structAvg : 0)) / evalDims);

        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("attemptCount", attemptCount);
        profile.put("completedCases", completedCaseKeys.size());
        profile.put("totalCases", totalCases);
        profile.put("elementSamples", elemCount);
        profile.put("relationSamples", relCount);
        profile.put("structureSamples", structCount);
        profile.put("elementCapability", elemAvg);
        profile.put("relationCapability", relAvg);
        profile.put("structureCapability", structAvg);
        profile.put("evaluationCapability", evalAvg);
        profile.put("mistakes", mistakes);
        return profile;
    }

    private static final String LATEST_TRAINING = """
        FROM training_attempt a JOIN (
            SELECT MAX(id) latest_id, COUNT(*) attempts FROM training_attempt
            GROUP BY user_id, case_code, training_mode
        ) latest ON latest.latest_id=a.id
        """;

    private Map<String, Object> buildTeacherStats(Connection conn) throws SQLException {
        Map<String, Object> stats = new LinkedHashMap<>();
        int totalStudents = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM sys_user WHERE role = 'user' AND is_deleted = 0")) {
            if (rs.next()) totalStudents = rs.getInt(1);
        }

        int activeStudents = 0;
        int totalAttempts = 0;
        double avgScore = 0, avgElem = 0, avgRel = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT COUNT(DISTINCT user_id), SUM(latest.attempts), COALESCE(AVG(total_score),0), COALESCE(AVG(element_score),0), COALESCE(AVG(relation_score),0) " + LATEST_TRAINING)) {
            if (rs.next()) {
                activeStudents = rs.getInt(1);
                totalAttempts = rs.getInt(2);
                avgScore = rs.getDouble(3);
                avgElem = rs.getDouble(4);
                avgRel = rs.getDouble(5);
            }
        }

        Map<String, Integer> confusionCounter = new LinkedHashMap<>();
        // 先确定最新答卷，再排除满分。先排除会把订正前的旧错误重新算进来。
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT a.diff_report_json " + LATEST_TRAINING +
                     " WHERE a.total_score < 100 AND a.training_mode <> 'RELATION_PUZZLE' ORDER BY a.id DESC")) {
            while (rs.next()) {
                String json = rs.getString("diff_report_json");
                if (json == null || json.isBlank()) continue;
                try {
                    var diff = objectMapper.readTree(json);
                    if (diff == null || !diff.path("confusions").isArray()) continue;
                    for (var c : diff.path("confusions")) {
                        if (!c.hasNonNull("studentTag") || !c.hasNonNull("goldTag")) continue;
                        String key = c.get("studentTag").asText() + " 误判为 → 标准 " + c.get("goldTag").asText();
                        confusionCounter.merge(key, 1, Integer::sum);
                    }
                } catch (com.fasterxml.jackson.core.JsonProcessingException ignored) {
                    // 跳过无法解析的旧报告，保留其提交记录。
                }
            }
        }

        List<Map<String, Object>> recentSubmissions = new ArrayList<>();
        String sql = "SELECT a.id, a.case_code, a.training_mode, a.attempt_no, a.total_score, a.element_score, a.relation_score, a.teacher_comment, a.submitted_at, u.real_name, g.title AS case_title " +
                "FROM training_attempt a " +
                "JOIN sys_user u ON u.id = a.user_id " +
                ATTEMPT_CASE_JOIN +
                "JOIN global_document g ON g.id = m.global_doc_id " +
                "ORDER BY a.id DESC LIMIT 20";
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("attemptId", rs.getLong("id"));
                row.put("studentName", rs.getString("real_name"));
                row.put("caseCode", rs.getString("case_code"));
                row.put("caseTitle", rs.getString("case_title"));
                row.put("trainingMode", rs.getString("training_mode"));
                row.put("attemptNo", rs.getInt("attempt_no"));
                row.put("totalScore", rs.getInt("total_score"));
                row.put("elementScore", rs.getInt("element_score"));
                row.put("relationScore", rs.getInt("relation_score"));
                row.put("teacherComment", rs.getString("teacher_comment"));
                row.put("submittedAt", rs.getTimestamp("submitted_at") == null ? "" : rs.getTimestamp("submitted_at").toString().substring(0, 16));
                recentSubmissions.add(row);
            }
        }

        List<Map<String, Object>> topErrors = confusionCounter.entrySet().stream()
                .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                .limit(5)
                .map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("label", e.getKey());
                    m.put("count", e.getValue());
                    return m;
                })
                .collect(Collectors.toList());

        stats.put("totalStudents", totalStudents);
        stats.put("activeStudents", activeStudents);
        stats.put("totalAttempts", totalAttempts);
        stats.put("avgScore", Math.round(avgScore));
        stats.put("avgElementRate", Math.round(avgElem));
        stats.put("avgRelationRate", Math.round(avgRel));
        stats.put("topErrors", topErrors);
        stats.put("recentSubmissions", recentSubmissions);
        return stats;
    }

    private List<Map<String, Object>> loadCorpusExemplars(Connection conn) throws SQLException {
        String[][] defs = new String[][]{
                {"GM-L", "法律条文", "大前提 · 成文法规范", "直接来源于法律条文的引用或概括复述", "依照《民法典》第×条规定"},
                {"GM-I", "法律解释", "大前提 · 司法与学理解释", "对法条含义、适用范围或条件作出的推演阐释", "据此，应当理解为 / 最高法《意见》规定"},
                {"GM-C", "合同及解释", "大前提 · 自治契约规范", "来源于当事人合同约定或对合同条款的解释", "双方在协议第×条中明确约定"},
                {"GM-U", "习惯惯例", "大前提 · 交易习惯与惯例", "来源于行业惯例、交易习惯或地方习俗的规范判断", "按照当地交易习惯 / 行业通行做法"},
                {"GM-M", "道德与价值观念", "大前提 · 基本原则与公序良俗", "基于诚实信用、公平原则或公序良俗的价值判断", "违背了诚实信用原则 / 违反公序良俗"},
                {"GM-O", "其他规范判断", "大前提 · 章程与政策规章", "公司章程、行业政策或行政批复等其他规范基础", "根据公司章程 / 政府办公厅通知"},
                {"SF", "个别事实判断", "小前提 · 本案查明事实", "关于本案特定当事人行为、证据及履约状态的事实认定", "原告已依约提供劳务 / 微信记录显示"},
                {"GF", "一般事实判断", "小前提 · 常识与经验法则", "社会常识、行业通行经验或科学规律支撑", "在通常商业交易中…"},
                {"SM", "个别规范判断", "裁判结论 · 争点法律定性", "法院对本案具体权利义务关系作出的规范性评价结论", "构成违约 / 系劳动关系 / 本院不予支持"}
        };
        List<Map<String, Object>> out = new ArrayList<>();
        for (String[] d : defs) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("code", d[0]);
            entry.put("name", d[1]);
            entry.put("roleLabel", d[2]);
            entry.put("definition", d[3]);
            entry.put("cueWords", d[4]);

            List<Map<String, String>> examples = new ArrayList<>();
            String q = "SELECT p.selected_text, g.title FROM proposition p " +
                    "JOIN annotation a ON a.id = p.annotation_id " +
                    "JOIN global_document g ON g.id = a.document_id " +
                    "WHERE a.record_type = 'GOLD_STANDARD' AND p.label_path = ? LIMIT 2";
            try (PreparedStatement ps = conn.prepareStatement(q)) {
                ps.setString(1, d[0]);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        examples.add(Map.of(
                                "text", rs.getString(1),
                                "sourceCase", rs.getString(2)
                        ));
                    }
                }
            }
            entry.put("examples", examples);
            out.add(entry);
        }
        return out;
    }
}
