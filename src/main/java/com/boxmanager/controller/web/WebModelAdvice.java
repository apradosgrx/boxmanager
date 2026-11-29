package com.boxmanager.controller.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Adds values every web page needs. {@code currentPath} highlights the active menu item. */
@ControllerAdvice(basePackages = "com.boxmanager.controller.web")
public class WebModelAdvice {

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }
}
