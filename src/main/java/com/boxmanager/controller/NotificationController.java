package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.NotificationResponse;
import com.boxmanager.dto.ReminderRunResponse;
import com.boxmanager.service.NotificationService;
import com.boxmanager.service.ReminderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final ReminderService reminderService;

    public NotificationController(NotificationService notificationService, ReminderService reminderService) {
        this.notificationService = notificationService;
        this.reminderService = reminderService;
    }

    @GetMapping
    @Operation(summary = "Notifications that were sent (reminders, waitlist promotions, cancellations)")
    public List<NotificationResponse> list(@ActingUser Long actorId) {
        return notificationService.list(actorId).stream().map(NotificationResponse::from).toList();
    }

    @PostMapping("/reminders")
    @Operation(summary = "Run the 24 h reminder job now (RECEPTIONIST, SYS_ADMIN) - for the demo")
    public ReminderRunResponse runReminders(@ActingUser Long actorId) {
        return new ReminderRunResponse(reminderService.sendRemindersNow(actorId));
    }
}
