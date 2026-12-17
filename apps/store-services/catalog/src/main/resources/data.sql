INSERT INTO catalog.products (id, name, description, price, image, category, stock)
VALUES
    (1, 'Aurora Headphones', 'Wireless over-ear headphones with noise cancellation', 89.99, '🎧', 'Electronics', 24),
    (2, 'Summit Bottle', 'Insulated stainless-steel bottle', 24.50, '🧴', 'Outdoors', 60),
    (3, 'Canvas Tote', 'Reusable heavyweight cotton tote', 18.00, '👜', 'Accessories', 35),
    (4, 'Desk Plant', 'Low-maintenance succulent in a ceramic pot', 15.75, '🌵', 'Home', 18)
ON CONFLICT (id) DO NOTHING;
