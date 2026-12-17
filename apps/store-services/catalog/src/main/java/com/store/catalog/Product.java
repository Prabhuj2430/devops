package com.store.catalog;

import java.math.BigDecimal;

public record Product(long id, String name, String description, BigDecimal price,
                      String image, String category, int stock) {
}
