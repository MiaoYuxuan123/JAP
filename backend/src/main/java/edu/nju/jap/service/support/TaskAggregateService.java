package edu.nju.jap.service.support;

import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.mapper.TaskDocumentMapper;
import edu.nju.jap.mapper.TaskMapper;
import edu.nju.jap.mapper.TaskMemberMapper;
import edu.nju.jap.mapper.AnnotationMapper;
import edu.nju.jap.mapper.ArbitrationSnapshotMapper;
import edu.nju.jap.mapper.SegmentationSnapshotMapper;
import edu.nju.jap.mapper.GuideVersionMapper;
import edu.nju.jap.model.dto.response.TaskSummary;
import edu.nju.jap.model.dto.response.UserVO;
import edu.nju.jap.model.entity.GuideConfig;
import edu.nju.jap.model.entity.TaskItem;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.entity.AnnotationResult;
import edu.nju.jap.model.entity.DocumentItem;
import edu.nju.jap.model.entity.Proposition;
import edu.nju.jap.model.po.Task;
import edu.nju.jap.model.po.TaskDocument;
import edu.nju.jap.model.po.TaskMember;
import edu.nju.jap.model.po.SysUser;
import edu.nju.jap.model.po.AnnotationPo;
import edu.nju.jap.model.po.ArbitrationSnapshot;
import edu.nju.jap.model.po.SegmentationSnapshot;
import edu.nju.jap.model.po.GuideVersion;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class TaskAggregateService {
    private final TaskMapper taskMapper;
    private final TaskMemberMapper taskMemberMapper;
    private final TaskDocumentMapper taskDocumentMapper;
    private final SysUserMapper sysUserMapper;
    private final GuideConfigLoader guideConfigLoader;
    private final TaskDocumentResolver taskDocumentResolver;
    private final AnnotationMapper annotationMapper;
    private final ArbitrationSnapshotMapper arbitrationSnapshotMapper;
    private final SegmentationSnapshotMapper segmentationSnapshotMapper;
    private final GuideVersionMapper guideVersionMapper;

    public TaskAggregateService(TaskMapper taskMapper, TaskMemberMapper taskMemberMapper,
                                TaskDocumentMapper taskDocumentMapper, SysUserMapper sysUserMapper,
                                GuideConfigLoader guideConfigLoader, TaskDocumentResolver taskDocumentResolver,
                                AnnotationMapper annotationMapper,
                                ArbitrationSnapshotMapper arbitrationSnapshotMapper,
                                SegmentationSnapshotMapper segmentationSnapshotMapper,
                                GuideVersionMapper guideVersionMapper) {
        this.taskMapper = taskMapper;
        this.taskMemberMapper = taskMemberMapper;
        this.taskDocumentMapper = taskDocumentMapper;
        this.sysUserMapper = sysUserMapper;
        this.guideConfigLoader = guideConfigLoader;
        this.taskDocumentResolver = taskDocumentResolver;
        this.annotationMapper = annotationMapper;
        this.arbitrationSnapshotMapper = arbitrationSnapshotMapper;
        this.segmentationSnapshotMapper = segmentationSnapshotMapper;
        this.guideVersionMapper = guideVersionMapper;
    }

    public Task requireTaskPo(int id) {
        Task task = taskMapper.selectById(id);
        if (task == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
        }
        return task;
    }

    public TaskItem loadTaskItem(int taskId) {
        Task task = requireTaskPo(taskId);
        List<TaskMember> members = taskMemberMapper.selectByTaskId(taskId);
        List<Long> annotatorIds = new ArrayList<>();
        List<Long> reviewerIds = new ArrayList<>();
        for (TaskMember m : members) {
            if ("裁定者".equals(m.getRoleInTask())) {
                if (m.getUserId() != null && !reviewerIds.contains(m.getUserId())) {
                    reviewerIds.add(m.getUserId());
                }
            } else {
                annotatorIds.add(m.getUserId());
            }
        }
        long reviewerId = reviewerIds.isEmpty() ? 0 : reviewerIds.get(0);
        List<Long> documentIds = taskDocumentMapper.selectByTaskId(taskId).stream()
                .map(taskDocumentResolver::apiDataId)
                .toList();
        GuideConfig config = task.getGuideVersionId() == null ? null : guideConfigLoader.load(task.getGuideVersionId());
        TaskItem item = new TaskItem(task.getId(), task.getTitle(), task.getDescription(), task.getStatus(),
                task.getGuideVersionId() == null ? 0 : task.getGuideVersionId(), documentIds, annotatorIds,
                reviewerId, task.getCreatorId(), task.getCreatedAt(), config);
        item.stageChangedAt = task.getStageChangedAt();
        item.deadline = task.getDeadline();
        item.segmentationDeadline = task.getSegmentationDeadline();
        item.segReminderHoursBefore = task.getSegReminderHoursBefore();
        item.annotReminderHoursBefore = task.getAnnotReminderHoursBefore();
        item.workflowVersion = task.getWorkflowVersion() == null ? 1 : task.getWorkflowVersion();
        item.reviewerIds = List.copyOf(reviewerIds);
        return item;
    }

    public TaskSummary toSummary(TaskItem task) {
        User reviewer = DomainConverter.toUser(sysUserMapper.selectById(task.reviewerId));
        User creator = DomainConverter.toUser(sysUserMapper.selectById(task.creatorId));
        return new TaskSummary(task.id, task.taskName, task.description, task.status, task.documentIds.size(),
                task.annotatorIds.size(), reviewer == null ? "-" : reviewer.realName,
                creator == null ? "-" : creator.realName, task.creatorId, task.createdAt, task.deadline,
                task.segmentationDeadline,
                task.segReminderHoursBefore, task.annotReminderHoursBefore,
                task.workflowVersion);
    }

    public List<UserVO> annotatorVos(TaskItem task) {
        return task.annotatorIds.stream()
                .map(id -> UserVO.from(DomainConverter.toUser(sysUserMapper.selectById(id))))
                .toList();
    }

    public UserVO reviewerVo(TaskItem task) {
        return UserVO.from(DomainConverter.toUser(sysUserMapper.selectById(task.reviewerId)));
    }

    public List<UserVO> reviewerVos(TaskItem task) {
        return task.reviewerIds.stream()
                .map(id -> DomainConverter.toUser(sysUserMapper.selectById(id)))
                .filter(java.util.Objects::nonNull)
                .map(UserVO::from)
                .toList();
    }

    public List<TaskDocument> listTaskDocuments(int taskId) {
        return taskDocumentMapper.selectByTaskId(taskId);
    }

    public int countActiveAnnotators(TaskItem task) {
        return (int) task.annotatorIds.stream()
                .filter(id -> {
                    SysUser u = sysUserMapper.selectById(id);
                    return u != null && (u.getIsDeleted() == null || u.getIsDeleted() != 1);
                })
                .count();
    }

    public Map<String, Object> listOverviews(List<Task> tasks, long viewerId) {
        if (tasks.isEmpty()) {
            return Map.of("list", List.of(), "overviews", Map.of());
        }
        List<Integer> taskIds = tasks.stream().map(Task::getId).toList();
        List<TaskMember> allMembers = taskMemberMapper.selectByTaskIds(taskIds);
        List<TaskDocument> allDocuments = taskDocumentMapper.selectOverviewByTaskIds(taskIds);
        List<AnnotationPo> allAnnotations = annotationMapper.selectSubmittedByTaskIds(taskIds);
        Map<Integer, List<TaskMember>> membersByTask = allMembers.stream()
                .collect(Collectors.groupingBy(TaskMember::getTaskId));
        Map<Integer, List<TaskDocument>> documentsByTask = allDocuments.stream()
                .collect(Collectors.groupingBy(TaskDocument::getTaskId));
        Map<Integer, List<AnnotationPo>> annotationsByTask = allAnnotations.stream()
                .collect(Collectors.groupingBy(a -> a.getTaskId().intValue()));
        Map<Integer, Map<Integer, ArbitrationSnapshot>> arbitrationByTask = arbitrationSnapshotMapper
                .selectByTaskIds(taskIds).stream().collect(Collectors.groupingBy(ArbitrationSnapshot::getTaskId,
                        Collectors.toMap(ArbitrationSnapshot::getTaskDocumentId, Function.identity())));
        Map<Integer, Map<Integer, SegmentationSnapshot>> segmentationByTask = segmentationSnapshotMapper
                .selectByTaskIds(taskIds).stream().collect(Collectors.groupingBy(SegmentationSnapshot::getTaskId,
                        Collectors.toMap(SegmentationSnapshot::getTaskDocumentId, Function.identity())));

        Set<Long> userIds = new LinkedHashSet<>();
        tasks.forEach(task -> userIds.add(task.getCreatorId()));
        allMembers.forEach(member -> userIds.add(member.getUserId()));
        Map<Long, SysUser> users = sysUserMapper.selectByIds(new ArrayList<>(userIds)).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
        List<Integer> guideIds = tasks.stream().map(Task::getGuideVersionId).filter(Objects::nonNull).distinct().toList();
        Map<Integer, GuideVersion> guides = guideIds.isEmpty() ? Map.of() : guideVersionMapper.selectByIds(guideIds)
                .stream().collect(Collectors.toMap(GuideVersion::getId, Function.identity()));

        List<TaskSummary> summaries = new ArrayList<>();
        Map<Integer, Object> overviews = new LinkedHashMap<>();
        for (Task task : tasks) {
            List<TaskMember> members = membersByTask.getOrDefault(task.getId(), List.of());
            List<TaskDocument> documents = documentsByTask.getOrDefault(task.getId(), List.of());
            List<Long> annotatorIds = members.stream()
                    .filter(member -> "标注员".equals(member.getRoleInTask()))
                    .map(TaskMember::getUserId).distinct().toList();
            long reviewerId = members.stream()
                    .filter(member -> "裁定者".equals(member.getRoleInTask()))
                    .map(TaskMember::getUserId).findFirst().orElse(0L);
            List<Long> reviewerIds = members.stream()
                    .filter(member -> "裁定者".equals(member.getRoleInTask()))
                    .map(TaskMember::getUserId).distinct().toList();
            TaskSummary summary = toBatchSummary(task, documents.size(), annotatorIds.size(), reviewerId, users);
            summaries.add(summary);
            overviews.put(task.getId(), buildOverview(task, summary, documents, annotatorIds, reviewerIds, reviewerId, users,
                    annotationsByTask.getOrDefault(task.getId(), List.of()),
                    arbitrationByTask.getOrDefault(task.getId(), Map.of()),
                    segmentationByTask.getOrDefault(task.getId(), Map.of()),
                    guides.get(task.getGuideVersionId()), viewerId));
        }
        return Map.of("list", summaries, "overviews", overviews);
    }

    private TaskSummary toBatchSummary(Task task, int documentCount, int annotatorCount, long reviewerId,
                                       Map<Long, SysUser> users) {
        SysUser reviewer = users.get(reviewerId);
        SysUser creator = users.get(task.getCreatorId());
        return new TaskSummary(task.getId(), task.getTitle(), task.getDescription(), task.getStatus(), documentCount,
                annotatorCount, reviewer == null ? "-" : reviewer.getRealName(),
                creator == null ? "-" : creator.getRealName(), task.getCreatorId(), task.getCreatedAt(),
                task.getDeadline(), task.getSegmentationDeadline(), task.getSegReminderHoursBefore(),
                task.getAnnotReminderHoursBefore(), task.getWorkflowVersion() == null ? 1 : task.getWorkflowVersion());
    }

    private Map<String, Object> buildOverview(Task task, TaskSummary summary, List<TaskDocument> documents,
                                              List<Long> annotatorIds, List<Long> reviewerIds, long reviewerId,
                                              Map<Long, SysUser> users,
                                              List<AnnotationPo> annotations,
                                              Map<Integer, ArbitrationSnapshot> arbitrations,
                                              Map<Integer, SegmentationSnapshot> segmentations,
                                              GuideVersion guideVersion, long viewerId) {
        boolean canSeeAll = viewerId == task.getCreatorId() || reviewerIds.contains(viewerId);
        List<UserVO> annotators = annotatorIds.stream().map(users::get).filter(Objects::nonNull)
                .map(DomainConverter::toUser).map(UserVO::from).toList();
        SysUser reviewerUser = users.get(reviewerId);
        UserVO reviewer = reviewerUser == null ? null : UserVO.from(DomainConverter.toUser(reviewerUser));
        List<UserVO> reviewers = reviewerIds.stream().map(users::get).filter(Objects::nonNull)
                .map(DomainConverter::toUser).map(UserVO::from).toList();
        List<DocumentItem> documentItems = documents.stream().map(this::toOverviewDocument).toList();
        List<Map<String, Object>> reviewDocuments = new ArrayList<>();
        List<Map<String, Object>> segmentationDocuments = new ArrayList<>();
        Map<Long, Boolean> segmentationStatus = new LinkedHashMap<>();

        for (int i = 0; i < documents.size(); i++) {
            TaskDocument document = documents.get(i);
            DocumentItem item = documentItems.get(i);
            List<AnnotationPo> docAnnotations = annotations.stream()
                    .filter(annotation -> annotation.getDocumentId().intValue() == document.getId()).toList();
            List<AnnotationResult> submittedAnnotations = docAnnotations.stream()
                    .filter(annotation -> AnnotationMapper.RECORD_ANNOTATION.equals(annotation.getRecordType()))
                    .filter(annotation -> canSeeAll || annotation.getUserId() == viewerId)
                    .map(annotation -> statusResult(task.getId(), item.id, annotation)).toList();
            List<AnnotationResult> submittedSegmentations = docAnnotations.stream()
                    .filter(annotation -> AnnotationMapper.RECORD_SEGMENTATION.equals(annotation.getRecordType()))
                    .filter(annotation -> canSeeAll || annotation.getUserId() == viewerId)
                    .map(annotation -> statusResult(task.getId(), item.id, annotation)).toList();
            long submittedCount = docAnnotations.stream()
                    .filter(annotation -> AnnotationMapper.RECORD_ANNOTATION.equals(annotation.getRecordType()))
                    .map(AnnotationPo::getUserId).distinct().count();
            long submittedSegmentationCount = docAnnotations.stream()
                    .filter(annotation -> AnnotationMapper.RECORD_SEGMENTATION.equals(annotation.getRecordType()))
                    .map(AnnotationPo::getUserId).distinct().count();
            ArbitrationSnapshot arbitration = arbitrations.get(document.getId());
            SegmentationSnapshot segmentation = segmentations.get(document.getId());

            Map<String, Object> review = new LinkedHashMap<>();
            review.put("document", item);
            review.put("annotatorResults", submittedAnnotations);
            review.put("segmentationResults", submittedSegmentations);
            review.put("finalResult", snapshotResult(arbitration, canSeeAll));
            review.put("annotatorCount", annotatorIds.size());
            review.put("submittedAnnotatorCount", submittedCount);
            review.put("allAnnotatorsSubmitted", !annotatorIds.isEmpty() && submittedCount >= annotatorIds.size());
            reviewDocuments.add(review);

            Map<String, Object> segmentationReview = new LinkedHashMap<>();
            segmentationReview.put("document", item);
            segmentationReview.put("segmentationResults", submittedSegmentations);
            long segmentationArbitratorId = segmentation == null || segmentation.getArbitratorId() == null
                    ? reviewerId : segmentation.getArbitratorId();
            segmentationReview.put("finalSegmentation", segmentation == null ? "" : statusResult(task.getId(), item.id,
                    segmentationArbitratorId));
            segmentationReview.put("finalConfirmed", segmentation != null
                    && Integer.valueOf(1).equals(segmentation.getFinalResult()));
            segmentationReview.put("submittedAnnotatorCount", submittedSegmentationCount);
            segmentationDocuments.add(segmentationReview);
            segmentationStatus.put(item.id, docAnnotations.stream().anyMatch(annotation ->
                    AnnotationMapper.RECORD_SEGMENTATION.equals(annotation.getRecordType())
                            && annotation.getUserId() == viewerId));
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("summary", summary);
        detail.put("documents", documentItems);
        detail.put("annotators", annotators);
        detail.put("reviewer", reviewer);
        detail.put("reviewers", reviewers);
        detail.put("configSnapshot", guideVersion == null ? null
                : Map.of("id", guideVersion.getId(), "versionName", guideVersion.getVersionName()));
        detail.put("_listOverview", true);
        Map<String, Object> overview = new LinkedHashMap<>();
        overview.put("detail", detail);
        overview.put("review", Map.of("task", summary, "documents", reviewDocuments));
        overview.put("segmentationReview", Map.of("documents", segmentationDocuments));
        overview.put("segmentationStatus", segmentationStatus);
        return overview;
    }

    private DocumentItem toOverviewDocument(TaskDocument document) {
        long dataId = document.getGlobalDocId() == null ? document.getId() : document.getGlobalDocId();
        return new DocumentItem(dataId, String.valueOf(dataId), "", "", "", "", 0,
                null, document.getGlobalDocId(), document.getStatus(), document.getArbitratorId());
    }

    private AnnotationResult statusResult(long taskId, long dataId, AnnotationPo annotation) {
        return new AnnotationResult(taskId, dataId, annotation.getUserId(),
                List.of(new Proposition("_submitted", 0, 0, 0, "", "")), List.of(), false,
                annotation.getSubmittedAt());
    }

    private AnnotationResult statusResult(long taskId, long dataId, long userId) {
        return new AnnotationResult(taskId, dataId, userId,
                List.of(new Proposition("_submitted", 0, 0, 0, "", "")), List.of(), false, null);
    }

    private Object snapshotResult(ArbitrationSnapshot snapshot, boolean canSeeAll) {
        if (snapshot == null || (!canSeeAll && !Integer.valueOf(1).equals(snapshot.getFinalResult()))) return "";
        return Map.of("propositions", List.of(Map.of("propId", "_status")), "relations", List.of(),
                "finalResult", Integer.valueOf(1).equals(snapshot.getFinalResult()));
    }
}
