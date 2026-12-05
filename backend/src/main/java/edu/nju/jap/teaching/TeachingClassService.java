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
    @Transactional public Map<String,Object> save(User u,Long id,Map<String,Object> b){
        requireTeacher(u); String name=required(b,"name",128);
        if(id==null)id=s.insert("INSERT INTO teaching_class(name,owner_id,join_code) VALUES(?,?,?)",name,u.id,code());
        else {owned(u,id);s.db.update("UPDATE teaching_class SET name=?,archived=? WHERE id=?",name,yes(b.get("archived"))?1:0,id);}
        return s.one("SELECT * FROM teaching_class WHERE id=?",id);
    }
    String code(){return UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase(Locale.ROOT);}
    @Transactional public Map<String,Object> resetCode(User u,long id){owned(u,id);s.db.update("UPDATE teaching_class SET join_code=? WHERE id=?",code(),id);return s.one("SELECT join_code FROM teaching_class WHERE id=?",id);}
    public List<Map<String,Object>> members(User u,long id){
        owned(u,id);
        return s.list("SELECT u.id,u.username,u.real_name, (SELECT COUNT(*) FROM teaching_assignee aa JOIN teaching_assignment a ON aa.assignment_id=a.id WHERE a.class_id=? AND aa.user_id=u.id) task_count, (SELECT COUNT(DISTINCT sub.assignment_id) FROM teaching_submission sub JOIN teaching_assignment a ON sub.assignment_id=a.id WHERE a.class_id=? AND sub.user_id=u.id) completed_count FROM teaching_member m JOIN sys_user u ON m.user_id=u.id WHERE m.class_id=? AND u.is_deleted=0 ORDER BY u.id",id,id,id);
    }
    @Transactional public void member(User u,long id,long student,boolean remove){
        var c=owned(u,id);if(yes(c.get("archived")))throw error(400,"班级已归档");
        if(remove){s.db.update("DELETE FROM teaching_member WHERE class_id=? AND user_id=?",id,student);return;}
        var row=s.one("SELECT * FROM sys_user WHERE id=? AND is_deleted=0",student);
        if("admin".equals(row.get("role"))||yes(row.get("canCreateTask")))throw error(400,"只能添加学生账号");
        if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_member WHERE class_id=? AND user_id=?",Integer.class,id,student)==0)
            s.db.update("INSERT INTO teaching_member(class_id,user_id) VALUES(?,?)",id,student);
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
