package com.boxmanager.controller;

import com.boxmanager.config.ActingUser;
import com.boxmanager.dto.BookingResponse;
import com.boxmanager.dto.InvoiceResponse;
import com.boxmanager.dto.MemberResponse;
import com.boxmanager.dto.RegisterMemberRequest;
import com.boxmanager.model.Member;
import com.boxmanager.service.BookingService;
import com.boxmanager.service.InvoiceService;
import com.boxmanager.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/members")
@Tag(name = "Members")
public class MemberController {

    private final MemberService memberService;
    private final BookingService bookingService;
    private final InvoiceService invoiceService;
    private final Clock clock;

    public MemberController(MemberService memberService, BookingService bookingService,
                            InvoiceService invoiceService, Clock clock) {
        this.memberService = memberService;
        this.bookingService = bookingService;
        this.invoiceService = invoiceService;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "List members, optionally searching by name or member code")
    public List<MemberResponse> search(@ActingUser Long actorId, @RequestParam(required = false) String q) {
        return memberService.search(actorId, q).stream().map(MemberResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a member (RECEPTIONIST); a code like MEM-0005 is assigned")
    public MemberResponse register(@ActingUser Long actorId, @Valid @RequestBody RegisterMemberRequest request) {
        return MemberResponse.from(memberService.register(actorId, request.firstName(), request.lastName(),
                request.email(), request.phone()));
    }

    @GetMapping("/{id}")
    public MemberResponse get(@ActingUser Long actorId, @PathVariable Long id) {
        return MemberResponse.from(memberService.get(actorId, id));
    }

    @GetMapping("/{id}/bookings")
    public List<BookingResponse> bookings(@ActingUser Long actorId, @PathVariable Long id) {
        return bookingService.listForMember(actorId, id).stream().map(BookingResponse::from).toList();
    }

    @GetMapping("/{id}/invoices")
    @Operation(summary = "Invoices of a member (RECEPTIONIST, FINANCE, or the client themself)")
    public List<InvoiceResponse> invoices(@ActingUser Long actorId, @PathVariable Long id) {
        Member member = memberService.get(actorId, id);
        LocalDate today = LocalDate.now(clock);
        return invoiceService.listForMember(actorId, member).stream()
                .map(invoice -> InvoiceResponse.from(invoice, today)).toList();
    }
}
