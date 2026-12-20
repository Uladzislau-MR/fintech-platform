package com.innowise.paymentservice.mapper;

import com.innowise.paymentservice.document.Payment;
import com.innowise.paymentservice.dto.PaymentRequest;
import com.innowise.paymentservice.dto.PaymentResponse;
import com.innowise.paymentservice.event.PaymentCompletedEvent;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PaymentMapper {

    /**
     * id, userId, status and timestamp are set by the service, never taken from the request.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "timestamp", ignore = true)
    Payment toDocument(PaymentRequest request);

    PaymentResponse toResponse(Payment payment);

    @Mapping(target = "eventType", constant = PaymentCompletedEvent.TYPE)
    @Mapping(target = "paymentId", source = "id")
    PaymentCompletedEvent toCompletedEvent(Payment payment);
}
