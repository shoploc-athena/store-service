-- Demo data of Paris (profile "demo", GLOP-109): the minimal city, used to show that cities are isolated.
-- 1 store and 2 published products. Fictitious business, owned by the Paris demo merchant of user-service.
-- Idempotent: replaying this file never creates a duplicate (ON CONFLICT DO NOTHING).
-- Fixed ids: 00000000-0000-4000-8000-<city><type><number>, city 2 = paris (same types as Lille).

-- Safety net: these rows belong to the Paris instance only.
DO $$
BEGIN
    IF '${city}' <> 'paris' THEN
        RAISE EXCEPTION 'Paris demo data cannot be loaded in city "%"', '${city}';
    END IF;
END $$;

INSERT INTO store (id, owner_id, name, description, address, latitude, longitude, status, pickup_expiry_delay_min)
VALUES
    ('00000000-0000-4000-8000-220000000001', '00000000-0000-4000-8000-210000000011',
     'Torréfaction du Canal', 'Cafés torréfiés sur place.',
     '40 quai de Valmy, 75010 Paris', 48.872100, 2.364600, 'ACTIVE', 60)
ON CONFLICT DO NOTHING;

-- Opening hours, day_of_week from 1 (Monday) to 7 (Sunday)
INSERT INTO store_opening_hours (id, store_id, day_of_week, open_time, close_time)
VALUES
    ('00000000-0000-4000-8000-240000000011', '00000000-0000-4000-8000-220000000001', 1, '09:00', '19:00'),
    ('00000000-0000-4000-8000-240000000012', '00000000-0000-4000-8000-220000000001', 2, '09:00', '19:00'),
    ('00000000-0000-4000-8000-240000000013', '00000000-0000-4000-8000-220000000001', 3, '09:00', '19:00'),
    ('00000000-0000-4000-8000-240000000014', '00000000-0000-4000-8000-220000000001', 4, '09:00', '19:00'),
    ('00000000-0000-4000-8000-240000000015', '00000000-0000-4000-8000-220000000001', 5, '09:00', '19:00'),
    ('00000000-0000-4000-8000-240000000016', '00000000-0000-4000-8000-220000000001', 6, '09:00', '19:00')
ON CONFLICT DO NOTHING;

INSERT INTO article (id, store_id, name, description, price_cents, type, published)
VALUES
    ('00000000-0000-4000-8000-230000000011', '00000000-0000-4000-8000-220000000001',
     'Café en grains Éthiopie (250 g)', 'Notes florales, torréfaction claire.', 990, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-230000000012', '00000000-0000-4000-8000-220000000001',
     'Café moulu de la maison (250 g)', 'Assemblage pour cafetière filtre.', 850, 'PRODUCT', TRUE)
ON CONFLICT DO NOTHING;

INSERT INTO stock (article_id, available_quantity, reserved_quantity)
VALUES
    ('00000000-0000-4000-8000-230000000011', 20, 0),
    ('00000000-0000-4000-8000-230000000012', 15, 0)
ON CONFLICT DO NOTHING;
