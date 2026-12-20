package com.innowise.paymentservice;

import com.innowise.paymentservice.document.Payment;
import com.mongodb.MongoWriteException;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The collection, its validation schema and the indexes are created by the Mongock change units on startup.
 */
@SpringBootTest
class MongockMigrationIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MongoTemplate mongoTemplate;

    @Test
    void indexesAreCreated() {
        List<String> names = mongoTemplate.indexOps(Payment.COLLECTION).getIndexInfo().stream()
                .map(IndexInfo::getName)
                .toList();

        assertThat(names).contains(
                "idx_payments_user_id",
                "idx_payments_order_id",
                "idx_payments_status",
                "idx_payments_status_timestamp",
                "idx_payments_user_status_timestamp");
    }

    @Test
    void changeUnitsAreRecordedAsExecuted() {
        List<String> executed = mongoTemplate.getCollection("mongockChangeLog")
                .find(new Document("state", "EXECUTED"))
                .map(document -> document.getString("changeId"))
                .into(new java.util.ArrayList<>());

        assertThat(executed).contains("001-create-payments-collection", "002-create-payments-indexes");
    }

    @Test
    void schemaRejectsInvalidDocuments() {
        var payments = mongoTemplate.getCollection(Payment.COLLECTION);

        // unknown status
        assertThatThrownBy(() -> payments.insertOne(validDocument().append(Payment.STATUS, "PAID")))
                .isInstanceOf(MongoWriteException.class);
        // amount as a string
        assertThatThrownBy(() -> payments.insertOne(validDocument().append(Payment.PAYMENT_AMOUNT, "10")))
                .isInstanceOf(MongoWriteException.class);
        // required field missing
        Document withoutUser = validDocument();
        withoutUser.remove(Payment.USER_ID);
        assertThatThrownBy(() -> payments.insertOne(withoutUser)).isInstanceOf(MongoWriteException.class);

        payments.insertOne(validDocument());
        payments.deleteMany(new Document(Payment.ORDER_ID, 999_999L));
    }

    private static Document validDocument() {
        return new Document(Payment.ORDER_ID, 999_999L)
                .append(Payment.USER_ID, 1L)
                .append(Payment.STATUS, "PENDING")
                .append(Payment.TIMESTAMP, new Date())
                .append(Payment.PAYMENT_AMOUNT, new Decimal128(new BigDecimal("10.00")));
    }
}
