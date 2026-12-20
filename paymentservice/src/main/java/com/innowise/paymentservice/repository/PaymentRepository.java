package com.innowise.paymentservice.repository;

import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.document.PaymentStatus;
import org.springframework.data.mongodb.repository.Aggregation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;

public interface PaymentRepository extends MongoRepository<Payment, String>, PaymentRepositoryCustom {

    boolean existsByOrderIdAndStatusIn(Long orderId, Collection<PaymentStatus> statuses);

    /**
     * Sum of successful payments of one user with timestamp in [from, to). Null if there are none.
     */
    @Aggregation(pipeline = {
            "{ $match: { user_id: ?0, status: 'SUCCESS', timestamp: { $gte: ?1, $lt: ?2 } } }",
            "{ $group: { _id: null, total: { $sum: '$payment_amount' } } }"
    })
    BigDecimal sumSuccessfulByUserId(Long userId, Instant from, Instant to);

    /**
     * Sum of successful payments of all users with timestamp in [from, to). Null if there are none.
     */
    @Aggregation(pipeline = {
            "{ $match: { status: 'SUCCESS', timestamp: { $gte: ?0, $lt: ?1 } } }",
            "{ $group: { _id: null, total: { $sum: '$payment_amount' } } }"
    })
    BigDecimal sumSuccessful(Instant from, Instant to);
}
