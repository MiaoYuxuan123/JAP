package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.stream.Collectors;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingSearch {
    final TeachingMaterialService materials;
    public TeachingSearch(TeachingMaterialService materials){this.materials=materials;}
    public List<Map<String,Object>> corpus(User u){
        List<Map<String,Object>> out=new ArrayList<>();
        for(var item:materials.list(u))if(!yes(item.get("archived"))){
            var m=materials.detail(u,num(item.get("id")));
            Object stdObj=m.remove("standard");
            Map<?,?> std=stdObj instanceof Map<?,?> map?map:Map.of();
            int propCount=TeachingGrader.rows(std.get("propositions")).size();
            int relCount=TeachingGrader.rows(std.get("relations")).size();
            m.put("propCount",propCount);
            m.put("relCount",relCount);
            m.put("hasStandard",propCount>0);
            out.add(m);
        }return out;
    }
    static Map<String,Double> terms(String value){
        String text=value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        Map<String,Double> result=new HashMap<>();
        if(text.length()==1)result.put(text,1.0);
        for(int i=0;i<text.length()-1;i++)result.merge(text.substring(i,i+2),1.0,Double::sum);return result;
    }
    static Map<String,Double> vector(String text,Map<String,Double> idf){var v=terms(text);v.replaceAll((k,x)->(1+Math.log(x))*idf.getOrDefault(k,1.0));return v;}
    static double cosine(Map<String,Double> a,Map<String,Double> b){double aa=0,bb=0,dot=0;for(var e:a.entrySet()){aa+=e.getValue()*e.getValue();dot+=e.getValue()*b.getOrDefault(e.getKey(),0.0);}for(double v:b.values())bb+=v*v;return aa==0||bb==0?0:dot/Math.sqrt(aa*bb);}
    static String document(Map<String,Object> m){return str(m,"title")+" "+str(m,"caseNo")+" "+m.get("tags")+" "+str(m,"body");}
    Map<String,Double> idf(List<Map<String,Object>> docs){Map<String,Double> df=new HashMap<>();for(var d:docs)terms(document(d)).keySet().forEach(k->df.merge(k,1.0,Double::sum));df.replaceAll((k,v)->Math.log((docs.size()+1.0)/(v+1))+1);return df;}
    static Map<String,Object> source(Map<String,Object> m){var row=new LinkedHashMap<String,Object>();row.put("id",m.get("id"));row.put("title",m.get("title"));row.put("tags",m.get("tags"));row.put("caseNo",Objects.toString(m.get("caseNo"),""));row.put("seedCode",Objects.toString(m.get("seedCode"),""));row.put("canEdit",m.get("canEdit"));row.put("published",m.get("published"));row.put("propCount",m.getOrDefault("propCount",0));row.put("relCount",m.getOrDefault("relCount",0));row.put("hasStandard",m.getOrDefault("hasStandard",false));row.put("snippet",str(m,"body").substring(0,Math.min(240,str(m,"body").length())));row.put("url","/learning/cases/"+m.get("id"));return row;}
    public List<Map<String,Object>> search(User u,String query,String tag){
        return search(u,query,tag,false);
    }
    public List<Map<String,Object>> related(User u,String query){return search(u,query,"",true);}
    private List<Map<String,Object>> search(User u,String query,String tag,boolean fuzzy){
        if(query.length()>2000||tag.length()>64)throw error(400,"搜索内容过长");
        var docs=corpus(u);var idf=idf(docs);var q=vector(query,idf);List<Map<String,Object>> out=new ArrayList<>();
        for(var m:docs){if(!tag.isBlank()&&!((List<?>)m.get("tags")).contains(tag))continue;
            String full=document(m);double score=cosine(q,vector(full,idf));boolean exact=full.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
            if(!query.isBlank()&&!exact&&(!fuzzy||score<=0))continue;
            var r=source(m);r.put("score",query.isBlank()?0:Math.min(1,score+(exact?.2:0)));out.add(r);
        }
        out.sort(Comparator.<Map<String,Object>>comparingDouble(m->-((Number)m.get("score")).doubleValue()).thenComparingLong(m->num(m.get("id"))));return out;
    }
    public Map<String,Object> graph(User u){
        var docs=corpus(u);var idf=idf(docs);Map<Long,Map<String,Double>> vectors=new HashMap<>();for(var d:docs)vectors.put(num(d.get("id")),vector(document(d),idf));
        List<Map<String,Object>> edges=new ArrayList<>();
        for(var a:docs){long aid=num(a.get("id"));List<Map<String,Object>> candidates=new ArrayList<>();
            for(var b:docs){long bid=num(b.get("id"));if(aid==bid)continue;
                Set<String> shared=new TreeSet<>(((List<?>)a.get("tags")).stream().map(String::valueOf).toList());shared.retainAll((List<?>)b.get("tags"));
                Set<String> union=new HashSet<>(((List<?>)a.get("tags")).stream().map(String::valueOf).toList());union.addAll(((List<?>)b.get("tags")).stream().map(String::valueOf).toList());
                double score=.8*cosine(vectors.get(aid),vectors.get(bid))+.2*(union.isEmpty()?0:shared.size()/(double)union.size());
                if(score>0){var row=new LinkedHashMap<String,Object>();row.put("source",aid);row.put("target",bid);row.put("score",score);row.put("sharedTags",shared);
                    var common=vectors.get(aid).keySet().stream().filter(vectors.get(bid)::containsKey).sorted(Comparator.<String>comparingDouble(k->-vectors.get(aid).get(k)*vectors.get(bid).get(k)).thenComparing(k->k)).limit(5).collect(Collectors.toList());row.put("keywords",common);candidates.add(row);}
            }
            candidates.sort(Comparator.<Map<String,Object>>comparingDouble(m->-((Number)m.get("score")).doubleValue()).thenComparingLong(m->num(m.get("target"))));edges.addAll(candidates.stream().limit(5).toList());
        }
        return Map.of("nodes",docs.stream().map(TeachingSearch::source).toList(),"edges",edges,"method","中文二元词项 TF-IDF 余弦相似度80% + 标签重合度20%；每篇取前5篇");
    }
}
