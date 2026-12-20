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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final long USER_ID = 7L;
    private static final UserProfile PROFILE =
            new UserProfile(USER_ID, "Shura", "Balaganov", LocalDate.of(1990, 5, 15), "shura@example.com", true);

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private ItemRepository itemRepository;
    @Mock
    private UserProfileService userProfileService;

    private final OrderMapper orderMapper = Mappers.getMapper(OrderMapper.class);

    private OrderService orderService;
    private Item laptop;
    private Item mouse;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(orderRepository, orderItemRepository, itemRepository, orderMapper,
                userProfileService);
        laptop = ItemServiceTest.item(1L, "Laptop", "1000.00");
        mouse = ItemServiceTest.item(2L, "Mouse", "25.50");
    }

    // ---------- create ----------

    @Test
    void createOrderCalculatesTotalAndEmbedsUserProfile() {
        when(itemRepository.findAllById(anyIterable())).thenReturn(List.of(laptop, mouse));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
            Order order = inv.getArgument(0);
            order.setId(100L);
            return order;
        });
        when(userProfileService.getUserProfile(USER_ID)).thenReturn(PROFILE);

        OrderResponse response = orderService.createOrder(new OrderCreateRequest(List.of(
                new OrderItemRequest(1L, 1), new OrderItemRequest(2L, 2))), USER_ID);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.userId()).isEqualTo(USER_ID);
        assertThat(response.status()).isEqualTo(OrderStatus.CREATED);
        assertThat(response.totalPrice()).isEqualByComparingTo("1051.00");
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().getFirst().name()).isEqualTo("Laptop");
        assertThat(response.items().get(1).quantity()).isEqualTo(2);
        assertThat(response.user()).isEqualTo(PROFILE);
        assertThat(response.userInfoAvailable()).isTrue();
    }

    @Test
    void createOrderWithUnknownItemFails() {
        when(itemRepository.findAllById(anyIterable())).thenReturn(List.of(laptop));

        OrderCreateRequest request = new OrderCreateRequest(List.of(
                new OrderItemRequest(1L, 1), new OrderItemRequest(99L, 1)));

        assertThatThrownBy(() -> orderService.createOrder(request, USER_ID))
                .isInstanceOf(ItemNotFoundException.class)
                .hasMessageContaining("99");
        verify(orderRepository, never()).save(any());
    }

    // ---------- read ----------

    @Test
    void getOrderReturnsFallbackWhenUserServiceIsUnavailable() {
        when(orderRepository.findWithItemsById(100L)).thenReturn(Optional.of(order(100L, OrderStatus.PAID)));
        when(userProfileService.getUserProfile(USER_ID))
                .thenThrow(new UserServiceUnavailableException("down", null));

        OrderResponse response = orderService.getOrder(100L);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.items()).hasSize(1);
        assertThat(response.user()).isNull();
        assertThat(response.userInfoAvailable()).isFalse();
    }

    @Test
    void getUnknownOrderFails() {
        when(orderRepository.findWithItemsById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getOrder(5L)).isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void findOrdersLooksUpEachUserOnlyOnce() {
        PageRequest pageable = PageRequest.of(0, 10);
        when(orderRepository.findAll(any(Specification.class), eq(pageable))).thenReturn(
                new PageImpl<>(List.of(order(1L, OrderStatus.CREATED), order(2L, OrderStatus.PAID)), pageable, 2));
        when(userProfileService.getUserProfile(USER_ID)).thenReturn(PROFILE);

        Page<OrderResponse> page = orderService.findOrders(
                new OrderFilter(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), List.of(OrderStatus.PAID)),
                USER_ID, pageable);

        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent()).allMatch(order -> PROFILE.equals(order.user()));
        verify(userProfileService, times(1)).getUserProfile(USER_ID);
    }

    @Test
    void findOrdersByUserIdMapsAllOrders() {
        when(orderRepository.findByUserIdOrderByCreatedAtDesc(USER_ID))
                .thenReturn(List.of(order(1L, OrderStatus.CREATED), order(2L, OrderStatus.SHIPPED)));
        when(userProfileService.getUserProfile(USER_ID)).thenReturn(PROFILE);

        List<OrderResponse> orders = orderService.findOrdersByUserId(USER_ID);

        assertThat(orders).extracting(OrderResponse::id).containsExactly(1L, 2L);
        assertThat(orders).allMatch(OrderResponse::userInfoAvailable);
    }

    // ---------- update ----------

    @Test
    void updateOrderReplacesItemsAndRecalculatesTotalWhileCreated() {
        Order order = order(100L, OrderStatus.CREATED);
        List<OrderItem> oldItems = List.copyOf(order.getOrderItems());
        when(orderRepository.findWithItemsById(100L)).thenReturn(Optional.of(order));
        when(itemRepository.findAllById(anyIterable())).thenReturn(List.of(mouse));
        when(orderRepository.saveAndFlush(order)).thenReturn(order);
        when(userProfileService.getUserProfile(USER_ID)).thenReturn(PROFILE);

        OrderResponse response = orderService.updateOrder(100L,
                new OrderUpdateRequest(OrderStatus.PAID, List.of(new OrderItemRequest(2L, 4))));

        verify(orderItemRepository).deleteAll(oldItems);
        assertThat(response.status()).isEqualTo(OrderStatus.PAID);
        assertThat(response.totalPrice()).isEqualByComparingTo("102.00");
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.name()).isEqualTo("Mouse");
            assertThat(item.quantity()).isEqualTo(4);
        });
    }

    @Test
    void updateOrderChangesOnlyStatusWhenNoItemsGiven() {
        Order order = order(100L, OrderStatus.PAID);
        when(orderRepository.findWithItemsById(100L)).thenReturn(Optional.of(order));
        when(orderRepository.saveAndFlush(order)).thenReturn(order);
        when(userProfileService.getUserProfile(USER_ID)).thenReturn(PROFILE);

        OrderResponse response = orderService.updateOrder(100L, new OrderUpdateRequest(OrderStatus.SHIPPED, null));

        assertThat(response.status()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(response.totalPrice()).isEqualByComparingTo("1000.00");
        verify(orderItemRepository, never()).deleteAll(any());
    }

    @Test
    void updateItemsOfPaidOrderFails() {
        when(orderRepository.findWithItemsById(100L)).thenReturn(Optional.of(order(100L, OrderStatus.PAID)));

        OrderUpdateRequest request = new OrderUpdateRequest(null, List.of(new OrderItemRequest(2L, 1)));

        assertThatThrownBy(() -> orderService.updateOrder(100L, request))
                .isInstanceOf(OrderNotModifiableException.class);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateUnknownOrderFails() {
        when(orderRepository.findWithItemsById(5L)).thenReturn(Optional.empty());

        OrderUpdateRequest request = new OrderUpdateRequest(OrderStatus.PAID, null);

        assertThatThrownBy(() -> orderService.updateOrder(5L, request)).isInstanceOf(OrderNotFoundException.class);
    }

    // ---------- delete ----------

    @Test
    void deleteOrderDelegatesToSoftDelete() {
        Order order = order(100L, OrderStatus.CREATED);
        when(orderRepository.findById(100L)).thenReturn(Optional.of(order));

        orderService.deleteOrder(100L);

        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).delete(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(100L);
    }

    @Test
    void deleteUnknownOrderFails() {
        when(orderRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.deleteOrder(5L)).isInstanceOf(OrderNotFoundException.class);
        verify(orderRepository, never()).delete(any(Order.class));
    }

    private Order order(Long id, OrderStatus status) {
        Order order = new Order();
        order.setId(id);
        order.setUserId(USER_ID);
        order.setStatus(status);
        order.setTotalPrice(new BigDecimal("1000.00"));
        OrderItem orderItem = new OrderItem();
        orderItem.setId(id * 10);
        orderItem.setItem(laptop);
        orderItem.setQuantity(1);
        order.addOrderItem(orderItem);
        return order;
    }
}
