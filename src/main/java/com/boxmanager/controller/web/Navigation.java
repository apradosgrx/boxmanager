package com.boxmanager.controller.web;

import com.boxmanager.config.BoxManagerUserDetails;
import com.boxmanager.model.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Used from the templates as {@code @navigation}: builds the menu for the logged-in user's role and
 * tells a template whether to show a link. Works on every page, including error pages.
 */
@Component("navigation")
public class Navigation {

    public List<WebPage> menu() {
        return currentRole()
                .map(role -> Arrays.stream(WebPage.values())
                        .filter(WebPage::isInMenu)
                        .filter(page -> page.allows(role))
                        .filter(page -> !(role == Role.CLIENT && page == WebPage.DASHBOARD)) // their home is My home
                        .toList())
                .orElse(List.of());
    }

    public boolean canAccess(String pageName) {
        WebPage page = WebPage.valueOf(pageName);
        return currentRole().map(page::allows).orElse(false);
    }

    public Optional<Role> currentRole() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof BoxManagerUserDetails user) {
            return Optional.of(user.getRole());
        }
        return Optional.empty();
    }
}
