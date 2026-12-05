package edu.nju.jap.service.support;

import edu.nju.jap.model.entity.Relation;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RelationDuplicateValidator {
    private RelationDuplicateValidator() {
    }

    public static void validate(List<Relation> relations) {
        if (relations == null || relations.isEmpty()) return;

        Map<String, Relation> byId = new LinkedHashMap<>();
        for (Relation relation : relations) {
            if (relation != null && relation.relId() != null) byId.put(relation.relId(), relation);
        }

        Map<String, Relation> bySignature = new LinkedHashMap<>();
        for (Relation relation : relations) {
            if (relation == null) continue;
            RelationArityValidator.validate(relation.type(), members(relation));
            String signature = signature(relation, byId, new HashSet<>());
            Relation duplicate = bySignature.putIfAbsent(signature, relation);
            if (duplicate != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "相同关系已存在（" + duplicate.relId() + "：" + expression(duplicate, byId)
                                + "），请勿重复标注");
            }
        }
    }

    static String signature(Relation relation, Map<String, Relation> byId, Set<String> visiting) {
        String relationId = relation.relId() == null ? "" : relation.relId();
        if (!relationId.isBlank() && !visiting.add(relationId)) return "@" + relationId;

        List<String> memberSignatures = new ArrayList<>();
        for (String member : members(relation)) {
            Relation child = byId.get(member);
            memberSignatures.add(child == null ? member : signature(child, byId, new HashSet<>(visiting)));
        }
        String type = relation.type() == null ? "" : relation.type().toUpperCase();
        if ("J".equals(type) || "I".equals(type)) memberSignatures.sort(String.CASE_INSENSITIVE_ORDER);
        return type + "(" + String.join(",", memberSignatures) + ")";
    }

    private static List<String> members(Relation relation) {
        if (relation.members() != null && !relation.members().isEmpty()) {
            return relation.members().stream().filter(value -> value != null && !value.isBlank()).toList();
        }
        List<String> values = new ArrayList<>();
        if (relation.source() != null && !relation.source().isBlank()) values.add(relation.source());
        if (relation.target() != null && !relation.target().isBlank()) values.add(relation.target());
        return values;
    }

    private static String expression(Relation relation, Map<String, Relation> byId) {
        List<String> values = members(relation).stream()
                .map(member -> byId.containsKey(member) ? expression(byId.get(member), byId) : member)
                .toList();
        return relation.type() + "(" + String.join(",", values) + ")";
    }
}
