package edu.nju.jap.service;

import edu.nju.jap.mapper.SysUserMapper;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class OnlineStatusScheduler {
    private final TaskScheduler scheduler;
    private final SysUserMapper sysUserMapper;

    public OnlineStatusScheduler(SysUserMapper sysUserMapper, TaskScheduler scheduler) {
        this.scheduler = scheduler;
        this.sysUserMapper = sysUserMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        scheduler.scheduleWithFixedDelay(this::markIdleUsersOffline, Duration.ofSeconds(30));
    }

    public void markIdleUsersOffline() {
        sysUserMapper.updateOfflineByTimeout();
    }
}