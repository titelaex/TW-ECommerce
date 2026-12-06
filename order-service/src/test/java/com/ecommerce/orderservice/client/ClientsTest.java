package com.ecommerce.orderservice.client;

import com.ecommerce.orderservice.client.dto.ClientDtos.ReservationItem;
import com.ecommerce.orderservice.client.dto.ClientDtos.ReservationRequest;
import com.ecommerce.orderservice.exception.OutOfStockException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Contractele HTTP cu celelalte servicii: caile si campurile JSON, fara retea. */
class ClientsTest {

    private final RestClient.Builder builder = RestClient.builder();
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        server = MockRestServiceServer.bindTo(builder).build();
    }

    @Test
    void cartItemsAreReadWithPriceNameAndAvailability() {
        server.expect(requestTo("http://cart-service/internal/carts/buyer-1")).andRespond(withSuccess("""
                {"userId":"buyer-1","items":[{"productId":"p1","sellerId":"s1","productName":"Cana",
                 "unitPrice":25.50,"quantity":2,"available":false}]}""", MediaType.APPLICATION_JSON));

        var item = new CartClient(builder).getCart("buyer-1").items().getFirst();

        assertThat(item.productName()).isEqualTo("Cana");
        assertThat(item.unitPrice()).isEqualByComparingTo("25.50");
        assertThat(item.unavailable()).isTrue();
    }

    @Test
    void refundSendsTheReason() {
        server.expect(requestTo("http://payment-service/internal/payments/pay-1/refund"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.reason").value("Comanda anulata"))
                .andRespond(withSuccess("{\"paymentId\":\"pay-1\",\"status\":\"REFUNDED\"}", MediaType.APPLICATION_JSON));

        new PaymentClient(builder).refund("pay-1", "Comanda anulata");

        server.verify();
    }

    @Test
    void paymentOfAnOrderIsFoundOrEmpty() {
        UUID paid = UUID.randomUUID();
        UUID unpaid = UUID.randomUUID();
        server.expect(requestTo("http://payment-service/internal/payments/orders/" + paid)).andRespond(
                withSuccess("{\"paymentId\":\"pay-1\",\"status\":\"SUCCEEDED\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://payment-service/internal/payments/orders/" + unpaid))
                .andRespond(withResourceNotFound());
        PaymentClient client = new PaymentClient(builder);

        assertThat(client.findByOrder(paid).succeeded()).isTrue();
        assertThat(client.findByOrder(unpaid)).isNull();
    }

    @Test
    void soldStockIsReturnedToInventory() {
        server.expect(requestTo("http://inventory-service/internal/inventory/reservations/res-1/return"))
                .andExpect(method(HttpMethod.POST)).andRespond(withNoContent());

        new InventoryClient(builder).returnToStock("res-1");

        server.verify();
    }

    /** Clientul vede mesajul, nu JSON-ul brut primit de la inventory-service. */
    @Test
    void outOfStockKeepsOnlyTheMessage() {
        server.expect(requestTo("http://inventory-service/internal/inventory/reservations")).andRespond(
                withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"status\":409,\"title\":\"Conflict\",\"detail\":\"Stoc insuficient pentru produsul p1\"}"));
        var request = new ReservationRequest(UUID.randomUUID(), List.of(new ReservationItem("p1", 1)));

        assertThatThrownBy(() -> new InventoryClient(builder).reserve(request))
                .isInstanceOf(OutOfStockException.class).hasMessage("Stoc insuficient pentru produsul p1");
    }
}
