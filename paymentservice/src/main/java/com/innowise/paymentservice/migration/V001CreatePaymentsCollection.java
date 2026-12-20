package com.innowise.paymentservice.migration;

import com.innowise.paymentservice.document.Payment;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.springframework.data.mongodb.core.CollectionOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.schema.MongoJsonSchema;
import org.springframework.data.mongodb.core.validation.Validator;

import java.util.List;

import static org.springframework.data.mongodb.core.schema.JsonSchemaProperty.date;
import static org.springframework.data.mongodb.core.schema.JsonSchemaProperty.decimal128;
import static org.springframework.data.mongodb.core.schema.JsonSchemaProperty.int64;
import static org.springframework.data.mongodb.core.schema.JsonSchemaProperty.string;

/**
 * Creates the payments collection with a validation schema: MongoDB itself rejects documents
 * without the required fields or with wrong types / an unknown status.
 */
@ChangeUnit(id = "001-create-payments-collection", order = "001", author = "radkevich")
public class V001CreatePaymentsCollection {

    @Execution
    public void createCollection(MongoTemplate mongoTemplate) {
        MongoJsonSchema schema = MongoJsonSchema.builder()
                .required(Payment.ORDER_ID, Payment.USER_ID, Payment.STATUS, Payment.TIMESTAMP, Payment.PAYMENT_AMOUNT)
                .properties(
                        int64(Payment.ORDER_ID),
                        int64(Payment.USER_ID),
                        string(Payment.STATUS).possibleValues(List.of("PENDING", "SUCCESS", "FAILED")),
                        date(Payment.TIMESTAMP),
                        decimal128(Payment.PAYMENT_AMOUNT))
                .build();

        mongoTemplate.createCollection(Payment.COLLECTION,
                CollectionOptions.empty().validator(Validator.schema(schema)).strictValidation().failOnValidationError());
    }

    @RollbackExecution
    public void rollback(MongoTemplate mongoTemplate) {
        mongoTemplate.dropCollection(Payment.COLLECTION);
    }
}
