package com.store.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CartClientTest {
    @Test
    void getsAndClearsCartWithTheUserAuthorization() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CartClient client = new CartClient(builder, "http://cart");
        server.expect(requestTo("http://cart/api/cart"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withSuccess(cartJson(), MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://cart/api/cart"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andRespond(withNoContent());

        CartClient.CartResponse response = client.getCart("Bearer test-token");
        client.clearCart("Bearer test-token");

        assertEquals(7L, response.items().getFirst().productId());
        assertEquals(new BigDecimal("12.50"), response.items().getFirst().price());
        server.verify();
    }

    @Test
    void rejectsEmptyCartServiceResponses() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CartClient client = new CartClient(builder, "http://cart");
        server.expect(requestTo("http://cart/api/cart"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertThrows(IllegalStateException.class, () -> client.getCart("Bearer test-token"));
        server.verify();
    }

    private String cartJson() {
        return "{\"items\":[{\"productId\":7,\"name\":\"Bottle\",\"price\":12.50,\"quantity\":1}],"
                + "\"total\":12.50}";
    }
}
