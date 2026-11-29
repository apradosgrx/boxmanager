package com.boxmanager.controller.web;

import com.boxmanager.exception.BoxManagerException;
import com.boxmanager.exception.UnauthorizedActionException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.net.URI;
import java.util.Optional;

/**
 * Error handling for the HTML pages only (the REST API has GlobalExceptionHandler).
 * <ul>
 *   <li>UnauthorizedActionException → the 403 page.</li>
 *   <li>Not found → the 404 page.</li>
 *   <li>Other business errors after a form submit → back to the same page with a red alert,
 *       e.g. "Sofia Navarro has an overdue invoice". The values the user typed are sent back too
 *       (see {@link WebForms}), so the form does not come back empty.</li>
 *   <li>Anything unexpected → a generic error page. Stack traces are only logged, never shown.</li>
 * </ul>
 */
@ControllerAdvice(basePackages = "com.boxmanager.controller.web")
public class WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(WebExceptionHandler.class);
    static final String ERROR_MESSAGE = "errorMessage";
    private static final String SUBMITTED_FORM_BINDER = WebExceptionHandler.class.getName() + ".formBinder";

    /**
     * Remembers the binder of a submitted form (model attribute "form"). If the service then
     * rejects the action, {@link #business} can send the typed values back to the form page.
     */
    @InitBinder(WebForms.FORM)
    public void rememberSubmittedForm(WebDataBinder binder, HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod()) && request.getAttribute(SUBMITTED_FORM_BINDER) == null) {
            request.setAttribute(SUBMITTED_FORM_BINDER, binder);
        }
    }

    @ExceptionHandler(UnauthorizedActionException.class)
    public ModelAndView forbidden(UnauthorizedActionException ex, HttpServletRequest request) {
        log.error("Access denied on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return errorPage("error/403", HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(BoxManagerException.class)
    public ModelAndView business(BoxManagerException ex, HttpServletRequest request) {
        log.error("{} on {} {}: {}", ex.getClass().getSimpleName(), request.getMethod(),
                request.getRequestURI(), ex.getMessage());
        if (ex.getStatus() == HttpStatus.NOT_FOUND) {
            return errorPage("error/404", HttpStatus.NOT_FOUND, ex.getMessage());
        }
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            Optional<String> back = sameSiteReferer(request);
            if (back.isPresent()) {
                var flash = RequestContextUtils.getOutputFlashMap(request);
                flash.put(ERROR_MESSAGE, ex.getMessage());
                submittedForm(request).ifPresent(form -> flash.put(WebForms.FORM, form));
                return new ModelAndView("redirect:" + back.get());
            }
        }
        return errorPage("error", ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView unexpected(Exception ex, HttpServletRequest request) {
        HttpStatusCode status = ex instanceof ErrorResponse response
                ? response.getStatusCode() : HttpStatus.INTERNAL_SERVER_ERROR;
        if (status.is5xxServerError()) {
            log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
            return errorPage("error", status, "Something went wrong. Please try again.");
        }
        log.error("{} on {} {}: {}", ex.getClass().getSimpleName(), request.getMethod(),
                request.getRequestURI(), ex.getMessage());
        String view = status.value() == HttpStatus.NOT_FOUND.value() ? "error/404" : "error";
        return errorPage(view, status, "The request could not be processed. Check the address and the form values.");
    }

    private static Optional<Object> submittedForm(HttpServletRequest request) {
        return request.getAttribute(SUBMITTED_FORM_BINDER) instanceof WebDataBinder binder
                ? Optional.ofNullable(binder.getTarget()) : Optional.empty();
    }

    private static ModelAndView errorPage(String view, HttpStatusCode status, String message) {
        ModelAndView page = new ModelAndView(view);
        page.setStatus(status);
        HttpStatus known = HttpStatus.resolve(status.value());
        page.addObject("status", status.value());
        page.addObject("error", known == null ? "Error" : known.getReasonPhrase());
        page.addObject("message", message);
        return page;
    }

    /**
     * The page the form was submitted from, as a local path (never another site, so it cannot be
     * used as an open redirect).
     */
    static Optional<String> sameSiteReferer(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null || referer.isBlank()) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = URI.create(referer);
        } catch (IllegalArgumentException e) {
            log.error("Ignoring malformed Referer header: {}", e.getMessage());
            return Optional.empty();
        }
        if (uri.getHost() != null && !uri.getHost().equalsIgnoreCase(request.getServerName())) {
            return Optional.empty();
        }
        String path = uri.getRawPath();
        if (path == null || !path.startsWith("/") || path.startsWith("//")) {
            return Optional.empty();
        }
        return Optional.of(uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery());
    }
}
