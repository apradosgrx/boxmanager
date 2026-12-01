package com.boxmanager.service;

import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import com.boxmanager.model.Membership;
import com.boxmanager.model.Role;
import com.boxmanager.repository.MemberRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Renews the memberships that run out, like a real gym's monthly subscription. When a plan has ended and it is
 * set to renew (not cancelled, not frozen), it starts a new month on the same plan with all its classes available,
 * and the monthly price is invoiced (due in 14 days). If the invoice is not paid in time the client cannot book
 * until they pay: the usual overdue rule. There is no card on file (payments are a demo), so the client pays the
 * invoice on the website.
 *
 * <p>Runs at startup, every hour, and from a button for the front desk. Renewing twice is impossible: after
 * the renewal the plan's end date is a month away.
 */
@Service
public class RenewalService {

    private static final Logger log = LoggerFactory.getLogger(RenewalService.class);
    static final String SYSTEM = "system (automatic renewal)";

    private final MemberRepository members;
    private final InvoiceService invoiceService;
    private final WaitlistService waitlist;
    private final NotificationSender notifier;
    private final AuditService audit;
    private final AccessControl access;
    private final Clock clock;
    private final boolean enabled;

    public RenewalService(MemberRepository members, InvoiceService invoiceService, WaitlistService waitlist,
                          NotificationSender notifier, AuditService audit, AccessControl access, Clock clock,
                          @Value("${boxmanager.renewals.enabled:true}") boolean enabled) {
        this.members = members;
        this.invoiceService = invoiceService;
        this.waitlist = waitlist;
        this.notifier = notifier;
        this.audit = audit;
        this.access = access;
        this.clock = clock;
        this.enabled = enabled;
    }

    /** Startup and hourly job. Does nothing when {@code boxmanager.renewals.enabled=false}. */
    @Scheduled(fixedRateString = "${boxmanager.renewals.rate-ms:3600000}",
            initialDelayString = "${boxmanager.renewals.initial-delay-ms:3600000}")
    @Transactional
    public void renewIfEnabled() {
        if (enabled) {
            int renewed = renewDue();
            if (renewed > 0) {
                log.info("Automatic renewal: {} membership(s) renewed", renewed);
            }
        }
    }

    /** The front desk (or the administrator) runs the renewals now. Returns how many were renewed. */
    @Transactional
    public int renewNow(Long actorId) {
        access.require(actorId, Role.RECEPTIONIST, Role.SYS_ADMIN);
        return renewDue();
    }

    /** Renews every membership that has ended and is set to renew. */
    @Transactional
    public int renewDue() {
        LocalDate today = LocalDate.now(clock);
        int renewed = 0;
        for (Member member : members.findAll()) {
            Membership membership = member.getMembership();
            if (membership != null && membership.isAutoRenew() && !membership.isFrozen() && membership.isExpiredOn(today)) {
                renew(member, membership, today);
                renewed++;
            }
        }
        return renewed;
    }

    private void renew(Member member, Membership membership, LocalDate today) {
        String endedOn = membership.getEndDate().toString();
        membership.renewFrom(today);
        members.save(member);
        Invoice invoice = invoiceService.createInvoice(SYSTEM, member, membership.getPlan().getMonthlyPrice(),
                "automatic renewal of plan " + membership.getPlan().getName());
        audit.record(SYSTEM, "PLAN_RENEWED", "Membership of " + member.getMemberCode(), "ended " + endedOn,
                "renewed until " + membership.getEndDate());
        notifier.send(member, NotificationSender.CHANNEL_PLAN_RENEWED, "Your " + membership.getPlan().getName()
                + " plan was renewed until " + membership.getEndDate() + ". The invoice of "
                + membership.getPlan().getMonthlyPrice() + " EUR is due on " + invoice.getDueDate()
                + "; pay it in \"My invoices\" to keep booking. Do not want to continue? Choose \"Cancel membership\" in "
                + "\"My plan\": it then ends on " + membership.getEndDate() + " and nothing more is charged.");
        waitlist.retryFor(member);
    }
}
