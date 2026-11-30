-- Catalogo esplicitamente richiesto dall'utente; nessuna assegnazione automatica.
ALTER TABLE merchant_categories
    ALTER COLUMN created_by DROP NOT NULL,
    ADD COLUMN macrocategory VARCHAR(80),
    ADD COLUMN subcategory VARCHAR(80),
    ADD COLUMN catalog_order INTEGER,
    ADD CONSTRAINT merchant_category_catalog_metadata CHECK (
        (macrocategory IS NULL AND subcategory IS NULL AND catalog_order IS NULL AND created_by IS NOT NULL)
        OR (macrocategory IS NOT NULL AND catalog_order IS NOT NULL));

CREATE FUNCTION seed_merchant_categories(target_family UUID) RETURNS void LANGUAGE SQL AS $$
    INSERT INTO merchant_categories(id, family_id, name, macrocategory, subcategory, catalog_order)
    SELECT gen_random_uuid(), target_family,
        CASE WHEN sub IS NULL THEN macro ELSE macro || ' ? ' || sub END, macro, sub, position
    FROM (VALUES
        ('Alimentari', NULL, 100),
        ('Alimentari', 'Supermercati', 101),
        ('Alimentari', 'alimentari specializzati', 102),
        ('Ristorazione', NULL, 200),
        ('Ristorazione', 'Ristoranti e pizzerie', 201),
        ('Ristorazione', 'bar e caffetterie', 202),
        ('Ristorazione', 'fast food', 203),
        ('Ristorazione', 'asporto e delivery', 204),
        ('Casa', NULL, 300),
        ('Casa', 'Arredamento', 301),
        ('Casa', 'elettrodomestici', 302),
        ('Casa', 'casalinghi', 303),
        ('Casa', 'ferramenta e manutenzione', 304),
        ('Casa', 'giardinaggio', 305),
        ('Trasporti', NULL, 400),
        ('Trasporti', 'Carburante', 401),
        ('Trasporti', 'parcheggi', 402),
        ('Trasporti', 'pedaggi', 403),
        ('Trasporti', 'trasporto pubblico', 404),
        ('Trasporti', 'manutenzione veicoli', 405),
        ('Salute', NULL, 500),
        ('Salute', 'Farmacia', 501),
        ('Salute', 'visite mediche', 502),
        ('Salute', 'esami diagnostici', 503),
        ('Salute', 'dentista', 504),
        ('Salute', 'ottica', 505),
        ('Cura personale', NULL, 600),
        ('Cura personale', 'Parrucchiere e barbiere', 601),
        ('Cura personale', 'estetica', 602),
        ('Cura personale', 'cosmetici e igiene personale', 603),
        ('Abbigliamento', NULL, 700),
        ('Abbigliamento', 'Vestiti', 701),
        ('Abbigliamento', 'calzature', 702),
        ('Abbigliamento', 'accessori', 703),
        ('Sport', NULL, 800),
        ('Sport', 'Palestra', 801),
        ('Sport', 'attrezzatura sportiva', 802),
        ('Sport', 'integratori', 803),
        ('Sport', 'attivit? sportive', 804),
        ('Tempo libero', NULL, 900),
        ('Tempo libero', 'Cinema e teatro', 901),
        ('Tempo libero', 'concerti', 902),
        ('Tempo libero', 'videogiochi', 903),
        ('Tempo libero', 'hobby', 904),
        ('Tempo libero', 'libri', 905),
        ('Tempo libero', 'eventi', 906),
        ('Tecnologia', NULL, 1000),
        ('Tecnologia', 'Informatica', 1001),
        ('Tecnologia', 'telefonia', 1002),
        ('Tecnologia', 'elettronica', 1003),
        ('Tecnologia', 'accessori tecnologici', 1004),
        ('Animali domestici', NULL, 1100),
        ('Animali domestici', 'Alimentazione', 1101),
        ('Animali domestici', 'veterinario', 1102),
        ('Animali domestici', 'accessori', 1103),
        ('Viaggi e vacanze', NULL, 1200),
        ('Viaggi e vacanze', 'Alloggi', 1201),
        ('Viaggi e vacanze', 'voli e trasporti', 1202),
        ('Viaggi e vacanze', 'escursioni e attivit? turistiche', 1203),
        ('Regali e ricorrenze', NULL, 1300),
        ('Regali e ricorrenze', 'Regali', 1301),
        ('Regali e ricorrenze', 'cerimonie', 1302),
        ('Regali e ricorrenze', 'festeggiamenti', 1303),
        ('Servizi', NULL, 1400),
        ('Servizi', 'Servizi professionali', 1401),
        ('Servizi', 'postali', 1402),
        ('Servizi', 'amministrativi e altri servizi', 1403),
        ('Altro', NULL, 1500),
        ('Altro', 'Spese non riconducibili alle precedenti', 1501)
    ) AS catalog(macro, sub, position)
    ON CONFLICT (family_id, lower(trim(name))) DO UPDATE
        SET macrocategory=EXCLUDED.macrocategory, subcategory=EXCLUDED.subcategory, catalog_order=EXCLUDED.catalog_order;
$$;

SELECT seed_merchant_categories(id) FROM families;

CREATE FUNCTION seed_family_merchant_categories() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM seed_merchant_categories(NEW.id);
    RETURN NEW;
END;
$$;
CREATE TRIGGER family_merchant_categories AFTER INSERT ON families
    FOR EACH ROW EXECUTE FUNCTION seed_family_merchant_categories();
