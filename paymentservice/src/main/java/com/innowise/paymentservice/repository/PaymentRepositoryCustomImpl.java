package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.dto.PaymentFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Picked up by Spring Data automatically (name = repository fragment + "Impl").
 * Criteria use the Java property names; MongoTemplate maps them to the document fields (order_id, ...).
 */
@RequiredArgsConstructor
public class PaymentRepositoryCustomImpl implements PaymentRepositoryCustom {

    private final MongoTemplate mongoTemplate;

    @Override
    public Page<Payment> findByFilter(PaymentFilter filter, Pageable pageable) {
        List<Criteria> criteria = new ArrayList<>();
        if (filter.userId() != null) {
            criteria.add(Criteria.where("userId").is(filter.userId()));
        }
        if (filter.orderId() != null) {
            criteria.add(Criteria.where("orderId").is(filter.orderId()));
        }
        if (filter.status() != null) {
            criteria.add(Criteria.where("status").is(filter.status()));
        }

        Query query = new Query();
        if (!criteria.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criteria));
        }

        List<Payment> content = mongoTemplate.find(Query.of(query).with(pageable), Payment.class);
        return PageableExecutionUtils.getPage(content, pageable,
                () -> mongoTemplate.count(query, Payment.class));
    }
}
