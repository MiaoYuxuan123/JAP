package edu.nju.jap.service.support;

import edu.nju.jap.mapper.AnnotationMapper;
import edu.nju.jap.mapper.GlobalDocumentMapper;
import edu.nju.jap.mapper.SegmentationSnapshotMapper;
import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.mapper.TaskDocumentMapper;
import edu.nju.jap.mapper.TaskMapper;
import edu.nju.jap.model.entity.TaskItem;
import edu.nju.jap.model.po.GlobalDocument;
import edu.nju.jap.model.po.SegmentationSnapshot;
import edu.nju.jap.model.po.Task;
import edu.nju.jap.model.po.TaskDocument;
import edu.nju.jap.service.MessageService;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 根据标注/裁定进度同步任务与文书阶段（标注中 → 待裁定 → 可导出）。
 * 每条文书独立判断：全员提交后可进入「待裁定」；裁定确认后该文书「可导出」。
 */
@Component
public class TaskStageSyncService {
    public static final String STAGE_ANNOTATING = "标注中";
    public static final String STAGE_SEGMENTING = "要素切分中";
    public static final String STAGE_SEGMENTATION_REVIEW = "切分待裁定";
    public static final String STAGE_ARBITRATION = "待裁定";
    public static final String STAGE_EXPORTABLE = "可导出";

    private final AnnotationMapper annotationMapper;
    private final TaskDocumentMapper taskDocumentMapper;
    private final TaskMapper taskMapper;
    private final SysUserMapper sysUserMapper;
    private final TaskAggregateService taskAggregateService;
    private final MessageService messageService;
    private final GlobalDocumentMapper globalDocumentMapper;
    private final SegmentationSnapshotMapper segmentationSnapshotMapper;

    public TaskStageSyncService(AnnotationMapper annotationMapper, TaskDocumentMapper taskDocumentMapper,
                                  TaskMapper taskMapper, SysUserMapper sysUserMapper,
                                  TaskAggregateService taskAggregateService,
                                  MessageService messageService, GlobalDocumentMapper globalDocumentMapper,
                                  SegmentationSnapshotMapper segmentationSnapshotMapper) {
        this.annotationMapper = annotationMapper;
        this.taskDocumentMapper = taskDocumentMapper;
        this.taskMapper = taskMapper;
        this.sysUserMapper = sysUserMapper;
        this.taskAggregateService = taskAggregateService;
        this.messageService = messageService;
        this.globalDocumentMapper = globalDocumentMapper;
        this.segmentationSnapshotMapper = segmentationSnapshotMapper;
    }

