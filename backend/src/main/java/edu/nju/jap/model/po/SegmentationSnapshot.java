package edu.nju.jap.model.po;

import java.time.LocalDateTime;

public class SegmentationSnapshot {
    private Long id;
    private Integer taskId;
    private Integer taskDocumentId;
    private Long arbitratorId;
    private Long annotationId;
    private Long adoptedFromUserId;
    private Integer finalResult;
    private LocalDateTime arbitratedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getTaskId() { return taskId; }
    public void setTaskId(Integer taskId) { this.taskId = taskId; }
    public Integer getTaskDocumentId() { return taskDocumentId; }
    public void setTaskDocumentId(Integer taskDocumentId) { this.taskDocumentId = taskDocumentId; }
    public Long getArbitratorId() { return arbitratorId; }
    public void setArbitratorId(Long arbitratorId) { this.arbitratorId = arbitratorId; }
    public Long getAnnotationId() { return annotationId; }
    public void setAnnotationId(Long annotationId) { this.annotationId = annotationId; }
    public Long getAdoptedFromUserId() { return adoptedFromUserId; }
    public void setAdoptedFromUserId(Long adoptedFromUserId) { this.adoptedFromUserId = adoptedFromUserId; }
    public Integer getFinalResult() { return finalResult; }
    public void setFinalResult(Integer finalResult) { this.finalResult = finalResult; }
    public LocalDateTime getArbitratedAt() { return arbitratedAt; }
    public void setArbitratedAt(LocalDateTime arbitratedAt) { this.arbitratedAt = arbitratedAt; }
}
