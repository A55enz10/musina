-- Richiesta utente: un solo livello, preservando classificazioni e regole.
UPDATE movements m SET merchant_category_id=c.parent_id,
    merchant_category_version=merchant_category_version+1,merchant_category_updated_at=CURRENT_TIMESTAMP
FROM merchant_categories c WHERE c.family_id=m.family_id AND c.id=m.merchant_category_id AND c.parent_id IS NOT NULL;
UPDATE import_rows r SET category_id=c.parent_id,category_version=category_version+1
FROM merchant_categories c WHERE c.family_id=r.family_id AND c.id=r.category_id AND c.parent_id IS NOT NULL;
UPDATE merchant_category_rules r SET category_id=c.parent_id
FROM merchant_categories c WHERE c.family_id=r.family_id AND c.id=r.category_id AND c.parent_id IS NOT NULL;
DELETE FROM merchant_categories WHERE parent_id IS NOT NULL;
UPDATE merchant_category_hints SET catalog_order=(catalog_order / 100) * 100;

-- Un dizionario piatto anche per le famiglie create dopo questa migrazione.
CREATE OR REPLACE FUNCTION seed_merchant_categories(target_family UUID) RETURNS void LANGUAGE SQL SET search_path FROM CURRENT AS $$
    INSERT INTO merchant_categories(id,family_id,name,macrocategory,catalog_order)
    SELECT gen_random_uuid(),target_family,name,name,position FROM (VALUES
        ('Alimentari',100),('Ristorazione',200),('Casa',300),('Trasporti',400),('Salute',500),
        ('Cura personale',600),('Abbigliamento',700),('Sport',800),('Tempo libero',900),('Tecnologia',1000),
        ('Animali domestici',1100),('Viaggi e vacanze',1200),('Regali e ricorrenze',1300),('Servizi',1400),('Altro',1500)
    ) AS catalog(name,position)
    ON CONFLICT (family_id,lower(trim(name))) DO UPDATE SET macrocategory=EXCLUDED.macrocategory,catalog_order=EXCLUDED.catalog_order;
$$;

-- Le colonne precedenti rimangono per compatibilità, ma non sono più utilizzabili.
ALTER TABLE merchant_categories ADD CONSTRAINT merchant_category_flat CHECK (parent_id IS NULL AND subcategory IS NULL);
