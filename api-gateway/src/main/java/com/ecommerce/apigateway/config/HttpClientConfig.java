package com.ecommerce.apigateway.config;

import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class HttpClientConfig {

    /**
     * Un container oprit dispare din DNS-ul Docker, iar cautarea numelui lui dura ~30s cu valorile implicite.
     * connect-timeout din application.yml nu acopera si DNS-ul.
     */
    @Bean
    HttpClientCustomizer shortDnsTimeout() {
        return client -> client.resolver(dns -> dns.queryTimeout(Duration.ofSeconds(1)).maxQueriesPerResolve(2));
    }
}
