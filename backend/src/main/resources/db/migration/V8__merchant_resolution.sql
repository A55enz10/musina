-- Le scelte di anteprima restano separate dai dati bancari originali.
ALTER TABLE import_rows
    ADD COLUMN merchant_key VARCHAR(512),
    ADD COLUMN category_id UUID,
    ADD COLUMN category_version INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN category_manual BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN category_updated_by UUID,
    ADD CONSTRAINT import_row_category_author FOREIGN KEY (family_id,category_updated_by) REFERENCES family_memberships(family_id,user_id),
    ADD CONSTRAINT import_row_category FOREIGN KEY (family_id,category_id) REFERENCES merchant_categories(family_id,id) ON DELETE SET NULL;
ALTER TABLE movements ADD COLUMN category_automatic BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE merchant_category_rules (
    family_id UUID NOT NULL REFERENCES families(id),
    merchant_key VARCHAR(512) NOT NULL,
    category_id UUID NOT NULL,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(family_id,merchant_key),
    FOREIGN KEY(family_id,category_id) REFERENCES merchant_categories(family_id,id) ON DELETE CASCADE,
    FOREIGN KEY(family_id,updated_by) REFERENCES family_memberships(family_id,user_id)
);
CREATE TABLE merchant_category_hints (
    token VARCHAR(80) PRIMARY KEY,
    catalog_order INTEGER NOT NULL
);
INSERT INTO merchant_category_hints(token,catalog_order) VALUES
    ('SUPERMERCATO',101),('SUPERMERCATI',101),
    ('RISTORANTE',201),('RISTORANTI',201),('PIZZERIA',201),('PIZZERIE',201),
    ('BAR',202),('CAFFETTERIA',202),('FERRAMENTA',304),('PARCHEGGIO',402),
    ('FARMACIA',501),('FARMACIE',501),('DENTISTA',504),('OTTICA',505),
    ('PALESTRA',801),('CINEMA',901),('LIBRERIA',905),('VETERINARIO',1102);
