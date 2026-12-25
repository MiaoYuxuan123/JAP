package edu.nju.jap.service;

import edu.nju.jap.common.MapBodyUtils;
import edu.nju.jap.mapper.AnnotationMapper;
import edu.nju.jap.mapper.ArbitrationSnapshotMapper;
import edu.nju.jap.mapper.SegmentationSnapshotMapper;
import edu.nju.jap.model.dto.request.SegmentationSubmit;
import edu.nju.jap.model.entity.AnnotationResult;
import edu.nju.jap.model.entity.Proposition;
import edu.nju.jap.model.entity.TaskItem;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.SegmentationSnapshot;
import edu.nju.jap.model.po.TaskDocument;
import edu.nju.jap.service.support.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class SegmentationReviewService {
    private final TaskService taskService;
    private final TaskAggregateService taskAggregateService;
    private final TaskDocumentResolver taskDocumentResolver;
    private final CurrentUserService currentUserService;
    private final AnnotationPersistenceService persistence;
    private final AnnotationMapper annotationMapper;
    private final SegmentationSnapshotMapper snapshotMapper;
    private final ArbitrationSnapshotMapper arbitrationSnapshotMapper;
    private final TaskStageSyncService stageSyncService;
    private final MessageService messageService;

    public SegmentationReviewService(TaskService taskService, TaskAggregateService taskAggregateService,
                                     TaskDocumentResolver taskDocumentResolver, CurrentUserService currentUserService,
                                     AnnotationPersistenceService persistence, AnnotationMapper annotationMapper,
                                     SegmentationSnapshotMapper snapshotMapper,
                                     ArbitrationSnapshotMapper arbitrationSnapshotMapper,
                                     TaskStageSyncService stageSyncService,
                                     MessageService messageService) {
        this.taskService = taskService;
        this.taskAggregateService = taskAggregateService;
        this.taskDocumentResolver = taskDocumentResolver;
        this.currentUserService = currentUserService;
        this.persistence = persistence;
        this.annotationMapper = annotationMapper;
        this.snapshotMapper = snapshotMapper;
        this.arbitrationSnapshotMapper = arbitrationSnapshotMapper;
        this.stageSyncService = stageSyncService;
        this.messageService = messageService;
    }

    public Map<String, Object> review(long taskId, HttpServletRequest request) {
        TaskItem task = requireReviewer(taskId, request);
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        List<Map<String, Object>> documents = taskAggregateService.listTaskDocuments((int) taskId).stream().map(td -> {
            long dataId = taskDocumentResolver.apiDataId(td);
            List<AnnotationResult> results = task.annotatorIds.stream()
                    .map(uid -> persistence.loadSegmentation((int) taskId, td.getId(), uid, dataId))
                    .filter(r -> !r.draft && !r.propositions.isEmpty())
                    .toList();
            SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc((int) taskId, td.getId());
            AnnotationResult finalResult = snap == null ? null : persistence.loadSegmentationArbitration(
                    (int) taskId, td.getId(), snap.getArbitratorId(), dataId);
            int submitted = annotationMapper.countSubmittedByTaskDocumentAndType((int) taskId, td.getId(),
                    AnnotationMapper.RECORD_SEGMENTATION);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("document", taskDocumentResolver.toDocumentItem(td));
            result.put("segmentationResults", results);
            result.put("finalSegmentation", finalResult == null ? "" : finalResult);
            result.put("finalConfirmed", snap != null && Integer.valueOf(1).equals(snap.getFinalResult()));
            result.put("annotatorCount", annotatorCount);
            result.put("submittedAnnotatorCount", submitted);
            result.put("allAnnotatorsSubmitted", annotatorCount > 0 && submitted >= annotatorCount);
            return result;
        }).toList();
        return Map.of("task", taskService.toSummary(task), "documents", documents,
                "annotators", taskAggregateService.annotatorVos(task));
    }

    @Transactional
    public void adopt(Map<String, Object> body, HttpServletRequest request) {
        int taskId = (int) MapBodyUtils.longValue(body.get("taskId"), 0);
        requireActiveTask(taskId, "进行文本切割裁定");
        long dataId = MapBodyUtils.longValue(body.get("dataId"), 0);
        long annotatorId = MapBodyUtils.longValue(body.get("annotatorId"), 0);
        TaskItem task = requireReviewer(taskId, request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(taskId, dataId);
        long reviewerId = requireAssignedReviewer(task, td, request);
        requireNotConfirmed(task, td);
        requireAllSubmitted(task, td, "尚有标注员未提交文本切割，无法全部采纳");
        AnnotationResult source = persistence.loadSegmentation(taskId, td.getId(), annotatorId,
                taskDocumentResolver.apiDataId(td));
        if (source.propositions.isEmpty() || source.draft) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "已提交的文本切割结果不存在");
        }
        long annotationId = persistence.saveSegmentationArbitration(taskId, td.getId(), reviewerId,
                source.propositions, false);
        upsert(taskId, td.getId(), reviewerId, annotationId, annotatorId, true);
        reconcileAnnotations(taskId, td);
        stageSyncService.afterSegmentationConfirmed(taskId, td.getId());
        messageService.reviewHandled(reviewerId, taskId, td.getId());
    }

    @Transactional
    public void manual(SegmentationSubmit body, HttpServletRequest request) {
        requireActiveTask((int) body.taskId(), "进行文本切割裁定");
        TaskItem task = requireReviewer(body.taskId(), request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument((int) body.taskId(), body.dataId());
        long reviewerId = requireAssignedReviewer(task, td, request);
        requireNotConfirmed(task, td);
        requireAnySubmitted(task, td, "暂无已提交文本切割，无法部分修改");
        String content = taskDocumentResolver.toDocumentItem(td).content;
        List<Proposition> propositions = SegmentationService.normalizeAndValidate(body.propositions(), content);
        long annotationId = persistence.saveSegmentationArbitration((int) body.taskId(), td.getId(), reviewerId,
                propositions, true);
        upsert((int) body.taskId(), td.getId(), reviewerId, annotationId, null, false);
    }

    @Transactional
    public void confirm(Map<String, Object> body, HttpServletRequest request) {
        int taskId = (int) MapBodyUtils.longValue(body.get("taskId"), 0);
        requireActiveTask(taskId, "进行文本切割裁定");
        long dataId = MapBodyUtils.longValue(body.get("dataId"), 0);
        TaskItem task = requireReviewer(taskId, request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(taskId, dataId);
        long reviewerId = requireAssignedReviewer(task, td, request);
        requireNotConfirmed(task, td);
        requireAllSubmitted(task, td, "尚有标注员未提交文本切割，无法确认最终裁定");
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (snap == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "暂无文本切割裁定草稿");
        if (Integer.valueOf(1).equals(snap.getFinalResult())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割已经确认");
        }
        persistence.markSegmentationArbitrationSubmitted(taskId, td.getId(), reviewerId);
        snap.setFinalResult(1);
        snap.setArbitratedAt(LocalDateTime.now());
        snapshotMapper.update(snap);
        reconcileAnnotations(taskId, td);
        stageSyncService.afterSegmentationConfirmed(taskId, td.getId());
        messageService.reviewHandled(reviewerId, taskId, td.getId());
    }

    @Transactional
    public void revoke(Map<String, Object> body, HttpServletRequest request) {
        int taskId = (int) MapBodyUtils.longValue(body.get("taskId"), 0);
        requireActiveTask(taskId, "撤销文本切割裁定");
        long dataId = MapBodyUtils.longValue(body.get("dataId"), 0);
        TaskItem task = requireReviewer(taskId, request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(taskId, dataId);
        requireAssignedReviewer(task, td, request);
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (snap == null || !Integer.valueOf(1).equals(snap.getFinalResult())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前文书没有已确认的文本切割裁定结果");
        }
        var arbitration = arbitrationSnapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (arbitration != null && Integer.valueOf(1).equals(arbitration.getFinalResult())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "最终标注裁定已经确认，不能撤销文本切割裁定");
        }

        if (arbitration != null) {
            persistence.deleteArbitration(taskId, td.getId(), arbitration.getArbitratorId());
            arbitrationSnapshotMapper.deleteByTaskAndDoc(taskId, td.getId());
        }
        snap.setFinalResult(0);
        snap.setArbitratedAt(LocalDateTime.now());
        snapshotMapper.update(snap);
        persistence.markSegmentationArbitrationDraft(taskId, td.getId(), snap.getArbitratorId());
        String draftReason = "文本切割裁定已撤销，重新确认后请复核并再次提交。";
        persistence.markDocumentAnnotationsDraft(taskId, td.getId(), draftReason);
        stageSyncService.afterSegmentationRevoked(taskId, td.getId());

        String docTitle = taskDocumentResolver.toDocumentItem(td).title;
        int msgDataId = (int) taskDocumentResolver.apiDataId(td);
        for (long annotatorId : task.annotatorIds) {
            messageService.send(annotatorId, "ARBITRATION", "文本切割裁定已撤销",
                    "文书【" + docTitle + "】的文本切割裁定已撤销。重新确认后请复核标注并再次提交。",
                    taskId, td.getId(), msgDataId);
        }
    }

    @Transactional
    public void cancelPending(Map<String, Object> body, HttpServletRequest request) {
        int taskId = (int) MapBodyUtils.longValue(body.get("taskId"), 0);
        requireActiveTask(taskId, "进行文本切割裁定");
        long dataId = MapBodyUtils.longValue(body.get("dataId"), 0);
        TaskItem task = requireReviewer(taskId, request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(taskId, dataId);
        requireAssignedReviewer(task, td, request);
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (snap == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "暂无待确认的文本切割裁定结果");
        }
        if (Integer.valueOf(1).equals(snap.getFinalResult())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "已确认的文本切割裁定结果不可取消");
        }
        persistence.deleteSegmentationArbitration(taskId, td.getId(), snap.getArbitratorId());
        snapshotMapper.deleteByTaskAndDoc(taskId, td.getId());
    }

    @Transactional
    public void reject(Map<String, Object> body, HttpServletRequest request) {
        int taskId = (int) MapBodyUtils.longValue(body.get("taskId"), 0);
        requireActiveTask(taskId, "进行文本切割裁定");
        long dataId = MapBodyUtils.longValue(body.get("dataId"), 0);
        long annotatorId = MapBodyUtils.longValue(body.get("annotatorId"), 0);
        String reason = MapBodyUtils.text(body, "reason", "").trim();
        if (reason.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写不予采纳理由");
        }
        TaskItem task = requireReviewer(taskId, request);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(taskId, dataId);
        long reviewerId = requireAssignedReviewer(task, td, request);
        requireNotConfirmed(task, td);
        persistence.rejectSegmentation(taskId, td.getId(), annotatorId, reason);

        stageSyncService.afterSegmentationRejected(taskId, td.getId());
        messageService.reviewHandled(reviewerId, taskId, td.getId());

        String docTitle = taskDocumentResolver.toDocumentItem(td).title;
        messageService.send(annotatorId, "ARBITRATION", "文本切割不予采纳",
                "您的文本切割【" + docTitle + "】未被采纳，原因：" + reason, taskId, td.getId(),
                (int) taskDocumentResolver.apiDataId(td));
    }

    private TaskItem requireReviewer(long taskId, HttpServletRequest request) {
        TaskItem task = taskAggregateService.loadTaskItem((int) taskId);
        User user = currentUserService.requireCurrent(request);
        if (task.workflowVersion < 2) throw new ResponseStatusException(HttpStatus.CONFLICT, "旧任务不使用文本切割流程");
        if (!task.isReviewer(user.id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅任务裁定者可处理文本切割裁定");
        }
        return task;
    }

    private long requireAssignedReviewer(TaskItem task, TaskDocument td, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        if (!task.isReviewer(user.id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅任务裁定者可处理文本切割裁定");
        }
        return user.id;
    }

    private void requireActiveTask(int taskId, String action) {
        // 切割裁定发生在切割提交之后，与标注阶段共用标注截止时间
        TaskDeadlineGuard.requireAnnotationActive(taskAggregateService.requireTaskPo(taskId), action);
    }

    private void requireNotConfirmed(TaskItem task, TaskDocument td) {
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc((int) task.id, td.getId());
        if (snap != null && Integer.valueOf(1).equals(snap.getFinalResult())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割已经确认，不可再次修改");
        }
    }

    private void requireAllSubmitted(TaskItem task, TaskDocument td, String message) {
        int count = annotationMapper.countSubmittedByTaskDocumentAndType((int) task.id, td.getId(),
                AnnotationMapper.RECORD_SEGMENTATION);
        if (count < taskAggregateService.countActiveAnnotators(task)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }

    private void requireAnySubmitted(TaskItem task, TaskDocument td, String message) {
        int count = annotationMapper.countSubmittedByTaskDocumentAndType((int) task.id, td.getId(),
                AnnotationMapper.RECORD_SEGMENTATION);
        if (count <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }

    private void upsert(int taskId, int taskDocumentId, long reviewerId, long annotationId,
                        Long adoptedFrom, boolean confirmed) {
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, taskDocumentId);
        if (snap == null) {
            snap = new SegmentationSnapshot();
            snap.setTaskId(taskId);
            snap.setTaskDocumentId(taskDocumentId);
            snap.setArbitratorId(reviewerId);
            snap.setAnnotationId(annotationId);
            snap.setAdoptedFromUserId(adoptedFrom);
            snap.setFinalResult(confirmed ? 1 : 0);
            snap.setArbitratedAt(LocalDateTime.now());
            snapshotMapper.insert(snap);
        } else {
            snap.setArbitratorId(reviewerId);
            snap.setAnnotationId(annotationId);
            snap.setAdoptedFromUserId(adoptedFrom);
            snap.setFinalResult(confirmed ? 1 : 0);
            snap.setArbitratedAt(LocalDateTime.now());
            snapshotMapper.update(snap);
        }
    }

    private void reconcileAnnotations(int taskId, TaskDocument td) {
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (snap == null) return;
        long dataId = taskDocumentResolver.apiDataId(td);
        AnnotationResult baseline = persistence.loadSegmentationArbitration(taskId, td.getId(),
                snap.getArbitratorId(), dataId);
        persistence.reconcileDocumentAnnotations(taskId, td.getId(), dataId, baseline.propositions);
    }
}
