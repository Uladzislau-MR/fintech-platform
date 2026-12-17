package com.innowise.orderservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ItemControllerIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void adminCreatesItemAnyoneCanBrowse() throws Exception {
        mockMvc.perform(post("/api/items").with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Laptop\", \"price\": 999.99}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Laptop"))
                .andExpect(jsonPath("$.price").value(999.99))
                .andExpect(jsonPath("$.createdAt").exists());

        mockMvc.perform(get("/api/items").with(anonymous()).param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name").value("Laptop"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void userCannotChangeCatalog() throws Exception {
        long itemId = createItem("Laptop", "999.99");

        mockMvc.perform(post("/api/items").with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Mouse\", \"price\": 10}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/items/{id}", itemId).with(userJwt(USER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Cheap\", \"price\": 1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/items/{id}", itemId).with(userJwt(USER_ID)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidItemReturns400() throws Exception {
        mockMvc.perform(post("/api/items").with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\", \"price\": -5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void adminUpdatesItem() throws Exception {
        long itemId = createItem("Laptop", "999.99");

        mockMvc.perform(put("/api/items/{id}", itemId).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Gaming laptop\", \"price\": 1500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.name").value("Gaming laptop"))
                .andExpect(jsonPath("$.price").value(1500));
    }

    @Test
    void updateOrDeleteUnknownItemReturns404() throws Exception {
        mockMvc.perform(put("/api/items/{id}", 999999).with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"X\", \"price\": 1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/items/{id}", 999999).with(adminJwt()))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminDeletesUnusedItem() throws Exception {
        long itemId = createItem("Laptop", "999.99");

        mockMvc.perform(delete("/api/items/{id}", itemId).with(adminJwt()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/items"))
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void itemUsedInOrderCannotBeDeleted() throws Exception {
        stubCurrentUser(USER_ID);
        long itemId = createItem("Laptop", "999.99");
        createOrder(USER_ID, itemId, 1);

        mockMvc.perform(delete("/api/items/{id}", itemId).with(adminJwt()))
                .andExpect(status().isConflict());
    }
}
