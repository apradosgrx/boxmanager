package com.boxmanager.service;

import com.boxmanager.dto.ValidPasswordValidator;
import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.MemberNotFoundException;
import com.boxmanager.model.Member;
import com.boxmanager.model.Person;
import com.boxmanager.model.Role;
import com.boxmanager.model.Waiver;
import com.boxmanager.repository.MemberRepository;
import com.boxmanager.repository.PersonRepository;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Clients (members): registration at the front desk, self sign-up on the website, search and detail.
 */
@Service
@Transactional
public class MemberService {

    private final MemberRepository members;
    private final PersonRepository people;
    private final PasswordEncoder passwordEncoder;
    private final NotificationSender notifier;
    private final AccessControl access;
    private final Clock clock;

    public MemberService(MemberRepository members, PersonRepository people, PasswordEncoder passwordEncoder,
                         NotificationSender notifier, AccessControl access, Clock clock) {
        this.clock = clock;
        this.members = members;
        this.people = people;
        this.passwordEncoder = passwordEncoder;
        this.notifier = notifier;
        this.access = access;
    }

    /** Registers a member at the front desk, without an online account. Gives them the next code: MEM-0001, … */
    public Member register(Long actorId, String firstName, String lastName, String email, String phone) {
        return register(actorId, firstName, lastName, email, phone, null, null);
    }

    /**
     * Registers a member at the front desk (RECEPTIONIST). If a username and password are given, the member
     * also gets an online account and can log in as a client.
     */
    public Member register(Long actorId, String firstName, String lastName, String email, String phone,
                           String username, String password) {
        access.require(actorId, Role.RECEPTIONIST);
        boolean hasUsername = username != null && !username.isBlank();
        boolean hasPassword = password != null && !password.isBlank();
        if (hasUsername != hasPassword) {
            throw new InvalidRequestException("Give both a username and a password for the online account, or neither");
        }
        Member member = newMember(firstName, lastName, email, phone);
        if (hasUsername) {
            giveLogin(member, username, password);
        }
        return members.save(member);
    }

    /**
     * A client signs up on the website (no one is logged in yet, so there is no actor). They always get a
     * login: they choose their username and password.
     */
    public Member signUp(String firstName, String lastName, String email, String phone,
                         String username, String password) {
        return signUp(firstName, lastName, email, phone, username, password, false);
    }

    /**
     * Sign-up from the website. {@code acceptedTerms} says the client ticked the liability waiver and the
     * data-protection notice; the website refuses to sign up anybody who did not (see RegistrationWebController).
     */
    public Member signUp(String firstName, String lastName, String email, String phone,
                         String username, String password, boolean acceptedTerms) {
        requireValidPassword(password);
        if (people.existsByEmailIgnoreCase(email.trim())) {
            throw new InvalidRequestException("That email is already registered. If it is yours, ask the front desk "
                    + "to set up your online access");
        }
        Member member = newMember(firstName, lastName, email.trim(), phone);
        giveLogin(member, username, password);
        if (acceptedTerms) {
            member.signWaiver(LocalDateTime.now(clock), Waiver.CHANNEL_ONLINE, true);
        }
        Member saved = members.save(member);
        notifier.send(saved, NotificationSender.CHANNEL_WELCOME, "Welcome to BoxManager! Your account is ready: log in "
                + "with this e-mail address. Next step: choose a plan in \"My plan\", then book your classes in "
                + "\"Schedule\". We will e-mail you a confirmation for every booking.");
        return saved;
    }

    /** A client accepts the current liability waiver and the data-protection notice in their account. */
    public Member acceptWaiver(Long actorId) {
        Person actor = access.require(actorId, Role.CLIENT);
        Member member = findMember(actor.getId());
        member.signWaiver(LocalDateTime.now(clock), Waiver.CHANNEL_ONLINE, true);
        return members.save(member);
    }

    /** The front desk records that a client signed the waiver on paper. */
    public Member recordPaperWaiver(Long actorId, Long memberId) {
        access.require(actorId, Role.RECEPTIONIST);
        Member member = findMember(memberId);
        member.signWaiver(LocalDateTime.now(clock), Waiver.CHANNEL_PAPER, true);
        return members.save(member);
    }

    /** A client changes their own name, phone and reminder choice (the email is their login, so it stays). */
    public Member updateOwnDetails(Long actorId, String firstName, String lastName, String phone,
                                   boolean remindersEnabled, boolean showOnLeaderboard) {
        Person actor = access.require(actorId, Role.CLIENT);
        Member member = findMember(actor.getId());
        member.updateDetails(firstName.trim(), lastName.trim(), member.getEmail(), blankToNull(phone));
        member.setRemindersEnabled(remindersEnabled);
        member.setShowOnLeaderboard(showOnLeaderboard);
        return members.save(member);
    }

    /** Anyone who is logged in changes their own password; they must give the current one first. */
    public void changePassword(Long actorId, String currentPassword, String newPassword) {
        Person actor = access.requireActor(actorId);
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, actor.getPasswordHash())) {
            throw new InvalidRequestException("Your current password is not correct");
        }
        requireValidPassword(newPassword);
        actor.assignLogin(actor.getUsername(), passwordEncoder.encode(newPassword));
        people.save(actor);
    }

    /**
     * A password needs 8 to 72 characters and at most 72 bytes (BCrypt reads at most 72 bytes; an emoji takes
     * 4). The rule is the same one the forms use ({@link ValidPasswordValidator}).
     */
    static void requireValidPassword(String password) {
        ValidPasswordValidator.problem(password).ifPresent(problem -> {
            throw new InvalidRequestException("The password " + problem);
        });
    }

    private Member newMember(String firstName, String lastName, String email, String phone) {
        Member member = new Member(firstName, lastName, email, blankToNull(phone));
        member.assignMemberCode(nextMemberNumber());
        return member;
    }

    /** One more than the highest code in use, so codes stay unique even after a member is deleted. */
    private long nextMemberNumber() {
        return members.findHighestMemberCode()
                .map(code -> Long.parseLong(code.substring("MEM-".length())) + 1)
                .orElse(1L);
    }

    private void giveLogin(Member member, String username, String password) {
        String name = username.trim();
        if (people.existsByUsernameIgnoreCase(name)) {
            throw new InvalidRequestException("The username '" + name + "' is already taken");
        }
        member.assignLogin(name, passwordEncoder.encode(password));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    @Transactional(readOnly = true)
    public List<Member> search(Long actorId, String query) {
        access.requireStaff(actorId);
        if (query == null || query.isBlank()) {
            return members.findAll(Sort.by("lastName", "firstName"));
        }
        String q = query.trim();
        return members.findByFirstNameContainingIgnoreCaseOrLastNameContainingIgnoreCaseOrMemberCodeContainingIgnoreCase(q, q, q);
    }

    @Transactional(readOnly = true)
    public Member get(Long actorId, Long memberId) {
        Person actor = access.requireActor(actorId);
        Member member = findMember(memberId);
        access.requireCanView(actor, member);
        return member;
    }

    Member findMember(Long memberId) {
        return members.findById(memberId)
                .orElseThrow(() -> new MemberNotFoundException("Member not found: " + memberId));
    }
}
