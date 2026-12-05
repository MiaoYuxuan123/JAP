package edu.nju.jap.service.support;

import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Member count is independent of whether a member is a proposition or relation. */
public final class RelationArityValidator {
    private RelationArityValidator() {}
    public static void validate(String type, List<?> members) {
        if (members == null || members.size() < 2)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "关系至少需要两个要素或关系成员");
        if (Set.of("S", "A", "M").contains(type == null ? "" : type.toUpperCase(java.util.Locale.ROOT)) && members.size() != 2)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "S（支持）、A（反驳）、M（匹配）关系必须恰好有两个要素或关系成员；只有 J（组合）、I（同一）允许超过两个成员");
    }
}
