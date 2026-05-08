package com.modelanalysis.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "modelanalysis.cache")
public class CacheProperties {

    private long defaultTtlSeconds = 600;
    private long templateTtlSeconds = 1800;
    private long normTtlSeconds = 3600;
}
