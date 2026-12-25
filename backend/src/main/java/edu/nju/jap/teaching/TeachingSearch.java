package edu.nju.jap.teaching;

import edu.nju.jap.model.entity.User;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import static edu.nju.jap.teaching.TeachingStore.*;

@Service
public class TeachingSearch {
    private static final Pattern STATUTE_PATTERN = Pattern.compile(
            "《[^《》\\s]{2,26}》(?:第[一二三四五六七八九十百千零〇0-9]+条(?:第[一二三四五六七八九十0-9]+款)?)?");
    private static final Pattern LAW_NAME_PATTERN = Pattern.compile("《[^《》\\s]{2,26}》");
    private static final Pattern CJK_CLAUSE_PATTERN = Pattern.compile("[\\u4e00-\\u9fff]{2,}");

    /** 裁判文书常见程序性套话，避免字面共现把无关案例硬连在一起 */
    private static final List<String> BOILERPLATE_PHRASES = List.of(
            "综上所述", "本院认为", "本院经审理", "经审理查明", "审理查明", "本院查明",
            "被上诉人", "上诉人", "原审原告", "原审被告", "原审法院", "一审法院", "二审法院",
            "民事判决书", "民事裁定书", "示范案例", "本案中", "本案系", "一审", "二审", "再审",
            "原告", "被告", "第三人", "本院", "法院", "认为", "应当", "可以", "根据", "依据", "依照",
            "规定", "上述", "前述", "如下", "因此", "综上", "据此", "对此", "关于", "其中", "之间",
            "以及", "或者", "但是", "如果", "已经", "没有", "不能", "进行", "具有", "属于", "相关",
            "有关", "诉称", "辩称", "予以支持", "不予支持", "予以", "不予", "主张", "请求", "判决",
            "裁定", "查明", "认定", "提交", "提供", "证明", "事实", "理由", "当事人", "双方", "一方", "对方"
    );

    private static final List<String> L1_ORDER = List.of("GM", "SF", "GF", "SM");
    private static final List<String> REL_ORDER = List.of("S", "J", "M", "A", "I");
    private static final List<String> DISTINCTIVE_RELS = List.of("A", "M", "J", "I", "S");

    final TeachingMaterialService materials;
    private final CaseSimilarityProvider provider;
    public TeachingSearch(TeachingMaterialService materials){this(materials,null);}

    @org.springframework.beans.factory.annotation.Autowired
    public TeachingSearch(TeachingMaterialService materials, @org.springframework.lang.Nullable CaseSimilarityProvider provider) {
        this.materials = materials;
        this.provider = provider;
    }
    public List<Map<String,Object>> corpus(User u){
        return materials.list(u,true);
    }

    static Map<String,Double> terms(String value){
        String text=value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
        Map<String,Double> result=new HashMap<>();
        if(text.length()==1)result.put(text,1.0);
        for(int i=0;i<text.length()-1;i++)result.merge(text.substring(i,i+2),1.0,Double::sum);
        return result;
    }

    static String stripBoilerplate(String value) {
        if (value == null || value.isBlank()) return "";
        String cleaned = value;
        for (String phrase : BOILERPLATE_PHRASES) {
            cleaned = cleaned.replace(phrase, " ");
        }
        return cleaned;
    }

    static Map<String, Double> cleanTerms(String value) {
        String cleaned = stripBoilerplate(value);
        Map<String, Double> result = new HashMap<>();
        Matcher matcher = CJK_CLAUSE_PATTERN.matcher(cleaned);
        while (matcher.find()) {
            String segment = matcher.group();
            for (int i = 0; i < segment.length() - 1; i++) {
                result.merge(segment.substring(i, i + 2), 1.0, Double::sum);
            }
        }
        return result;
    }

    static Map<String,Double> vector(String text,Map<String,Double> idf){
        var v=terms(text);
        v.replaceAll((k,x)->(1+Math.log(x))*idf.getOrDefault(k,1.0));
        return v;
    }

