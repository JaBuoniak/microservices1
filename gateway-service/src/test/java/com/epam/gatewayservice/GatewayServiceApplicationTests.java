package com.epam.gatewayservice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "eureka.client.enabled=false")
class GatewayServiceApplicationTests {

    @Autowired
    private RouteLocator routeLocator;

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        Jwt userJwt = Jwt.withTokenValue("user-token")
                .header("alg", "RS256")
                .subject("user")
                .claim("realm_access", Map.of("roles", List.of("USER")))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        when(jwtDecoder.decode("user-token")).thenReturn(Mono.just(userJwt));
    }

    @Test
    @DisplayName("should configure routes for song-service and resource-service")
    void shouldConfigureRoutes() {
        List<String> routeIds = routeLocator.getRoutes()
                .map(org.springframework.cloud.gateway.route.Route::getId)
                .collectList()
                .block();

        assertThat(routeIds).contains("song-service", "resource-service");
    }

    @Test
    @DisplayName("should return 401 when request has no JWT token")
    void shouldReturn401WhenUnauthenticated() {
        webTestClient.get()
                .uri("/songs/1")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("should return 403 when USER attempts POST request")
    void shouldReturn403WhenUserAttemptsPost() {
        webTestClient.post()
                .uri("/storages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer user-token")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("should return 404 with JSON error response for undefined route")
    void shouldReturn404ForUndefinedRoute() {
        webTestClient.get()
                .uri("/unknown-endpoint")
                .header(HttpHeaders.AUTHORIZATION, "Bearer user-token")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("404")
                .jsonPath("$.errorMessage").isEqualTo("Path not found: /unknown-endpoint");
    }

    @Test
    @DisplayName("should return 503 with JSON error response when target service is unavailable")
    void shouldReturn503WhenTargetServiceUnavailable() {
        webTestClient.get()
                .uri("/songs/1")
                .header(HttpHeaders.AUTHORIZATION, "Bearer user-token")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectHeader().contentType(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.errorCode").isEqualTo("503")
                .jsonPath("$.errorMessage").value(msg ->
                        assertThat((String) msg).contains("Service is unavailable"));
    }
}
