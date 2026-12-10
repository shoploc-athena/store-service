-- Demo data of Lille (profile "demo", GLOP-109): 3 stores, 5 published products each, with stock.
-- Fictitious businesses. The owners are the demo merchants of user-service (same ids).
-- Idempotent: replaying this file never creates a duplicate (ON CONFLICT DO NOTHING).
-- Fixed ids: 00000000-0000-4000-8000-<city><type><number>, city 1 = lille,
-- type 1 = user, 2 = store, 3 = article (store number then article number), 4 = opening hours (store then day).

-- Safety net: these rows belong to the Lille instance only.
DO $$
BEGIN
    IF '${city}' <> 'lille' THEN
        RAISE EXCEPTION 'Lille demo data cannot be loaded in city "%"', '${city}';
    END IF;
END $$;

INSERT INTO store (id, owner_id, name, description, address, latitude, longitude, status, pickup_expiry_delay_min)
VALUES
    ('00000000-0000-4000-8000-120000000001', '00000000-0000-4000-8000-110000000011',
     'Le Fournil des Flandres', 'Boulangerie artisanale, pains au levain et pâtisseries du Nord.',
     '12 rue de la Monnaie, 59800 Lille', 50.640800, 3.062900, 'ACTIVE', 60),
    ('00000000-0000-4000-8000-120000000002', '00000000-0000-4000-8000-110000000012',
     'L''Épicerie Verte', 'Épicerie de produits locaux et de saison.',
     '25 place de la Nouvelle Aventure, 59000 Lille', 50.627600, 3.051100, 'ACTIVE', 90),
    ('00000000-0000-4000-8000-120000000003', '00000000-0000-4000-8000-110000000013',
     'Librairie du Beffroi', 'Librairie indépendante : romans, guides et papeterie.',
     '8 rue Esquermoise, 59800 Lille', 50.637900, 3.061000, 'ACTIVE', 120)
ON CONFLICT DO NOTHING;

-- Opening hours, day_of_week from 1 (Monday) to 7 (Sunday)
INSERT INTO store_opening_hours (id, store_id, day_of_week, open_time, close_time)
VALUES
    ('00000000-0000-4000-8000-140000000012', '00000000-0000-4000-8000-120000000001', 2, '07:00', '19:30'),
    ('00000000-0000-4000-8000-140000000013', '00000000-0000-4000-8000-120000000001', 3, '07:00', '19:30'),
    ('00000000-0000-4000-8000-140000000014', '00000000-0000-4000-8000-120000000001', 4, '07:00', '19:30'),
    ('00000000-0000-4000-8000-140000000015', '00000000-0000-4000-8000-120000000001', 5, '07:00', '19:30'),
    ('00000000-0000-4000-8000-140000000016', '00000000-0000-4000-8000-120000000001', 6, '07:00', '19:30'),
    ('00000000-0000-4000-8000-140000000017', '00000000-0000-4000-8000-120000000001', 7, '07:30', '13:00'),
    ('00000000-0000-4000-8000-140000000022', '00000000-0000-4000-8000-120000000002', 2, '09:00', '19:00'),
    ('00000000-0000-4000-8000-140000000023', '00000000-0000-4000-8000-120000000002', 3, '09:00', '19:00'),
    ('00000000-0000-4000-8000-140000000024', '00000000-0000-4000-8000-120000000002', 4, '09:00', '19:00'),
    ('00000000-0000-4000-8000-140000000025', '00000000-0000-4000-8000-120000000002', 5, '09:00', '19:00'),
    ('00000000-0000-4000-8000-140000000026', '00000000-0000-4000-8000-120000000002', 6, '09:00', '19:00'),
    ('00000000-0000-4000-8000-140000000027', '00000000-0000-4000-8000-120000000002', 7, '09:00', '13:30'),
    ('00000000-0000-4000-8000-140000000031', '00000000-0000-4000-8000-120000000003', 1, '10:00', '19:00'),
    ('00000000-0000-4000-8000-140000000032', '00000000-0000-4000-8000-120000000003', 2, '10:00', '19:00'),
    ('00000000-0000-4000-8000-140000000033', '00000000-0000-4000-8000-120000000003', 3, '10:00', '19:00'),
    ('00000000-0000-4000-8000-140000000034', '00000000-0000-4000-8000-120000000003', 4, '10:00', '19:00'),
    ('00000000-0000-4000-8000-140000000035', '00000000-0000-4000-8000-120000000003', 5, '10:00', '19:00'),
    ('00000000-0000-4000-8000-140000000036', '00000000-0000-4000-8000-120000000003', 6, '10:00', '19:00')
