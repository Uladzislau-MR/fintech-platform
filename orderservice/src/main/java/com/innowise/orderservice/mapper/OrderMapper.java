package com.innowise.orderservice.mapper;

import com.innowise.orderservice.client.UserProfile;
import com.innowise.orderservice.dto.OrderItemResponse;
import com.innowise.orderservice.dto.OrderResponse;
import com.innowise.orderservice.entity.Order;
import com.innowise.orderservice.entity.OrderItem;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface OrderMapper {

    /**
     * Combines the order (from our DB) with the user profile (from userservice or the cache).
     */
    @Mapping(target = "id", source = "order.id")
    @Mapping(target = "userId", source = "order.userId")
    @Mapping(target = "status", source = "order.status")
    @Mapping(target = "totalPrice", source = "order.totalPrice")
    @Mapping(target = "createdAt", source = "order.createdAt")
    @Mapping(target = "updatedAt", source = "order.updatedAt")
    @Mapping(target = "items", source = "order.orderItems")
    @Mapping(target = "user", source = "user")
    @Mapping(target = "userInfoAvailable", source = "userInfoAvailable")
    OrderResponse toResponse(Order order, UserProfile user, boolean userInfoAvailable);

    @Mapping(target = "itemId", source = "item.id")
    @Mapping(target = "name", source = "item.name")
    @Mapping(target = "price", source = "item.price")
    OrderItemResponse toItemResponse(OrderItem orderItem);
}
