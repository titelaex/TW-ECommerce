package com.ecommerce.orderservice.config;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class RestClientConfig {

    /**
     * Builder cu load balancer: URL-uri de forma http://inventory-service/... sunt rezolvate prin Eureka.
     * Cu timeout: un serviciu blocat nu tine checkout-ul (si clientul) la nesfarsit.
     */
    @Bean
    @LoadBalanced
    public RestClient.Builder loadBalancedRestClientBuilder() {
        ClientHttpRequestFactorySettings timeouts = ClientHttpRequestFactorySettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(2))
                .withReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(ClientHttpRequestFactoryBuilder.detect().build(timeouts));
    }
}
