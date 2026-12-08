package com.ecomassistant.service;

import com.ecomassistant.dto.SearchInterpretationDto;
import com.ecomassistant.mcp.McpStorefrontSearch;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductSearchTimingTest {

    @Test
    void recordsSuccessfulAndFailedCalls() {
        var registry = new SimpleMeterRegistry();
        var search = mock(McpStorefrontSearch.class);
        when(search.search(anyString(), anyString()))
                .thenReturn(new SearchResult(List.of(), (SearchInterpretationDto) null))
                .thenThrow(new IllegalStateException("search failed"))
                .thenThrow(new AssertionError("search error"));
        var service = new ProductSearchService(search, registry);

        assertThat(service.searchProducts("shoes", "conversation").products()).isEmpty();
        assertThatThrownBy(() -> service.searchProducts("shoes", "conversation"))
                .isInstanceOf(IllegalStateException.class).hasMessage("search failed");
        assertThatThrownBy(() -> service.searchProducts("shoes", "conversation"))
                .isInstanceOf(AssertionError.class).hasMessage("search error");

        assertThat(registry.getMeters()).allSatisfy(meter -> {
            assertThat(meter.getId().getTags()).extracting(Tag::getKey)
                    .containsExactlyInAnyOrder("class", "method", "exception");
            assertThat(((Timer) meter).totalTime(TimeUnit.NANOSECONDS)).isPositive();
        });
        assertThat(registry.get("product.search").tag("exception", "none").timer().count()).isEqualTo(1);
        assertThat(registry.get("product.search").tag("exception", "IllegalStateException").timer().count()).isEqualTo(1);
        assertThat(registry.get("product.search").tag("exception", "AssertionError").timer().count()).isEqualTo(1);
    }
}
