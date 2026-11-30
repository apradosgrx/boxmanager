package com.boxmanager.repository;

import com.boxmanager.model.Member;
import com.boxmanager.model.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

    List<NotificationLog> findAllByOrderBySentAtDesc();

    List<NotificationLog> findByRecipient(Member recipient);

    List<NotificationLog> findByRecipientOrderBySentAtDesc(Member recipient);

    boolean existsByRecipientAndChannelAndMessage(Member recipient, String channel, String message);
}
