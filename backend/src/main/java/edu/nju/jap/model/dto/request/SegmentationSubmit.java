package edu.nju.jap.model.dto.request;

import edu.nju.jap.model.entity.Proposition;
import java.util.List;

public record SegmentationSubmit(long taskId, long dataId, List<Proposition> propositions, boolean isDraft) {
}
