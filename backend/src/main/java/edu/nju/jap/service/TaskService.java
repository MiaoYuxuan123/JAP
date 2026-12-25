package edu.nju.jap.service;

import edu.nju.jap.common.MapBodyUtils;
import edu.nju.jap.mapper.GlobalDocumentMapper;
import edu.nju.jap.mapper.AnnotationMapper;
import edu.nju.jap.mapper.TaskDocumentMapper;
import edu.nju.jap.mapper.TaskMapper;
import edu.nju.jap.mapper.TaskMemberMapper;
import edu.nju.jap.model.dto.response.TaskDetail;
import edu.nju.jap.model.dto.response.TaskSummary;
import edu.nju.jap.model.entity.AnnotationResult;
import edu.nju.jap.model.entity.ArbitrationResult;
import edu.nju.jap.model.entity.TaskItem;
import edu.nju.jap.model.entity.GuideConfig;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.Task;
import edu.nju.jap.model.po.TaskDocument;
import edu.nju.jap.model.po.TaskMember;
import edu.nju.jap.service.support.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class TaskService {
    private final TaskMapper taskMapper;
    private final TaskMemberMapper taskMemberMapper;
    private final TaskDocumentMapper taskDocumentMapper;
    private final GlobalDocumentMapper globalDocumentMapper;
    private final TaskAggregateService taskAggregateService;
    private final TaskDocumentResolver taskDocumentResolver;
    private final CurrentUserService currentUserService;
    private final AnnotationPersistenceService annotationPersistenceService;
    private final TaskDocumentFactory taskDocumentFactory;
    private final edu.nju.jap.mapper.ArbitrationSnapshotMapper arbitrationSnapshotMapper;
    private final AnnotationMapper annotationMapper;
    private final TaskDocumentStorage taskDocumentStorage;
    private final MessageService messageService;
    private final edu.nju.jap.mapper.SegmentationSnapshotMapper segmentationSnapshotMapper;
    private final TaskStageSyncService taskStageSyncService;

    public TaskService(TaskMapper taskMapper, TaskMemberMapper taskMemberMapper, TaskDocumentMapper taskDocumentMapper,
                       GlobalDocumentMapper globalDocumentMapper, TaskAggregateService taskAggregateService,
                       TaskDocumentResolver taskDocumentResolver, CurrentUserService currentUserService,
                       AnnotationPersistenceService annotationPersistenceService,
                       TaskDocumentFactory taskDocumentFactory,
                       edu.nju.jap.mapper.ArbitrationSnapshotMapper arbitrationSnapshotMapper,
                       AnnotationMapper annotationMapper, TaskDocumentStorage taskDocumentStorage,
                       MessageService messageService,
                       edu.nju.jap.mapper.SegmentationSnapshotMapper segmentationSnapshotMapper,
                       TaskStageSyncService taskStageSyncService) {
        this.taskMapper = taskMapper;
        this.taskMemberMapper = taskMemberMapper;
        this.taskDocumentMapper = taskDocumentMapper;
        this.globalDocumentMapper = globalDocumentMapper;
        this.taskAggregateService = taskAggregateService;
        this.taskDocumentResolver = taskDocumentResolver;
        this.currentUserService = currentUserService;
        this.annotationPersistenceService = annotationPersistenceService;
        this.taskDocumentFactory = taskDocumentFactory;
        this.arbitrationSnapshotMapper = arbitrationSnapshotMapper;
        this.annotationMapper = annotationMapper;
        this.taskDocumentStorage = taskDocumentStorage;
        this.messageService = messageService;
        this.segmentationSnapshotMapper = segmentationSnapshotMapper;
        this.taskStageSyncService = taskStageSyncService;
    }

    public record HomeTask(int taskId, String taskName, String status, LocalDateTime deadline) {}

    public List<HomeTask> homeSummary(HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        return taskMapper.homeSummary(user.id, user.canCreateTask || "admin".equals(user.role)).stream()
                .map(task -> new HomeTask(task.getId(), task.getTitle(), task.getStatus(), task.getDeadline()))
                .toList();
    }

    public Map<String, Object> list(String status, String keyword, int page, int pageSize, String sort,
                                    HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        int safePage = Math.max(page, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), 50);
        boolean ascending = "createdAsc".equals(sort);
        boolean admin = "admin".equalsIgnoreCase(user.role);
        int total = taskMapper.countPage(user.id, admin, status, keyword);
        List<Task> tasks = taskMapper.selectPage(user.id, admin, status, keyword, ascending,
                (safePage - 1) * safePageSize, safePageSize);
        return pageResult(total, safePage, safePageSize, taskAggregateService.listOverviews(tasks, user.id));
    }

    public Map<String, Object> list(String status, String keyword, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        List<Task> tasks = "admin".equalsIgnoreCase(user.role)
                ? taskMapper.selectAll(status, keyword)
                : taskMapper.selectByCreatorId(user.id, status, keyword);
        List<TaskSummary> list = tasks.stream()
                .map(t -> taskAggregateService.toSummary(taskAggregateService.loadTaskItem(t.getId())))
                .toList();
        return Map.of("total", list.size(), "list", list);
    }

    public Map<String, Object> myTasks(String keyword, int page, int pageSize, String sort,
                                       HttpServletRequest request) {
        long userId = currentUserService.requireCurrent(request).id;
        int safePage = Math.max(page, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), 50);
        boolean ascending = "createdAsc".equals(sort);
        int total = taskMapper.countByUser(userId, keyword);
        List<Task> tasks = taskMapper.selectByUserPage(userId, keyword, ascending,
                (safePage - 1) * safePageSize, safePageSize);
        return pageResult(total, safePage, safePageSize, taskAggregateService.listOverviews(tasks, userId));
    }

    public Map<String, Object> myTasks(HttpServletRequest request) {
        long userId = currentUserService.requireCurrent(request).id;
        List<TaskSummary> list = taskMapper.selectByUserId(userId).stream()
                .map(t -> taskAggregateService.toSummary(taskAggregateService.loadTaskItem(t.getId())))
                .toList();
        return Map.of("total", list.size(), "list", list);
    }

    private Map<String, Object> pageResult(int total, int page, int pageSize, Map<String, Object> batch) {
        return Map.of("total", total, "page", page, "pageSize", pageSize,
                "hasMore", (long) page * pageSize < total,
                "list", batch.get("list"), "overviews", batch.get("overviews"));
    }

    @Transactional
    public long create(Map<String, Object> body, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        List<Map<String, Object>> documents = MapBodyUtils.mapList(body.get("documents"));
        if (documents.isEmpty()) {
            documents = legacyGlobalDocuments(MapBodyUtils.longList(body.get("documentIds")));
        }
        if (documents.isEmpty()) {
            documents = legacyGlobalDocuments(List.of(101L));
        }
        List<Long> annotators = MapBodyUtils.longList(body.get("annotatorIds"));
        if (annotators.isEmpty()) {
            annotators = List.of(3L, 4L);
        }
        List<Long> reviewerIds = resolveReviewerIds(body);
        int configId = (int) MapBodyUtils.longValue(body.get("configId"), 1);

        String segDeadlineStr = MapBodyUtils.text(body, "segmentationDeadline", "").trim();
        String annotDeadlineStr = MapBodyUtils.text(body, "deadline", "").trim();
        int segReminderHours = (int) MapBodyUtils.longValue(body.get("segReminderHours"), 24);
        int annotReminderHours = (int) MapBodyUtils.longValue(body.get("annotReminderHours"), 24);
        if (segReminderHours < 1) segReminderHours = 24;
        if (annotReminderHours < 1) annotReminderHours = 24;
        Task task = new Task();
        task.setTitle(MapBodyUtils.text(body, "taskName", "新建标注任务"));
        task.setDescription(MapBodyUtils.text(body, "description", "课程演示任务"));
        task.setStatus("要素切分中");
        task.setWorkflowVersion(2);
        task.setCreatorId(user.id);
        task.setGuideVersionId(configId);
        if (!segDeadlineStr.isEmpty()) {
            task.setSegmentationDeadline(LocalDateTime.parse(segDeadlineStr));
        }
        if (!annotDeadlineStr.isEmpty()) {
            task.setDeadline(LocalDateTime.parse(annotDeadlineStr));
        }
        validateDeadlineOrder(task.getSegmentationDeadline(), task.getDeadline());
        task.setSegReminderHoursBefore(segReminderHours);
        task.setAnnotReminderHoursBefore(annotReminderHours);
        taskMapper.insert(task);

        for (Long uid : annotators) {
            TaskMember m = new TaskMember();
            m.setTaskId(task.getId());
            m.setUserId(uid);
            m.setRoleInTask("标注员");
            taskMemberMapper.insert(m);
            messageService.send(uid, "TASK", "新任务",
                    "您被分配了新的标注任务：" + task.getTitle(),
                    task.getId(), null, null);
        }
        for (Long reviewerId : reviewerIds) {
            TaskMember reviewer = new TaskMember();
            reviewer.setTaskId(task.getId());
            reviewer.setUserId(reviewerId);
            reviewer.setRoleInTask("裁定者");
            taskMemberMapper.insert(reviewer);
            messageService.send(reviewerId, "TASK", "新任务",
                    "您被分配为任务「" + task.getTitle() + "」的裁定者",
                    task.getId(), null, null);
        }

        checkImmediateDeadlineReminder(task);

        List<TaskDocument> createdDocs = new java.util.ArrayList<>();
        List<Long> documentArbitratorIds = MapBodyUtils.longList(body.get("documentArbitratorIds"));
        for (int index = 0; index < documents.size(); index++) {
            Map<String, Object> spec = documents.get(index);
            assertDocumentNotDuplicate(createdDocs, spec);
            TaskDocument td = taskDocumentFactory.buildForCreate(task.getId(), spec, user.id);
            td.setStatus("要素切分中");
            td.setArbitratorId(resolveDocumentArbitrator(reviewerIds, documentArbitratorIds, index));
            taskDocumentMapper.insert(td);
            createdDocs.add(td);
        }
        return task.getId();
    }

    private List<Map<String, Object>> legacyGlobalDocuments(List<Long> documentIds) {
        return documentIds.stream()
                .map(id -> Map.<String, Object>of("sourceType", "GLOBAL", "globalDocId", id))
                .toList();
    }

    public GuideConfig guide(int id, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        TaskItem task = requireTask(id);
        if (!"admin".equals(user.role) && task.creatorId != user.id
                && !task.annotatorIds.contains(user.id) && !task.isReviewer(user.id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权查看该任务的指南");
        }
        if (task.configSnapshot == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务未指定指南");
        return task.configSnapshot;
    }

    public TaskDetail detail(long id) {
        TaskItem task = requireTask(id);
        return new TaskDetail(taskAggregateService.toSummary(task),
                taskAggregateService.listTaskDocuments((int) task.id).stream()
                        .map(taskDocumentResolver::toDocumentItem).toList(),
                taskAggregateService.annotatorVos(task),
                taskAggregateService.reviewerVo(task),
                taskAggregateService.reviewerVos(task),
                task.configSnapshot);
    }

    public TaskDetail advance(long id, Map<String, Object> body) {
        TaskItem task = requireTask(id);
        String target = MapBodyUtils.text(body, "status", nextStatus(task.status));
        List<String> order = task.workflowVersion >= 2
                ? List.of("要素切分中", "切分待裁定", "标注中", "待裁定", "可导出")
                : List.of("标注中", "待裁定", "可导出");
        if (order.indexOf(target) < order.indexOf(task.status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "任务阶段不可回退");
        }
        taskMapper.updateStatus((int) id, target);
        return detail(id);
    }

    @Transactional
    public void delete(long id, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        Task task = taskAggregateService.requireTaskPo((int) id);
        if (!Objects.equals(task.getCreatorId(), user.id) && !"admin".equals(user.role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅任务创建者或管理员可删除任务");
        }
        int taskId = task.getId();
        List<TaskDocument> docs = taskDocumentMapper.selectByTaskId(taskId);

        segmentationSnapshotMapper.deleteByTaskId(taskId);
        arbitrationSnapshotMapper.deleteByTaskId(taskId);
        annotationMapper.deleteByTaskId(taskId);

        for (TaskDocument doc : docs) {
            String sourceType = doc.getSourceType();
            if (("UPLOAD".equals(sourceType) || "RECREATE".equals(sourceType))
                    && doc.getFilePath() != null && !doc.getFilePath().isBlank()) {
                taskDocumentStorage.deleteIfExists(doc.getFilePath());
            }
        }

        taskDocumentMapper.deleteByTaskId(taskId);
        taskMemberMapper.deleteByTaskId(taskId);
        if (taskMapper.deleteById(taskId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
        }
    }

    @Transactional
    public TaskDetail updateConfig(long id, Map<String, Object> body, HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        Task task = taskAggregateService.requireTaskPo((int) id);
        if (!Objects.equals(task.getCreatorId(), user.id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅任务创建者可修改配置");
        }
        rejectImmutableConfigChange(body, task);

        int taskId = task.getId();
        boolean expiredBeforeUpdate = TaskDeadlineGuard.isExpired(task);
        if (expiredBeforeUpdate) {
            if (hasNonDeadlineChanges(body, task)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务已截止，仅可延长截止时间");
            }
            applyDeadlineExtension(taskId, task, body);
            return detail(id);
        }

        applyBasicInfoChanges(body, task);

        java.util.Set<Long> existingAnnotators = taskMemberMapper.selectByTaskId(taskId).stream()
                .filter(m -> "标注员".equals(m.getRoleInTask()))
                .map(TaskMember::getUserId)
                .collect(java.util.stream.Collectors.toSet());

        List<Long> removeAnnotatorIds = MapBodyUtils.longList(body.get("removeAnnotatorIds"));
        if (!removeAnnotatorIds.isEmpty()) {
            requireEditableStageForAnnotators(task, "移除标注员");
            for (Long uid : removeAnnotatorIds) {
                if (!existingAnnotators.contains(uid)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "标注员不在任务中");
                }
                annotationPersistenceService.deleteUserTaskAnnotations(taskId, uid);
                taskMemberMapper.deleteByTaskIdUserIdAndRole(taskId, uid, "标注员");
                existingAnnotators.remove(uid);
            }
            taskStageSyncService.afterAnnotatorsRemoved(taskId, existingAnnotators.size());
        }

        Set<Long> existingReviewers = taskMemberMapper.selectByTaskId(taskId).stream()
                .filter(m -> "裁定者".equals(m.getRoleInTask()))
                .map(TaskMember::getUserId)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        List<Long> removeReviewerIds = MapBodyUtils.longList(body.get("removeReviewerIds"));
        if (!removeReviewerIds.isEmpty()) {
            requireEditableStage(task, "移除裁定者");
            for (Long uid : removeReviewerIds) {
                if (!existingReviewers.remove(uid)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "裁定者不在任务中");
                }
                taskMemberMapper.deleteByTaskIdUserIdAndRole(taskId, uid, "裁定者");
            }
            if (existingReviewers.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务至少保留一名裁定者");
            }
            for (TaskDocument document : taskDocumentMapper.selectByTaskId(taskId)) {
                if (document.getArbitratorId() != null && removeReviewerIds.contains(document.getArbitratorId())) {
                    taskDocumentMapper.updateArbitrator(document.getId(), existingReviewers.iterator().next());
                }
            }
        }
        List<Long> addReviewerIds = MapBodyUtils.longList(body.get("addReviewerIds"));
        for (Long uid : addReviewerIds) {
            if (existingReviewers.contains(uid)) continue;
            TaskMember member = new TaskMember();
            member.setTaskId(taskId);
            member.setUserId(uid);
            member.setRoleInTask("裁定者");
            taskMemberMapper.insert(member);
            existingReviewers.add(uid);
            messageService.send(uid, "TASK", "新任务",
                    "您被分配为任务「" + task.getTitle() + "」的裁定者", taskId, null, null);
        }
        if (existingReviewers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务至少保留一名裁定者");
        }

        List<Long> addAnnotatorIds = MapBodyUtils.longList(body.get("addAnnotatorIds"));
        if (!addAnnotatorIds.isEmpty()) {
            requireEditableStageForAnnotators(task, "新增标注员");
            for (Long uid : addAnnotatorIds) {
                if (existingAnnotators.contains(uid)) {
                    continue;
                }
                TaskMember member = new TaskMember();
                member.setTaskId(taskId);
                member.setUserId(uid);
                member.setRoleInTask("标注员");
                taskMemberMapper.insert(member);
                existingAnnotators.add(uid);
                messageService.send(uid, "TASK", "新任务",
                        "您被分配了新的标注任务：" + task.getTitle(),
                        taskId, null, null);
            }
            taskStageSyncService.afterAnnotatorsAdded(taskId);
        }
        if (existingAnnotators.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务至少保留一名标注员");
        }

        List<TaskDocument> existingDocs = new ArrayList<>(taskDocumentMapper.selectByTaskId(taskId));
        if (!addReviewerIds.isEmpty() || hasReviewerWithoutAssignment(existingDocs, existingReviewers)) {
            rebalanceDocumentAssignments(existingDocs, existingReviewers);
        } else {
            ensureDocumentAssignments(existingDocs, existingReviewers);
        }
        List<Long> removeDocumentIds = MapBodyUtils.longList(body.get("removeDocumentIds"));
        if (!removeDocumentIds.isEmpty()) {
            requireEditableStage(task, "移除文书");
            for (Long dataId : removeDocumentIds) {
                TaskDocument td = taskDocumentMapper.selectByTaskAndDataId(taskId, dataId);
                if (td == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文书不在任务中");
                }
                removeTaskDocument(taskId, td);
                int taskDocId = td.getId();
                existingDocs.removeIf(d -> Objects.equals(d.getId(), taskDocId));
            }
        }

        String segDeadlineStr = MapBodyUtils.text(body, "segmentationDeadline", "").trim();
        String annotDeadlineStr = MapBodyUtils.text(body, "deadline", "").trim();
        LocalDateTime effectiveSegDeadline = !segDeadlineStr.isEmpty()
                ? LocalDateTime.parse(segDeadlineStr) : task.getSegmentationDeadline();
        LocalDateTime effectiveAnnotDeadline = !annotDeadlineStr.isEmpty()
                ? LocalDateTime.parse(annotDeadlineStr) : task.getDeadline();
        validateDeadlineOrder(effectiveSegDeadline, effectiveAnnotDeadline);
        if (!segDeadlineStr.isEmpty()) {
            applyDeadlineChange(taskId, task, segDeadlineStr, false, "seg");
        }
        if (!annotDeadlineStr.isEmpty()) {
            applyDeadlineChange(taskId, task, annotDeadlineStr, false, "annot");
        }
        if (body.containsKey("segReminderHours")) {
            int segHours = (int) MapBodyUtils.longValue(body.get("segReminderHours"), 24);
            if (segHours < 1) segHours = 24;
            task.setSegReminderHoursBefore(segHours);
        }
        if (body.containsKey("annotReminderHours")) {
            int annotHours = (int) MapBodyUtils.longValue(body.get("annotReminderHours"), 24);
            if (annotHours < 1) annotHours = 24;
            task.setAnnotReminderHoursBefore(annotHours);
        }
        taskMapper.updateReminderHours(taskId, task.getSegReminderHoursBefore(), task.getAnnotReminderHoursBefore());

        List<Map<String, Object>> addedDocuments = MapBodyUtils.mapList(body.get("documents"));
        for (int index = 0; index < addedDocuments.size(); index++) {
            Map<String, Object> spec = addedDocuments.get(index);
            assertDocumentNotDuplicate(existingDocs, spec);
            TaskDocument td = taskDocumentFactory.buildForCreate(taskId, spec, user.id);
            td.setStatus(task.getWorkflowVersion() != null && task.getWorkflowVersion() >= 2
                    ? "要素切分中" : "标注中");
            td.setArbitratorId(new ArrayList<>(existingReviewers).get((existingDocs.size() + index) % existingReviewers.size()));
            taskDocumentMapper.insert(td);
            existingDocs.add(td);
        }

        if (taskDocumentMapper.selectByTaskId(taskId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务至少保留一份文书");
        }
        return detail(id);
    }

    private void validateDeadlineOrder(LocalDateTime segDeadline, LocalDateTime annotDeadline) {
        if (segDeadline != null && annotDeadline != null && annotDeadline.isBefore(segDeadline)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "标注截止时间必须晚于文本切割截止时间");
        }
    }

    private void applyDeadlineChange(int taskId, Task task, String deadlineStr, boolean notifyParticipants, String phase) {
        LocalDateTime newDeadline = LocalDateTime.parse(deadlineStr);
        LocalDateTime oldDeadline = "seg".equals(phase) ? task.getSegmentationDeadline() : task.getDeadline();
        if (Objects.equals(oldDeadline, newDeadline)) {
            return;
        }
        if (!newDeadline.isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新的截止时间必须晚于当前时间");
        }
        if ("seg".equals(phase)) {
            taskMapper.updateSegDeadline(taskId, newDeadline);
        } else {
            taskMapper.updateDeadline(taskId, newDeadline);
        }
        if (notifyParticipants) {
            notifyDeadlineExtended(taskId, task, newDeadline, phase);
        }
    }

    private void applyDeadlineExtension(int taskId, Task task, Map<String, Object> body) {
        String segDeadlineStr = MapBodyUtils.text(body, "segmentationDeadline", "").trim();
        String annotDeadlineStr = MapBodyUtils.text(body, "deadline", "").trim();
        if (segDeadlineStr.isEmpty() && annotDeadlineStr.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请设置新的截止时间");
        }
        LocalDateTime effectiveSegDeadline = !segDeadlineStr.isEmpty()
                ? LocalDateTime.parse(segDeadlineStr) : task.getSegmentationDeadline();
        LocalDateTime effectiveAnnotDeadline = !annotDeadlineStr.isEmpty()
                ? LocalDateTime.parse(annotDeadlineStr) : task.getDeadline();
        validateDeadlineOrder(effectiveSegDeadline, effectiveAnnotDeadline);
        if (!segDeadlineStr.isEmpty()) {
            LocalDateTime newDeadline = LocalDateTime.parse(segDeadlineStr);
            LocalDateTime oldDeadline = task.getSegmentationDeadline();
            if (!Objects.equals(oldDeadline, newDeadline)) {
                if (oldDeadline != null && !newDeadline.isAfter(oldDeadline)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新的文本切割截止时间必须晚于原截止时间");
                }
                applyDeadlineChange(taskId, task, segDeadlineStr, true, "seg");
            }
        }
        if (!annotDeadlineStr.isEmpty()) {
            LocalDateTime newDeadline = LocalDateTime.parse(annotDeadlineStr);
            LocalDateTime oldDeadline = task.getDeadline();
            if (!Objects.equals(oldDeadline, newDeadline)) {
                if (oldDeadline != null && !newDeadline.isAfter(oldDeadline)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新的标注截止时间必须晚于原截止时间");
                }
                applyDeadlineChange(taskId, task, annotDeadlineStr, true, "annot");
            }
        }
    }

    private void notifyDeadlineExtended(int taskId, Task task, LocalDateTime newDeadline, String phase) {
        String deadlineText = newDeadline.toString().replace('T', ' ');
        String phaseName = "seg".equals(phase) ? "文本切割" : "标注";
        String content = "任务「" + task.getTitle() + "」" + phaseName + "截止时间已延长至 " + deadlineText + "，请继续完成相关工作";
        for (TaskMember member : taskMemberMapper.selectByTaskId(taskId)) {
            messageService.send(member.getUserId(), "TASK", "截止时间已延长", content, taskId, null, null);
        }
    }

    private boolean hasNonDeadlineChanges(Map<String, Object> body, Task task) {
        String taskName = MapBodyUtils.text(body, "taskName", task.getTitle()).trim();
        if (!taskName.equals(task.getTitle())) {
            return true;
        }
        String description = MapBodyUtils.text(body, "description", nullToEmpty(task.getDescription()));
        if (!description.equals(nullToEmpty(task.getDescription()))) {
            return true;
        }
        if (!MapBodyUtils.longList(body.get("addAnnotatorIds")).isEmpty()) {
            return true;
        }
        if (!MapBodyUtils.longList(body.get("removeAnnotatorIds")).isEmpty()
                || !MapBodyUtils.longList(body.get("addReviewerIds")).isEmpty()
                || !MapBodyUtils.longList(body.get("removeReviewerIds")).isEmpty()) {
            return true;
        }
        if (!MapBodyUtils.longList(body.get("removeDocumentIds")).isEmpty()) {
            return true;
        }
        if (!MapBodyUtils.mapList(body.get("documents")).isEmpty()) {
            return true;
        }
        if (body.containsKey("segReminderHours")) {
            int segHours = (int) MapBodyUtils.longValue(body.get("segReminderHours"), 24);
            if (segHours < 1) segHours = 24;
            if (segHours != task.getSegReminderHoursBefore()) {
                return true;
            }
        }
        if (body.containsKey("annotReminderHours")) {
            int annotHours = (int) MapBodyUtils.longValue(body.get("annotReminderHours"), 24);
            if (annotHours < 1) annotHours = 24;
            if (annotHours != task.getAnnotReminderHoursBefore()) {
                return true;
            }
        }
        return false;
    }

    private void applyBasicInfoChanges(Map<String, Object> body, Task task) {
        if (!body.containsKey("taskName") && !body.containsKey("description")) {
            return;
        }
        String taskName = MapBodyUtils.text(body, "taskName", task.getTitle()).trim();
        String description = MapBodyUtils.text(body, "description", nullToEmpty(task.getDescription()));
        if (body.containsKey("taskName") && taskName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "任务名称不能为空");
        }
        if (!taskName.equals(task.getTitle()) || !description.equals(nullToEmpty(task.getDescription()))) {
            taskMapper.updateBasicInfo(task.getId(), taskName, description);
            task.setTitle(taskName);
            task.setDescription(description);
        }
    }

    private void requireEditableStageForAnnotators(Task task, String action) {
        String status = task.getStatus();
        if (TaskStageSyncService.STAGE_ANNOTATING.equals(status)
                || TaskStageSyncService.STAGE_SEGMENTING.equals(status)) {
            return;
        }
        if (TaskStageSyncService.STAGE_SEGMENTATION_REVIEW.equals(status)
                && task.getWorkflowVersion() != null && task.getWorkflowVersion() >= 2
                && hasPendingSegmentationReview(task.getId())) {
            return;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "任务已进入裁定或导出阶段，不允许" + action);
    }

    private boolean hasPendingSegmentationReview(int taskId) {
        for (TaskDocument doc : taskDocumentMapper.selectByTaskId(taskId)) {
            if (!TaskStageSyncService.STAGE_SEGMENTATION_REVIEW.equals(doc.getStatus())) {
                continue;
            }
            var snap = segmentationSnapshotMapper.selectByTaskAndDoc(taskId, doc.getId());
            if (snap == null || !Integer.valueOf(1).equals(snap.getFinalResult())) {
                return true;
            }
        }
        return false;
    }

    private void requireEditableStage(Task task, String action) {
        if (!"标注中".equals(task.getStatus())
                && !TaskStageSyncService.STAGE_SEGMENTING.equals(task.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "任务已进入裁定或导出阶段，不允许" + action);
        }
    }

    private void removeTaskDocument(int taskId, TaskDocument td) {
        annotationPersistenceService.deleteDocumentAnnotations(taskId, td.getId());
        segmentationSnapshotMapper.deleteByTaskAndDoc(taskId, td.getId());
        arbitrationSnapshotMapper.deleteByTaskAndDoc(taskId, td.getId());
        String sourceType = td.getSourceType();
        if (("UPLOAD".equals(sourceType) || "RECREATE".equals(sourceType))
                && td.getFilePath() != null && !td.getFilePath().isBlank()) {
            taskDocumentStorage.deleteIfExists(td.getFilePath());
        }
        taskDocumentMapper.deleteById(td.getId());
    }

    private void rejectImmutableConfigChange(Map<String, Object> body, Task task) {
        if (body.containsKey("configId") && task.getGuideVersionId() != null) {
            int configId = (int) MapBodyUtils.longValue(body.get("configId"), task.getGuideVersionId());
            if (configId != task.getGuideVersionId()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不允许修改指南版本");
            }
        }
    }

    private void assertDocumentNotDuplicate(List<TaskDocument> existingDocs, Map<String, Object> spec) {
        String sourceType = MapBodyUtils.text(spec, "sourceType", "GLOBAL").toUpperCase();
        if (!"GLOBAL".equals(sourceType)) {
            return;
        }
        long globalDocId = MapBodyUtils.longValue(spec.get("globalDocId"), 0);
        boolean exists = existingDocs.stream()
                .anyMatch(d -> "GLOBAL".equals(d.getSourceType()) && Objects.equals(d.getGlobalDocId(), globalDocId));
        if (exists) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该文书已在任务中");
        }
    }

    private List<Long> resolveReviewerIds(Map<String, Object> body) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>(MapBodyUtils.longList(body.get("reviewerIds")));
        if (ids.isEmpty()) {
            long legacyId = MapBodyUtils.longValue(body.get("reviewerId"), 5);
            if (legacyId > 0) ids.add(legacyId);
        }
        if (ids.isEmpty()) ids.add(5L);
        return List.copyOf(ids);
    }

    private long resolveDocumentArbitrator(List<Long> reviewerIds, List<Long> explicitIds, int index) {
        if (index < explicitIds.size()) {
            long id = explicitIds.get(index);
            if (!reviewerIds.contains(id)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文书分配的裁定者不在任务裁定者列表中");
            }
            return id;
        }
        return reviewerIds.get(index % reviewerIds.size());
    }

    private void ensureDocumentAssignments(List<TaskDocument> documents, Set<Long> reviewerIds) {
        if (reviewerIds.isEmpty()) return;
        long fallback = reviewerIds.iterator().next();
        for (TaskDocument document : documents) {
            if (document.getArbitratorId() == null || !reviewerIds.contains(document.getArbitratorId())) {
                taskDocumentMapper.updateArbitrator(document.getId(), fallback);
                document.setArbitratorId(fallback);
            }
        }
    }

    private void rebalanceDocumentAssignments(List<TaskDocument> documents, Set<Long> reviewerIds) {
        if (documents.isEmpty() || reviewerIds.isEmpty()) return;
        List<Long> orderedReviewerIds = new ArrayList<>(reviewerIds);
        for (int index = 0; index < documents.size(); index++) {
            TaskDocument document = documents.get(index);
            long assignedReviewerId = orderedReviewerIds.get(index % orderedReviewerIds.size());
            if (!Objects.equals(document.getArbitratorId(), assignedReviewerId)) {
                taskDocumentMapper.updateArbitrator(document.getId(), assignedReviewerId);
                document.setArbitratorId(assignedReviewerId);
            }
        }
    }

    private boolean hasReviewerWithoutAssignment(List<TaskDocument> documents, Set<Long> reviewerIds) {
        if (documents.isEmpty()) return false;
        return reviewerIds.stream().anyMatch(reviewerId -> documents.stream()
                .noneMatch(document -> Objects.equals(document.getArbitratorId(), reviewerId)));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    public List<Map<String, Object>> items(long taskId) {
        int tid = (int) taskId;
        TaskItem task = requireTask(taskId);
        return taskAggregateService.listTaskDocuments(tid).stream().map(td -> {
            long dataId = taskDocumentResolver.apiDataId(td);
            edu.nju.jap.model.po.GlobalDocument global = td.getGlobalDocId() == null ? null
                    : globalDocumentMapper.selectById(td.getGlobalDocId());
            String docCode = global != null ? String.valueOf(global.getId()) : ("D" + td.getId());
            String title = global != null ? global.getTitle() : td.getFileName();
            String docStatus = td.getStatus() != null ? td.getStatus() : task.status;
            return Map.<String, Object>of("dataId", dataId, "documentId", docCode, "title", title, "status", docStatus);
        }).toList();
    }

    public Map<String, Object> item(long taskId, long dataId, Long sourceUserId, Boolean sourceArbitration,
                                    HttpServletRequest request) {
        int tid = (int) taskId;
        TaskItem task = requireTask(taskId);
        TaskDocument td = taskDocumentResolver.requireTaskDocument(tid, dataId);
        int taskDocId = td.getId();
        long apiDataId = taskDocumentResolver.apiDataId(td);
        User user = currentUserService.requireCurrent(request);
        AnnotationResult annotation;
        if (sourceUserId != null) {
            annotation = annotationPersistenceService.loadAnnotation(tid, taskDocId, sourceUserId, apiDataId);
        } else if (Boolean.TRUE.equals(sourceArbitration)) {
            var snapshot = arbitrationSnapshotMapper.selectByTaskAndDoc(tid, taskDocId);
            if (snapshot == null) {
                annotation = new AnnotationResult(taskId, apiDataId, user.id, List.of(), List.of(), true, null);
            } else {
                ArbitrationResult arb = annotationPersistenceService.loadArbitration(tid, taskDocId, apiDataId,
                        snapshot.getArbitratorId(), snapshot);
                boolean draft = snapshot.getFinalResult() == null || snapshot.getFinalResult() != 1;
                annotation = new AnnotationResult(taskId, apiDataId, user.id, arb.propositions, arb.relations,
                        draft, arb.arbitratedAt, null, arb.graphLayout);
            }
        } else {
            if (task.workflowVersion >= 2 && (TaskStageSyncService.STAGE_SEGMENTING.equals(td.getStatus())
                    || TaskStageSyncService.STAGE_SEGMENTATION_REVIEW.equals(td.getStatus()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "请先完成文本切割及切割裁定");
            }
            annotation = annotationPersistenceService.loadAnnotation(tid, taskDocId, user.id, apiDataId);
            if (task.workflowVersion >= 2 && annotation.propositions.isEmpty()) {
                var segmentation = segmentationSnapshotMapper.selectByTaskAndDoc(tid, taskDocId);
                if (segmentation != null && Integer.valueOf(1).equals(segmentation.getFinalResult())) {
                    var baseline = annotationPersistenceService.loadSegmentationArbitration(tid, taskDocId,
                            segmentation.getArbitratorId(), apiDataId);
                    annotation = new AnnotationResult(taskId, apiDataId, user.id, baseline.propositions, List.of(),
                            true, null);
                }
            }
        }
        return Map.of("task", taskAggregateService.toSummary(task), "document", taskDocumentResolver.toDocumentItem(td),
                "config", task.configSnapshot, "annotation", annotation,
                "propositionLocked", task.workflowVersion >= 2);
    }

    public List<ArbitrationResult> results(long taskId) {
        int tid = (int) taskId;
        requireTask(taskId);
        return arbitrationSnapshotMapper.selectByTaskId(tid).stream()
                .map(s -> {
                    TaskDocument td = taskDocumentMapper.selectById(s.getTaskDocumentId());
                    long apiDataId = taskDocumentResolver.apiDataId(td);
                    return annotationPersistenceService.loadArbitration(tid, s.getTaskDocumentId(), apiDataId,
                            s.getArbitratorId(), s);
                })
                .toList();
    }

    public void export(long taskId) {
        requireTask(taskId);
        throw new ResponseStatusException(HttpStatus.GONE,
                "导出已改为浏览器端 ZIP 打包，请在「结果查看 / 导出」页面点击「导出 ZIP」并选择保存位置");
    }

    public TaskItem requireTask(long id) {
        return taskAggregateService.loadTaskItem((int) id);
    }

    public TaskSummary toSummary(TaskItem task) {
        return taskAggregateService.toSummary(task);
    }

    public static String nextStatus(String status) {
        if ("要素切分中".equals(status)) {
            return "切分待裁定";
        }
        if ("切分待裁定".equals(status)) {
            return "标注中";
        }
        if ("标注中".equals(status)) {
            return "待裁定";
        }
        if ("待裁定".equals(status)) {
            return "可导出";
        }
        return "可导出";
    }

    private static final java.util.Set<String> SEG_STAGES = java.util.Set.of("要素切分中");
    private static final java.util.Set<String> ANNOT_STAGES = java.util.Set.of("标注中", "待裁定");

    private void checkImmediateDeadlineReminder(Task task) {
        LocalDateTime now = LocalDateTime.now();
        List<TaskMember> members = taskMemberMapper.selectByTaskId(task.getId());
        String title = task.getTitle() != null ? task.getTitle() : "任务#" + task.getId();

        if (task.getSegmentationDeadline() != null
                && task.getSegmentationDeadline().isAfter(now)
                && task.getSegmentationDeadline().minusHours(task.getSegReminderHoursBefore()).isBefore(now)
                && SEG_STAGES.contains(task.getStatus())) {
            String content = "任务「" + title + "」文本切割阶段即将截止，请尽快完成";
            for (TaskMember member : members) {
                messageService.send(member.getUserId(), "TASK", "任务即将截止",
                        content, task.getId(), null, null);
            }
            taskMapper.markSegDeadlineReminded(task.getId());
        }

        if (task.getDeadline() != null
                && task.getDeadline().isAfter(now)
                && task.getDeadline().minusHours(task.getAnnotReminderHoursBefore()).isBefore(now)
                && ANNOT_STAGES.contains(task.getStatus())) {
            String content = "任务「" + title + "」标注阶段即将截止，请尽快完成";
            for (TaskMember member : members) {
                messageService.send(member.getUserId(), "TASK", "任务即将截止",
                        content, task.getId(), null, null);
            }
            taskMapper.markAnnotDeadlineReminded(task.getId());
        }
    }
}
