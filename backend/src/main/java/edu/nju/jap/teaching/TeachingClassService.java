package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingClassService {
    final TeachingStore s;
    public TeachingClassService(TeachingStore s){this.s=s;}
    public List<Map<String,Object>> list(User u){
        String where=admin(u)?"1=1":teacher(u)?"c.owner_id="+u.id:"EXISTS(SELECT 1 FROM teaching_member m WHERE m.class_id=c.id AND m.user_id="+u.id+")";
        var rows=s.list("SELECT c.*, (SELECT COUNT(*) FROM teaching_member m WHERE m.class_id=c.id) student_count FROM teaching_class c WHERE "+where+" ORDER BY c.id DESC");
        for(var r:rows){r.put("archived",yes(r.get("archived")));if(!teacher(u))r.remove("joinCode");}return rows;
    }
    Map<String,Object> owned(User u,long id){var c=s.one("SELECT * FROM teaching_class WHERE id=?",id);owner(u,c.get("ownerId"));return c;}
    Map<String,Object> lockOwned(User u,long id){var c=s.one("SELECT * FROM teaching_class WHERE id=? FOR UPDATE",id);owner(u,c.get("ownerId"));return c;}
    @Transactional public Map<String,Object> save(User u,Long id,Map<String,Object> b){
        requireTeacher(u);
        try{
            if(id==null){
                String name=required(b,"name",128);
                String join=normalizeCode(b.get("joinCode"));
                if(join.isEmpty())join=code();
                ensureCodeFree(join,null);
                id=s.insert("INSERT INTO teaching_class(name,owner_id,join_code) VALUES(?,?,?)",name,u.id,join);
            }else{
                lockOwned(u,id);
                List<String> sets=new ArrayList<>();
                List<Object> params=new ArrayList<>();
                if(b.containsKey("name")){
                    sets.add("name=?");
                    params.add(required(b,"name",128));
                }
                if(b.containsKey("joinCode")){
                    String join=normalizeCode(b.get("joinCode"));
                    if(!join.isEmpty()){
                        ensureCodeFree(join,id);
                        sets.add("join_code=?");
                        params.add(join);
                    }
                }
                if(b.containsKey("archived")){
                    sets.add("archived=?");
                    params.add(yes(b.get("archived"))?1:0);
                }
                if(sets.isEmpty())throw error(400,"请提供需要更新的班级信息");
                params.add(id);
                s.db.update("UPDATE teaching_class SET "+String.join(",",sets)+" WHERE id=?",params.toArray());
            }
        }catch(org.springframework.dao.DuplicateKeyException ex){throw error(400,"加入码已被使用");}
        var saved=s.one("SELECT c.*, (SELECT COUNT(*) FROM teaching_member m WHERE m.class_id=c.id) student_count FROM teaching_class c WHERE c.id=?",id);
        saved.put("archived",yes(saved.get("archived")));
        return saved;
    }
    String normalizeCode(Object raw){
        if(raw==null)return "";
        String value=String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if(value.isEmpty()||"NULL".equals(value))return "";
        if(!value.matches("[A-Z0-9]{4,32}"))throw error(400,"加入码需为4—32位字母或数字");
        return value;
    }
    void ensureCodeFree(String code,Long exceptId){
        var rows=s.list("SELECT id FROM teaching_class WHERE join_code=?",code);
        if(!rows.isEmpty()&&(exceptId==null||num(rows.get(0).get("id"))!=exceptId))throw error(400,"加入码已被使用");
    }
    String code(){return UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase(Locale.ROOT);}
    @Transactional public void delete(User u,long id){
        requireTeacher(u);
        s.one("SELECT id FROM teaching_class WHERE id=? FOR UPDATE",id);
        owned(u,id);
        s.db.update("DELETE m FROM teaching_mistake m JOIN teaching_assignment a ON m.assignment_id=a.id WHERE a.class_id=?",id);
        s.db.update("DELETE d FROM teaching_draft d JOIN teaching_assignment a ON d.assignment_id=a.id WHERE a.class_id=?",id);
        s.db.update("DELETE sub FROM teaching_submission sub JOIN teaching_assignment a ON sub.assignment_id=a.id WHERE a.class_id=?",id);
        s.db.update("DELETE aa FROM teaching_assignee aa JOIN teaching_assignment a ON aa.assignment_id=a.id WHERE a.class_id=?",id);
        s.db.update("DELETE msg FROM message msg JOIN teaching_assignment a ON msg.task_id=a.id WHERE a.class_id=? AND msg.type IN ('TEACHING_TASK','TEACHING_COMMENT','TEACHING_REMINDER')",id);
        s.db.update("DELETE c FROM teaching_assignment_case c JOIN teaching_assignment a ON c.assignment_id=a.id WHERE a.class_id=?",id);
        s.db.update("DELETE FROM teaching_assignment WHERE class_id=?",id);
        s.db.update("DELETE FROM teaching_member WHERE class_id=?",id);
        s.db.update("DELETE FROM teaching_class WHERE id=?",id);
    }
    @Transactional public Map<String,Object> resetCode(User u,long id){owned(u,id);s.db.update("UPDATE teaching_class SET join_code=? WHERE id=?",code(),id);return s.one("SELECT join_code FROM teaching_class WHERE id=?",id);}
    public List<Map<String,Object>> members(User u,long id){
        owned(u,id);
        // 每个受派任务只计一次。每篇文书均有提交才完成，旧版无案例编号的答卷归到首篇。
        return s.list("""
            SELECT u.id,u.username,u.real_name,COUNT(p.assignment_id) task_count,
                   COALESCE(SUM(p.completed),0) completed_count
              FROM teaching_member m JOIN sys_user u ON u.id=m.user_id
              LEFT JOIN (
                  SELECT aa.user_id,aa.assignment_id,
                         MIN(CASE WHEN sub.id IS NULL THEN 0 ELSE 1 END) completed
                    FROM teaching_assignment a JOIN teaching_assignee aa ON aa.assignment_id=a.id
                    LEFT JOIN teaching_assignment_case ac ON ac.assignment_id=a.id
                    LEFT JOIN teaching_submission sub
                      ON sub.assignment_id=aa.assignment_id AND sub.user_id=aa.user_id
                     AND COALESCE(sub.assignment_case_id,(
                         SELECT first_case.id FROM teaching_assignment_case first_case
                          WHERE first_case.assignment_id=a.id ORDER BY first_case.sort_order,first_case.id LIMIT 1
                     ),0)=COALESCE(ac.id,0)
                   WHERE a.class_id=?
                   GROUP BY aa.user_id,aa.assignment_id
              ) p ON p.user_id=m.user_id
             WHERE m.class_id=? AND u.is_deleted=0
             GROUP BY u.id,u.username,u.real_name ORDER BY u.id
            """,id,id);
    }
    @Transactional public void member(User u,long id,long student,boolean remove){
        var c=lockOwned(u,id);if(yes(c.get("archived")))throw error(400,"班级已归档");
        if(remove){s.db.update("DELETE FROM teaching_member WHERE class_id=? AND user_id=?",id,student);return;}
        var row=s.one("SELECT * FROM sys_user WHERE id=? AND is_deleted=0",student);
        if("admin".equals(row.get("role"))||yes(row.get("canCreateTask")))throw error(400,"只能添加学生账号");
        if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_member WHERE class_id=? AND user_id=?",Integer.class,id,student)==0)
            s.db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(?,?)",id,student);
    }
    @Transactional
    public void leave(User u, long id) {
        if (teacher(u)) throw error(403, "仅学生可以退出班级");
        // 与加入、任务发布及教师成员管理按相同顺序锁定班级，已分配的任务保持不变。
        s.one("SELECT id FROM teaching_class WHERE id=? FOR UPDATE", id);
        s.db.update("DELETE FROM teaching_member WHERE class_id=? AND user_id=?", id, u.id);
    }
    @Transactional public void join(User u,String code){
        if(teacher(u))throw error(400,"请使用学生账号加入班级");
        var c=s.one("SELECT * FROM teaching_class WHERE join_code=? FOR UPDATE",code.trim().toUpperCase(Locale.ROOT));
        if(yes(c.get("archived")))throw error(400,"班级已归档");
        long id=num(c.get("id"));
        if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_member WHERE class_id=? AND user_id=?",Integer.class,id,u.id)==0)
            s.db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(?,?)",id,u.id);
    }
    public List<Map<String,Object>> students(User u,String keyword){
        requireTeacher(u);String pattern="%"+keyword.trim()+"%";
        return s.list("SELECT id,username,real_name FROM sys_user WHERE is_deleted=0 AND role<>'admin' AND can_create_task=0 AND (username LIKE ? OR real_name LIKE ?) ORDER BY id LIMIT 100",pattern,pattern);
    }
}
