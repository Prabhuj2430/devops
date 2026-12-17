CREATE SCHEMA IF NOT EXISTS cart;
CREATE TABLE IF NOT EXISTS cart.cart_items (
    email VARCHAR(254) NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (email, product_id)
);
