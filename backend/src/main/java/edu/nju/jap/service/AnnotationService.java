package edu.nju.jap.service;

import edu.nju.jap.model.dto.request.AnnotationSubmit;
import edu.nju.jap.model.dto.request.GraphLayoutSave;
import edu.nju.jap.model.entity.Proposition;
import edu.nju.jap.model.po.Task;
import edu.nju.jap.service.support.AnnotationPersistenceService;
import edu.nju.jap.service.support.CurrentUserService;
import edu.nju.jap.service.support.TaskAggregateService;
import edu.nju.jap.service.support.TaskDeadlineGuard;
import edu.nju.jap.service.support.TaskDocumentResolver;
import edu.nju.jap.service.support.TaskStageSyncService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class AnnotationService {
    private final AnnotationPersistenceService annotationPersistenceService;
    private final TaskDocumentResolver taskDocumentResolver;
    private final CurrentUserService currentUserService;
    private final TaskStageSyncService taskStageSyncService;
    private final TaskAggregateService taskAggregateService;
    private final SegmentationService segmentationService;

    public AnnotationService(AnnotationPersistenceService annotationPersistenceService,
                             TaskDocumentResolver taskDocumentResolver,
                             CurrentUserService currentUserService,
                             TaskStageSyncService taskStageSyncService,
                             TaskAggregateService taskAggregateService,
                             SegmentationService segmentationService) {
        this.annotationPersistenceService = annotationPersistenceService;
        this.taskDocumentResolver = taskDocumentResolver;
        this.currentUserService = currentUserService;
        this.taskStageSyncService = taskStageSyncService;
        this.taskAggregateService = taskAggregateService;
        this.segmentationService = segmentationService;
    }

    @Transactional
    public void submit(AnnotationSubmit body, HttpServletRequest request) {
        Task task = taskAggregateService.requireTaskPo((int) body.taskId());
        TaskDeadlineGuard.requireAnnotationActive(task, "提交标注");
        long userId = currentUserService.requireCurrent(request).id;
        var td = taskDocumentResolver.requireTaskDocument((int) body.taskId(), body.dataId());
        List<Proposition> propositions = new ArrayList<>(body.propositions() == null ? List.of() : body.propositions());
        if (task.getWorkflowVersion() != null && task.getWorkflowVersion() >= 2) {
            if (!TaskStageSyncService.STAGE_ANNOTATING.equals(td.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "当前文书尚未进入正式标注阶段");
            }
            segmentationService.validateAgainstBaseline(propositions,
                    segmentationService.requireFinalBaseline((int) body.taskId(), td));
        }
        propositions.sort(Comparator.comparingInt(Proposition::startPos));
        for (int i = 0; i < propositions.size(); i++) {
            Proposition p = propositions.get(i);
            propositions.set(i, new Proposition(p.propId(), i + 1, p.startPos(), p.endPos(), p.text(), p.tag()));
        }
        annotationPersistenceService.saveAnnotation((int) body.taskId(), td.getId(), userId, propositions,
                body.relations() == null ? List.of() : body.relations(), body.isDraft(), body.graphLayout());
        if (!body.isDraft()) {
            taskStageSyncService.afterAnnotationSubmitted((int) body.taskId(), td.getId(), userId);
        }
    }

    @Transactional
    public void saveLayout(GraphLayoutSave body, HttpServletRequest request) {
        long userId = currentUserService.requireCurrent(request).id;
        var td = taskDocumentResolver.requireTaskDocument((int) body.taskId(), body.dataId());
        annotationPersistenceService.saveGraphLayout((int) body.taskId(), td.getId(), userId, body.graphLayout(),
                AnnotationPersistenceService.RECORD_ANNOTATION);
    }
}
