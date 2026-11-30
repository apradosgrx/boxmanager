package com.boxmanager.config;

import com.boxmanager.exception.InvalidRequestException;
import com.boxmanager.exception.UnauthorizedActionException;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves {@link ActingUser} parameters: the id of the user the services should check.
 * <ol>
 *   <li>A logged-in user (web form login, or HTTP Basic on the API) always wins.</li>
 *   <li>Otherwise the {@value #HEADER} header is used, but only when {@code boxmanager.api.allow-user-id-header}
 *       is true. It identifies a user WITHOUT a password, so it is off by default (anybody could send the id of
 *       the admin). It is meant for quick tests with Postman or Swagger; otherwise use HTTP Basic.</li>
 * </ol>
 * Controllers never read the header or the session themselves.
 */
public class ActingUserArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String HEADER = "X-User-Id";

    private final boolean allowHeader;

    public ActingUserArgumentResolver(boolean allowHeader) {
        this.allowHeader = allowHeader;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(ActingUser.class)
                && Long.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof BoxManagerUserDetails user) {
            return user.getId();
        }
        String raw = allowHeader ? webRequest.getHeader(HEADER) : null;
        if (raw == null || raw.isBlank()) {
            throw new UnauthorizedActionException(allowHeader
                    ? "Missing " + HEADER + " header or HTTP Basic credentials"
                    : "Send HTTP Basic credentials (the " + HEADER + " header is switched off)");
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            throw new InvalidRequestException(HEADER + " must be a numeric user id");
        }
    }
}
