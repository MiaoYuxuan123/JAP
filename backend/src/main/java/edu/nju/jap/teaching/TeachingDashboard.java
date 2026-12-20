package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingDashboard {
    final TeachingStore s;final TeachingAssignmentService tasks;final TeachingClassService classes;
    public TeachingDashboard(TeachingStore s,TeachingAssignmentService tasks,TeachingClassService classes){this.s=s;this.tasks=tasks;this.classes=classes;}
    private String latestFrom(User u) {
        requireTeacher(u);
        String owner=admin(u)?"1=1":"a.owner_id="+u.id;
        return " FROM teaching_submission sub JOIN teaching_assignment a ON a.id=sub.assignment_id " +
            "JOIN sys_user u ON u.id=sub.user_id LEFT JOIN teaching_assignment_case first_case " +
            "ON first_case.id=(SELECT ac.id FROM teaching_assignment_case ac WHERE ac.assignment_id=a.id ORDER BY ac.sort_order,ac.id LIMIT 1) " +
            "WHERE "+owner+" AND sub.id=(SELECT x.id FROM teaching_submission x " +
            "WHERE x.assignment_id=sub.assignment_id AND COALESCE(x.assignment_case_id,first_case.id,0)=COALESCE(sub.assignment_case_id,first_case.id,0) AND x.user_id=sub.user_id ORDER BY x.version DESC,x.id DESC LIMIT 1)";
    }
    public Map<String,Object> nextComment(User u) {
        var rows=s.list("SELECT sub.id" + latestFrom(u) +
            " AND COALESCE(TRIM(sub.teacher_comment),'')='' ORDER BY sub.id DESC LIMIT 1");
        return rows.isEmpty()?Map.of():rows.get(0);
    }
    public Map<String,Object> get(User u){
        var assignments=tasks.list(u);var classrooms=classes.list(u);Map<String,Object> out=new LinkedHashMap<>();
        out.put("tasks",assignments);out.put("classes",classrooms);out.put("totalTasks",assignments.size());
        if(!teacher(u)){
            long completed=assignments.stream().filter(a->"已完成".equals(a.get("status"))).count();
            out.put("completedTasks",completed);out.put("completionRate",assignments.isEmpty()?0:Math.round(100.0*completed/assignments.size()));
            out.put("learnedCases",s.db.queryForObject("SELECT COUNT(*) FROM (SELECT COALESCE(ac.material_id,a.material_id) mid FROM teaching_submission sub JOIN teaching_assignment a ON sub.assignment_id=a.id LEFT JOIN teaching_assignment_case ac ON sub.assignment_case_id=ac.id WHERE sub.user_id=? UNION SELECT material_id mid FROM teaching_study WHERE user_id=?) learned",Integer.class,u.id,u.id));
            out.put("recent",s.list("SELECT sub.id,sub.assignment_id,sub.total_score,sub.version,sub.submitted_at,a.title FROM teaching_submission sub JOIN teaching_assignment a ON a.id=sub.assignment_id WHERE sub.user_id=? ORDER BY sub.id DESC LIMIT 8",u.id));
        }else{
            Set<Long> students=new HashSet<>();for(var c:classrooms)for(var m:classes.members(u,num(c.get("id"))))students.add(num(m.get("id")));
            out.put("totalStudents",students.size());
            long assigned=assignments.stream().mapToLong(a->num(a.get("totalStudents"))).sum();
            long completed=assignments.stream().mapToLong(a->a.get("completedStudents")==null?0:num(a.get("completedStudents"))).sum();
            out.put("completedTasks",completed);out.put("completionRate",assigned==0?0:Math.round(100.0*completed/assigned));
            var latest=s.list("SELECT sub.id,sub.user_id,sub.assignment_id,sub.assignment_case_id,sub.version,sub.total_score," +
                "sub.teacher_comment,sub.submitted_at,sub.report_json,a.title,u.real_name,u.username" + latestFrom(u) + " ORDER BY sub.id DESC");
            out.put("avgScore",Math.round(latest.stream().mapToLong(x->num(x.get("totalScore"))).average().orElse(0)*10)/10.0);
            Map<String,Long> errors = new LinkedHashMap<>();
            Map<String,List<Map<String,Object>>> sources = new HashMap<>();
            List<Map<String,Object>> pendingComments = new ArrayList<>();
            for (var sub : latest) {
                Object rawReport = sub.remove("reportJson");
                // 满分答卷仍参与均分、近期提交和待点评，但不产生错因或来源链接。
                var issues = s.countedIssues(sub.get("totalScore"), rawReport);
                Map<String,List<String>> keys = new LinkedHashMap<>();
                for (var issue : issues) {
                    String label = str(issue,"type") + "：" + str(issue,"reason");
                    errors.merge(label, 1L, Long::sum);
                    keys.computeIfAbsent(label, k -> new ArrayList<>()).add(str(issue,"key"));
                }
                String name = Objects.toString(sub.get("realName"), "");
                if (name.isBlank()) name = str(sub, "username");
                sub.remove("username");
                if (Objects.toString(sub.get("teacherComment"), "").isBlank()) {
                    pendingComments.add(Map.of("id", sub.get("id"), "realName", name,
                        "assignmentId", sub.get("assignmentId"), "title", sub.get("title"),
                        "caseId", Objects.requireNonNullElse(sub.get("assignmentCaseId"), 0),
                        "version", sub.get("version"), "totalScore", sub.get("totalScore"),
                        "submittedAt", sub.get("submittedAt")));
                }
                for (var entry : keys.entrySet()) {
                    sources.computeIfAbsent(entry.getKey(), k -> new ArrayList<>()).add(Map.of(
                        "submissionId", sub.get("id"), "assignmentId", sub.get("assignmentId"),
                        "caseId", Objects.requireNonNullElse(sub.get("assignmentCaseId"), 0),
                        "student", name, "version", sub.get("version"),
                        "issueKey", entry.getValue().get(0), "count", entry.getValue().size()));
                }
            }
            out.put("recent", latest.stream().limit(12).toList());
            out.put("pendingComments", pendingComments);
            out.put("errorTotal", errors.values().stream().mapToLong(Long::longValue).sum());
            out.put("topErrors", errors.entrySet().stream()
                .sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(5)
                .map(e -> Map.of("label", e.getKey(), "count", e.getValue(), "sources", sources.get(e.getKey())))
                .toList());
        }return out;
    }
}
