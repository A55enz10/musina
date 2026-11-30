-- Natura economica legata alla categoria (ADR 0023): decide la riga del report in cui confluisce il movimento.
-- INCOME reddito, CONSUMPTION consumo (accrediti = rimborsi che lo riducono), OTHER_OUTFLOW altra uscita (mutuo, PAC),
-- OTHER_INFLOW altra entrata (disinvestimenti, prestiti), TRANSFER trasferimento escluso da entrate/uscite,
-- UNCLEAR da chiarire.
ALTER TABLE merchant_categories
    ADD COLUMN nature VARCHAR(16) NOT NULL DEFAULT 'CONSUMPTION',
    ADD CONSTRAINT merchant_category_nature CHECK (nature IN
        ('INCOME','CONSUMPTION','OTHER_OUTFLOW','OTHER_INFLOW','TRANSFER','UNCLEAR')),
    DROP CONSTRAINT merchant_category_system_key,
    ADD CONSTRAINT merchant_category_system_key CHECK (system_key IS NULL OR system_key IN (
        'SEPA','WITHDRAWAL','FEES','INTERNAL_TRANSFER','TOP_UP','TAX','INSTALLMENT','SALARY','OTHER',
        'INVESTMENT','OTHER_INCOME'));

-- Natura predefinita delle categorie di sistema; quelle dell'utente restano consumo.
CREATE OR REPLACE FUNCTION system_category_nature(key VARCHAR) RETURNS VARCHAR LANGUAGE SQL IMMUTABLE AS $$
    SELECT CASE key
        WHEN 'SALARY' THEN 'INCOME'
        WHEN 'INTERNAL_TRANSFER' THEN 'TRANSFER'
        WHEN 'TOP_UP' THEN 'TRANSFER'
        WHEN 'INSTALLMENT' THEN 'OTHER_OUTFLOW'
        WHEN 'INVESTMENT' THEN 'OTHER_OUTFLOW'
        WHEN 'OTHER_INCOME' THEN 'OTHER_INFLOW'
        WHEN 'OTHER' THEN 'UNCLEAR'
        ELSE 'CONSUMPTION' END;
$$;

-- Dizionario V12 più due categorie di sistema selezionabili ma mai assegnate automaticamente.
CREATE OR REPLACE FUNCTION seed_merchant_categories(target_family UUID) RETURNS void LANGUAGE SQL SET search_path FROM CURRENT AS $$
    INSERT INTO merchant_categories(id,family_id,name,macrocategory,catalog_order)
    SELECT gen_random_uuid(),target_family,name,name,position FROM (VALUES
        ('Alimentari',100),('Ristorazione',200),('Casa',300),('Trasporti',400),('Salute',500),
        ('Cura personale',600),('Abbigliamento',700),('Sport',800),('Tempo libero',900),('Tecnologia',1000),
        ('Animali domestici',1100),('Viaggi e vacanze',1200),('Regali e ricorrenze',1300),('Servizi',1400),('Altro',1500)
    ) AS catalog(name,position)
    ON CONFLICT (family_id,lower(trim(name))) DO UPDATE SET macrocategory=EXCLUDED.macrocategory,catalog_order=EXCLUDED.catalog_order;
    INSERT INTO merchant_categories(id,family_id,name,macrocategory,catalog_order,system_key,nature)
    SELECT gen_random_uuid(),target_family,name,name,position,system_key,system_category_nature(system_key) FROM (VALUES
        ('Addebiti SEPA',2000,'SEPA'),('Prelievi',2100,'WITHDRAWAL'),('Commissioni e spese bancarie',2200,'FEES'),
        ('Giroconti',2300,'INTERNAL_TRANSFER'),('Ricariche',2400,'TOP_UP'),('Imposte e tributi',2500,'TAX'),
        ('Rate e finanziamenti',2600,'INSTALLMENT'),('Stipendi',2700,'SALARY'),('Altre operazioni',2800,'OTHER'),
        ('Investimenti / Versamenti PAC',2900,'INVESTMENT'),('Altre entrate',3000,'OTHER_INCOME')
    ) AS catalog(name,position,system_key)
    ON CONFLICT (family_id,lower(trim(name))) DO UPDATE SET system_key=EXCLUDED.system_key,
        macrocategory=EXCLUDED.macrocategory,catalog_order=EXCLUDED.catalog_order,archived=false;
$$;
SELECT seed_merchant_categories(id) FROM families;
-- Le categorie di sistema già esistenti ricevono la natura predefinita una sola volta, qui.
UPDATE merchant_categories SET nature=system_category_nature(system_key) WHERE system_key IS NOT NULL;
