package com.store.catalog;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProductController.class)
@AutoConfigureMockMvc(addFilters = false)
class ProductControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JdbcTemplate jdbcTemplate;

    @Test
    void returnsProductsWithDecimalPriceAndImage() throws Exception {
        when(jdbcTemplate.query(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<RowMapper<Product>>any()))
                .thenAnswer(invocation -> {
                    RowMapper<Product> mapper = invocation.getArgument(1);
                    ResultSet row = org.mockito.Mockito.mock(ResultSet.class);
                    when(row.getLong("id")).thenReturn(1L);
                    when(row.getString("name")).thenReturn("Headphones");
                    when(row.getString("description")).thenReturn("Wireless");
                    when(row.getBigDecimal("price")).thenReturn(new BigDecimal("19.95"));
                    when(row.getString("image")).thenReturn("🎧");
                    when(row.getString("category")).thenReturn("Electronics");
                    when(row.getInt("stock")).thenReturn(8);
                    return List.of(mapper.mapRow(row, 0));
                });

        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].price").value(19.95))
                .andExpect(jsonPath("$[0].image").value("🎧"))
                .andExpect(jsonPath("$[0].stock").value(8));
    }
}
