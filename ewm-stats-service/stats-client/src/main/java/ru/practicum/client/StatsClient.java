package ru.practicum.client;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.backoff.FixedBackOffPolicy;
import org.springframework.retry.policy.MaxAttemptsRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;
import ru.practicum.dto.EndpointHitDto;
import ru.practicum.dto.ViewStatsDto;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

public class StatsClient {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 5_000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 10_000;
    private static final long DEFAULT_BACK_OFF_PERIOD_MS = 3_000L;
    private static final int DEFAULT_MAX_ATTEMPTS = 3;

    private final RestTemplate restTemplate;
    private final DiscoveryClient discoveryClient;
    private final RetryTemplate retryTemplate;
    private final String statsServiceId;

    public StatsClient(String statsServiceId, DiscoveryClient discoveryClient,
                       RetryTemplate retryTemplate, RestTemplate restTemplate) {
        if (statsServiceId == null || statsServiceId.isBlank()) {
            throw new IllegalArgumentException("statsServiceId must not be blank");
        }
        if (discoveryClient == null) {
            throw new IllegalArgumentException("discoveryClient must not be null");
        }
        if (retryTemplate == null) {
            throw new IllegalArgumentException("retryTemplate must not be null");
        }
        if (restTemplate == null) {
            throw new IllegalArgumentException("restTemplate must not be null");
        }
        this.restTemplate = restTemplate;
        this.discoveryClient = discoveryClient;
        this.retryTemplate = retryTemplate;
        this.statsServiceId = statsServiceId;
    }

    public static StatsClient create(String statsServiceId, DiscoveryClient discoveryClient) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(DEFAULT_CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(DEFAULT_READ_TIMEOUT_MS);
        return new StatsClient(statsServiceId, discoveryClient, defaultRetryTemplate(), new RestTemplate(factory));
    }

    public ResponseEntity<Object> saveHit(EndpointHitDto hitDto) {
        return restTemplate.postForEntity(makeUri("/hit"), hitDto, Object.class);
    }

    public List<ViewStatsDto> getStats(LocalDateTime start, LocalDateTime end,
                                       List<String> uris, boolean unique) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(makeUri("/stats"))
                .queryParam("start", start.format(FORMATTER))
                .queryParam("end", end.format(FORMATTER))
                .queryParam("unique", unique);

        if (uris != null && !uris.isEmpty()) {
            builder.queryParam("uris", uris.toArray());
        }

        ViewStatsDto[] response = restTemplate.getForObject(builder.build(false).toUri(), ViewStatsDto[].class);
        return response != null ? Arrays.asList(response) : List.of();
    }

    private URI makeUri(String path) {
        ServiceInstance instance = retryTemplate.execute(context -> getInstance());
        return UriComponentsBuilder.fromUri(instance.getUri())
                .path(path)
                .build(false)
                .toUri();
    }

    private ServiceInstance getInstance() {
        try {
            List<ServiceInstance> instances = discoveryClient.getInstances(statsServiceId);
            if (instances.isEmpty()) {
                throw new StatsServerUnavailableException(
                        "Stats service instance not found by id: " + statsServiceId);
            }
            return instances.getFirst();
        } catch (StatsServerUnavailableException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new StatsServerUnavailableException(
                    "Failed to discover stats service by id: " + statsServiceId, exception);
        }
    }

    private static RetryTemplate defaultRetryTemplate() {
        RetryTemplate retryTemplate = new RetryTemplate();

        FixedBackOffPolicy fixedBackOffPolicy = new FixedBackOffPolicy();
        fixedBackOffPolicy.setBackOffPeriod(DEFAULT_BACK_OFF_PERIOD_MS);
        retryTemplate.setBackOffPolicy(fixedBackOffPolicy);

        MaxAttemptsRetryPolicy retryPolicy = new MaxAttemptsRetryPolicy();
        retryPolicy.setMaxAttempts(DEFAULT_MAX_ATTEMPTS);
        retryTemplate.setRetryPolicy(retryPolicy);

        return retryTemplate;
    }
}
