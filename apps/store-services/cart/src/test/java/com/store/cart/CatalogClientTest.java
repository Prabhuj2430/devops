package com.store.cart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CatalogClientTest {
    @Test
    void fetchesTheRequestedProductFromTheCatalog() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CatalogClient client = new CatalogClient(builder, "http://catalog");
        server.expect(requestTo("http://catalog/api/products"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(productsJson(), MediaType.APPLICATION_JSON));

        CatalogClient.ProductDetails product = client.getProduct(7L);

        assertEquals("Bottle", product.name());
        assertEquals(7L, product.id());
        server.verify();
    }

    @Test
    void rejectsMissingProductsAndEmptyCatalogResponses() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CatalogClient client = new CatalogClient(builder, "http://catalog");
        server.expect(requestTo("http://catalog/api/products"))
                .andRespond(withSuccess(productsJson(), MediaType.APPLICATION_JSON));
        CatalogClient missingClient = client;

        assertThrows(IllegalArgumentException.class, () -> missingClient.getProduct(99L));
        server.verify();

        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CatalogClient(builder, "http://catalog");
        server.expect(requestTo("http://catalog/api/products"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        CatalogClient emptyClient = client;
        assertThrows(IllegalStateException.class, () -> emptyClient.getProduct(7L));
        server.verify();
    }

    private String productsJson() {
        return "[{\"id\":7,\"name\":\"Bottle\",\"description\":\"Reusable bottle\","
                + "\"price\":12.50,\"image\":\"bottle.png\",\"category\":\"Outdoors\",\"stock\":5}]";
    }
}
