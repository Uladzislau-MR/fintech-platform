package com.innowise.orderservice.service;

import com.innowise.orderservice.client.UserProfile;
import com.innowise.orderservice.dto.OrderCreateRequest;
import com.innowise.orderservice.dto.OrderFilter;
import com.innowise.orderservice.dto.OrderItemRequest;
import com.innowise.orderservice.dto.OrderResponse;
import com.innowise.orderservice.dto.OrderUpdateRequest;
import com.innowise.orderservice.entity.Item;
import com.innowise.orderservice.entity.Order;
import com.innowise.orderservice.entity.OrderItem;
import com.innowise.orderservice.entity.OrderStatus;
import com.innowise.orderservice.exception.ItemNotFoundException;
import com.innowise.orderservice.exception.OrderNotFoundException;
import com.innowise.orderservice.exception.OrderNotModifiableException;
import com.innowise.orderservice.exception.UserServiceUnavailableException;
import com.innowise.orderservice.mapper.OrderMapper;
import com.innowise.orderservice.repository.ItemRepository;
import com.innowise.orderservice.repository.OrderItemRepository;
import com.innowise.orderservice.repository.OrderRepository;
import com.innowise.orderservice.spec.OrderSpecification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ItemRepository itemRepository;
    private final OrderMapper orderMapper;
    private final UserProfileService userProfileService;

    /**
     * Creates an order for the given user (taken from the JWT by the controller) with status CREATED.
     * The total price is calculated from the current item prices.
     */
    @Transactional
    public OrderResponse createOrder(OrderCreateRequest request, Long userId) {
        Order order = new Order();
        order.setUserId(userId);
        order.setStatus(OrderStatus.CREATED);
        fillItems(order, request.items());
        Order saved = orderRepository.save(order);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id) {
        return toResponse(findOrder(id));
    }

    /**
     * Dynamic search by date range and statuses. If userId is not null, only that user's orders are returned
     * (used for USER callers); ADMIN passes null and sees all orders.
     */
    @Transactional(readOnly = true)
    public Page<OrderResponse> findOrders(OrderFilter filter, Long userId, Pageable pageable) {
        Specification<Order> spec = Specification.allOf(
                OrderSpecification.belongsToUser(userId),
                OrderSpecification.createdFrom(filter.startDate()),
                OrderSpecification.createdTo(filter.endDate()),
                OrderSpecification.hasStatusIn(filter.statuses()));
        Map<Long, UserLookup> users = new HashMap<>();
        return orderRepository.findAll(spec, pageable).map(order -> toResponse(order, users));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findOrdersByUserId(Long userId) {
        Map<Long, UserLookup> users = new HashMap<>();
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(order -> toResponse(order, users))
                .toList();
    }

    /**
     * Changes the status and/or replaces the items. Items may only be replaced while the order is CREATED
     * (not yet paid); then the total price is recalculated.
     */
    @Transactional
    public OrderResponse updateOrder(Long id, OrderUpdateRequest request) {
        Order order = findOrder(id);
        if (request.items() != null) {
            if (order.getStatus() != OrderStatus.CREATED) {
                throw new OrderNotModifiableException(
                        "Items of order " + id + " cannot be changed in status " + order.getStatus());
            }
            List<OrderItem> previousItems = List.copyOf(order.getOrderItems());
            order.getOrderItems().clear();
            orderItemRepository.deleteAll(previousItems);
            fillItems(order, request.items());
        }
        if (request.status() != null) {
            order.setStatus(request.status());
        }
        return toResponse(orderRepository.saveAndFlush(order));
    }

    /**
     * Soft delete: Hibernate runs the UPDATE from @SQLDelete, the row stays in the table with deleted = true.
     * The order is loaded without its items on purpose: loaded items would still point to the "removed"
     * order, and Hibernate would refuse to flush.
     */
    @Transactional
    public void deleteOrder(Long id) {
        Order order = orderRepository.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
        orderRepository.delete(order);
    }

    private Order findOrder(Long id) {
        return orderRepository.findWithItemsById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    private void fillItems(Order order, List<OrderItemRequest> requests) {
        Map<Long, Item> items = loadItems(requests.stream().map(OrderItemRequest::itemId).collect(Collectors.toSet()));
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest request : requests) {
            Item item = items.get(request.itemId());
            OrderItem orderItem = new OrderItem();
            orderItem.setItem(item);
            orderItem.setQuantity(request.quantity());
            order.addOrderItem(orderItem);
            total = total.add(item.getPrice().multiply(BigDecimal.valueOf(request.quantity())));
        }
        order.setTotalPrice(total);
    }

    private Map<Long, Item> loadItems(Set<Long> ids) {
        Map<Long, Item> items = itemRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Item::getId, Function.identity()));
        if (items.size() != ids.size()) {
            Collection<Long> missing = new ArrayList<>(ids);
            missing.removeAll(items.keySet());
            throw new ItemNotFoundException(missing);
        }
        return items;
    }

    private OrderResponse toResponse(Order order) {
        return toResponse(order, new HashMap<>());
    }

    /**
     * Adds the owner's profile. users remembers profiles already looked up in this request,
     * so a page of orders of one user asks the cache / userservice only once.
     */
    private OrderResponse toResponse(Order order, Map<Long, UserLookup> users) {
        UserLookup lookup = users.computeIfAbsent(order.getUserId(), this::lookupUser);
        return orderMapper.toResponse(order, lookup.profile(), lookup.available());
    }

    private UserLookup lookupUser(Long userId) {
        try {
            return new UserLookup(userProfileService.getUserProfile(userId), true);
        } catch (UserServiceUnavailableException ex) {
            log.warn("User info temporarily unavailable for user {}: {}", userId, ex.getMessage());
            return new UserLookup(null, false);
        }
    }

    private record UserLookup(UserProfile profile, boolean available) {
    }
}
