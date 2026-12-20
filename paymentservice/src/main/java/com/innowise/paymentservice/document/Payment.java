package com.innowise.paymentservice.document;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The collection, its validation schema and indexes are created by Mongock (see the migration package),
 * not by Spring Data (auto-index-creation is off).
 */
@Document(collection = Payment.COLLECTION)
@Getter
@Setter
public class Payment {

    public static final String COLLECTION = "payments";

    public static final String ORDER_ID = "order_id";
    public static final String USER_ID = "user_id";
    public static final String STATUS = "status";
    public static final String TIMESTAMP = "timestamp";
    public static final String PAYMENT_AMOUNT = "payment_amount";

    @Id
    private String id;

    @Field(ORDER_ID)
    private Long orderId;

    @Field(USER_ID)
    private Long userId;

    @Field(STATUS)
    private PaymentStatus status;

    /**
     * When the payment was created.
     */
    @Field(TIMESTAMP)
    private Instant timestamp;

    /**
     * Stored as Decimal128, not double: money must not lose precision, also inside $sum.
     */
    @Field(name = PAYMENT_AMOUNT, targetType = FieldType.DECIMAL128)
    private BigDecimal paymentAmount;
}
