package ru.practicum.ewm.stats.collector;

import com.netflix.appinfo.ApplicationInfoManager;
import net.devh.boot.grpc.common.util.GrpcUtils;
import net.devh.boot.grpc.server.event.GrpcServerStartedEvent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.cloud.netflix.eureka.serviceregistry.EurekaRegistration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

@Configuration
@ConditionalOnBean(EurekaRegistration.class)
public class GrpcEurekaMetadataConfig {
    private final EurekaRegistration eurekaRegistration;
    private final ApplicationInfoManager applicationInfoManager;

    public GrpcEurekaMetadataConfig(EurekaRegistration eurekaRegistration,
                                    ApplicationInfoManager applicationInfoManager) {
        this.eurekaRegistration = eurekaRegistration;
        this.applicationInfoManager = applicationInfoManager;
    }

    @EventListener
    public void updateGrpcPort(GrpcServerStartedEvent event) {
        if (event.getPort() <= 0) {
            return;
        }

        eurekaRegistration.getInstanceConfig()
                .getMetadataMap()
                .put(GrpcUtils.CLOUD_DISCOVERY_METADATA_PORT, Integer.toString(event.getPort()));
        applicationInfoManager.registerAppMetadata(eurekaRegistration.getInstanceConfig().getMetadataMap());
    }
}
