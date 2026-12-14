package com.innowise.orderservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderControllerIntegrationTest extends AbstractApiIntegrationTest {

    // ---------- create ----------

    @Test
    void createOrderAssignsUserFromTokenAndReturnsAggregatedResponse() throws Exception {
        stubCurrentUser(USER_ID);
        long laptopId = createItem("Laptop", "1000.00");
        long mouseId = createItem("Mouse", "25.50");

        mockMvc.perform(post("/api/orders").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": 999, "items": [{"itemId": %d, "quantity": 1}, {"itemId": %d, "quantity": 2}]}
                                """.formatted(laptopId, mouseId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.userId").value(USER_ID))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.totalPrice").value(1051.00))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].name").value("Laptop"))
                .andExpect(jsonPath("$.items[1].quantity").value(2))
                .andExpect(jsonPath("$.user.id").value(USER_ID))
                .andExpect(jsonPath("$.user.email").value("user7@example.com"))
                .andExpect(jsonPath("$.userInfoAvailable").value(true));
    }

    @Test
    void createOrderWithInvalidBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/orders").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [{"itemId": 1, "quantity": 0}]}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/orders").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": []}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createOrderWithUnknownItemReturns404() throws Exception {
        mockMvc.perform(post("/api/orders").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(999999, 1)))
                .andExpect(status().isNotFound());
    }

    @Test
    void requestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/orders").with(anonymous()))
                .andExpect(status().isUnauthorized());
    }

    // ---------- read ----------

    @Test
    void ownerAndAdminCanReadOrderOthersCannot() throws Exception {
        stubCurrentUser(USER_ID);
        stubUserById(USER_ID);
        long orderId = createOrder(USER_ID, createItem("Laptop", "1000.00"), 1);

        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(orderId))
                .andExpect(jsonPath("$.items[0].name").value("Laptop"));
        mockMvc.perform(get("/api/orders/{id}", orderId).with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(USER_ID));
        mockMvc.perform(get("/api/orders/{id}", orderId).with(userJwt(OTHER_USER_ID)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getUnknownOrderReturns404() throws Exception {
        mockMvc.perform(get("/api/orders/{id}", 999999).with(adminJwt()))
                .andExpect(status().isNotFound());
    }

    @Test
    void userSeesOnlyOwnOrdersAdminSeesAll() throws Exception {
        stubCurrentUser(USER_ID);
        long itemId = createItem("Laptop", "1000.00");
        createOrder(USER_ID, itemId, 1);
        createOrder(USER_ID, itemId, 2);
        USER_SERVICE.resetAll();
        stubCurrentUser(OTHER_USER_ID);
        createOrder(OTHER_USER_ID, itemId, 3);
        stubUserById(USER_ID);
        stubUserById(OTHER_USER_ID);

        mockMvc.perform(get("/api/orders").with(userJwt(OTHER_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].userId").value(OTHER_USER_ID))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mockMvc.perform(get("/api/orders").with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    void ordersAreFilteredByStatusAndDateRange() throws Exception {
        stubCurrentUser(USER_ID);
        stubUserById(USER_ID);
        long itemId = createItem("Laptop", "1000.00");
        long paidId = createOrder(USER_ID, itemId, 1);
        createOrder(USER_ID, itemId, 1);
        mockMvc.perform(put("/api/orders/{id}", paidId).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"PAID\"}"))
                .andExpect(status().isOk());
        String today = LocalDate.now().toString();
        String tomorrow = LocalDate.now().plusDays(1).toString();

        mockMvc.perform(get("/api/orders").with(adminJwt())
                        .param("status", "PAID")
                        .param("startDate", today)
                        .param("endDate", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(paidId))
                .andExpect(jsonPath("$.content[0].status").value("PAID"));
        mockMvc.perform(get("/api/orders").with(adminJwt()).param("startDate", tomorrow))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/orders").with(adminJwt()).param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void ordersByUserIdAreForAdminOnly() throws Exception {
        stubCurrentUser(USER_ID);
        stubUserById(USER_ID);
        long itemId = createItem("Laptop", "1000.00");
        createOrder(USER_ID, itemId, 1);

        mockMvc.perform(get("/api/orders/user/{userId}", USER_ID).with(adminJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].userId").value(USER_ID));
        mockMvc.perform(get("/api/orders/user/{userId}", USER_ID).with(userJwt(USER_ID)))
                .andExpect(status().isForbidden());
    }

    // ---------- update ----------

    @Test
    void adminReplacesItemsOfCreatedOrderAndTotalIsRecalculated() throws Exception {
        stubCurrentUser(USER_ID);
        stubUserById(USER_ID);
        long laptopId = createItem("Laptop", "1000.00");
        long mouseId = createItem("Mouse", "25.50");
        long orderId = createOrder(USER_ID, laptopId, 1);

        mockMvc.perform(put("/api/orders/{id}", orderId).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items": [{"itemId": %d, "quantity": 4}]}
                                """.formatted(mouseId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPrice").value(102.00))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Mouse"));

        assertThat(orderItemRepository.count()).isEqualTo(1);
    }

    @Test
    void itemsOfPaidOrderCannotBeChanged() throws Exception {
        stubCurrentUser(USER_ID);
        stubUserById(USER_ID);
        long itemId = createItem("Laptop", "1000.00");
        long orderId = createOrder(USER_ID, itemId, 1);
        mockMvc.perform(put("/api/orders/{id}", orderId).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"PAID\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));

        mockMvc.perform(put("/api/orders/{id}", orderId).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(itemId, 5)))
                .andExpect(status().isConflict());
    }

    @Test
    void userCannotUpdateOrders() throws Exception {
        stubCurrentUser(USER_ID);
        long orderId = createOrder(USER_ID, createItem("Laptop", "1000.00"), 1);

        mockMvc.perform(put("/api/orders/{id}", orderId).with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"SHIPPED\"}"))
                .andExpect(status().isForbidden());
    }

    // ---------- soft delete ----------

    @Test
    void deleteIsSoftRowStaysButOrderIsHidden() throws Exception {
        stubCurrentUser(USER_ID);
        long orderId = createOrder(USER_ID, createItem("Laptop", "1000.00"), 1);

        mockMvc.perform(delete("/api/orders/{id}", orderId).with(userJwt(USER_ID)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/orders/{id}", orderId).with(adminJwt()))
                .andExpect(status().isNotFound());
        Boolean deleted = jdbcTemplate.queryForObject(
                "SELECT deleted FROM orders WHERE id = ?", Boolean.class, orderId);
        Integer items = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_items WHERE order_id = ?", Integer.class, orderId);
        assertThat(deleted).isTrue();
        assertThat(items).isEqualTo(1);
    }

    @Test
    void userCannotDeleteSomebodyElsesOrder() throws Exception {
        stubCurrentUser(USER_ID);
        long orderId = createOrder(USER_ID, createItem("Laptop", "1000.00"), 1);

        mockMvc.perform(delete("/api/orders/{id}", orderId).with(userJwt(OTHER_USER_ID)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/orders/{id}", orderId).with(adminJwt()))
                .andExpect(status().isNoContent());
    }
}
