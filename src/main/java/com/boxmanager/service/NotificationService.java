package com.boxmanager.service;

import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import com.boxmanager.repository.NotificationLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationLogRepository logs;
    private final AccessControl access;

    public NotificationService(NotificationLogRepository logs, AccessControl access) {
        this.logs = logs;
        this.access = access;
    }

    /** The e-mails sent to one client: staff, or the client themself ("My e-mails"). */
    public List<NotificationLog> listFor(Long actorId, Member member) {
        access.requireCanView(actorId, member);
        return logs.findByRecipientOrderBySentAtDesc(member);
    }

    public List<NotificationLog> list(Long actorId) {
        access.requireStaff(actorId);
        return logs.findAllByOrderBySentAtDesc();
    }
}
