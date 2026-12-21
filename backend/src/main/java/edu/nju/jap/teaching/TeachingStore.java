package edu.nju.jap.teaching;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.nju.jap.model.entity.User;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.sql.Statement;
import java.util.*;

@Component
public class TeachingStore {
    final JdbcTemplate db; final ObjectMapper json;
    public TeachingStore(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    public static boolean admin(User u){return u!=null&&"admin".equals(u.role);}
    public static boolean teacher(User u){return admin(u)||(u!=null&&u.canCreateTask);}
    public static void requireTeacher(User u){if(!teacher(u)) throw error(403,"仅教师或管理员可操作");}
    public static void owner(User u,Object owner){if(!admin(u)&&(!teacher(u)||u.id!=num(owner))) throw error(403,"无权管理此资源");}
    public static long num(Object v){try{return Long.parseLong(String.valueOf(v));}catch(Exception ex){throw error(400,"编号无效");}}
    public static boolean yes(Object v){return Boolean.TRUE.equals(v)||"1".equals(String.valueOf(v))||"true".equals(String.valueOf(v));}
    public static String str(Map<String,Object> b,String k){return String.valueOf(b.getOrDefault(k,""));}
    public static String required(Map<String,Object> b,String k,int max){String s=str(b,k).trim();if(s.isEmpty()||s.length()>max)throw error(400,"请填写有效的"+k);return s;}
    public static ResponseStatusException error(int code,String msg){return new ResponseStatusException(HttpStatus.valueOf(code),msg);}
    static String camel(String key){StringBuilder r=new StringBuilder();boolean upper=false;for(char c:key.toLowerCase(Locale.ROOT).toCharArray()){if(c=='_'){upper=true;continue;}r.append(upper?Character.toUpperCase(c):c);upper=false;}return r.toString();}
    List<Map<String,Object>> list(String sql,Object... args){
        return db.query(sql,(rs,n)->{Map<String,Object> row=new LinkedHashMap<>();var meta=rs.getMetaData();for(int i=1;i<=meta.getColumnCount();i++)row.put(camel(meta.getColumnLabel(i)),rs.getObject(i));return row;},args);
    }
    Map<String,Object> one(String sql,Object... args){var rows=list(sql,args);if(rows.isEmpty())throw error(404,"资源不存在");return rows.get(0);}
    long insert(String sql,Object... args){
        var key=new GeneratedKeyHolder();db.update(conn->{var ps=conn.prepareStatement(sql,new String[]{"id"});for(int i=0;i<args.length;i++)ps.setObject(i+1,args[i]);return ps;},key);
        return Objects.requireNonNull(key.getKey()).longValue();
    }
    String write(Object v){try{String s=json.writeValueAsString(v);if(s.length()>2_000_000)throw error(400,"内容过大");return s;}catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw error(400,"内容格式错误");}}
    Map<String,Object> map(Object v){
        if(v instanceof Map<?,?> m)return json.convertValue(m,new TypeReference<LinkedHashMap<String,Object>>(){});
        try{return json.readValue(String.valueOf(v),new TypeReference<LinkedHashMap<String,Object>>(){});}catch(Exception ex){throw error(400,"对象格式错误");}
    }
    // 统计使用提交表中的最终成绩。满分时忽略旧报告中残留的差异项。
    List<Map<String,Object>> countedIssues(Object score, Object report) {
        if (num(score) == 100) return List.of();
        var issues = report instanceof Map<?,?> parsed ? parsed.get("issues") : map(report).get("issues");
        return TeachingGrader.rows(issues);
    }
    List<String> strings(Object v){
        try{List<String> list=v instanceof List<?>?json.convertValue(v,new TypeReference<List<String>>(){}):json.readValue(String.valueOf(v),new TypeReference<List<String>>(){});
            if(list.size()>30||list.stream().anyMatch(x->x==null||x.isBlank()||x.length()>64))throw error(400,"标签最多30个，每个1—64字");return list.stream().map(String::trim).distinct().toList();
        }catch(ResponseStatusException ex){throw ex;}catch(Exception ex){throw error(400,"标签格式错误");}
    }
}
