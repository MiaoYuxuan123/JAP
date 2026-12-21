package edu.nju.jap.service;

import edu.nju.jap.mapper.TaskMapper;
import edu.nju.jap.mapper.TaskMemberMapper;
import edu.nju.jap.model.po.Task;
import edu.nju.jap.model.po.TaskMember;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Component
public class DeadlineReminderScheduler {
    private final TaskScheduler scheduler;
    private static final Logger log = LoggerFactory.getLogger(DeadlineReminderScheduler.class);

    private final TaskMapper taskMapper;
    private final TaskMemberMapper taskMemberMapper;
    private final MessageService messageService;

    public DeadlineReminderScheduler(TaskMapper taskMapper, TaskMemberMapper taskMemberMapper,
                                     MessageService messageService, TaskScheduler scheduler) {
        this.scheduler = scheduler;
        this.taskMapper = taskMapper;
        this.taskMemberMapper = taskMemberMapper;
        this.messageService = messageService;
    }

    // ApplicationRunner 完成建表后再启动周期检查。
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        scheduler.scheduleWithFixedDelay(this::sendDeadlineReminders, Duration.ofMinutes(30));
    }

    public void sendDeadlineReminders() {
        sendSegDeadlineReminders();
        sendAnnotDeadlineReminders();
    }

    private void sendSegDeadlineReminders() {
        List<Task> tasks = taskMapper.selectApproachingSegDeadline();
        for (Task task : tasks) {
            try {
                List<TaskMember> members = taskMemberMapper.selectByTaskId(task.getId());
                String title = task.getTitle() != null ? task.getTitle() : "任务#" + task.getId();
                String content = "任务「" + title + "」文本切割阶段即将截止，请尽快完成";
                for (TaskMember member : members) {
                    messageService.send(member.getUserId(), "TASK", "任务即将截止",
                            content, task.getId(), null, null);
                }
                taskMapper.markSegDeadlineReminded(task.getId());
                log.info("Sent segmentation deadline reminder for task {}", task.getId());
            } catch (Exception e) {
                log.error("Failed to send segmentation deadline reminder for task {}", task.getId(), e);
            }
        }
    }

    private void sendAnnotDeadlineReminders() {
        List<Task> tasks = taskMapper.selectApproachingAnnotDeadline();
        for (Task task : tasks) {
            try {
                List<TaskMember> members = taskMemberMapper.selectByTaskId(task.getId());
                String title = task.getTitle() != null ? task.getTitle() : "任务#" + task.getId();
                String content = "任务「" + title + "」标注阶段即将截止，请尽快完成";
                for (TaskMember member : members) {
                    messageService.send(member.getUserId(), "TASK", "任务即将截止",
                            content, task.getId(), null, null);
                }
                taskMapper.markAnnotDeadlineReminded(task.getId());
                log.info("Sent annotation deadline reminder for task {}", task.getId());
            } catch (Exception e) {
                log.error("Failed to send annotation deadline reminder for task {}", task.getId(), e);
            }
        }
    }
}
