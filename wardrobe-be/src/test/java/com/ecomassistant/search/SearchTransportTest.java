package com.ecomassistant.search;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.*;
import org.springframework.ai.openai.*;
import java.time.Duration;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.*;

/** Embeddings are the only provider SDK calls left on the search path; they share the search deadline. */
class SearchTransportTest {
    private WireMockServer server;
    @BeforeEach void start() { server = new WireMockServer(0); server.start(); }
    @AfterEach void stop() { server.stop(); }

    private SearchEmbeddingModel embedding() {
        return new SearchEmbeddingModel(OpenAiEmbeddingModel.builder().options(OpenAiEmbeddingOptions.builder()
                .apiKey("local-test").baseUrl(server.baseUrl() + "/v1").model("local-embedding").maxRetries(0)
                .timeout(Duration.ofSeconds(15)).build())
                .httpClientBuilderCustomizer(new SearchHttpTransport().searchOpenAiTransport()).build());
    }

    @Test void sdkRetriesCannotMultiplyTheSharedAllowance() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withStatus(503).withBody("PRIVATE PROVIDER PAYLOAD")));
        var embedding = embedding();
        try (var budget = new SearchBudget()) {
            assertThatThrownBy(() -> embedding.embed("private query"))
                    .isInstanceOf(TransientDependencyException.class)
                    .hasMessage("Dependency temporarily unavailable");
            server.verify(4, postRequestedFor(urlEqualTo("/v1/embeddings")));
            server.verify(4, postRequestedFor(urlEqualTo("/v1/embeddings"))
                    .withRequestBody(matchingJsonPath("$.model", equalTo("local-embedding"))));
        }
    }

    @Test void remainingDeadlineCancelsEmbeddingBeforeAnotherStageCanStart() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withFixedDelay(3000)));
        var embedding = embedding();
        long start = System.nanoTime();
        try (var budget = new SearchBudget(Duration.ofMillis(250), System::nanoTime)) {
            assertThatThrownBy(() -> embedding.embed("query")).isInstanceOf(SearchTimeoutException.class);
            assertThatThrownBy(budget::check).isInstanceOf(SearchTimeoutException.class);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        server.verify(1, postRequestedFor(anyUrl()));
    }

    @Test void embeddingsUseSameCancellationAndRetryAllowance() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withStatus(503)));
        var embedding = embedding();
        try (var budget = new SearchBudget()) {
            budget.tryAdditionalAttempt();
            assertThatThrownBy(() -> embedding.embed("query")).isInstanceOf(TransientDependencyException.class);
            server.verify(3, postRequestedFor(urlEqualTo("/v1/embeddings")));
        }
    }

    @Test void retryAfterCannotHoldSearchPastItsDeadline() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withStatus(429).withHeader("Retry-After", "60")));
        var embedding = embedding();
        try (var budget = new SearchBudget()) {
            assertThatThrownBy(() -> embedding.embed("query")).isInstanceOf(SearchTimeoutException.class);
            server.verify(1, postRequestedFor(anyUrl()));
        }
    }

    @Test void providerAttemptStopsAtFiveSecondsEvenWithMoreSearchTime() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withFixedDelay(15000)));
        var embedding = embedding();
        long start = System.nanoTime();
        try (var budget = new SearchBudget()) {
            for (int i = 0; i < 3; i++) budget.tryAdditionalAttempt();
            assertThatThrownBy(() -> embedding.embed("query")).isInstanceOf(SearchTimeoutException.class);
            assertThat(budget.remainingNanos()).isPositive();
        }
        var elapsed = Duration.ofNanos(System.nanoTime() - start);
        assertThat(elapsed).isBetween(Duration.ofMillis(4700), Duration.ofMillis(5700));
        server.verify(1, postRequestedFor(anyUrl()));
    }

    @Test void delayedResponseBodyIsCancelledNotJustDelayedHeaders() {
        server.stubFor(post(anyUrl()).willReturn(aResponse().withHeader("Content-Type", "application/json")
                .withBody("{\"data\":[]}").withChunkedDribbleDelay(10, 3000)));
        var embedding = embedding();
        long start = System.nanoTime();
        try (var budget = new SearchBudget(Duration.ofMillis(400), System::nanoTime)) {
            assertThatThrownBy(() -> embedding.embed("query")).isInstanceOf(SearchTimeoutException.class);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        server.verify(1, postRequestedFor(anyUrl()));
    }
}
