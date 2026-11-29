package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.NotificationResponse;
import com.boxmanager.service.NotificationSender;
import com.boxmanager.service.NotificationService;
import com.boxmanager.service.ReminderService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * Notifications page (RECEPTIONIST, SYS_ADMIN): the reminders, waitlist promotions and session
 * cancellations that were "sent" (ConsoleNotificationSender logs them and stores a row).
 * "Send reminders now" runs the same 24 h reminder job as the @Scheduled task, for the demo.
 */
@Controller
@RequestMapping("/notifications")
public class NotificationWebController {

    static final List<String> CHANNELS = List.of(NotificationSender.CHANNEL_REMINDER,
            NotificationSender.CHANNEL_WAITLIST_PROMOTION, NotificationSender.CHANNEL_SESSION_CANCELLED);

    private final NotificationService notificationService;
    private final ReminderService reminderService;

    public NotificationWebController(NotificationService notificationService, ReminderService reminderService) {
        this.notificationService = notificationService;
        this.reminderService = reminderService;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @RequestParam(required = false) String channel, Model model) {
        List<NotificationResponse> all = notificationService.list(actorId).stream()
                .map(NotificationResponse::from).toList();
        boolean filtered = channel != null && CHANNELS.contains(channel);
        model.addAttribute("notifications",
                filtered ? all.stream().filter(n -> n.channel().equals(channel)).toList() : all);
        model.addAttribute("channels", CHANNELS);
        model.addAttribute("channel", filtered ? channel : null);
        model.addAttribute("totalCount", all.size());
        return "notifications/list";
    }

    @PostMapping("/reminders")
    public String sendReminders(@ActingUser Long actorId, RedirectAttributes redirect) {
        int sent = reminderService.sendRemindersNow(actorId);
        redirect.addFlashAttribute("successMessage", sent > 0
                ? sent + " reminder(s) sent to members with a class in the next 24 hours."
                : "No reminders to send: every member with a class in the next 24 hours already got one.");
        return "redirect:/notifications";
    }
}
