package ru.practicum.ewm.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.practicum.client.StatsClient;

@Configuration
public class StatsClientConfig {

    @Value("${stats.service-id:stats-server}")
    private String statsServiceId;

    @Bean
    public StatsClient statsClient(DiscoveryClient discoveryClient) {
        return StatsClient.create(statsServiceId, discoveryClient);
    }
}