    static Map<String,Double> cleanVector(String text, Map<String,Double> idf) {
        var v = cleanTerms(text);
        v.replaceAll((k, x) -> (1 + Math.log(x)) * idf.getOrDefault(k, 1.0));
        return v;
    }

    static double cosine(Map<String,Double> a,Map<String,Double> b){
        double aa=0,bb=0,dot=0;
        for(var e:a.entrySet()){aa+=e.getValue()*e.getValue();dot+=e.getValue()*b.getOrDefault(e.getKey(),0.0);}
        for(double v:b.values())bb+=v*v;
        return aa==0||bb==0?0:dot/Math.sqrt(aa*bb);
    }

    static String document(Map<String,Object> m){return str(m,"title")+" "+str(m,"caseNo")+" "+m.get("tags")+" "+str(m,"body");}

    static String cleanDocument(Map<String, Object> m) {
        String title = str(m, "title");
        @SuppressWarnings("unchecked")
        List<Object> tagList = m.get("tags") instanceof List<?> list ? (List<Object>) list : List.of();
        String tags = tagList.stream().map(String::valueOf).collect(Collectors.joining(" "));
        return title + " " + title + " " + tags + " " + tags + " " + str(m, "body");
    }

    Map<String,Double> idf(List<Map<String,Object>> docs){
        Map<String,Double> df=new HashMap<>();
        for(var d:docs)terms(document(d)).keySet().forEach(k->df.merge(k,1.0,Double::sum));
        df.replaceAll((k,v)->Math.log((docs.size()+1.0)/(v+1))+1);
        return df;
    }

    Map<String,Double> cleanIdf(List<Map<String,Object>> docs){
        Map<String,Double> df=new HashMap<>();
        for(var d:docs) cleanTerms(cleanDocument(d)).keySet().forEach(k->df.merge(k,1.0,Double::sum));
        df.replaceAll((k,v)->Math.log((docs.size()+1.0)/(v+1))+1);
        return df;
    }

    static String normalizeL1Tag(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        if (t.isEmpty()) return "";
        if (t.startsWith("GM") || t.contains("规范") && !t.contains("个别")) return "GM";
        if ("SF".equals(t) || t.contains("个别事实")) return "SF";
        if ("GF".equals(t) || t.contains("一般事实")) return "GF";
        if ("SM".equals(t) || t.contains("个别规范") || t.contains("裁判结论")) return "SM";
        return "";
    }

    static String trimExcerpt(String text, int maxLen) {
        String s = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "…";
    }

    static List<String> extractStatutes(String text) {
        if (text == null || text.isBlank()) return List.of();
        LinkedHashSet<String> found = new LinkedHashSet<>();
        Matcher matcher = STATUTE_PATTERN.matcher(text);
        while (matcher.find() && found.size() < 6) {
            found.add(matcher.group());
        }
        return new ArrayList<>(found);
    }

    static Set<String> extractLawNames(List<String> statutes) {
        Set<String> names = new LinkedHashSet<>();
        for (String s : statutes) {
            Matcher m = LAW_NAME_PATTERN.matcher(s);
            if (m.find()) names.add(m.group());
        }
        return names;
    }

