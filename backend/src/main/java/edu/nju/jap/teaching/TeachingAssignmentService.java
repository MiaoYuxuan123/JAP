package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import edu.nju.jap.service.MessageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingAssignmentService {
    final TeachingStore s; final TeachingClassService classes; final TeachingMaterialService materials; final MessageService messages;
    public TeachingAssignmentService(TeachingStore s,TeachingClassService classes,TeachingMaterialService materials,MessageService messages){this.s=s;this.classes=classes;this.materials=materials;this.messages=messages;}
    Map<String,Object> accessible(User u,long id){
        var a=s.one("SELECT * FROM teaching_assignment WHERE id=?",id);
        if(teacher(u)){owner(u,a.get("ownerId"));}
        else if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_assignee WHERE assignment_id=? AND user_id=?",Integer.class,id,u.id)==0)throw error(403,"任务未分配给当前学生");
        return a;
    }
    Map<String,Object> owned(User u,long id){requireTeacher(u);var a=accessible(u,id);owner(u,a.get("ownerId"));return a;}
    public List<Map<String,Object>> legacy(User u){
        requireTeacher(u);String where=admin(u)?"1=1":"t.creator_id="+u.id;
        return s.list("SELECT t.id,t.title,t.description,t.training_mode,t.course_class,m.id material_id FROM training_assignment_task t JOIN teaching_material m ON t.case_code=m.seed_code WHERE "+where+" ORDER BY t.id");
    }
    public List<Map<String,Object>> list(User u){
        String access=admin(u)?"1=1":teacher(u)?"a.owner_id="+u.id:"EXISTS(SELECT 1 FROM teaching_assignee aa WHERE aa.assignment_id=a.id AND aa.user_id="+u.id+")";
        var rows=s.list("SELECT a.id,a.owner_id,a.class_id,a.material_id,a.title,a.description,a.mode,a.deadline,a.allow_retry,c.name class_name,c.archived FROM teaching_assignment a JOIN teaching_class c ON a.class_id=c.id WHERE "+access+" ORDER BY a.id DESC");
        for(var a:rows){long id=num(a.get("id"));var latest=s.list("SELECT id,total_score,version FROM teaching_submission WHERE assignment_id=? AND user_id=? ORDER BY version DESC LIMIT 1",id,u.id);
            a.put("status",latest.isEmpty()?"待完成":"已完成");if(!latest.isEmpty())a.put("latest",latest.get(0));
            var progress=s.one("SELECT COUNT(*) total_students, SUM(CASE WHEN EXISTS(SELECT 1 FROM teaching_submission sub WHERE sub.assignment_id=aa.assignment_id AND sub.user_id=aa.user_id) THEN 1 ELSE 0 END) completed_students FROM teaching_assignee aa WHERE assignment_id=?",id);
            if(teacher(u)){a.putAll(progress);var scores=s.list("SELECT sub.total_score FROM teaching_submission sub WHERE sub.assignment_id=? AND sub.version=(SELECT MAX(x.version) FROM teaching_submission x WHERE x.assignment_id=sub.assignment_id AND x.user_id=sub.user_id)",id);
                a.put("avgScore",scores.stream().mapToLong(x->num(x.get("totalScore"))).average().orElse(0));}
            a.put("overdue",overdue(a));a.put("archived",yes(a.get("archived")));a.put("allowRetry",yes(a.get("allowRetry")));
        }return rows;
    }
    @Transactional public Map<String,Object> create(User u,Map<String,Object> b){
        requireTeacher(u);long classId=num(b.get("classId")),materialId=num(b.get("materialId"));
        s.one("SELECT id FROM teaching_class WHERE id=? FOR UPDATE",classId);
        var c=classes.owned(u,classId);if(yes(c.get("archived")))throw error(400,"班级已归档");
        var material=materials.detail(u,materialId);if(yes(material.get("archived")))throw error(400,"素材已归档");
        var standard=s.map(material.get("standard"));
        String mode=str(b,"mode");if(!TeachingGrader.MODES.contains(mode))throw error(400,"请选择训练类型");
        if(TeachingGrader.rows(standard.get("propositions")).isEmpty() || ((mode.equals("RELATION")||mode.equals("FULL_GRAPH"))&&TeachingGrader.rows(standard.get("relations")).isEmpty()))throw error(400,"当前素材缺少该题型的标准答案");
        TeachingGrader.validateStandard(str(material,"body"),standard);
        Object deadline=parseDeadline(b.get("deadline"));
        if(deadline!=null&&((Timestamp)deadline).toInstant().isBefore(Instant.now()))throw error(400,"截止时间应晚于当前时间");
        long id=s.insert("INSERT INTO teaching_assignment(owner_id,class_id,material_id,title,description,mode,deadline,allow_retry,snapshot_json) VALUES(?,?,?,?,?,?,?,?,?)",u.id,classId,materialId,required(b,"title",255),str(b,"description"),mode,deadline,yes(b.getOrDefault("allowRetry",true))?1:0,s.write(material));
        for(var m:classes.members(u,classId))assign(id,num(m.get("id")),str(b,"title"));
        return detail(u,id);
    }
    Object parseDeadline(Object value){
        if(value==null||String.valueOf(value).isBlank())return null;
        try{return Timestamp.from(LocalDateTime.parse(String.valueOf(value).replace(' ','T')).atZone(ZoneId.of("Asia/Shanghai")).toInstant());}
        catch(Exception ex){throw error(400,"截止时间格式应为 yyyy-MM-ddTHH:mm");}
    }
    boolean overdue(Map<String,Object> a){Object d=a.get("deadline");return d instanceof Timestamp t&&t.toInstant().isBefore(Instant.now());}
    void assign(long task,long user,String title){
        if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_assignee WHERE assignment_id=? AND user_id=?",Integer.class,task,user)>0)return;
        s.db.update("INSERT INTO teaching_assignee(assignment_id,user_id) VALUES(?,?)",task,user);
        notify(user,"TEACHING_TASK","新任务："+title,taskLine(taskInfo(task))+"。请打开该任务完成。",task);
    }
    static final DateTimeFormatter DUE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Shanghai"));
    Map<String,Object> taskInfo(long id){return s.one("SELECT a.title,a.mode,a.deadline,c.name class_name FROM teaching_assignment a JOIN teaching_class c ON a.class_id=c.id WHERE a.id=?",id);}
    String modeLabel(String mode){return switch(mode){case "SEGMENTATION"->"文本切割";case "LABEL"->"标签选择";case "RELATION"->"关系选择";case "FULL_GRAPH"->"综合解构";default->mode==null||mode.isBlank()?"训练任务":mode;};}
    String dueText(Object deadline){return deadline instanceof Timestamp t?DUE.format(t.toInstant()):"不限时";}
    String taskLine(Map<String,Object> a){return "任务「"+a.get("title")+"」· 班级「"+a.get("className")+"」· "+modeLabel(str(a,"mode"))+" · 截止 "+dueText(a.get("deadline"));}
    void notify(long user,String type,String title,String content,long task){
        messages.send(user,type,title.substring(0,Math.min(255,title.length())),content.substring(0,Math.min(1800,content.length())),Math.toIntExact(task),null,null);
    }
    @Transactional public void supplement(User u,long id){var a=owned(u,id);var c=classes.owned(u,num(a.get("classId")));if(yes(c.get("archived"))||overdue(a))throw error(400,"任务已截止或班级已归档");s.one("SELECT id FROM teaching_assignment WHERE id=? FOR UPDATE",id);for(var m:classes.members(u,num(a.get("classId"))))assign(id,num(m.get("id")),str(a,"title"));}
    @Transactional public Map<String,Object> update(User u,long id,Map<String,Object> b){
        var a=owned(u,id);var c=classes.owned(u,num(a.get("classId")));if(yes(c.get("archived")))throw error(400,"班级已归档");
        Object deadline=parseDeadline(b.get("deadline"));
        s.db.update("UPDATE teaching_assignment SET title=?,description=?,deadline=?,allow_retry=? WHERE id=?",required(b,"title",255),str(b,"description"),deadline,yes(b.get("allowRetry"))?1:0,id);
        return detail(u,id);
    }
    public Map<String,Object> detail(User u,long id){
        var a=accessible(u,id);var snapshot=s.map(a.remove("snapshotJson"));var standard=s.map(snapshot.get("standard"));
        a.put("body",snapshot.get("body"));a.put("materialTitle",snapshot.get("title"));a.put("tags",snapshot.get("tags"));a.put("revision",snapshot.get("revision"));
        a.put("className",s.one("SELECT name FROM teaching_class WHERE id=?",a.get("classId")).get("name"));
        a.put("tagOptions",TeachingGrader.TAGS);a.put("relationOptions",TeachingGrader.RELATIONS);a.put("overdue",overdue(a));a.put("allowRetry",yes(a.get("allowRetry")));
        var c=s.one("SELECT archived FROM teaching_class WHERE id=?",a.get("classId"));a.put("archived",yes(c.get("archived")));
        String mode=str(a,"mode");List<Map<String,Object>> questions=new ArrayList<>();
        if(mode.equals("LABEL")||mode.equals("RELATION"))for(var p:TeachingGrader.rows(standard.get("propositions"))){
            Map<String,Object> q=new LinkedHashMap<>();for(String k:List.of("propId","text","startPos","endPos"))q.put(k,p.get(k));
            if(mode.equals("RELATION"))q.put("tag",p.get("tag"));questions.add(q);
        }
        a.put("propositions",questions);
        List<Map<String,Object>> relations=new ArrayList<>();if(mode.equals("RELATION"))for(var r:TeachingGrader.rows(standard.get("relations")))relations.add(Map.of("relId",r.get("relId"),"members",r.get("members")));
        a.put("relations",relations);
        if(teacher(u)){a.put("standard",standard);a.put("submissions",s.list("SELECT sub.id,sub.user_id,sub.version,sub.total_score,sub.submitted_at,u.real_name FROM teaching_submission sub JOIN sys_user u ON sub.user_id=u.id WHERE assignment_id=? ORDER BY sub.id DESC",id));a.put("roster",s.list("SELECT u.id,u.username,u.real_name,sub.total_score,sub.version FROM teaching_assignee aa JOIN sys_user u ON aa.user_id=u.id LEFT JOIN teaching_submission sub ON sub.assignment_id=aa.assignment_id AND sub.user_id=aa.user_id AND sub.version=(SELECT MAX(x.version) FROM teaching_submission x WHERE x.assignment_id=aa.assignment_id AND x.user_id=aa.user_id) WHERE aa.assignment_id=? ORDER BY u.id",id));}
        else {
            var drafts=s.list("SELECT answer_json FROM teaching_draft WHERE assignment_id=? AND user_id=?",id,u.id);
            a.put("draft",drafts.isEmpty()?Map.of():s.map(drafts.get(0).get("answerJson")));
            var attempts=s.list("SELECT id,version,total_score,submitted_at,teacher_comment FROM teaching_submission WHERE assignment_id=? AND user_id=? ORDER BY version DESC",id,u.id);
            a.put("attempts",attempts);a.put("status",attempts.isEmpty()?"待完成":"已完成");
        }return a;
    }
    void writable(User u,long id){
        if(teacher(u))throw error(403,"请使用受派学生账号作答");var a=accessible(u,id);
        var c=s.one("SELECT archived FROM teaching_class WHERE id=?",a.get("classId"));
        if(yes(c.get("archived"))||overdue(a))throw error(400,"班级已归档或任务已截止");
        if(!yes(a.get("allowRetry"))&&s.db.queryForObject("SELECT COUNT(*) FROM teaching_submission WHERE assignment_id=? AND user_id=?",Integer.class,id,u.id)>0)throw error(400,"本任务不允许重复作答");
    }
    @Transactional public void draft(User u,long id,Map<String,Object> b){
        writable(u,id);TeachingGrader.rows(b.get("propositions"));TeachingGrader.rows(b.get("relations"));
        s.one("SELECT user_id FROM teaching_assignee WHERE assignment_id=? AND user_id=? FOR UPDATE",id,u.id);
        if(s.db.update("UPDATE teaching_draft SET answer_json=?,updated_at=CURRENT_TIMESTAMP WHERE assignment_id=? AND user_id=?",s.write(b),id,u.id)==0)
            s.db.update("INSERT INTO teaching_draft(assignment_id,user_id,answer_json) VALUES(?,?,?)",id,u.id,s.write(b));
    }
    @Transactional public Map<String,Object> submit(User u,long id,Map<String,Object> b){
        accessible(u,id);String key=required(b,"requestKey",64);
        if(teacher(u))throw error(403,"请使用学生账号提交");
        s.one("SELECT user_id FROM teaching_assignee WHERE assignment_id=? AND user_id=? FOR UPDATE",id,u.id);
        var prior=s.list("SELECT id FROM teaching_submission WHERE assignment_id=? AND user_id=? AND request_key=?",id,u.id,key);
        if(!prior.isEmpty())return submission(u,num(prior.get(0).get("id")));
        writable(u,id);var a=accessible(u,id);var snap=s.map(a.get("snapshotJson"));var standard=s.map(snap.get("standard"));var answer=s.map(b.get("answer"));
        String mode=str(a,"mode");
        boolean answered=switch(mode){
            case "LABEL"->TeachingGrader.rows(answer.get("propositions")).stream().anyMatch(p->!str(p,"tag").isBlank());
            case "RELATION"->TeachingGrader.rows(answer.get("relations")).stream().anyMatch(r->!str(r,"type").isBlank());
            default->!TeachingGrader.rows(answer.get("propositions")).isEmpty();
        };
        if(!answered)throw error(400,"尚未作答，请完成至少一项后提交");
        Map<String,Object> report=TeachingGrader.grade(str(a,"mode"),str(snap,"body"),standard,answer);
        int version=s.db.queryForObject("SELECT COALESCE(MAX(version),0)+1 FROM teaching_submission WHERE assignment_id=? AND user_id=?",Integer.class,id,u.id);
        long sid=s.insert("INSERT INTO teaching_submission(assignment_id,user_id,request_key,version,answer_json,report_json,total_score,segment_score,label_score,relation_score) VALUES(?,?,?,?,?,?,?,?,?,?)",id,u.id,key,version,s.write(answer),s.write(report),report.get("totalScore"),report.get("segmentScore"),report.get("labelScore"),report.get("relationScore"));
        s.db.update("UPDATE teaching_mistake SET mastered=1,updated_at=CURRENT_TIMESTAMP WHERE assignment_id=? AND user_id=?",id,u.id);
        for(var issue:TeachingGrader.rows(report.get("issues"))){String questionKey=str(issue,"key");
            if(s.db.update("UPDATE teaching_mistake SET detail_json=?,mastered=0,updated_at=CURRENT_TIMESTAMP WHERE assignment_id=? AND user_id=? AND question_key=?",s.write(issue),id,u.id,questionKey)==0)
                s.db.update("INSERT INTO teaching_mistake(assignment_id,user_id,question_key,detail_json) VALUES(?,?,?,?)",id,u.id,questionKey,s.write(issue));
        }
        s.db.update("DELETE FROM teaching_draft WHERE assignment_id=? AND user_id=?",id,u.id);
        return submission(u,sid);
    }
    public Map<String,Object> submission(User u,long id){
        var sub=s.one("SELECT * FROM teaching_submission WHERE id=?",id);
        if(teacher(u))owned(u,num(sub.get("assignmentId")));else if(num(sub.get("userId"))!=u.id)throw error(403,"无权查看他人答卷");
        var a=s.one("SELECT * FROM teaching_assignment WHERE id=?",sub.get("assignmentId"));var snap=s.map(a.get("snapshotJson"));
        sub.put("answer",s.map(sub.remove("answerJson")));sub.put("report",s.map(sub.remove("reportJson")));sub.put("standard",snap.get("standard"));sub.put("body",snap.get("body"));sub.put("title",a.get("title"));return sub;
    }
    @Transactional public void comment(User u,long id,String comment){
        if(comment.isBlank()||comment.length()>5000)throw error(400,"评语须为1—5000字");
        var sub=submission(u,id);owned(u,num(sub.get("assignmentId")));
        s.db.update("UPDATE teaching_submission SET teacher_comment=? WHERE id=?",comment,id);
        var info=taskInfo(num(sub.get("assignmentId")));
        notify(num(sub.get("userId")),"TEACHING_COMMENT","收到教师评语："+info.get("title"),taskLine(info)+"\n"+comment,num(sub.get("assignmentId")));
    }
    public List<Map<String,Object>> mistakes(User u){
        var rows=s.list("SELECT m.*,a.title FROM teaching_mistake m JOIN teaching_assignment a ON m.assignment_id=a.id WHERE m.user_id=? ORDER BY m.updated_at DESC,m.id DESC",u.id);
        // Historical manual flags are not evidence of a correct answer.
        var latestIssues=new HashMap<Long,Optional<Set<String>>>();
        for(var m:rows){
            long assignmentId=num(m.get("assignmentId"));
            var pending=latestIssues.computeIfAbsent(assignmentId,id->{
                var submissions=s.list("SELECT report_json FROM teaching_submission WHERE assignment_id=? AND user_id=? ORDER BY version DESC LIMIT 1",id,u.id);
                if(submissions.isEmpty())return Optional.empty();
                Set<String> keys=new HashSet<>();
                for(var issue:TeachingGrader.rows(s.map(submissions.get(0).get("reportJson")).get("issues")))keys.add(str(issue,"key"));
                return Optional.of(keys);
            });
            m.put("detail",s.map(m.remove("detailJson")));
            m.put("mastered",pending.isPresent()&&!pending.get().contains(str(m,"questionKey")));
        }return rows;
    }
    public void master(User u,long id,boolean mastered){throw error(400,"请返回任务订正并重新提交，错题状态由批改结果自动更新");}
    @Scheduled(fixedDelay=60000, initialDelay=60000)
    public void remind(){
        // Separate tables keep teaching reminders apart from the legacy workflow.
        var rows=s.list("SELECT a.id,a.title,a.mode,a.deadline,c.name class_name,aa.user_id FROM teaching_assignment a JOIN teaching_assignee aa ON a.id=aa.assignment_id JOIN teaching_class c ON a.class_id=c.id WHERE c.archived=0 AND aa.reminded=0 AND a.deadline>CURRENT_TIMESTAMP AND a.deadline<? AND NOT EXISTS(SELECT 1 FROM teaching_submission sub WHERE sub.assignment_id=a.id AND sub.user_id=aa.user_id)",Timestamp.from(Instant.now().plusSeconds(86400)));
        for(var r:rows)if(s.db.update("UPDATE teaching_assignee SET reminded=1 WHERE assignment_id=? AND user_id=? AND reminded=0",r.get("id"),r.get("userId"))==1)
            notify(num(r.get("userId")),"TEACHING_REMINDER","任务即将截止："+r.get("title"),taskLine(r)+"。将在24小时内截止，请及时提交。",num(r.get("id")));
    }
}
