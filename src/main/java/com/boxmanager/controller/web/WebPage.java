package com.boxmanager.controller.web;

import com.boxmanager.model.Role;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * Every page of the web interface and the roles that may open it. This one table drives both the
 * URL rules in SecurityConfig (a forbidden URL gives the 403 page) and the menu in the layout
 * (a role only sees links it may use). The services still check roles for every action.
 */
public enum WebPage {

    DASHBOARD("/dashboard", "Dashboard", true, Role.values()),
    CHECKIN("/checkin", "Check-in", true, Role.RECEPTIONIST),
    LEADERBOARD("/leaderboard", "Leaderboard", true, Role.CLIENT, Role.RECEPTIONIST, Role.HYROX_COACH,
            Role.STRENGTH_COACH, Role.SYS_ADMIN),
    MEMBERS("/members", "Members", true, Role.RECEPTIONIST),
    // Must stay before SCHEDULE: the more specific URL rule has to be registered first.
    SCHEDULE_NEW("/schedule/new", "New session", false, Role.RECEPTIONIST),
    SCHEDULE("/schedule", "Schedule", true, Role.RECEPTIONIST, Role.HYROX_COACH, Role.STRENGTH_COACH),
    SESSIONS("/sessions", "Session detail", false, Role.RECEPTIONIST, Role.HYROX_COACH, Role.STRENGTH_COACH),
    // A coach only gets the record form of their own specialty (business rule 7). Must stay before PERFORMANCE.
    PERFORMANCE_HYROX("/performance/hyrox", "New HYROX record", false, Role.HYROX_COACH),
    PERFORMANCE_STRENGTH("/performance/strength", "New strength record", false, Role.STRENGTH_COACH),
    PERFORMANCE("/performance", "Performance", true, Role.HYROX_COACH, Role.STRENGTH_COACH),
    BILLING("/billing", "Billing", true, Role.FINANCE),
    COACH_PAY("/coach-pay", "Coach pay", true, Role.FINANCE),
    AUDIT("/audit", "Audit log", true, Role.FINANCE, Role.SYS_ADMIN),
    NOTIFICATIONS("/notifications", "Notifications", true, Role.RECEPTIONIST, Role.SYS_ADMIN),
    USERS("/users", "Users", true, Role.SYS_ADMIN),
    // The client's own pages. A client's home replaces the staff dashboard in the menu (see Navigation).
    MY_HOME("/my/home", "Home", true, Role.CLIENT),
    MY_SCHEDULE("/my/schedule", "Schedule", true, Role.CLIENT),
    MY_BOOKINGS("/my/bookings", "Bookings", true, Role.CLIENT),
    MY_PLAN("/my/plan", "Plan", true, Role.CLIENT),
    MY_INVOICES("/my/invoices", "Invoices", true, Role.CLIENT),
    MY_RESULTS("/my/results", "Results", true, Role.CLIENT),
    MY_EMAILS("/my/emails", "E-mails", false, Role.CLIENT), // linked from the profile page
    MY_PROFILE("/my/profile", "Profile", true, Role.CLIENT),
    MY_WAIVER("/my/waiver", "Waiver", false, Role.CLIENT);

    private final String path;
    private final String label;
    private final boolean inMenu;
    private final Set<Role> roles;

    WebPage(String path, String label, boolean inMenu, Role... roles) {
        this.path = path;
        this.label = label;
        this.inMenu = inMenu;
        this.roles = EnumSet.copyOf(Arrays.asList(roles));
    }

    public String getPath() {
        return path;
    }

    public String getLabel() {
        return label;
    }

    public boolean isInMenu() {
        return inMenu;
    }

    public boolean allows(Role role) {
        return roles.contains(role);
    }

    /** Role names for Spring Security's hasAnyRole(...). */
    public String[] roleNames() {
        return roles.stream().map(Role::name).toArray(String[]::new);
    }
}
