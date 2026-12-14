package com.innowise.userservice.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Role-based access: ADMIN may do everything, USER only works with own data,
 * and the user id is always taken from the token, never from the request.
 */
class SecurityIntegrationTest extends AbstractApiIntegrationTest {

    // ---------- authentication ----------

    @Test
    void requestWithoutTokenReturns401Test() throws Exception {
        mockMvc.perform(get("/api/users/me").with(anonymous()))
                .andExpect(status().isUnauthorized());
    }

    // ---------- admin-only endpoints ----------

    @Test
    void userCannotListUsersTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");

        mockMvc.perform(get("/api/users").with(userJwt(userId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void userCannotReadOtherUserByIdTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        long otherId = createUser("Ostap", "ostap@goldencalf.ru");

        mockMvc.perform(get("/api/users/{id}", otherId).with(userJwt(userId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCannotCreateDeleteOrChangeStatusOfUsersTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");

        mockMvc.perform(post("/api/users").with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(userJson("Ostap", "ostap@goldencalf.ru")))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/users/{id}", userId).with(userJwt(userId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/users/{id}/status", userId).with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\": false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void userCannotAddCardThroughUserIdPathTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        long otherId = createUser("Ostap", "ostap@goldencalf.ru");

        mockMvc.perform(post("/api/users/{userId}/cards", otherId).with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cardJson("4000123456789010", true)))
                .andExpect(status().isForbidden());
    }

    // ---------- own profile ----------

    @Test
    void userReadsOwnProfileWithIdFromTokenTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        createUser("Ostap", "ostap@goldencalf.ru");

        mockMvc.perform(get("/api/users/me").with(userJwt(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.name").value("Shura"))
                .andExpect(jsonPath("$.email").value("shura@goldencalf.ru"));
    }

    @Test
    void userUpdatesOwnProfileButNotStatusTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");

        mockMvc.perform(put("/api/users/me").with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 999, "name": "Alexander", "surname": "Balaganov", "birthDate": "1902-05-15",
                                 "email": "alex@goldencalf.ru", "active": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.name").value("Alexander"))
                .andExpect(jsonPath("$.email").value("alex@goldencalf.ru"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void meForDeletedUserReturns404Test() throws Exception {
        mockMvc.perform(get("/api/users/me").with(userJwt(999999)))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminTokenWithoutUserIdCannotUseMeTest() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isForbidden());
    }

    // ---------- own cards ----------

    @Test
    void userAddsAndListsOwnCardsTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        long otherId = createUser("Ostap", "ostap@goldencalf.ru");
        createCard(otherId, "4000123456789099", true);

        mockMvc.perform(post("/api/users/me/cards").with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": %d, "number": "4000123456789010", "holder": "SHURA BALAGANOV",
                                 "expirationDate": "%s"}
                                """.formatted(otherId, FUTURE_DATE)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.number").value("4000123456789010"));

        mockMvc.perform(get("/api/users/me/cards").with(userJwt(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].userId").value(userId));
    }

    @Test
    void userManagesOwnCardTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        long cardId = createCard(userId, "4000123456789010", true);

        mockMvc.perform(get("/api/cards/{id}", cardId).with(userJwt(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cardId));
        mockMvc.perform(put("/api/cards/{id}", cardId).with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cardJson("4000123456789999", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("4000123456789999"));
        mockMvc.perform(patch("/api/cards/{id}/deactivate", cardId).with(userJwt(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(delete("/api/cards/{id}", cardId).with(userJwt(userId)))
                .andExpect(status().isNoContent());
    }

    @Test
    void userCannotTouchSomebodyElsesCardTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");
        long otherId = createUser("Ostap", "ostap@goldencalf.ru");
        long othersCardId = createCard(otherId, "4000123456789010", true);

        mockMvc.perform(get("/api/cards/{id}", othersCardId).with(userJwt(userId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/cards/{id}", othersCardId).with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cardJson("4000123456789999", null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/cards/{id}/activate", othersCardId).with(userJwt(userId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/cards/{id}", othersCardId).with(userJwt(userId)))
                .andExpect(status().isForbidden());

        // the card is untouched
        mockMvc.perform(get("/api/cards/{id}", othersCardId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value("4000123456789010"));
    }

    @Test
    void userGets404ForUnknownCardTest() throws Exception {
        long userId = createUser("Shura", "shura@goldencalf.ru");

        mockMvc.perform(get("/api/cards/{id}", 999999).with(userJwt(userId)))
                .andExpect(status().isNotFound());
    }
}
