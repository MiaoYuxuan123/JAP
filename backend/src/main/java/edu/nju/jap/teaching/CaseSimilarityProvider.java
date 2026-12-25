package edu.nju.jap.teaching;

import java.util.List;
import java.util.Set;

/** Returns candidate ids in descending order of relevance. */
@FunctionalInterface
public interface CaseSimilarityProvider {
    List<Long> findSimilar(long focusId, Set<Long> visibleIds, int limit);
}
