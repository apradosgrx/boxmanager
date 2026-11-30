package com.boxmanager.repository;

import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByMemberOrderByIssueDateDesc(Member member);

    List<Invoice> findAllByOrderByIssueDateDesc();

    /** The highest invoice code in use, e.g. "INV-00012" (zero-padded, so text order = number order). */
    @Query("select max(i.code) from Invoice i")
    Optional<String> findHighestCode();
}
