package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Service;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingExport {
    final TeachingStore s;final TeachingAssignmentService tasks;
    public TeachingExport(TeachingStore s,TeachingAssignmentService tasks){this.s=s;this.tasks=tasks;}
    String cell(Object value){String v=value==null?"":String.valueOf(value);if(v.matches("^[=+@\\-\\t\\r].*"))v="'"+v;return "\""+v.replace("\"","\"\"")+"\"";}
    void entry(ZipOutputStream zip,String name,byte[] bytes)throws IOException{zip.putNextEntry(new ZipEntry(name));zip.write(bytes);zip.closeEntry();}
    String safeSegment(String raw,String fallback){
        String cleaned=(raw==null?"":raw).replaceAll("[\\\\/:*?\"<>|\\r\\n]+","_").trim();
        if(cleaned.isBlank()) cleaned=fallback;
        return cleaned.length()>32?cleaned.substring(0,32):cleaned;
    }
    public byte[] export(User u,long id){
        var task=tasks.owned(u,id);var students=s.list("SELECT u.id,u.username,u.real_name FROM teaching_assignee aa JOIN sys_user u ON aa.user_id=u.id WHERE aa.assignment_id=? ORDER BY u.id",id);
        var taskCases=s.list("SELECT id,sort_order,snapshot_json FROM teaching_assignment_case WHERE assignment_id=? ORDER BY sort_order,id",id);
        Map<Long,Integer> caseOrders=new LinkedHashMap<>();
        Map<Long,String> caseTitles=new LinkedHashMap<>();
        int idx=1;
        for(var tc:taskCases){
            long cid=num(tc.get("id"));
            var snap=s.map(tc.get("snapshotJson"));
            caseOrders.put(cid,idx++);
            caseTitles.put(cid,str(snap,"title"));
        }
        long primaryCaseId=tasks.primaryCaseId(id);
        StringBuilder csv=new StringBuilder("\uFEFF班级,学生,账号,任务,案例,状态,版本,切割分,标签分,关系分,总分,提交时间\r\n");
        String className=str(s.one("SELECT name FROM teaching_class WHERE id=?",task.get("classId")),"name");
        Set<String> usedEntries=new HashSet<>();
        try(var output=new ByteArrayOutputStream();var zip=new ZipOutputStream(output,StandardCharsets.UTF_8)){
            for(var student:students){
                long uid=num(student.get("id"));
                var submissions=s.list("SELECT id,assignment_case_id,version FROM teaching_submission WHERE assignment_id=? AND user_id=? ORDER BY version DESC, id DESC",id,uid);
                Map<Long,List<Map<String,Object>>> byCase=new LinkedHashMap<>();
                for(var ref:submissions){
                    long cid=ref.get("assignmentCaseId")==null?primaryCaseId:num(ref.get("assignmentCaseId"));
                    byCase.computeIfAbsent(cid,k->new ArrayList<>()).add(ref);
                }
                List<Long> exportCaseIds=new ArrayList<>(caseOrders.keySet());
                for(Long cid:byCase.keySet()) if(!exportCaseIds.contains(cid)) exportCaseIds.add(cid);
                if(exportCaseIds.isEmpty()) exportCaseIds.add(0L);
                for(Long cid:exportCaseIds){
                    var caseSubs=byCase.getOrDefault(cid,List.of());
                    String cTitle=caseTitles.getOrDefault(cid,str(task,"title"));
                    Map<String,Object> latest=caseSubs.isEmpty()?Map.of():tasks.submission(u,num(caseSubs.get(0).get("id")));
                    Object[] row={className,student.get("realName"),student.get("username"),task.get("title"),cTitle,caseSubs.isEmpty()?"待完成":"已完成",latest.get("version"),latest.get("segmentScore"),latest.get("labelScore"),latest.get("relationScore"),latest.get("totalScore"),latest.get("submittedAt")};
                    csv.append(Arrays.stream(row).map(this::cell).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
                    int cOrder=caseOrders.getOrDefault(cid,0);
                    String caseFolder=cOrder>0?"案例"+cOrder+"-"+safeSegment(cTitle,"案例"+cOrder):"案例-"+cid;
                    for(var ref:caseSubs){
                        var sub=tasks.submission(u,num(ref.get("id")));
                        String baseDir="学生-"+uid+"/"+caseFolder+"/V"+sub.get("version");
                        String dir=baseDir+"/";
                        if(!usedEntries.add(dir+"作答及批改.json")){
                            dir=baseDir+"-sub"+sub.get("id")+"/";
                            usedEntries.add(dir+"作答及批改.json");
                        }
                        entry(zip,dir+"作答及批改.json",s.write(sub).getBytes(StandardCharsets.UTF_8));
                        var answer=s.map(sub.get("answer"));StringBuilder props=new StringBuilder("\uFEFF编号,起点,终点,标签,文本\r\n");
                        try(var doc=new XWPFDocument();var bytes=new ByteArrayOutputStream()){
                            doc.createParagraph().createRun().setText(str(task,"title")+" · "+cTitle);String original=str(sub,"body");
                            var ordered=new ArrayList<>(TeachingGrader.rows(answer.get("propositions")));ordered.sort(Comparator.comparingInt(p->p.get("startPos") instanceof Number n?n.intValue():0));
                            for(var p:ordered){int start=p.get("startPos") instanceof Number n?n.intValue():-1,end=p.get("endPos") instanceof Number n?n.intValue():-1;
                                String text=start>=0&&end>start&&end<=original.length()?original.substring(start,end):str(p,"text");
                                props.append(Arrays.asList(p.get("propId"),p.get("startPos"),p.get("endPos"),p.get("tag"),text).stream().map(this::cell).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
                                doc.createParagraph().createRun().setText(str(p,"propId")+" ["+str(p,"tag")+"] "+text);}
                            doc.write(bytes);entry(zip,dir+"文本切割.docx",bytes.toByteArray());
                        }
                        entry(zip,dir+"要素列表.csv",props.toString().getBytes(StandardCharsets.UTF_8));
                        StringBuilder rels=new StringBuilder("\uFEFF编号,类型,成员\r\n");for(var r:TeachingGrader.rows(answer.get("relations")))rels.append(cell(r.get("relId"))).append(',').append(cell(r.get("type"))).append(',').append(cell(r.get("members"))).append("\r\n");
                        entry(zip,dir+"关系列表.csv",rels.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
            entry(zip,"成绩.csv",csv.toString().getBytes(StandardCharsets.UTF_8));zip.finish();return output.toByteArray();
        }catch(IOException ex){throw error(500,"导出文件生成失败");}
    }
}
