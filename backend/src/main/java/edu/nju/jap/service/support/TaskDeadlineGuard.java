package edu.nju.jap.service.support;

import edu.nju.jap.model.po.Task;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 截止时间校验。任务级 {@link #isExpired} 按当前任务状态选择对应阶段截止时间；
 * 具体写操作应按阶段使用 {@link #requireSegmentationActive} / {@link #requireAnnotationActive}，
 * 避免「切割已完成的文书」因任务仍停在切割阶段、且切割截止未延长而无法标注。
 */
public final class TaskDeadlineGuard {
    private TaskDeadlineGuard() {
    }

    private static final Set<String> SEGMENTATION_STAGES = Set.of("要素切分中");
    private static final Set<String> ANNOTATION_STAGES = Set.of("标注中", "待裁定");

    /** 按任务当前状态判断是否已过对应阶段截止时间（用于创建者侧「已截止仅可延期」等）。 */
    public static boolean isExpired(Task task) {
        if (task == null) return false;
        LocalDateTime deadline = resolveDeadline(task);
        return isPast(deadline);
    }

    public static boolean isSegmentationDeadlineExpired(Task task) {
        if (task == null || "可导出".equals(task.getStatus())) return false;
        return isPast(segmentationDeadlineOf(task));
    }

    public static boolean isAnnotationDeadlineExpired(Task task) {
        if (task == null || "可导出".equals(task.getStatus())) return false;
        return isPast(task.getDeadline());
    }

    /** @deprecated 请改用 {@link #requireSegmentationActive} / {@link #requireAnnotationActive} */
    public static void requireActive(Task task, String action) {
        if (isExpired(task)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "任务已截止，无法" + action);
        }
    }

    public static void requireSegmentationActive(Task task, String action) {
        if (isSegmentationDeadlineExpired(task)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "任务已截止，无法" + action);
        }
    }

    public static void requireAnnotationActive(Task task, String action) {
        if (isAnnotationDeadlineExpired(task)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "任务已截止，无法" + action);
        }
    }

    private static LocalDateTime resolveDeadline(Task task) {
        String status = task.getStatus();
        if (status == null) return task.getDeadline();
        if ("可导出".equals(status)) return null;
        if (SEGMENTATION_STAGES.contains(status)) {
            return segmentationDeadlineOf(task);
        }
        if (ANNOTATION_STAGES.contains(status)) {
            return task.getDeadline();
        }
        // 切分待裁定等：切割已提交，后续切割裁定 / 标注均受标注截止时间约束
        return task.getDeadline();
    }

    private static LocalDateTime segmentationDeadlineOf(Task task) {
        return task.getSegmentationDeadline() != null ? task.getSegmentationDeadline() : task.getDeadline();
    }

    private static boolean isPast(LocalDateTime deadline) {
        return deadline != null && LocalDateTime.now().isAfter(deadline);
    }
}
