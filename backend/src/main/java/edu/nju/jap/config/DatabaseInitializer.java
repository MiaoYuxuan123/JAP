package edu.nju.jap.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.DatabasePopulatorUtils;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.InputStream;
import java.sql.*;
import java.util.*;

@Component
@Order(0)
@Profile("!test")
public class DatabaseInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseInitializer.class);
    private static final String MARKER_TABLE = "sys_user";

    private final DataSource dataSource;
    private final ObjectMapper objectMapper;

    public DatabaseInitializer(DataSource dataSource, ObjectMapper objectMapper) {
        this.dataSource = dataSource;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean isH2 = isH2Database();
        boolean initialized = isTableNonEmpty(MARKER_TABLE);
        log.info("Database mode: {} | Initialized: {}", isH2 ? "H2 (MySQL compatible)" : "MySQL", initialized);

        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setContinueOnError(true);
        populator.setSqlScriptEncoding("UTF-8");

        if (isH2) {
            populator.addScript(new ClassPathResource("db/h2-init.sql"));
            DatabasePopulatorUtils.execute(populator, dataSource);
            if (!initialized) {
                seedBaseUsersAndGuide();
            }
        } else {
            populator.addScript(new ClassPathResource("db/admin.sql"));
            populator.addScript(new ClassPathResource("db/creator.sql"));
            populator.addScript(new ClassPathResource("db/annotator.sql"));
            populator.addScript(new ClassPathResource("db/reviewer.sql"));
            if (!initialized) {
                populator.addScript(new ClassPathResource("db/data.sql"));
            }
            DatabasePopulatorUtils.execute(populator, dataSource);
            patchMysqlTrainingTables();
        }
        ensureSysUserAvatarColumn(isH2);

        if (!isTableNonEmpty("training_case_meta")) {
            seedLawSchoolGoldCasesAndTasks();
        }
        log.info("Database initialization completed.");
    }

    private boolean isH2Database() {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(Locale.ROOT).contains("h2");
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isTableNonEmpty(String tableName) {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            return rs.next() && rs.getLong(1) > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private void ensureSysUserAvatarColumn(boolean isH2) {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            if (isH2) {
                stmt.execute("ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS avatar TEXT");
            } else {
                try (ResultSet rs = stmt.executeQuery(
                        "SELECT COUNT(*) FROM information_schema.COLUMNS " +
                                "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'avatar'")) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        stmt.execute("ALTER TABLE sys_user ADD COLUMN avatar MEDIUMTEXT NULL COMMENT '用户自定义头像'");
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Ensure sys_user.avatar column skipped or failed: {}", ex.getMessage());
        }
    }

    private void patchMysqlTrainingTables() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        populator.setContinueOnError(true);
        populator.setSqlScriptEncoding("UTF-8");
        populator.addScript(new ClassPathResource("db/h2-init.sql"));
        DatabasePopulatorUtils.execute(populator, dataSource);
    }

    private void seedBaseUsersAndGuide() {
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            st.executeUpdate("INSERT INTO sys_user (id, username, password_hash, real_name, role, can_create_task, status) VALUES " +
                    "(1, 'admin', '123456', '法学院教研管理员', 'admin', 0, 0)," +
                    "(2, 'creator', '123456', '陈老师（法理学教研室）', 'creator', 1, 0)," +
                    "(3, 'annotator1', '123456', '林知夏（24级法本）', 'user', 0, 0)," +
                    "(4, 'annotator2', '123456', '周明远（24级法本）', 'user', 0, 0)," +
                    "(5, 'reviewer', '123456', '张助教（法学硕士）', 'user', 0, 0)");

            st.executeUpdate("INSERT INTO guide_version (id, version_name, description, attachment_name, is_active, created_at) VALUES " +
                    "(1, 'V2.0 中文裁判文书说理论证指南', '南京大学法学院裁判文书说理部分法律论证结构标注与图示规范（4类9项命题+5类关系）', '中文裁判文书标注指南.pdf', TRUE, CURRENT_TIMESTAMP)");

            st.executeUpdate("INSERT INTO label_l1 (id, guide_version_id, name, abbr, description) VALUES " +
                    "(1, 1, '个别事实判断', 'SF', '关于案件中个别对象的事实判断，是规范适用的小前提条件')," +
                    "(2, 1, '一般事实判断', 'GF', '社会常识、经验法则、行业知识或科学规律等背景支撑')," +
                    "(3, 1, '个别规范判断', 'SM', '体现法院对本案具体权利义务或争点的规范性评价（结论）')," +
                    "(4, 1, '一般规范判断', 'GM', '构成法律论证大前提的成文法、司法解释、合同或公序良俗规范')");

            st.executeUpdate("INSERT INTO label_l2 (guide_version_id, parent_l1_id, name, abbr, description) VALUES " +
                    "(1, 4, '法律条文', 'GM-L', '直接来源于成文法规范的引用或概括复述（如依照《民法典》第×条）')," +
                    "(1, 4, '法律解释', 'GM-I', '对法律条文含义、适用范围或条件所作的解释性判断（应当理解为…）')," +
                    "(1, 4, '合同及合同解释', 'GM-C', '来源于当事人合同条款约定或对合同条款的规范性解释')," +
                    "(1, 4, '习惯与行业惯例', 'GM-U', '来源于社会习惯、交易习惯或行业通行规则的判断')," +
                    "(1, 4, '道德与价值观念', 'GM-M', '基于公序良俗、公平原则、诚实信用原则作出的价值判断')," +
                    "(1, 4, '其他规范判断', 'GM-O', '部门规章、公司章程、政策文件等其他一般规范')");

            st.executeUpdate("INSERT INTO relation_type (guide_version_id, name, abbr, description, is_binary) VALUES " +
                    "(1, '支持关系', 'S', '单一命题或组合/匹配结构为另一结论命题成立提供理由（因此/故/足以证明）', 1)," +
                    "(1, '反对关系', 'A', '为另一命题或支持关系不成立提供反驳理由（不能成立/不予采信）', 1)," +
                    "(1, '组合关系', 'J', '多个命题缺一不可、共同合取构成完整理由（●前之⊕合取结构）', 0)," +
                    "(1, '匹配关系', 'M', '个案事实/评价（个别判断）扣合法律规范要件（一般判断）的涵摄对应关系', 1)," +
                    "(1, '同一关系', 'I', '多个命题在语义上表达同一判断内容的重述对应', 0)");
        } catch (Exception ex) {
            log.warn("Base user/guide seed skipped or failed: {}", ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void seedLawSchoolGoldCasesAndTasks() {
        ClassPathResource resource = new ClassPathResource("data/law_cases_gold.json");
        if (!resource.exists()) {
            log.warn("law_cases_gold.json not found on classpath, skipping gold case seed.");
            return;
        }
        try (InputStream in = resource.getInputStream();
             Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            List<Map<String, Object>> cases = objectMapper.readValue(in, new TypeReference<>() {});
            Map<String, Long> caseDocIds = new LinkedHashMap<>();

            for (Map<String, Object> c : cases) {
                String code = String.valueOf(c.get("code"));
                String title = String.valueOf(c.get("title"));
                String category = String.valueOf(c.get("category"));
                String cleanText = String.valueOf(c.get("cleanText"));

                long globalDocId;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO global_document (title, file_name, file_type, extracted_text) VALUES (?, ?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, title);
                    ps.setString(2, title + ".txt");
                    ps.setString(3, category);
                    ps.setString(4, cleanText);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        globalDocId = keys.getLong(1);
                    }
                }
                caseDocIds.put(code, globalDocId);

                // Insert GOLD_STANDARD annotation (task_id = 0 denotes canonical benchmark repository)
                long goldAnnId;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO annotation (task_id, document_id, user_id, record_type, status, is_final, guide_version_id, submitted_at) " +
                                "VALUES (0, ?, 2, 'GOLD_STANDARD', 'SUBMITTED', 1, 1, CURRENT_TIMESTAMP)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, globalDocId);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        goldAnnId = keys.getLong(1);
                    }
                }

                List<Map<String, Object>> props = (List<Map<String, Object>>) c.get("propositions");
                Map<String, Long> propDbIds = new HashMap<>();
                for (Map<String, Object> p : props) {
                    String propId = String.valueOf(p.get("propId"));
                    int seq = ((Number) p.get("sequenceNo")).intValue();
                    int startPos = ((Number) p.get("startPos")).intValue();
                    int endPos = ((Number) p.get("endPos")).intValue();
                    String selectedText = String.valueOf(p.get("selectedText"));
                    String l1 = p.get("labelL1") == null ? null : String.valueOf(p.get("labelL1"));
                    String l2 = p.get("labelL2") == null ? null : String.valueOf(p.get("labelL2"));
                    String lp = p.get("labelPath") == null ? null : String.valueOf(p.get("labelPath"));

                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO proposition (annotation_id, display_id, sequence_no, start_pos, end_pos, selected_text, label_l1, label_l2, label_path) " +
                                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        ps.setLong(1, goldAnnId);
                        ps.setString(2, propId);
                        ps.setInt(3, seq);
                        ps.setInt(4, startPos);
                        ps.setInt(5, endPos);
                        ps.setString(6, selectedText);
                        ps.setString(7, l1);
                        ps.setString(8, l2);
                        ps.setString(9, lp);
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            keys.next();
                            propDbIds.put(propId, keys.getLong(1));
                        }
                    }
                }

                List<Map<String, Object>> rels = (List<Map<String, Object>>) c.get("relations");
                Map<String, Long> relDbIds = new HashMap<>();
                for (Map<String, Object> r : rels) {
                    String relId = String.valueOf(r.get("relId"));
                    int seq = ((Number) r.get("sequenceNo")).intValue();
                    String relType = String.valueOf(r.get("relationType"));
                    String expr = String.valueOf(r.get("expression"));

                    long relRowId;
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO argument_relation (annotation_id, display_id, sequence_no, relation_type, expression) " +
                                    "VALUES (?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        ps.setLong(1, goldAnnId);
                        ps.setString(2, relId);
                        ps.setInt(3, seq);
                        ps.setString(4, relType);
                        ps.setString(5, expr);
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            keys.next();
                            relRowId = keys.getLong(1);
                            relDbIds.put(relId, relRowId);
                        }
                    }

                    List<Map<String, Object>> members = (List<Map<String, Object>>) r.get("members");
                    for (Map<String, Object> m : members) {
                        String mType = String.valueOf(m.get("memberType"));
                        String targetId = String.valueOf(m.get("targetId"));
                        String role = String.valueOf(m.get("role"));
                        int order = ((Number) m.get("order")).intValue();

                        try (PreparedStatement ps = conn.prepareStatement(
                                "INSERT INTO relation_member (relation_id, member_type, proposition_id, child_relation_id, member_role, member_order) " +
                                        "VALUES (?, ?, ?, ?, ?, ?)")) {
                            ps.setLong(1, relRowId);
                            ps.setString(2, mType);
                            if ("P".equals(mType)) {
                                ps.setObject(3, propDbIds.get(targetId));
                                ps.setNull(4, Types.BIGINT);
                            } else {
                                ps.setNull(3, Types.BIGINT);
                                ps.setObject(4, relDbIds.get(targetId));
                            }
                            ps.setString(5, role);
                            ps.setInt(6, order);
                            ps.executeUpdate();
                        }
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO training_case_meta (case_code, global_doc_id, gold_annotation_id, subtitle, case_no, category, case_type, difficulty, estimated_minutes, course_name, dispute_focus, learning_goal, teacher_note, proposition_count, relation_count) " +
                                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, code);
                    ps.setLong(2, globalDocId);
                    ps.setLong(3, goldAnnId);
                    ps.setString(4, String.valueOf(c.get("subtitle")));
                    ps.setString(5, String.valueOf(c.get("caseNo")));
                    ps.setString(6, category);
                    ps.setString(7, String.valueOf(c.get("caseType")));
                    ps.setString(8, String.valueOf(c.get("difficulty")));
                    ps.setInt(9, ((Number) c.get("estimatedMinutes")).intValue());
                    ps.setString(10, String.valueOf(c.get("course")));
                    ps.setString(11, String.valueOf(c.get("disputeFocus")));
                    ps.setString(12, String.valueOf(c.get("learningGoal")));
                    ps.setString(13, String.valueOf(c.get("teacherNote")));
                    ps.setInt(14, props.size());
                    ps.setInt(15, rels.size());
                    ps.executeUpdate();
                }
            }

            // Seed 4 curated classroom capability training tasks across modes!
            String[][] seedTasks = new String[][]{
                    {"实训一：劳务报酬三段论要素定性闯关", "CASE-01", "ELEMENT_QUIZ", "2024级法学本科实训班",
                            "在不纠结划词边界的前提下，快速辨析11个命题中哪些属于《民法典》成文法条(GM-L)、本案采信事实(SF)与法院规范评价结论(SM)。", "2026-12-10 23:59"},
                    {"实训二：MCN主播“假合作真劳动”逻辑拼图", "CASE-02", "RELATION_PUZZLE", "2024级法学本科实训班",
                            "围绕高校应届生直播签约案，给定11项事实与司法政策要素，请构建『多重从属性事实合取(J) → 匹配司法意见要件(M) → 认定劳动关系(S)』的完整论证链。", "2026-12-15 23:59"},
                    {"实训三：抵押预告登记效力独立解构实战", "CASE-03", "FULL_GRAPH", "2024级法学本科实训班",
                            "面对完整裁判理由原文，独立完成命题提取、法条与法理解释(GM-L/GM-I)区分及完整论证图构造，提交后立即对照法学院标准图谱诊断跳步盲区。", "2026-12-20 23:59"},
                    {"进阶挑战：最高法指导案例15号关联公司人格混同解构", "CASE-05", "FULL_GRAPH", "商法案例研习班",
                            "拆解人员、业务、财务三重混同的树状归纳结构，以及《公司法》第20条第3款与诚实信用原则(GM-M)的类推适用链条。", "2026-12-28 23:59"}
            };
            for (String[] t : seedTasks) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO training_assignment_task (title, case_code, training_mode, course_class, description, deadline, allow_retry, instant_feedback, creator_id) " +
                                "VALUES (?, ?, ?, ?, ?, ?, 1, 1, 2)")) {
                    ps.setString(1, t[0]);
                    ps.setString(2, t[1]);
                    ps.setString(3, t[2]);
                    ps.setString(4, t[3]);
                    ps.setString(5, t[4]);
                    ps.setString(6, t[5]);
                    ps.executeUpdate();
                }
            }

            // Also seed 2 collaborative peer-debate / research annotation tasks on the preserved JAP workflow!
            Long doc2 = caseDocIds.get("CASE-02");
            Long doc4 = caseDocIds.get("CASE-04");
            if (doc2 != null && doc4 != null) {
                int collabTask1;
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO task (title, description, status, workflow_version, creator_id, guide_version_id) VALUES " +
                                "('双人同案思辨：新就业形态网络主播劳动关系认定', '两名同学背对背独立标注同一份真实裁判文书，完成后由助教/教师在比对视图中展示分歧并协同定稿。', '标注中', 1, 2, 1)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        collabTask1 = keys.getInt(1);
                    }
                }
                try (Statement st = conn.createStatement()) {
                    st.executeUpdate("INSERT INTO task_member (task_id, user_id, role_in_task) VALUES " +
                            "(" + collabTask1 + ", 3, '标注员'), (" + collabTask1 + ", 4, '标注员'), (" + collabTask1 + ", 5, '裁定者')");
                    st.executeUpdate("INSERT INTO task_document (task_id, source_type, global_doc_id, file_name, status) VALUES " +
                            "(" + collabTask1 + ", 'GLOBAL', " + doc2 + ", '南京七某传媒公司诉崔某熙合同纠纷案.txt', '标注中')," +
                            "(" + collabTask1 + ", 'GLOBAL', " + doc4 + ", '知某投资公司诉郑某青房屋租赁合同纠纷案.txt', '标注中')");
                }
            }

            conn.commit();
            log.info("Seeded {} authentic NJU Law School gold-standard cases!", cases.size());
        } catch (Exception ex) {
            log.error("Failed to seed NJU Law School gold cases", ex);
        }
    }
}
