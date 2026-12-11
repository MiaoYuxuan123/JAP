package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingDashboard {
    final TeachingStore s;final TeachingAssignmentService tasks;final TeachingClassService classes;
    public TeachingDashboard(TeachingStore s,TeachingAssignmentService tasks,TeachingClassService classes){this.s=s;this.tasks=tasks;this.classes=classes;}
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
            String owner=admin(u)?"1=1":"a.owner_id="+u.id;
            var allSubs=s.list("SELECT sub.*,a.title,u.real_name FROM teaching_submission sub JOIN teaching_assignment a ON a.id=sub.assignment_id JOIN sys_user u ON u.id=sub.user_id WHERE "+owner+" ORDER BY sub.version DESC,sub.id DESC");
            Map<Long,Long> primaryByAssignment=new HashMap<>();
            Map<String,Map<String,Object>> latestByCase=new LinkedHashMap<>();
            for(var sub:allSubs){
                long aid=num(sub.get("assignmentId"));
                long cid=sub.get("assignmentCaseId")==null?primaryByAssignment.computeIfAbsent(aid,tasks::primaryCaseId):num(sub.get("assignmentCaseId"));
                String key=aid+":"+cid+":"+num(sub.get("userId"));
                latestByCase.putIfAbsent(key,sub);
            }
            List<Map<String,Object>> latest=new ArrayList<>(latestByCase.values());
            latest.sort(Comparator.comparingLong((Map<String,Object> x)->num(x.get("id"))).reversed());
            out.put("avgScore",Math.round(latest.stream().mapToLong(x->num(x.get("totalScore"))).average().orElse(0)*10)/10.0);
            Map<String,Long> errors=new HashMap<>();
            for(var sub:latest){var report=s.map(sub.get("reportJson"));for(var issue:TeachingGrader.rows(report.get("issues")))errors.merge(str(issue,"type")+"："+str(issue,"reason"),1L,Long::sum);sub.remove("answerJson");sub.remove("reportJson");sub.remove("requestKey");}
            out.put("recent",latest.stream().limit(12).toList());out.put("topErrors",errors.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(5).map(e->Map.of("label",e.getKey(),"count",e.getValue())).toList());
        }return out;
    }
}
