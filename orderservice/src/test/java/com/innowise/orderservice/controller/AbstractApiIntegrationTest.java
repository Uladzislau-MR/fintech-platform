package com.innowise.orderservice.controller;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.innowise.orderservice.AbstractIntegrationTest;
import com.innowise.orderservice.config.SecurityConfig;
import com.innowise.orderservice.repository.ItemRepository;
import com.innowise.orderservice.repository.OrderItemRepository;
import com.innowise.orderservice.repository.OrderRepository;
import com.innowise.orderservice.security.CurrentUser;
import com.jayway.jsonpath.JsonPath;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full flow: HTTP -> security filters -> controller -> service -> PostgreSQL, with Redis cache (Testcontainers)
 * and userservice replaced by WireMock.
 */
@SpringBootTest
abstract class AbstractApiIntegrationTest extends AbstractIntegrationTest {

    protected static final long ADMIN_ID = 1L;
    protected static final long USER_ID = 7L;
    protected static final long OTHER_USER_ID = 8L;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    protected OrderRepository orderRepository;

    @Autowired
    protected OrderItemRepository orderItemRepository;

    @Autowired
    protected ItemRepository itemRepository;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    protected CircuitBreaker userServiceCircuitBreaker;

    protected MockMvc mockMvc;

    @BeforeEach
    void cleanUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        resetUserServiceState();
        // soft-deleted orders are invisible to repositories, so clean the tables with plain SQL
        jdbcTemplate.update("DELETE FROM order_items");
        jdbcTemplate.update("DELETE FROM orders");
        jdbcTemplate.update("DELETE FROM items");
    }

    /**
     * Forgets everything about userservice: empty cache, closed circuit, no WireMock stubs or recorded requests.
     */
    protected void resetUserServiceState() {
        cacheManager.getCacheNames().forEach(name -> {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.invalidate();
            }
        });
        userServiceCircuitBreaker.reset();
        USER_SERVICE.resetAll();
    }

    /**
     * Token claims as authservice issues them; authorities are mapped by the application's own converter.
     */
    protected static JwtRequestPostProcessor adminJwt() {
        return tokenFor(ADMIN_ID, "ADMIN");
    }

    protected static JwtRequestPostProcessor userJwt(long userId) {
        return tokenFor(userId, "USER");
    }

    private static JwtRequestPostProcessor tokenFor(long userId, String role) {
        return jwt()
                .jwt(token -> token.tokenValue("token-" + userId)
                        .subject("user" + userId)
                        .claim(SecurityConfig.ROLE_CLAIM, role)
                        .claim(CurrentUser.USER_ID_CLAIM, userId))
                .authorities(SecurityConfig.roleAuthoritiesConverter());
    }

    protected static void stubUserById(long userId) {
        USER_SERVICE.stubFor(get(urlEqualTo("/api/users/" + userId)).willReturn(userJson(userId)));
    }

    protected static void stubCurrentUser(long userId) {
        USER_SERVICE.stubFor(get(urlEqualTo("/api/users/me")).willReturn(userJson(userId)));
    }

    private static ResponseDefinitionBuilder userJson(long userId) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"id": %d, "name": "Shura", "surname": "Balaganov", "birthDate": "1990-05-15",
                         "email": "user%d@example.com", "active": true, "cards": []}
                        """.formatted(userId, userId));
    }

    protected long createItem(String name, String price) throws Exception {
        String body = mockMvc.perform(post("/api/items").with(adminJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "%s", "price": %s}
                                """.formatted(name, price)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /**
     * Creates an order as the given user. Needs the /api/users/me stub for that user.
     */
    protected long createOrder(long userId, long itemId, int quantity) throws Exception {
        String body = mockMvc.perform(post("/api/orders").with(userJwt(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson(itemId, quantity)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    protected static String orderJson(long itemId, int quantity) {
        return """
                {"items": [{"itemId": %d, "quantity": %d}]}
                """.formatted(itemId, quantity);
    }
}