    static Map<String, Object> buildReasoningProfile(Map<String, Object> m) {
        Map<String, Integer> tagCounts = new LinkedHashMap<>();
        for (String key : L1_ORDER) tagCounts.put(key, 0);
        Map<String, Integer> relCounts = new LinkedHashMap<>();
        for (String key : REL_ORDER) relCounts.put(key, 0);

        List<String> keyNorms = new ArrayList<>();
        List<String> keyConclusions = new ArrayList<>();
        StringBuilder statuteSource = new StringBuilder(str(m, "body"));

        Object stdObj = m.get("standard");
        if (stdObj instanceof Map<?, ?> std) {
            for (var p : TeachingGrader.rows(std.get("propositions"))) {
                String l1 = normalizeL1Tag(str(p, "tag"));
                if (tagCounts.containsKey(l1)) {
                    tagCounts.merge(l1, 1, Integer::sum);
                }
                String text = str(p, "text");
                if ("GM".equals(l1)) {
                    if (!text.isBlank()) {
                        statuteSource.append(' ').append(text);
                        if (keyNorms.size() < 2) keyNorms.add(trimExcerpt(text, 44));
                    }
                } else if ("SM".equals(l1) && !text.isBlank() && keyConclusions.size() < 2) {
                    keyConclusions.add(trimExcerpt(text, 44));
                }
            }
            for (var r : TeachingGrader.rows(std.get("relations"))) {
                String type = str(r, "type").toUpperCase(Locale.ROOT);
                if (relCounts.containsKey(type)) {
                    relCounts.merge(type, 1, Integer::sum);
                }
            }
        }

        List<String> statutes = extractStatutes(statuteSource.toString());
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("tagCounts", tagCounts);
        profile.put("relCounts", relCounts);
        profile.put("statutes", statutes);
        profile.put("keyNorms", keyNorms);
        profile.put("keyConclusions", keyConclusions);
        return profile;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Double> structureVector(Map<String, Object> profile) {
        Map<String, Integer> tagCounts = (Map<String, Integer>) profile.get("tagCounts");
        Map<String, Integer> relCounts = (Map<String, Integer>) profile.get("relCounts");
        int propTotal = tagCounts.values().stream().mapToInt(Integer::intValue).sum();
        int relTotal = relCounts.values().stream().mapToInt(Integer::intValue).sum();
        if (propTotal == 0 && relTotal == 0) return Map.of();

        Map<String, Double> vec = new LinkedHashMap<>();
        if (propTotal > 0) {
            for (String k : L1_ORDER) {
                double ratio = tagCounts.getOrDefault(k, 0) / (double) propTotal;
                if (ratio > 0) vec.put("P:" + k, ratio);
            }
        }
        if (relTotal > 0) {
            for (String k : REL_ORDER) {
                double ratio = relCounts.getOrDefault(k, 0) / (double) relTotal;
                // 给反驳(A)、涵摄(M)、组合(J)、同一(I)适度区分度权重
                double weight = "S".equals(k) ? 0.9 : 1.35;
                if (ratio > 0) vec.put("R:" + k, ratio * weight);
            }
        }
        return vec;
    }

    /** 将高权重相邻二元词项合并回完整法学短语，避免展示“本院、认为、应当”式碎词 */
    static List<String> extractReadableKeywords(String textA, String textB, Map<String, Double> vecA, Map<String, Double> vecB) {
        List<String> commonBigrams = vecA.keySet().stream()
                .filter(vecB::containsKey)
                .sorted(Comparator.<String>comparingDouble(k -> -vecA.get(k) * vecB.get(k)).thenComparing(k -> k))
                .limit(14)
                .toList();
        if (commonBigrams.isEmpty()) return List.of();

        String cleanA = stripBoilerplate(textA);
        String cleanB = stripBoilerplate(textB);
        LinkedHashSet<String> phrases = new LinkedHashSet<>();

        for (String bg : commonBigrams) {
            if (phrases.size() >= 4) break;
            if (phrases.stream().anyMatch(p -> p.contains(bg))) continue;
            String expanded = expandSharedPhrase(bg, cleanA, cleanB);
            if (expanded.length() >= 2 && phrases.stream().noneMatch(p -> p.contains(expanded))) {
                phrases.removeIf(expanded::contains);
                phrases.add(expanded);
            }
        }
        return new ArrayList<>(phrases);
    }

    private static String expandSharedPhrase(String seed, String textA, String textB) {
        int idx = textA.indexOf(seed);
        if (idx < 0) return seed;
        int start = idx;
        int end = idx + seed.length();
        // 向右/向左尝试延伸成在两篇文书都出现的 2-6 字法学词组
        while (end < textA.length() && end - start < 6) {
            char next = textA.charAt(end);
            if (!isCjk(next)) break;
            String candidate = textA.substring(start, end + 1);
            if (textB.contains(candidate)) end++;
            else break;
        }
        while (start > 0 && end - start < 6) {
            char prev = textA.charAt(start - 1);
            if (!isCjk(prev)) break;
            String candidate = textA.substring(start - 1, end);
            if (textB.contains(candidate)) start--;
            else break;
        }
        return textA.substring(start, end);
    }

    private static boolean isCjk(char ch) {
        return ch >= '\u4e00' && ch <= '\u9fff';
    }

    static Map<String,Object> source(Map<String,Object> m){
        var row=new LinkedHashMap<String,Object>();
        row.put("id",m.get("id"));
        row.put("title",m.get("title"));
        row.put("tags",m.get("tags"));
        row.put("caseNo",Objects.toString(m.get("caseNo"),""));
        row.put("seedCode",Objects.toString(m.get("seedCode"),""));
        row.put("canEdit",m.get("canEdit"));
        row.put("studied",m.get("studied"));
        row.put("published",m.get("published"));
        row.put("propCount",m.getOrDefault("propCount",0));
        row.put("relCount",m.getOrDefault("relCount",0));
        row.put("hasStandard",m.getOrDefault("hasStandard",false));
        String body = str(m, "body");
        row.put("snippet",body.substring(0,Math.min(240,body.length())));
        row.put("url","/learning/cases/"+m.get("id"));
        return row;
    }

    public List<Map<String,Object>> search(User u,String query,String tag){
        return search(u,query,tag,false);
    }
    public List<Map<String,Object>> related(User u,String query){return search(u,query,"",true);}
    private List<Map<String,Object>> search(User u,String query,String tag,boolean fuzzy){
        if(query.length()>2000||tag.length()>64)throw error(400,"搜索内容过长");
        var docs=corpus(u);
        boolean blank=query.isBlank();
        var idf=blank?Map.<String,Double>of():idf(docs);
        var q=vector(query,idf);List<Map<String,Object>> out=new ArrayList<>();
        for(var m:docs){if(!tag.isBlank()&&!((List<?>)m.get("tags")).contains(tag))continue;
            String full=blank?"":document(m);
            boolean exact=blank||full.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
            if (!exact && !fuzzy) continue;
            double score=blank?0:cosine(q,vector(full,idf));
            if(!query.isBlank()&&!exact&&(!fuzzy||score<=0))continue;
            var r=source(m);r.put("score",query.isBlank()?0:Math.min(1,score+(exact?.2:0)));out.add(r);
        }
        out.sort(Comparator.<Map<String,Object>>comparingDouble(m->-((Number)m.get("score")).doubleValue()).thenComparingLong(m->num(m.get("id"))));return out;
    }

    public Map<String,Object> graph(User u){
        return graph(u, null, 5);
    }

    @SuppressWarnings("unchecked")
    public Map<String,Object> graph(User u, Long focus, int limit){
        var docs=corpus(u);
        if (focus != null && docs.stream().noneMatch(d -> num(d.get("id")) == focus)) {
            throw error(404, "案例不存在或不可访问");
        }
        var idf=cleanIdf(docs);
        Map<Long, Map<String, Double>> textVectors = new HashMap<>();
        Map<Long, String> cleanBodies = new HashMap<>();
        Map<Long, Map<String, Object>> profiles = new HashMap<>();
        Map<Long, Map<String, Double>> structVectors = new HashMap<>();
        List<Map<String, Object>> nodeList = new ArrayList<>();

        for (var d : docs) {
            long id = num(d.get("id"));
            String cleanDoc = cleanDocument(d);
            cleanBodies.put(id, cleanDoc);
            textVectors.put(id, cleanVector(cleanDoc, idf));
            Map<String, Object> profile = buildReasoningProfile(d);
            profiles.put(id, profile);
            structVectors.put(id, structureVector(profile));

            Map<String, Object> node = source(d);
            node.putAll(profile);
            nodeList.add(node);
        }

        List<Map<String,Object>> edges=new ArrayList<>();
        for(var a:docs){
            long aid=num(a.get("id"));
            if (focus != null && aid != focus) continue;
            var profA = profiles.get(aid);
            var structA = structVectors.get(aid);
            List<String> statutesA = (List<String>) profA.get("statutes");
            Set<String> lawsA = extractLawNames(statutesA);
            Map<String, Integer> relsA = (Map<String, Integer>) profA.get("relCounts");

            List<Map<String,Object>> candidates=new ArrayList<>();
            for(var b:docs){
                long bid=num(b.get("id"));
                if(aid==bid) continue;
                var profB = profiles.get(bid);
                var structB = structVectors.get(bid);
                List<String> statutesB = (List<String>) profB.get("statutes");
                Set<String> lawsB = extractLawNames(statutesB);
                Map<String, Integer> relsB = (Map<String, Integer>) profB.get("relCounts");

                Set<String> sharedTags = new TreeSet<>(((List<?>)a.get("tags")).stream().map(String::valueOf).toList());
                sharedTags.retainAll((List<?>)b.get("tags"));
                Set<String> unionTags = new HashSet<>(((List<?>)a.get("tags")).stream().map(String::valueOf).toList());
                unionTags.addAll(((List<?>)b.get("tags")).stream().map(String::valueOf).toList());
                double tagScore = unionTags.isEmpty() ? 0 : sharedTags.size() / (double) unionTags.size();

                Set<String> sharedStatutes = new LinkedHashSet<>(statutesA);
                sharedStatutes.retainAll(statutesB);
                if (sharedStatutes.isEmpty()) {
                    Set<String> sharedLaws = new LinkedHashSet<>(lawsA);
                    sharedLaws.retainAll(lawsB);
                    sharedStatutes.addAll(sharedLaws);
                }

                double rawCosine = cosine(textVectors.get(aid), textVectors.get(bid));
                double statuteBoost = sharedStatutes.isEmpty() ? 0 : Math.min(0.18, 0.09 * sharedStatutes.size());
                double semanticScore = Math.min(1.0, rawCosine + statuteBoost);

                boolean bothStructured = !structA.isEmpty() && !structB.isEmpty();
                double structureScore = bothStructured ? cosine(structA, structB) : 0.0;

                double score = bothStructured
                        ? (0.50 * semanticScore + 0.25 * tagScore + 0.25 * structureScore)
                        : (0.72 * semanticScore + 0.28 * tagScore);

                if ((focus == null || provider == null) && score <= 0.02 && semanticScore <= 0.02 && structureScore <= 0.02) continue;

                List<String> sharedRelTypes = DISTINCTIVE_RELS.stream()
                        .filter(rt -> relsA.getOrDefault(rt, 0) > 0 && relsB.getOrDefault(rt, 0) > 0)
                        .toList();

                List<String> keywords = extractReadableKeywords(
                        cleanBodies.get(aid), cleanBodies.get(bid),
                        textVectors.get(aid), textVectors.get(bid));

                List<String> reasons = new ArrayList<>();
                if (!sharedTags.isEmpty()) {
                    reasons.add("同属「" + String.join("、", sharedTags.stream().limit(2).toList()) + "」");
                }
                if (!sharedStatutes.isEmpty()) {
                    reasons.add("共引" + String.join("、", sharedStatutes.stream().limit(2).toList()));
                }
                if (reasons.isEmpty() && !keywords.isEmpty()) {
                    reasons.add("共涉「" + String.join("、", keywords.stream().limit(2).toList()) + "」");
                } else if (reasons.isEmpty() && structureScore >= 0.72) {
                    reasons.add("说理结构相近");
                }

                var row = new LinkedHashMap<String, Object>();
                row.put("source", aid);
                row.put("target", bid);
                row.put("score", round3(score));
                row.put("semanticScore", round3(semanticScore));
                row.put("tagScore", round3(tagScore));
                row.put("structureScore", round3(structureScore));
                row.put("sharedTags", new ArrayList<>(sharedTags));
                row.put("sharedStatutes", new ArrayList<>(sharedStatutes));
                row.put("sharedRelTypes", sharedRelTypes);
                row.put("keywords", keywords);
                row.put("reasons", reasons);
                candidates.add(row);
            }

            if (focus != null) return focusedGraph(focus, limit, nodeList, candidates);

            // 合并综合 / 案情法源 / 论证结构三个视角下的高相关候选，保证切换视角时都能精准聚焦
            LinkedHashMap<Long, Map<String, Object>> selectedByTarget = new LinkedHashMap<>();
            candidates.stream()
                    .sorted(Comparator.<Map<String, Object>>comparingDouble(m -> -((Number) m.get("score")).doubleValue())
                            .thenComparingLong(m -> num(m.get("target"))))
                    .limit(6)
                    .forEach(m -> selectedByTarget.putIfAbsent(num(m.get("target")), m));
            candidates.stream()
                    .filter(m -> ((Number) m.get("semanticScore")).doubleValue() >= 0.08)
                    .sorted(Comparator.<Map<String, Object>>comparingDouble(m -> -((Number) m.get("semanticScore")).doubleValue())
                            .thenComparingLong(m -> num(m.get("target"))))
                    .limit(4)
                    .forEach(m -> selectedByTarget.putIfAbsent(num(m.get("target")), m));
            candidates.stream()
                    .filter(m -> ((Number) m.get("structureScore")).doubleValue() >= 0.35)
                    .sorted(Comparator.<Map<String, Object>>comparingDouble(m -> -((Number) m.get("structureScore")).doubleValue())
                            .thenComparingLong(m -> num(m.get("target"))))
                    .limit(4)
                    .forEach(m -> selectedByTarget.putIfAbsent(num(m.get("target")), m));

            edges.addAll(selectedByTarget.values().stream().limit(8).toList());
        }

        return Map.of(
                "nodes", nodeList,
                "edges", edges,
                "method", "案情法源语义 50% + 争点标签 25% + 论证结构 25%（支持按视角切换）"
        );
    }

    private Map<String,Object> focusedGraph(long focus, int limit, List<Map<String,Object>> nodes,
                                            List<Map<String,Object>> candidates) {
        Map<Long,Map<String,Object>> visible = new LinkedHashMap<>(), byTarget = new HashMap<>();
        nodes.forEach(node -> visible.put(num(node.get("id")), node));
        candidates.forEach(edge -> byTarget.put(num(edge.get("target")), edge));
        int count = Math.min(Math.max(1, limit), visible.size() - 1);
        // Use this request's scored edges directly so neither document data nor permissions are cached.
        CaseSimilarityProvider ranking = provider != null ? provider : (id, ids, size) -> candidates.stream()
                .filter(edge -> ((Number) edge.get("score")).doubleValue() > 0.02)
                .sorted(Comparator.<Map<String,Object>>comparingDouble(edge -> -((Number) edge.get("score")).doubleValue())
                        .thenComparingLong(edge -> num(edge.get("target"))))
                .map(edge -> num(edge.get("target"))).limit(size).toList();
        var neighbors = ranking.findSimilar(focus, Set.copyOf(visible.keySet()), Math.min(count + 1, visible.size() - 1))
                .stream().filter(id -> id != null && id != focus && visible.containsKey(id) && byTarget.containsKey(id))
                .distinct().limit(count + 1L).toList();
        var selected = neighbors.stream().limit(count).toList();
        var result = new ArrayList<Map<String,Object>>();
        result.add(visible.get(focus));
        selected.forEach(id -> result.add(visible.get(id)));
        return Map.of("nodes", result, "edges", selected.stream().map(byTarget::get).toList(),
                "hasMore", neighbors.size() > count);
    }

    private static double round3(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }
}
