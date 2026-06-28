package ru.practicum.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.retry.backoff.FixedBackOffPolicy;
import org.springframework.retry.policy.MaxAttemptsRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import ru.practicum.dto.EndpointHitDto;
import ru.practicum.dto.ViewStatsDto;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class StatsClientTest {

    private static final String STATS_SERVICE_ID = "stats-server";

    private DiscoveryClient discoveryClient;
    private MockRestServiceServer server;
    private StatsClient client;

    @BeforeEach
    void setUp() {
        discoveryClient = mock(DiscoveryClient.class);
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.createServer(restTemplate);
        client = new StatsClient(STATS_SERVICE_ID, discoveryClient, singleAttemptRetryTemplate(), restTemplate);
    }

    @Test
    void saveHitShouldSendRequestToDiscoveredStatsServer() {
        ServiceInstance instance = new DefaultServiceInstance(
                "stats-server-1", STATS_SERVICE_ID, "stats-host", 9090, false);
        when(discoveryClient.getInstances(STATS_SERVICE_ID)).thenReturn(List.of(instance));

        EndpointHitDto hit = new EndpointHitDto(
                null, "main-service", "/events", "127.0.0.1", "2026-06-29 01:00:00");

        server.expect(requestTo("http://stats-host:9090/hit"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CREATED));

        assertThat(client.saveHit(hit).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        server.verify();
        verify(discoveryClient).getInstances(STATS_SERVICE_ID);
    }

    @Test
    void getStatsShouldSendRequestWithQueryParamsToDiscoveredStatsServer() {
        ServiceInstance instance = new DefaultServiceInstance(
                "stats-server-1", STATS_SERVICE_ID, "stats-host", 9090, false);
        when(discoveryClient.getInstances(STATS_SERVICE_ID)).thenReturn(List.of(instance));

        server.expect(requestTo("http://stats-host:9090/stats?start=2026-06-29%2001:00:00"
                        + "&end=2026-06-29%2002:00:00&unique=true&uris=/events/1&uris=/events/2"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("start", "2026-06-29%2001:00:00"))
                .andExpect(queryParam("end", "2026-06-29%2002:00:00"))
                .andExpect(queryParam("unique", "true"))
                .andExpect(queryParam("uris", "/events/1", "/events/2"))
                .andRespond(withSuccess("[{\"app\":\"main-service\",\"uri\":\"/events/1\",\"hits\":2}]",
                        MediaType.APPLICATION_JSON));

        List<ViewStatsDto> stats = client.getStats(
                LocalDateTime.of(2026, 6, 29, 1, 0),
                LocalDateTime.of(2026, 6, 29, 2, 0),
                List.of("/events/1", "/events/2"),
                true);

        assertThat(stats).singleElement()
                .satisfies(viewStats -> {
                    assertThat(viewStats.getApp()).isEqualTo("main-service");
                    assertThat(viewStats.getUri()).isEqualTo("/events/1");
                    assertThat(viewStats.getHits()).isEqualTo(2);
                });
        server.verify();
        verify(discoveryClient).getInstances(STATS_SERVICE_ID);
    }

    @Test
    void getStatsShouldThrowWhenStatsServerIsNotDiscovered() {
        when(discoveryClient.getInstances(STATS_SERVICE_ID)).thenReturn(List.of());

        assertThatThrownBy(() -> client.getStats(
                LocalDateTime.of(2026, 6, 29, 1, 0),
                LocalDateTime.of(2026, 6, 29, 2, 0),
                List.of("/events/1"),
                true))
                .isInstanceOf(StatsServerUnavailableException.class)
                .hasMessageContaining(STATS_SERVICE_ID);

        verify(discoveryClient).getInstances(STATS_SERVICE_ID);
    }

    private static RetryTemplate singleAttemptRetryTemplate() {
        RetryTemplate retryTemplate = new RetryTemplate();

        FixedBackOffPolicy backOffPolicy = new FixedBackOffPolicy();
        backOffPolicy.setBackOffPeriod(1L);
        retryTemplate.setBackOffPolicy(backOffPolicy);

        MaxAttemptsRetryPolicy retryPolicy = new MaxAttemptsRetryPolicy();
        retryPolicy.setMaxAttempts(1);
        retryTemplate.setRetryPolicy(retryPolicy);

        return retryTemplate;
    }
}
