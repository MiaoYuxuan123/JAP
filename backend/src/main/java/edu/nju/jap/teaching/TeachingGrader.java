package edu.nju.jap.teaching;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

/** Scores only against the immutable, server-owned assignment snapshot. */
public final class TeachingGrader {
    private TeachingGrader() {}
    public static final List<String> TAGS=List.of("SF","GF","SM","GM","GM-L","GM-I","GM-C","GM-U","GM-M","GM-O");
    public static final Set<String> MODES=Set.of("SEGMENTATION","LABEL","RELATION","FULL_GRAPH");
    public static final List<String> RELATIONS=List.of("S","A","J","M","I");
    @SuppressWarnings("unchecked")
    public static List<Map<String,Object>> rows(Object value) {
        if(value==null) return List.of();
        if(!(value instanceof List<?> list) || list.size()>1000) throw bad("作答项目须为列表，且不超过1000项");
        List<Map<String,Object>> out=new ArrayList<>();
        for(Object v:list) { if(!(v instanceof Map<?,?>)) throw bad("作答项目格式错误"); out.add((Map<String,Object>)v); }
        return out;
    }
    public static String text(Map<String,Object> m,String key) {return String.valueOf(m.getOrDefault(key,""));}
    public static int position(Object n) {
        if(!(n instanceof Number num) || num.doubleValue()!=num.intValue()) throw bad("文本位置必须为整数");
        return num.intValue();
    }
    static Map<String,Map<String,Object>> index(List<Map<String,Object>> list,String field) {
        Map<String,Map<String,Object>> result=new LinkedHashMap<>();
        for(var item:list) {String id=text(item,field); if(!id.matches("[A-Za-z][A-Za-z0-9_-]{0,63}") || result.put(id,item)!=null) throw bad("题目或节点编号重复／无效");}
        return result;
    }
    static List<String> rawMembers(Map<String,Object> rel) {
        Object value=rel.get("members");
        if(!(value instanceof List<?> list) || list.size()<2 || list.size()>100) throw bad("关系至少需要两个节点");
        List<String> out=list.stream().map(String::valueOf).toList();
        if(new HashSet<>(out).size()!=out.size()) throw bad("关系中不能重复引用同一节点");
        return out;
    }
    static List<String> members(Map<String,Object> rel) {
        List<String> out=rawMembers(rel);
        edu.nju.jap.service.support.RelationArityValidator.validate(text(rel,"type"),out);
        return out;
    }
    public static void validateStandard(String body,Map<String,Object> standard) {
        var props=rows(standard.get("propositions")); var rels=rows(standard.get("relations"));
        var pi=index(props,"propId"); var ri=index(rels,"relId");
        for(var p:props) {
            int s=position(p.get("startPos")),e=position(p.get("endPos"));
            if(s<0 || e<=s || e>body.length() || !TAGS.contains(text(p,"tag"))) throw bad("标准命题位置或标签无效");
            p.put("text",body.substring(s,e));
        }
        validateGraph(pi,ri);
    }
    static void validateGraph(Map<String,Map<String,Object>> props,Map<String,Map<String,Object>> rels) {
        for(String id:rels.keySet()) if(props.containsKey(id)) throw bad("命题与关系不能使用相同编号");
        for(var r:rels.values()) {
            if(!RELATIONS.contains(text(r,"type"))) throw bad("关系类型无效");
            for(String m:members(r)) if(!props.containsKey(m) && !rels.containsKey(m)) throw bad("关系引用了不存在的节点");
        }
        Map<String,String> alias=new HashMap<>(); props.keySet().forEach(p->alias.put(p,p));
        for(String id:rels.keySet()) signature(id,rels,alias,new HashSet<>());
    }
    static String signature(String id,Map<String,Map<String,Object>> rels,Map<String,String> alias,Set<String> path) {
        return signature(id,rels,alias,path,new HashMap<>());
    }
    static String signature(String id,Map<String,Map<String,Object>> rels,Map<String,String> alias,Set<String> path,Map<String,String> memo) {
        if(alias.containsKey(id)) return "P:"+alias.get(id);
        if(memo.containsKey(id))return memo.get(id);
        var r=rels.get(id); if(r==null) return "unmatched:"+id;
        if(!path.add(id) || path.size()>100) throw bad("关系存在循环或嵌套超过100层");
        List<String> args=new ArrayList<>();
        for(String m:members(r)) args.add(signature(m,rels,alias,path,memo));
        path.remove(id);
        String type=text(r,"type"); if("J".equals(type)||"I".equals(type)) Collections.sort(args);
        try {
            String digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest((type+"("+String.join(",",args)+")").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            memo.put(id,digest);return digest;
        } catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    static void issue(List<Map<String,Object>> issues,String key,String type,String prompt,Object actual,Object expected,String reason) {
        issues.add(Map.of("key",key,"type",type,"prompt",prompt,"studentAnswer",actual,"expectedAnswer",expected,"reason",reason));
    }
    public static Map<String,Object> grade(String mode,String body,Map<String,Object> standard,Map<String,Object> answer) {
        if(!MODES.contains(mode)) throw bad("训练类型无效");
        var gold=rows(standard.get("propositions")); var goldRels=rows(standard.get("relations"));
        var stu=rows(answer.get("propositions")); var sr=rows(answer.get("relations"));
        var gi=index(gold,"propId"); var gr=index(goldRels,"relId");
        var si=index(stu,"propId"); var sri=index(sr,"relId");
        List<Map<String,Object>> issues=new ArrayList<>();
        Map<String,String> alias=new HashMap<>(); Set<String> matched=new HashSet<>();
        int labels=0;
        boolean fixed="LABEL".equals(mode)||"RELATION".equals(mode);
        if(fixed) {
            for(var p:stu) if(!gi.containsKey(text(p,"propId"))) throw bad("提交包含本任务之外的题目");
            gi.keySet().forEach(id->alias.put(id,id));
        } else {
            for(var p:stu) {
                int start=position(p.get("startPos")),end=position(p.get("endPos"));
                if(start<0 || end<=start || end>body.length()) throw bad("切割位置超出原文");
                double best=0; String bestId=null;
                for(var g:gold) {
                    String id=text(g,"propId"); if(matched.contains(id)) continue;
                    int gs=position(g.get("startPos")),ge=position(g.get("endPos"));
                    int intersection=Math.max(0,Math.min(end,ge)-Math.max(start,gs));
                    double overlap=intersection/(double)(end-start+ge-gs-intersection);
                    if(overlap>best) {best=overlap; bestId=id;}
                }
                if(best>=0.8) {matched.add(bestId);alias.put(text(p,"propId"),bestId);}
                else issue(issues,"SEG-EXTRA-"+text(p,"propId"),"切割",body.substring(start,end),body.substring(start,end),"无对应标准片段","切割边界与标准不匹配，或重复切割");
            }
        }
        for(var g:gold) {
            String id=text(g,"propId"),prompt=text(g,"text");
            if(!fixed&&!matched.contains(id)) issue(issues,"SEG-"+id,"切割",prompt,"遗漏",prompt,"缺少该标准语义片段");
            var p=fixed?si.get(id):stu.stream().filter(x->id.equals(alias.get(text(x,"propId")))).findFirst().orElse(null);
            if(p!=null&&text(g,"tag").equals(text(p,"tag"))) labels++;
            else if(!"SEGMENTATION".equals(mode)&&!"RELATION".equals(mode)) issue(issues,"LABEL-"+id,"标签",prompt,p==null?"未作答":text(p,"tag"),text(g,"tag"),"根据该片段在论证中的作用判断命题性质");
        }
        int correctRel=0;
        if("RELATION".equals(mode)) {
            for(var r:sr) if(!gr.containsKey(text(r,"relId"))) throw bad("提交包含本任务之外的关系题");
            for(var g:goldRels) {
                var r=sri.get(text(g,"relId"));
                String stuType=r==null?"":text(r,"type").trim();
                boolean answeredRel=!stuType.isBlank();
                List<String> gMembers=members(g);
                List<String> rMembers=r==null?List.of():rawMembers(r);
                boolean sameType=answeredRel && text(g,"type").equals(stuType);
                boolean sameMembers=sameType && (("J".equals(text(g,"type"))||"I".equals(text(g,"type")))
                    ? new HashSet<>(gMembers).equals(new HashSet<>(rMembers)) : gMembers.equals(rMembers));
                if(sameType && sameMembers) correctRel++;
                else issue(issues,"REL-"+text(g,"relId"),"关系",String.join(" → ",gMembers),!answeredRel?"未作答":stuType+rMembers,text(g,"type")+gMembers,"检查关系类型、论证方向及成员顺序");
            }
        } else if("FULL_GRAPH".equals(mode)) {
            validateGraph(si,sri);
            Map<String,String> goldAlias=new HashMap<>();gi.keySet().forEach(id->goldAlias.put(id,id));
            Map<String,String> signatures=new LinkedHashMap<>();
            gr.keySet().forEach(id->signatures.put(id,signature(id,gr,goldAlias,new HashSet<>())));
            Set<String> used=new HashSet<>();
            for(var r:sr) {
                String sig=signature(text(r,"relId"),sri,alias,new HashSet<>());
                String match=signatures.keySet().stream().filter(id->!used.contains(id)&&signatures.get(id).equals(sig)).findFirst().orElse(null);
                if(match!=null){used.add(match);correctRel++;}
                else issue(issues,"REL-EXTRA-"+text(r,"relId"),"图示",text(r,"relId"),text(r,"type")+members(r),"标准图谱中的论证关系","检查节点匹配、关系类型与方向");
            }
            for(String id:gr.keySet()) if(!used.contains(id)) issue(issues,"REL-"+id,"图示",id,"遗漏",text(gr.get(id),"type")+members(gr.get(id)),"缺少该论证关系");
        }
        int segment=gold.isEmpty()?0:(int)Math.round(200.0*matched.size()/Math.max(1,gold.size()+stu.size()));
        int label=gold.isEmpty()?0:(int)Math.round(100.0*labels/gold.size());
        boolean noGoldRelations=goldRels.isEmpty();
        boolean fullGraphNoRel="FULL_GRAPH".equals(mode)&&noGoldRelations;
        int relation=noGoldRelations?(fullGraphNoRel&&sr.isEmpty()?100:0):(int)Math.round(100.0*correctRel/Math.max(goldRels.size(),sr.size()));
        int total=switch(mode){
            case "SEGMENTATION"->segment;
            case "LABEL"->label;
            case "RELATION"->relation;
            default->fullGraphNoRel&&sr.isEmpty()
                ?(int)Math.round(segment*.5+label*.5)
                :(int)Math.round(segment*.3+label*.3+relation*.4);
        };
        String rule=fullGraphNoRel&&sr.isEmpty()
            ?"本案例无标准关系，按切割50% / 标签50%计分"
            :"切割30% / 标签30% / 关系图示40%；单项按该项评分";
        return Map.of("segmentScore",segment,"labelScore",label,"relationScore",relation,"totalScore",total,"issues",issues,"rule",rule);
    }
    static ResponseStatusException bad(String reason){return new ResponseStatusException(HttpStatus.BAD_REQUEST,reason);}
}
