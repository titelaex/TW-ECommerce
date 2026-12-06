package com.ecommerce.orderservice.exception;

/** Un serviciu de care depinde checkout-ul nu raspunde (-> 503). */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String service, Throwable cause) {
        super(service + " indisponibil: " + cause.getMessage(), cause);
    }
}
