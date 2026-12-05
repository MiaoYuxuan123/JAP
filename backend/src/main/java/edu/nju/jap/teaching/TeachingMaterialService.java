package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingMaterialService {
    final TeachingStore s;
    public TeachingMaterialService(TeachingStore s){this.s=s;}
    public List<Map<String,Object>> list(User u){
        String access=admin(u)?"1=1":teacher(u)?"(published=1 OR owner_id="+u.id+")":"published=1";
        var rows=s.list("SELECT id,owner_id,title,case_no,tags_json,published,archived,revision,seed_code FROM teaching_material WHERE "+access+" ORDER BY id");
        for(var r:rows){r.put("tags",s.strings(r.remove("tagsJson")));r.put("published",yes(r.get("published")));r.put("archived",yes(r.get("archived")));r.put("canEdit",admin(u)||teacher(u)&&num(r.get("ownerId"))==u.id);}return rows;
    }
    public Map<String,Object> detail(User u,long id){
        var r=s.one("SELECT * FROM teaching_material WHERE id=?",id);
        boolean owns=admin(u)||teacher(u)&&num(r.get("ownerId"))==u.id;
        if(!owns&&(!yes(r.get("published"))||yes(r.get("archived"))))throw error(403,"该素材尚未发布或已归档");
        r.put("tags",s.strings(r.remove("tagsJson")));r.put("standard",s.map(r.remove("standardJson")));
        r.put("published",yes(r.get("published")));r.put("archived",yes(r.get("archived")));r.put("canEdit",owns);return r;
    }
    @Transactional public void study(User u,long id){
        if(teacher(u))throw error(400,"请使用学生账号记录学习进度");detail(u,id);
        s.one("SELECT id FROM teaching_material WHERE id=? FOR UPDATE",id);
        if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_study WHERE user_id=? AND material_id=?",Integer.class,u.id,id)==0)
            s.db.update("INSERT INTO teaching_study(user_id,material_id) VALUES(?,?)",u.id,id);
    }
    @Transactional public Map<String,Object> save(User u,Long id,Map<String,Object> b){
        requireTeacher(u);String title=required(b,"title",255),body=str(b,"body");if(body.isBlank()||body.length()>1_000_000)throw error(400,"正文须为1—1000000字");
        String caseNo=str(b,"caseNo");if(caseNo.length()>128)throw error(400,"案号过长");
        var tags=s.strings(b.getOrDefault("tags",List.of()));var standard=s.map(b.getOrDefault("standard",Map.of()));
        TeachingGrader.validateStandard(body,standard);
        if(yes(b.get("published"))&&TeachingGrader.rows(standard.get("propositions")).isEmpty())throw error(400,"发布示范案例前请设置标准命题");
        if(id==null)id=s.insert("INSERT INTO teaching_material(owner_id,title,case_no,body,tags_json,standard_json,published) VALUES(?,?,?,?,?,?,?)",u.id,title,caseNo,body,s.write(tags),s.write(standard),yes(b.get("published"))?1:0);
        else {
            var old=s.one("SELECT * FROM teaching_material WHERE id=? FOR UPDATE",id);owner(u,old.get("ownerId"));
            if(b.containsKey("revision")&&num(b.get("revision"))!=num(old.get("revision")))throw error(409,"素材已被更新，请刷新后重试");
            s.db.update("UPDATE teaching_material SET title=?,case_no=?,body=?,tags_json=?,standard_json=?,published=?,archived=?,revision=revision+1 WHERE id=?",title,caseNo,body,s.write(tags),s.write(standard),yes(b.get("published"))?1:0,yes(b.get("archived"))?1:0,id);
        }
        return detail(u,id);
    }
}