    /**
     * 标注提交（非草稿）后：逐条文书检查是否全员已提交，满足则该文书进入「待裁定」并同步任务阶段。
     */
    public void afterAnnotationSubmitted(int taskId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) {
            return;
        }

        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);
        for (TaskDocument doc : docs) {
            if (STAGE_EXPORTABLE.equals(doc.getStatus()) || STAGE_ARBITRATION.equals(doc.getStatus())) {
                continue;
            }
            if (annotationMapper.countSubmittedByTaskDocument(taskId, doc.getId()) >= annotatorCount) {
                taskDocumentMapper.updateStatus(doc.getId(), STAGE_ARBITRATION);
                String docTitle = resolveDocTitle(doc);
                int msgDataId = resolveDataId(doc);
                notifyReviewers(task, 0, "SUBMISSION", "请进行裁定",
                        "文书【" + docTitle + "】已全员提交，请进行裁定", taskId, doc.getId(), msgDataId);
                messageService.send(task.creatorId, "SUBMISSION", "待裁定",
                        "文书【" + docTitle + "】已全员提交，状态变更为待裁定", taskId, doc.getId(), msgDataId);
            }
        }
        syncTaskStatus(taskId);
    }

    public void afterAnnotationSubmitted(int taskId, int taskDocumentId, long submitterId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) {
            return;
        }
        TaskDocument doc = taskDocumentMapper.selectById(taskDocumentId);
        if (doc == null) {
            return;
        }
        int submitted = annotationMapper.countSubmittedByTaskDocument(taskId, taskDocumentId);
        String docTitle = resolveDocTitle(doc);
        int msgDataId = resolveDataId(doc);
        if (submitted >= annotatorCount) {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_ARBITRATION);
            notifyReviewers(task, submitterId, "SUBMISSION", "请进行裁定",
                    "文书【" + docTitle + "】已全员提交，请进行裁定", taskId, taskDocumentId, msgDataId);
            if (task.creatorId > 0 && !task.isReviewer(task.creatorId)) {
                messageService.send(task.creatorId, "SUBMISSION", "待裁定",
                        "文书【" + docTitle + "】已全员提交，状态变更为待裁定", taskId, taskDocumentId,
                        msgDataId);
            }
        } else {
            notifyReviewers(task, submitterId, "SUBMISSION", "收到新的标注提交",
                    "文书【" + docTitle + "】收到新的标注提交", taskId, taskDocumentId, msgDataId);
        }
        syncTaskStatus(taskId);
    }

    /** 新流程要素切分提交后，只要有已提交结果，就开放切分裁定；全员提交后才允许最终确认。 */
    public void afterSegmentationSubmitted(int taskId, int taskDocumentId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        if (task.workflowVersion < 2) return;
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) return;
        TaskDocument doc = taskDocumentMapper.selectById(taskDocumentId);
        int submitted = annotationMapper.countSubmittedByTaskDocumentAndType(taskId, taskDocumentId,
                AnnotationMapper.RECORD_SEGMENTATION);
        if (doc != null && STAGE_SEGMENTING.equals(doc.getStatus())
                && submitted > 0) {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_SEGMENTATION_REVIEW);
            String title = submitted >= annotatorCount ? "文本切割已全员提交" : "收到文本切割提交";
            String content = submitted >= annotatorCount
                    ? "文书【" + resolveDocTitle(doc) + "】文本切割已全员提交，请进行裁定"
                    : "文书【" + resolveDocTitle(doc) + "】收到文本切割提交，可进行裁定";
            notifyReviewers(task, 0, "SUBMISSION", title, content, taskId, taskDocumentId,
                    resolveDataId(doc));
        }
        syncTaskStatus(taskId);
    }

    public void afterSegmentationSubmitted(int taskId, int taskDocumentId, long submitterId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        if (task.workflowVersion < 2) return;
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) return;
        TaskDocument doc = taskDocumentMapper.selectById(taskDocumentId);
        if (doc == null) return;
        int submitted = annotationMapper.countSubmittedByTaskDocumentAndType(taskId, taskDocumentId,
                AnnotationMapper.RECORD_SEGMENTATION);
        String docTitle = resolveDocTitle(doc);
        int msgDataId = resolveDataId(doc);
        if (STAGE_SEGMENTING.equals(doc.getStatus()) && submitted > 0) {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_SEGMENTATION_REVIEW);
        }
        String title = submitted >= annotatorCount ? "文本切割已全员提交" : "收到文本切割提交";
        String content = submitted >= annotatorCount
                ? "文书【" + docTitle + "】文本切割已全员提交，请进行裁定"
                : "文书【" + docTitle + "】收到文本切割提交，可进行裁定";
        notifyReviewers(task, submitterId, "SUBMISSION", title, content, taskId, taskDocumentId, msgDataId);
        syncTaskStatus(taskId);
    }

    /** 切分裁定确认后开放正式标签与关系标注。 */
    public void afterSegmentationConfirmed(int taskId, int taskDocumentId) {
        taskDocumentMapper.updateStatus(taskDocumentId, STAGE_ANNOTATING);
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        TaskDocument doc = taskDocumentMapper.selectById(taskDocumentId);
        if (doc != null) {
            for (long annotatorId : task.annotatorIds) {
                messageService.send(annotatorId, "ARBITRATION", "文本切割已统一",
                        "文书【" + resolveDocTitle(doc) + "】可开始标签和关系标注", taskId, taskDocumentId,
                        resolveDataId(doc));
            }
        }
        syncTaskStatus(taskId);
    }

    /** 配置修改移除标注员后：剩余全员已提交切分的文书进入切分待裁定。 */
    public void afterAnnotatorsRemoved(int taskId, int remainingAnnotatorCount) {
        Task task = taskMapper.selectById(taskId);
        if (task == null || task.getWorkflowVersion() == null || task.getWorkflowVersion() < 2) {
            return;
        }
        if (remainingAnnotatorCount <= 0) {
            return;
        }
        TaskItem taskItem = taskAggregateService.loadTaskItem(taskId);
        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);
        for (TaskDocument doc : docs) {
            if (!STAGE_SEGMENTING.equals(doc.getStatus())) {
                continue;
            }
            if (annotationMapper.countSubmittedByTaskDocumentAndType(taskId, doc.getId(),
                    AnnotationMapper.RECORD_SEGMENTATION) >= remainingAnnotatorCount) {
                taskDocumentMapper.updateStatus(doc.getId(), STAGE_SEGMENTATION_REVIEW);
                notifyReviewers(taskItem, 0, "SUBMISSION", "文本切割已全员提交",
                        "文书【" + resolveDocTitle(doc) + "】文本切割已全员提交，请进行裁定", taskId, doc.getId(),
                        resolveDataId(doc));
            }
        }
        syncTaskStatus(taskId);
    }

    /** 配置修改新增标注员后：未最终确认切分裁定的文书退回要素切分中。 */
    public void afterAnnotatorsAdded(int taskId) {
        Task task = taskMapper.selectById(taskId);
        if (task == null || task.getWorkflowVersion() == null || task.getWorkflowVersion() < 2) {
            return;
        }
        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);
        for (TaskDocument doc : docs) {
            if (!STAGE_SEGMENTATION_REVIEW.equals(doc.getStatus())) {
                continue;
            }
            SegmentationSnapshot snap = segmentationSnapshotMapper.selectByTaskAndDoc(taskId, doc.getId());
            if (snap != null && Integer.valueOf(1).equals(snap.getFinalResult())) {
                continue;
            }
            taskDocumentMapper.updateStatus(doc.getId(), STAGE_SEGMENTING);
        }
        syncTaskStatus(taskId);
    }

    /** 切分裁定不予采纳后：若仍有已提交结果则继续待裁定，否则退回要素切分阶段。 */
    public void afterSegmentationRejected(int taskId, int taskDocumentId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        if (task.workflowVersion < 2) return;
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) return;
        int submitted = annotationMapper.countSubmittedByTaskDocumentAndType(taskId, taskDocumentId,
                AnnotationMapper.RECORD_SEGMENTATION);
        if (submitted > 0) {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_SEGMENTATION_REVIEW);
        } else {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_SEGMENTING);
        }
        syncTaskStatus(taskId);
    }

    /** 已确认的切割裁定撤销后，文书回到切割待裁定阶段。 */
    public void afterSegmentationRevoked(int taskId, int taskDocumentId) {
        taskDocumentMapper.updateStatus(taskDocumentId, STAGE_SEGMENTATION_REVIEW);
        syncTaskStatus(taskId);
    }

    /** 账号恢复后同步任务状态：排除该用户，按其余活跃标注员判断 */ 
    public void syncTasksExcludingUser(int taskId, long excludedUserId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        int annotatorCount = (int) task.annotatorIds.stream()
                .filter(id -> id != excludedUserId)
                .filter(id -> {
                    edu.nju.jap.model.po.SysUser u = sysUserMapper.selectById(id);
                    return u != null && (u.getIsDeleted() == null || u.getIsDeleted() != 1);
                })
                .count();
        if (annotatorCount <= 0) return;

        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);
        for (TaskDocument doc : docs) {
            if (STAGE_EXPORTABLE.equals(doc.getStatus()) || STAGE_ARBITRATION.equals(doc.getStatus())) continue;
            if (annotationMapper.countSubmittedByTaskDocument(taskId, doc.getId()) >= annotatorCount) {
                taskDocumentMapper.updateStatus(doc.getId(), STAGE_ARBITRATION);
            }
        }
        syncTaskStatus(taskId);
    }

    /** 裁定确认后调用：更新该文书为可导出，并按全部文书进度同步任务阶段。 */
    public void afterArbitrationConfirmed(int taskId, int taskDocumentId) {
        taskDocumentMapper.updateStatus(taskDocumentId, STAGE_EXPORTABLE);
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        TaskDocument doc = taskDocumentMapper.selectById(taskDocumentId);
        if (doc != null) {
            String docTitle = resolveDocTitle(doc);
            int msgDataId = resolveDataId(doc);
            for (long annotatorId : task.annotatorIds) {
                messageService.send(annotatorId, "COMPLETION", "文书裁定完成",
                        "文书【" + docTitle + "】已完成裁定", taskId, taskDocumentId, msgDataId);
            }
        }
        syncTaskStatus(taskId);
        // 全部文书导出后任务完成提醒
        Task po = taskMapper.selectById(taskId);
        if (po != null && STAGE_EXPORTABLE.equals(po.getStatus())) {
            String taskTitle = po.getTitle() != null ? po.getTitle() : "任务#" + taskId;
            messageService.send(task.creatorId, "COMPLETION", "任务完成",
                    "任务【" + taskTitle + "】所有文书裁定已完成，可导出结果", taskId, null, null);
        }
    }

    /**
     * 裁定不予采纳后：若该文书尚未全员重新提交，则回退为「标注中」并同步任务阶段。
     */
    public void afterAnnotationRejected(int taskId, int taskDocumentId) {
        TaskItem task = taskAggregateService.loadTaskItem(taskId);
        int annotatorCount = taskAggregateService.countActiveAnnotators(task);
        if (annotatorCount <= 0) {
            return;
        }
        if (annotationMapper.countSubmittedByTaskDocument(taskId, taskDocumentId) < annotatorCount) {
            taskDocumentMapper.updateStatus(taskDocumentId, STAGE_ANNOTATING);
        }
        syncTaskStatus(taskId);
    }

    public void syncTaskStatus(int taskId) {
        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);
        if (docs.isEmpty()) {
            return;
        }
        Task task = taskMapper.selectById(taskId);
        if (task != null && task.getWorkflowVersion() != null && task.getWorkflowVersion() >= 2) {
            if (docs.stream().allMatch(doc -> STAGE_EXPORTABLE.equals(doc.getStatus()))) {
                taskMapper.updateStatus(taskId, STAGE_EXPORTABLE);
            } else if (docs.stream().anyMatch(doc -> STAGE_SEGMENTATION_REVIEW.equals(doc.getStatus()))) {
                taskMapper.updateStatus(taskId, STAGE_SEGMENTATION_REVIEW);
            } else if (docs.stream().anyMatch(doc -> STAGE_ARBITRATION.equals(doc.getStatus()))) {
                taskMapper.updateStatus(taskId, STAGE_ARBITRATION);
            } else if (docs.stream().anyMatch(doc -> STAGE_SEGMENTING.equals(doc.getStatus()))) {
                taskMapper.updateStatus(taskId, STAGE_SEGMENTING);
            } else {
                taskMapper.updateStatus(taskId, STAGE_ANNOTATING);
            }
        } else if (docs.stream().allMatch(doc -> STAGE_EXPORTABLE.equals(doc.getStatus()))) {
            taskMapper.updateStatus(taskId, STAGE_EXPORTABLE);
        } else if (docs.stream().anyMatch(doc -> STAGE_ARBITRATION.equals(doc.getStatus())
                || STAGE_EXPORTABLE.equals(doc.getStatus()))) {
            taskMapper.updateStatus(taskId, STAGE_ARBITRATION);
        } else {
            taskMapper.updateStatus(taskId, STAGE_ANNOTATING);
        }
    }

    private String resolveDocTitle(TaskDocument td) {
        if (td.getGlobalDocId() != null) {
            GlobalDocument gd = globalDocumentMapper.selectById(td.getGlobalDocId());
            if (gd != null && gd.getTitle() != null && !gd.getTitle().isBlank()) return gd.getTitle();
        }
        return td.getFileName() != null ? td.getFileName() : "文书#" + td.getId();
    }

    private int resolveDataId(TaskDocument td) {
        if (td.getGlobalDocId() != null) {
            return td.getGlobalDocId().intValue();
        }
        return td.getId();
    }

    private void notifyReviewers(TaskItem task, long excludedUserId, String type, String title, String content,
                                 int taskId, Integer taskDocumentId, Integer dataId) {
        List<Long> reviewerIds = task.reviewerIds == null || task.reviewerIds.isEmpty()
                ? List.of(task.reviewerId) : task.reviewerIds;
        for (Long reviewerId : reviewerIds) {
            if (reviewerId != null && reviewerId > 0 && reviewerId != excludedUserId) {
                messageService.send(reviewerId, type, title, content, taskId, taskDocumentId, dataId);
            }
        }
    }

}
