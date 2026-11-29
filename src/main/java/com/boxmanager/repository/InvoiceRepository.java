package com.boxmanager.repository;

import com.boxmanager.model.Invoice;
import com.boxmanager.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    List<Invoice> findByMemberOrderByIssueDateDesc(Member member);

    List<Invoice> findAllByOrderByIssueDateDesc();
}
