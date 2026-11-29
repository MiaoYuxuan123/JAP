package edu.nju.jap.service;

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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class SegmentationService {
    private final TaskAggregateService taskAggregateService;
    private final TaskDocumentResolver taskDocumentResolver;
    private final CurrentUserService currentUserService;
    private final AnnotationPersistenceService persistence;
    private final SegmentationSnapshotMapper snapshotMapper;
    private final TaskStageSyncService stageSyncService;

    public SegmentationService(TaskAggregateService taskAggregateService, TaskDocumentResolver taskDocumentResolver,
                               CurrentUserService currentUserService, AnnotationPersistenceService persistence,
                               SegmentationSnapshotMapper snapshotMapper, TaskStageSyncService stageSyncService) {
        this.taskAggregateService = taskAggregateService;
        this.taskDocumentResolver = taskDocumentResolver;
        this.currentUserService = currentUserService;
        this.persistence = persistence;
        this.snapshotMapper = snapshotMapper;
        this.stageSyncService = stageSyncService;
    }

    public Map<String, Object> item(long taskId, long dataId, HttpServletRequest request) {
        TaskItem task = requireNewWorkflow(taskId);
        User user = currentUserService.requireCurrent(request);
        requireAnnotator(task, user.id);
        TaskDocument td = taskDocumentResolver.requireTaskDocument((int) taskId, dataId);
        long apiDataId = taskDocumentResolver.apiDataId(td);
        AnnotationResult mine = persistence.loadSegmentation((int) taskId, td.getId(), user.id, apiDataId);
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc((int) taskId, td.getId());
        AnnotationResult baseline = snap == null ? empty(taskId, apiDataId, user.id)
                : persistence.loadSegmentationArbitration((int) taskId, td.getId(), snap.getArbitratorId(), apiDataId);
        return Map.of("task", taskAggregateService.toSummary(task),
                "document", taskDocumentResolver.toDocumentItem(td), "segmentation", mine,
                "finalSegmentation", baseline, "status", td.getStatus());
    }

    @Transactional
    public void submit(SegmentationSubmit body, HttpServletRequest request) {
        TaskItem task = requireNewWorkflow(body.taskId());
        TaskDeadlineGuard.requireSegmentationActive(taskAggregateService.requireTaskPo((int) body.taskId()), "提交文本切割");
        User user = currentUserService.requireCurrent(request);
        requireAnnotator(task, user.id);
        TaskDocument td = taskDocumentResolver.requireTaskDocument((int) body.taskId(), body.dataId());
        if (!TaskStageSyncService.STAGE_SEGMENTING.equals(td.getStatus())
                && !TaskStageSyncService.STAGE_SEGMENTATION_REVIEW.equals(td.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割阶段已结束");
        }
        AnnotationResult existing = persistence.loadSegmentation((int) body.taskId(), td.getId(), user.id,
                taskDocumentResolver.apiDataId(td));
        if (!existing.draft) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割已经提交，不可再次修改");
        }
        String content = taskDocumentResolver.toDocumentItem(td).content;
        List<Proposition> normalized = normalizeAndValidate(body.propositions(), content);
        persistence.saveSegmentation((int) body.taskId(), td.getId(), user.id, normalized, body.isDraft());
        if (!body.isDraft()) stageSyncService.afterSegmentationSubmitted((int) body.taskId(), td.getId(), user.id);
    }

    public List<Proposition> requireFinalBaseline(int taskId, TaskDocument td) {
        SegmentationSnapshot snap = snapshotMapper.selectByTaskAndDoc(taskId, td.getId());
        if (snap == null || snap.getFinalResult() == null || snap.getFinalResult() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割尚未完成裁定");
        }
        return persistence.loadSegmentationArbitration(taskId, td.getId(), snap.getArbitratorId(),
                taskDocumentResolver.apiDataId(td)).propositions;
    }

    public void validateAgainstBaseline(List<Proposition> submitted, List<Proposition> baseline) {
        List<Proposition> values = submitted == null ? List.of() : submitted;
        if (values.size() != baseline.size()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割已锁定，不允许增加或删除要素");
        }
        for (int i = 0; i < baseline.size(); i++) {
            Proposition actual = values.get(i);
            Proposition expected = baseline.get(i);
            if (!expected.propId().equals(actual.propId()) || expected.startPos() != actual.startPos()
                    || expected.endPos() != actual.endPos() || !expected.text().equals(actual.text())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "文本切割已锁定，不允许修改要素范围或内容");
            }
        }
    }

    public static List<Proposition> normalizeAndValidate(List<Proposition> input, String content) {
        List<Proposition> values = new ArrayList<>(input == null ? List.of() : input);
        values.sort(Comparator.comparingInt(Proposition::startPos));
        int previousEnd = -1;
        List<Proposition> normalized = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Proposition p = values.get(i);
            int start = p.startPos();
            int end = p.endPos();
            if (start < 0 || end <= start || end > content.length()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "要素范围超出原文");
            }
            while (start < end && isLineBreak(content.charAt(start))) start += 1;
            while (end > start && isLineBreak(content.charAt(end - 1))) end -= 1;
            if (end <= start) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "要素不能只包含换行");
            }
            if (start < previousEnd) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "要素范围不可重叠");
            }
            String selected = content.substring(start, end);
            String submittedText = trimBoundaryLineBreaks(p.text());
            if (!selected.equals(submittedText)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "要素内容与原文范围不一致");
            }
            normalized.add(new Proposition("P" + (i + 1), i + 1, start, end, selected, ""));
            previousEnd = end;
        }
        return normalized;
    }

    private static boolean isLineBreak(char value) {
        return value == '\n' || value == '\r';
    }

    private static String trimBoundaryLineBreaks(String value) {
        if (value == null) return "";
        int start = 0;
        int end = value.length();
        while (start < end && isLineBreak(value.charAt(start))) start += 1;
        while (end > start && isLineBreak(value.charAt(end - 1))) end -= 1;
        return value.substring(start, end);
    }

    private TaskItem requireNewWorkflow(long taskId) {
        TaskItem task = taskAggregateService.loadTaskItem((int) taskId);
        if (task.workflowVersion < 2) throw new ResponseStatusException(HttpStatus.CONFLICT, "旧任务不使用文本切割流程");
        return task;
    }

    private static void requireAnnotator(TaskItem task, long userId) {
        if (!task.annotatorIds.contains(userId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅任务标注员可提交文本切割");
    }

    private static AnnotationResult empty(long taskId, long dataId, long userId) {
        return new AnnotationResult(taskId, dataId, userId, List.of(), List.of(), true, null);
    }
}
