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
    public byte[] export(User u,long id){
        var task=tasks.owned(u,id);var students=s.list("SELECT u.id,u.username,u.real_name FROM teaching_assignee aa JOIN sys_user u ON aa.user_id=u.id WHERE aa.assignment_id=? ORDER BY u.id",id);
        StringBuilder csv=new StringBuilder("\uFEFF班级,学生,账号,任务,状态,版本,切割分,标签分,关系分,总分,提交时间\r\n");
        String className=str(s.one("SELECT name FROM teaching_class WHERE id=?",task.get("classId")),"name");
        try(var output=new ByteArrayOutputStream();var zip=new ZipOutputStream(output,StandardCharsets.UTF_8)){
            for(var student:students){var submissions=s.list("SELECT id FROM teaching_submission WHERE assignment_id=? AND user_id=? ORDER BY version DESC",id,student.get("id"));
                Map<String,Object> latest=submissions.isEmpty()?Map.of():tasks.submission(u,num(submissions.get(0).get("id")));
                Object[] row={className,student.get("realName"),student.get("username"),task.get("title"),submissions.isEmpty()?"待完成":"已完成",latest.get("version"),latest.get("segmentScore"),latest.get("labelScore"),latest.get("relationScore"),latest.get("totalScore"),latest.get("submittedAt")};
                csv.append(Arrays.stream(row).map(this::cell).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
                for(var ref:submissions){var sub=tasks.submission(u,num(ref.get("id")));String dir="学生-"+student.get("id")+"/V"+sub.get("version")+"/";
                    entry(zip,dir+"作答及批改.json",s.write(sub).getBytes(StandardCharsets.UTF_8));
                    var answer=s.map(sub.get("answer"));StringBuilder props=new StringBuilder("\uFEFF编号,起点,终点,标签,文本\r\n");
                    try(var doc=new XWPFDocument();var bytes=new ByteArrayOutputStream()){
                        doc.createParagraph().createRun().setText(str(task,"title"));String original=str(sub,"body");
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
            entry(zip,"成绩.csv",csv.toString().getBytes(StandardCharsets.UTF_8));zip.finish();return output.toByteArray();
        }catch(IOException ex){throw error(500,"导出文件生成失败");}
    }
}
