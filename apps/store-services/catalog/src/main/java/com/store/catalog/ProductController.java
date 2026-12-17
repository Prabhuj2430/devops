package com.store.catalog;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final JdbcTemplate jdbcTemplate;

    public ProductController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public List<Product> products() {
        return jdbcTemplate.query(
                "SELECT id, name, description, price, image, category, stock "
                        + "FROM catalog.products ORDER BY id",
                (result, row) -> new Product(
                        result.getLong("id"),
                        result.getString("name"),
                        result.getString("description"),
                        result.getBigDecimal("price"),
                        result.getString("image"),
                        result.getString("category"),
                        result.getInt("stock")));
    }
}
