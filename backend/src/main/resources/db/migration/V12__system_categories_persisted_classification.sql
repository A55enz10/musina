-- Categorie di base come voci reali del dizionario, collegate al riconoscimento con una chiave interna.
ALTER TABLE merchant_categories
    ADD COLUMN system_key VARCHAR(24),
    ADD CONSTRAINT merchant_category_system_key CHECK (system_key IS NULL OR system_key IN (
        'SEPA','WITHDRAWAL','FEES','INTERNAL_TRANSFER','TOP_UP','TAX','INSTALLMENT','SALARY','OTHER'));
CREATE UNIQUE INDEX merchant_categories_system_idx ON merchant_categories(family_id, system_key)
    WHERE system_key IS NOT NULL;

-- Dizionario piatto (V10) e categorie di sistema; un nome già presente viene riusato, mai duplicato.
CREATE OR REPLACE FUNCTION seed_merchant_categories(target_family UUID) RETURNS void LANGUAGE SQL SET search_path FROM CURRENT AS $$
    INSERT INTO merchant_categories(id,family_id,name,macrocategory,catalog_order)
    SELECT gen_random_uuid(),target_family,name,name,position FROM (VALUES
        ('Alimentari',100),('Ristorazione',200),('Casa',300),('Trasporti',400),('Salute',500),
        ('Cura personale',600),('Abbigliamento',700),('Sport',800),('Tempo libero',900),('Tecnologia',1000),
        ('Animali domestici',1100),('Viaggi e vacanze',1200),('Regali e ricorrenze',1300),('Servizi',1400),('Altro',1500)
    ) AS catalog(name,position)
    ON CONFLICT (family_id,lower(trim(name))) DO UPDATE SET macrocategory=EXCLUDED.macrocategory,catalog_order=EXCLUDED.catalog_order;
    INSERT INTO merchant_categories(id,family_id,name,macrocategory,catalog_order,system_key)
    SELECT gen_random_uuid(),target_family,name,name,position,system_key FROM (VALUES
        ('Addebiti SEPA',2000,'SEPA'),('Prelievi',2100,'WITHDRAWAL'),('Commissioni e spese bancarie',2200,'FEES'),
        ('Giroconti',2300,'INTERNAL_TRANSFER'),('Ricariche',2400,'TOP_UP'),('Imposte e tributi',2500,'TAX'),
        ('Rate e finanziamenti',2600,'INSTALLMENT'),('Stipendi',2700,'SALARY'),('Altre operazioni',2800,'OTHER')
    ) AS catalog(name,position,system_key)
    ON CONFLICT (family_id,lower(trim(name))) DO UPDATE SET system_key=EXCLUDED.system_key,
        macrocategory=EXCLUDED.macrocategory,catalog_order=EXCLUDED.catalog_order,archived=false;
$$;
SELECT seed_merchant_categories(id) FROM families;

-- Classificazione salvata sul movimento: fatti della sorgente copiati una volta, esito del riconoscimento versionato.
-- I movimenti esistenti restano con classification_version NULL finché il ricalcolo all'avvio non li completa.
ALTER TABLE movements
    ADD COLUMN source_cause VARCHAR(4000),
    ADD COLUMN source_merchant_category VARCHAR(4000),
    ADD COLUMN card_statement BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN auto_operation_type VARCHAR(24),
    ADD COLUMN refinement_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN classification_version INTEGER CHECK (classification_version IS NULL OR classification_version > 0),
    ADD CONSTRAINT movement_auto_operation_type CHECK (auto_operation_type IS NULL OR auto_operation_type IN (
        'POS','SEPA','WITHDRAWAL','TRANSFER','FEES','CARD','INTERNAL_TRANSFER','TOP_UP','TAX','INSTALLMENT','UNKNOWN'));
CREATE INDEX movements_category_idx ON movements(family_id, account_id, merchant_category_id);
CREATE INDEX movements_unclassified_idx ON movements(family_id) WHERE classification_version IS NULL;
