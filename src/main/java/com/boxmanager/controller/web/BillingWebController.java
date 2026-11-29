package com.boxmanager.controller.web;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.InvoiceResponse;
import com.boxmanager.dto.PaymentRequest;
import com.boxmanager.model.Invoice;
import com.boxmanager.model.Payment;
import com.boxmanager.service.InvoiceFilter;
import com.boxmanager.service.InvoiceService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Billing pages (FINANCE): invoice list with filters, invoice detail with its payments, and the
 * record-payment form. InvoiceService checks the role, rejects a payment larger than the outstanding
 * amount and writes every payment to the audit log.
 */
@Controller
@RequestMapping("/billing")
public class BillingWebController {

    private final InvoiceService invoiceService;
    private final Clock clock;

    public BillingWebController(InvoiceService invoiceService, Clock clock) {
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    @GetMapping
    public String list(@ActingUser Long actorId, @RequestParam(defaultValue = "ALL") InvoiceFilter filter,
                       Model model) {
        LocalDate today = LocalDate.now(clock);
        List<InvoiceResponse> invoices = invoiceService.list(actorId, filter).stream()
                .map(invoice -> InvoiceResponse.from(invoice, today)).toList();
        model.addAttribute("invoices", invoices);
        model.addAttribute("filter", filter);
        model.addAttribute("filters", InvoiceFilter.values());
        model.addAttribute("outstandingShown", invoices.stream().map(InvoiceResponse::outstanding)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        return "billing/list";
    }

    @GetMapping("/invoices/{id}")
    public String detail(@ActingUser Long actorId, @PathVariable Long id, Model model) {
        InvoiceResponse invoice = addInvoice(actorId, id, model);
        // Suggest paying the full outstanding amount; the user can change it for a partial payment.
        WebForms.formOrDefault(model, PaymentRequest.class, () -> new PaymentRequest(invoice.outstanding()));
        return "billing/detail";
    }

    @PostMapping("/invoices/{id}/payments")
    public String pay(@ActingUser Long actorId, @PathVariable Long id,
                      @Valid @ModelAttribute(WebForms.FORM) PaymentRequest form, BindingResult result,
                      Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            addInvoice(actorId, id, model);
            return "billing/detail";
        }
        Payment payment = invoiceService.recordPayment(actorId, id, form.amount());
        Invoice invoice = payment.getInvoice();
        BigDecimal left = invoice.outstanding();
        redirect.addFlashAttribute("successMessage", "Payment of " + WebFormat.euros(payment.getAmount())
                + " recorded for " + invoice.getCode() + ". "
                + (left.signum() == 0 ? "The invoice is now fully paid." : "Still outstanding: " + WebFormat.euros(left) + "."));
        return "redirect:/billing/invoices/" + id;
    }

    private InvoiceResponse addInvoice(Long actorId, Long id, Model model) {
        InvoiceResponse invoice = InvoiceResponse.from(invoiceService.get(actorId, id), LocalDate.now(clock));
        model.addAttribute("invoice", invoice);
        return invoice;
    }
}