ON CONFLICT DO NOTHING;

INSERT INTO article (id, store_id, name, description, price_cents, type, published)
VALUES
    ('00000000-0000-4000-8000-130000000011', '00000000-0000-4000-8000-120000000001',
     'Baguette tradition', 'Farine Label Rouge, cuite plusieurs fois par jour.', 120, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000012', '00000000-0000-4000-8000-120000000001',
     'Pain de campagne', 'Au levain naturel, 800 g.', 350, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000013', '00000000-0000-4000-8000-120000000001',
     'Croissant au beurre', 'Pur beurre, feuilletage maison.', 110, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000014', '00000000-0000-4000-8000-120000000001',
     'Tarte au sucre', 'Spécialité du Nord, pour 6 personnes.', 1450, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000015', '00000000-0000-4000-8000-120000000001',
     'Pain aux figues', 'Pain de seigle aux figues séchées.', 420, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000021', '00000000-0000-4000-8000-120000000002',
     'Pommes Jonagold (1 kg)', 'Verger de la métropole lilloise.', 290, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000022', '00000000-0000-4000-8000-120000000002',
     'Endives de pleine terre (500 g)', 'Récoltées dans les Flandres.', 260, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000023', '00000000-0000-4000-8000-120000000002',
     'Bière blonde artisanale (33 cl)', 'Brassée à Lille.', 320, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000024', '00000000-0000-4000-8000-120000000002',
     'Miel de Flandre (250 g)', 'Miel toutes fleurs d''un apiculteur local.', 890, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000025', '00000000-0000-4000-8000-120000000002',
     'Œufs fermiers (x6)', 'Poules élevées en plein air.', 330, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000031', '00000000-0000-4000-8000-120000000003',
     'Carnet de croquis A5', 'Papier 120 g, 96 pages.', 1290, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000032', '00000000-0000-4000-8000-120000000003',
     'Guide de Lille', 'Balades dans le Vieux-Lille et la métropole.', 1590, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000033', '00000000-0000-4000-8000-120000000003',
     'Roman « Brume sur la Deûle »', 'Polar d''un auteur régional.', 890, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000034', '00000000-0000-4000-8000-120000000003',
     'Marque-page en cuir', 'Fabriqué dans un atelier lillois.', 590, 'PRODUCT', TRUE),
    ('00000000-0000-4000-8000-130000000035', '00000000-0000-4000-8000-120000000003',
     'Carte postale du Beffroi', 'Illustration originale.', 150, 'PRODUCT', TRUE)
ON CONFLICT DO NOTHING;

-- Stock: "Pain aux figues" is out of stock, "Miel de Flandre" has a single item left
INSERT INTO stock (article_id, available_quantity, reserved_quantity)
VALUES
    ('00000000-0000-4000-8000-130000000011', 40, 0),
    ('00000000-0000-4000-8000-130000000012', 15, 0),
    ('00000000-0000-4000-8000-130000000013', 30, 0),
    ('00000000-0000-4000-8000-130000000014', 4, 0),
    ('00000000-0000-4000-8000-130000000015', 0, 0),
    ('00000000-0000-4000-8000-130000000021', 25, 0),
    ('00000000-0000-4000-8000-130000000022', 18, 0),
    ('00000000-0000-4000-8000-130000000023', 48, 0),
    ('00000000-0000-4000-8000-130000000024', 1, 0),
    ('00000000-0000-4000-8000-130000000025', 12, 0),
    ('00000000-0000-4000-8000-130000000031', 10, 0),
    ('00000000-0000-4000-8000-130000000032', 6, 0),
    ('00000000-0000-4000-8000-130000000033', 9, 0),
    ('00000000-0000-4000-8000-130000000034', 20, 0),
    ('00000000-0000-4000-8000-130000000035', 50, 0)
ON CONFLICT DO NOTHING;
