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
        return list(u, false);
    }
    // 目录只返回题型所需的数量。检索和图谱在同一次查询内额外读取正文。
    List<Map<String,Object>> list(User u, boolean corpus) {
        String access = admin(u) ? "1=1" : teacher(u)
            ? "(m.owner_id="+u.id+" OR (m.published=1 AND m.archived=0))"
            : "m.published=1 AND m.archived=0";
        boolean includeCounts = corpus || teacher(u);
        var rows=s.list("SELECT m.id,m.owner_id,m.title,m.case_no,m.tags_json,m.published,m.archived,m.revision,m.seed_code," +
            "CASE WHEN study.material_id IS NULL THEN 0 ELSE 1 END studied" +
            (corpus ? ",m.body" : "") + (includeCounts ? ",m.standard_json" : "") +
            " FROM teaching_material m LEFT JOIN teaching_study study ON study.material_id=m.id AND study.user_id=?" +
            " WHERE "+access+(corpus ? " AND m.archived=0" : "")+" ORDER BY m.id",u.id);
        for (var row : rows) {
            row.put("tags",s.strings(row.remove("tagsJson")));
            row.put("published",yes(row.get("published")));
            row.put("archived",yes(row.get("archived")));
            row.put("studied",yes(row.get("studied")));
            row.put("canEdit",admin(u)||teacher(u)&&num(row.get("ownerId"))==u.id);
            if (includeCounts) {
                var standard=s.map(row.remove("standardJson"));
                int count=TeachingGrader.rows(standard.get("propositions")).size();
                row.put("propCount",count);
                row.put("relCount",TeachingGrader.rows(standard.get("relations")).size());
                row.put("hasStandard",count>0);
                if (corpus) row.put("standard",standard);
            }
        }
        return rows;
    }
    public Map<String,Object> detail(User u,long id){
        var r=s.one("SELECT * FROM teaching_material WHERE id=?",id);
        boolean owns=admin(u)||teacher(u)&&num(r.get("ownerId"))==u.id;
        if(!owns&&(!yes(r.get("published"))||yes(r.get("archived"))))throw error(403,"该素材尚未发布或已归档");
        r.put("tags",s.strings(r.remove("tagsJson")));r.put("standard",s.map(r.remove("standardJson")));
        r.put("published",yes(r.get("published")));r.put("archived",yes(r.get("archived")));r.put("canEdit",owns);r.put("studied",hasStudied(u,num(r.get("id"))));return r;
    }
    @Transactional public void study(User u,long id){
        if(teacher(u))throw error(400,"请使用学生账号记录学习进度");detail(u,id);
        s.one("SELECT id FROM teaching_material WHERE id=? FOR UPDATE",id);
        if(!hasStudied(u,id))
            s.db.update("INSERT INTO teaching_study(user_id,material_id) VALUES(?,?)",u.id,id);
    }
    boolean hasStudied(User u,long id){return s.db.queryForObject("SELECT COUNT(*) FROM teaching_study WHERE user_id=? AND material_id=?",Integer.class,u.id,id)>0;}
    @Transactional public Map<String,Object> practice(User u,long id,Map<String,Object> b){
        s.one("SELECT id FROM teaching_material WHERE id=? FOR UPDATE",id);
        var m=detail(u,id);
        var standard=s.map(m.get("standard"));
        if(TeachingGrader.rows(standard.get("propositions")).isEmpty())throw error(400,"该案例尚未配置标准答案，暂不支持自动批改");
        String rawMode=str(b,"trainingMode").toUpperCase(Locale.ROOT);
        if("RELATION_PUZZLE".equals(rawMode)&&TeachingGrader.rows(standard.get("relations")).isEmpty())
            throw error(400,"该案例尚未配置标准论证关系，暂不支持关系练习");
        if (!Set.of("ELEMENT_QUIZ","LABEL","FULL_GRAPH","RELATION_PUZZLE","SEGMENTATION").contains(rawMode))
            throw error(400,"无效的练习模式");
        if ("LABEL".equals(rawMode)) rawMode="ELEMENT_QUIZ";
        String gradeMode=switch(rawMode){
            case "ELEMENT_QUIZ","LABEL"->"LABEL";
            case "SEGMENTATION"->"SEGMENTATION";
            default->"FULL_GRAPH";
        };
        Map<String,Object> answer=new LinkedHashMap<>();
        answer.put("propositions",b.getOrDefault("propositions",List.of()));
        answer.put("relations",b.getOrDefault("relations",List.of()));
        if (b.get("graphLayout") instanceof Map<?, ?> layout) answer.put("graphLayout", layout);
        if (b.get("reflectionNote") instanceof String note && !note.isBlank()) answer.put("reflectionNote", note.strip());
        boolean answered=switch(rawMode){
            case "ELEMENT_QUIZ","LABEL"->TeachingGrader.rows(answer.get("propositions")).stream().anyMatch(p->!str(p,"tag").isBlank());
            case "RELATION_PUZZLE"->TeachingGrader.rows(answer.get("relations")).stream().anyMatch(r->!str(r,"type").isBlank());
            default->!TeachingGrader.rows(answer.get("propositions")).isEmpty();
        };
        if(!answered)throw error(400,"RELATION_PUZZLE".equals(rawMode)?"请至少添加 1 条关系":"尚未作答，请完成至少一项后提交");
        Map<String,Object> report=new LinkedHashMap<>(TeachingGrader.grade(gradeMode,str(m,"body"),standard,answer));
        if("RELATION_PUZZLE".equals(rawMode)){
            report.put("totalScore",report.get("relationScore"));
            report.put("rule","论证关系自选练习：按论证关系拓扑匹配度评分");
        }
        if(!teacher(u)){
            int version=s.db.queryForObject("SELECT COALESCE(MAX(version),0)+1 FROM practice_attempt WHERE user_id=? AND material_id=? AND mode=?",Integer.class,u.id,id,rawMode);
            long attempt=s.insert("""
                INSERT INTO practice_attempt(user_id,material_id,mode,title,version,body,standard_json,answer_json,
                    report_json,total_score,label_score,relation_score,segment_score) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,u.id,id,rawMode,m.get("title"),version,m.get("body"),s.write(standard),s.write(answer),
                s.write(report),report.get("totalScore"),report.get("labelScore"),report.get("relationScore"),report.get("segmentScore"));
            report.put("practiceId",attempt);
            report.put("version",version);
            if(s.db.queryForObject("SELECT COUNT(*) FROM teaching_study WHERE user_id=? AND material_id=?",Integer.class,u.id,id)==0)
                s.db.update("INSERT INTO teaching_study(user_id,material_id) VALUES(?,?)",u.id,id);
        }
        report.put("standard",standard);
        return report;
    }
    @Transactional public Map<String,Object> save(User u,Long id,Map<String,Object> b){
        requireTeacher(u);String title=required(b,"title",255),body=str(b,"body");if(body.isBlank()||body.length()>1_000_000)throw error(400,"正文须为1—1000000字");
        String caseNo=str(b,"caseNo");if(caseNo.length()>128)throw error(400,"案号过长");
        var tags=s.strings(b.getOrDefault("tags",List.of()));var standard=s.map(b.getOrDefault("standard",Map.of()));
        TeachingGrader.validateStandard(body,standard);
        if(yes(b.get("published"))&&TeachingGrader.rows(standard.get("propositions")).isEmpty())throw error(400,"发布示范案例前请设置标准命题");
        if(id==null)id=s.insert("INSERT INTO teaching_material(owner_id,title,case_no,body,tags_json,standard_json,published,archived) VALUES(?,?,?,?,?,?,?,?)",u.id,title,caseNo,body,s.write(tags),s.write(standard),yes(b.get("published"))?1:0,yes(b.get("archived"))?1:0);
        else {
            var old=s.one("SELECT * FROM teaching_material WHERE id=? FOR UPDATE",id);owner(u,old.get("ownerId"));
            if(b.containsKey("revision")&&num(b.get("revision"))!=num(old.get("revision")))throw error(409,"素材已被更新，请刷新后重试");
            if (!body.equals(old.get("body"))) {
                s.db.update("UPDATE teaching_material SET gold_task_id=NULL,gold_document_id=NULL WHERE id=?",id);
            }
            s.db.update("UPDATE teaching_material SET title=?,case_no=?,body=?,tags_json=?,standard_json=?,published=?,archived=?,revision=revision+1 WHERE id=?",title,caseNo,body,s.write(tags),s.write(standard),yes(b.get("published"))?1:0,yes(b.get("archived"))?1:0,id);
        }
        return detail(u,id);
    }
    @Transactional public void delete(User u,long id){
        requireTeacher(u);
        var row=s.one("SELECT * FROM teaching_material WHERE id=? FOR UPDATE",id);
        owner(u,row.get("ownerId"));
        int used=s.db.queryForObject("SELECT COUNT(*) FROM teaching_assignment_case WHERE material_id=?",Integer.class,id);
        if(used>0)throw error(400,"该案例已被班级任务使用，不能删除");
        s.db.update("DELETE FROM teaching_study WHERE material_id=?",id);
        s.db.update("DELETE FROM teaching_material WHERE id=?",id);
    }
    @Transactional public Map<String,Object> openGold(User u,long id){
        requireTeacher(u);
        var row=s.one("SELECT * FROM teaching_material WHERE id=? FOR UPDATE",id);
        owner(u,row.get("ownerId"));
        if(str(row,"body").isBlank())throw error(400,"请先保存案例正文，再编写标准答案");
        if(row.get("goldTaskId")!=null && row.get("goldDocumentId")!=null){
            if (matchesDocument(row)) return Map.of("taskId",num(row.get("goldTaskId")),
                "dataId",num(row.get("goldDocumentId")), "revision",num(row.get("revision")));
        }
        String goldTitle="标准答案："+str(row,"title"); if(goldTitle.length()>100) goldTitle=goldTitle.substring(0,100);
        String fileName=str(row,"title"); if(fileName.isBlank()) fileName="案例正文"; if(fileName.length()>255) fileName=fileName.substring(0,255);
        long taskId=s.insert("INSERT INTO task(title,description,status,workflow_version,creator_id,guide_version_id) VALUES(?,?,'标注中',2,?,1)",goldTitle,"[INTERNAL_GOLD] 教师独自完成标注后写回案例库",u.id);
        s.db.update("INSERT INTO task_member(task_id,user_id,role_in_task) VALUES(?,?,'标注员')",taskId,u.id);
        long dataId=s.insert("INSERT INTO task_document(task_id,source_type,file_name,extracted_text,status) VALUES(?,'UPLOAD',?,?,'标注中')",taskId,fileName,str(row,"body"));
        s.db.update("UPDATE teaching_material SET gold_task_id=?,gold_document_id=? WHERE id=?",taskId,dataId,id);
        return Map.of("taskId",taskId,"dataId",dataId,"revision",num(row.get("revision")));
    }
    private boolean matchesDocument(Map<String,Object> row) {
        var documents=s.list("SELECT extracted_text FROM task_document WHERE id=? AND task_id=?",
            row.get("goldDocumentId"),row.get("goldTaskId"));
        return !documents.isEmpty() && str(row,"body").equals(documents.get(0).get("extractedText"));
    }
    @Transactional public Map<String,Object> adoptGold(User u,long id,Map<String,Object> expected){
        requireTeacher(u);
        var row=s.one("SELECT * FROM teaching_material WHERE id=? FOR UPDATE",id);
        owner(u,row.get("ownerId"));
        if(row.get("goldTaskId")==null||row.get("goldDocumentId")==null)throw error(400,"请先打开标注工作台编写标准答案");
        long taskId=num(row.get("goldTaskId")), docId=num(row.get("goldDocumentId"));
        if (!matchesDocument(row) || (expected!=null && (
                (expected.containsKey("dataId") && num(expected.get("dataId"))!=docId) ||
                (expected.containsKey("taskId") && num(expected.get("taskId"))!=taskId) ||
                (expected.containsKey("revision") && num(expected.get("revision"))!=num(row.get("revision")))))) {
            throw error(409,"案例已更新，草稿已保留。请返回案例核对最新版本后再写入。");
        }
        var annotations=s.list("SELECT id FROM annotation WHERE task_id=? AND document_id=? AND user_id=? AND record_type='ANNOTATION' ORDER BY (status='DRAFT'), id DESC",taskId,docId,u.id);
        if(annotations.isEmpty())throw error(400,"标注工作台还没有可写回的要素，请先划选并保存");
        long annotationId=num(annotations.get(0).get("id"));
        var props=s.list("SELECT id,display_id,start_pos,end_pos,selected_text,label_l1,label_l2 FROM proposition WHERE annotation_id=? ORDER BY sequence_no",annotationId);
        if(props.isEmpty())throw error(400,"请至少标注一个要素后再写回案例库");
        List<Map<String,Object>> propositions=new ArrayList<>();
        Map<Long,String> propIdsByDbId=new LinkedHashMap<>();
        Set<String> usedIds=new HashSet<>();
        int n=1;
        for(var p:props){
            String propId=goldId(str(p,"displayId"),"P"+n);
            if(!usedIds.add(propId)) propId="P"+n;
            usedIds.add(propId);
            String tag=goldTag(str(p,"labelL2"),str(p,"labelL1"));
            Map<String,Object> propRow=new LinkedHashMap<>();
            propRow.put("propId",propId);
            propRow.put("text",str(p,"selectedText"));
            propRow.put("startPos",num(p.get("startPos")));
            propRow.put("endPos",num(p.get("endPos")));
            propRow.put("tag",tag);
            propositions.add(propRow);
            propIdsByDbId.put(num(p.get("id")),propId);
            n++;
        }
        var rels=s.list("SELECT id,display_id,relation_type FROM argument_relation WHERE annotation_id=? ORDER BY sequence_no",annotationId);
        Map<Long,String> relIdsByDbId=new LinkedHashMap<>();
        int rno=1;
        for(var rel:rels){
            String rid=goldId(str(rel,"displayId"),"R"+rno);
            if(!usedIds.add(rid)) rid="R"+rno;
            usedIds.add(rid);
            relIdsByDbId.put(num(rel.get("id")),rid);
            rno++;
        }
        List<Map<String,Object>> rawRelations=new ArrayList<>();
        for(var rel:rels){
            var members=s.list("SELECT rm.proposition_id, rm.child_relation_id, rm.member_order FROM relation_member rm WHERE rm.relation_id=? ORDER BY rm.member_order",rel.get("id"));
            List<String> ids=new ArrayList<>();
            for(var member:members){
                String target=null;
                if(member.get("propositionId")!=null) target=propIdsByDbId.get(num(member.get("propositionId")));
                else if(member.get("childRelationId")!=null) target=relIdsByDbId.get(num(member.get("childRelationId")));
                if(target!=null && !ids.contains(target)) ids.add(target);
            }
            if(ids.size()<2) continue;
            Map<String,Object> relRow=new LinkedHashMap<>();
            relRow.put("relId",relIdsByDbId.get(num(rel.get("id"))));
            relRow.put("type",goldRelation(str(rel,"relationType")));
            relRow.put("members",ids);
            rawRelations.add(relRow);
        }
        Set<String> validNodes=new HashSet<>(propIdsByDbId.values());
        for(var r:rawRelations) validNodes.add(String.valueOf(r.get("relId")));
        List<Map<String,Object>> relations=new ArrayList<>(rawRelations);
        boolean pruned;
        do {
            pruned=false;
            Set<String> keepIds=new HashSet<>(propIdsByDbId.values());
            for(var r:relations) keepIds.add(String.valueOf(r.get("relId")));
            var it=relations.iterator();
            while(it.hasNext()){
                var r=it.next();
                @SuppressWarnings("unchecked")
                List<String> ms=(List<String>)r.get("members");
                if(ms.stream().anyMatch(m->!keepIds.contains(m))){it.remove();pruned=true;}
            }
        } while(pruned);
        String body=str(row,"body");
        Map<String,Object> standard=new LinkedHashMap<>();
        standard.put("propositions",propositions); standard.put("relations",relations);
        TeachingGrader.validateStandard(body,standard);
        s.db.update("UPDATE teaching_material SET standard_json=?,revision=revision+1 WHERE id=?",s.write(standard),id);
        return detail(u,id);
    }
    String goldId(String raw,String fallback){
        String value=raw==null?"":raw.trim();
        if(!value.matches("[A-Za-z][A-Za-z0-9_-]{0,63}")) value=fallback;
        return value;
    }
    String goldTag(String l2,String l1){
        if(TeachingGrader.TAGS.contains(l2)) return l2;
        if(TeachingGrader.TAGS.contains(l1)) return l1;
        return switch(l1==null?"":l1){case "SF","事实"->"SF"; case "GF"->"GF"; case "SM","结论"->"SM"; default->"GM";};
    }
    String goldRelation(String type){String value=type==null?"":type.trim().toUpperCase(Locale.ROOT); return TeachingGrader.RELATIONS.contains(value)?value:"S";}
}
