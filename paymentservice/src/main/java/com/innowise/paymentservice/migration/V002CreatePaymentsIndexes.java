package com.innowise.paymentservice.migration;

import com.innowise.paymentservice.document.Payment;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;

import java.util.List;

/**
 * Indexes for the filters (user, order, status) and for the summaries
 * (successful payments of a user in a date range).
 */
@ChangeUnit(id = "002-create-payments-indexes", order = "002", author = "radkevich")
public class V002CreatePaymentsIndexes {

    static final String IDX_USER_ID = "idx_payments_user_id";
    static final String IDX_ORDER_ID = "idx_payments_order_id";
    static final String IDX_STATUS = "idx_payments_status";
    static final String IDX_STATUS_TIMESTAMP = "idx_payments_status_timestamp";
    static final String IDX_USER_STATUS_TIMESTAMP = "idx_payments_user_status_timestamp";

    @Execution
    public void createIndexes(MongoTemplate mongoTemplate) {
        IndexOperations indexes = mongoTemplate.indexOps(Payment.COLLECTION);
        indexes.createIndex(new Index(Payment.USER_ID, Sort.Direction.ASC).named(IDX_USER_ID));
        indexes.createIndex(new Index(Payment.ORDER_ID, Sort.Direction.ASC).named(IDX_ORDER_ID));
        indexes.createIndex(new Index(Payment.STATUS, Sort.Direction.ASC).named(IDX_STATUS));
        // platform summary: status = SUCCESS and timestamp in range
        indexes.createIndex(new Index(Payment.STATUS, Sort.Direction.ASC)
                .on(Payment.TIMESTAMP, Sort.Direction.ASC)
                .named(IDX_STATUS_TIMESTAMP));
        // user summary: user_id, status = SUCCESS and timestamp in range
        indexes.createIndex(new Index(Payment.USER_ID, Sort.Direction.ASC)
                .on(Payment.STATUS, Sort.Direction.ASC)
                .on(Payment.TIMESTAMP, Sort.Direction.ASC)
                .named(IDX_USER_STATUS_TIMESTAMP));
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        IndexOperations indexes = mongoTemplate.indexOps(Payment.COLLECTION);
        List.of(IDX_USER_ID, IDX_ORDER_ID, IDX_STATUS, IDX_STATUS_TIMESTAMP, IDX_USER_STATUS_TIMESTAMP)
                .forEach(indexes::dropIndex);
    }
}
