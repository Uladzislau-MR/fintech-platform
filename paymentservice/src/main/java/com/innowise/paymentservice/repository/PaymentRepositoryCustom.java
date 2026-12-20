package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.dto.PaymentFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface PaymentRepositoryCustom {

    /**
     * Dynamic search: only the filter fields that are not null are used.
     */
    Page<Payment> findByFilter(PaymentFilter filter, Pageable pageable);
}
