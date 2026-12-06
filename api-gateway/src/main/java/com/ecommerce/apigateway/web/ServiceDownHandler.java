package com.ecommerce.apigateway.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Microserviciul din spate nu poate fi contactat (oprit, inexistent in retea, conexiune intrerupta) -> 503, nu 500.
 * Un serviciu care nu raspunde la timp da 504 direct din gateway (response-timeout).
 */
@Component
@Order(-2) // inaintea handler-ului implicit Spring Boot (-1)
public class ServiceDownHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ServiceDownHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (!(ex instanceof IOException) || response.isCommitted()) {
            return Mono.error(ex);
        }
        log.warn("{} {}: microserviciul nu raspunde ({})",
                exchange.getRequest().getMethod(), exchange.getRequest().getPath(), ex.getMessage());
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        String body = "{\"status\":503,\"title\":\"Service Unavailable\","
                + "\"detail\":\"Serviciul nu este disponibil momentan, incearca din nou\"}";
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }
}
