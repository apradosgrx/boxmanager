package com.boxmanager.controller.web;

import org.springframework.ui.Model;

import java.util.function.Supplier;

/** Helpers shared by the pages that show a form. */
final class WebForms {

    /** Model attribute name every form uses (th:object="${form}"). */
    static final String FORM = "form";

    private WebForms() {
    }

    /**
     * Puts the form object on the page: the values the user typed if the page was reached again
     * after a business error (WebExceptionHandler sends them as a flash attribute), otherwise an
     * empty/default form from {@code emptyForm}.
     */
    static <T> T formOrDefault(Model model, Class<T> type, Supplier<T> emptyForm) {
        Object flashed = model.getAttribute(FORM);
        T form = type.isInstance(flashed) ? type.cast(flashed) : emptyForm.get();
        model.addAttribute(FORM, form);
        return form;
    }
}
