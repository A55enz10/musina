-- Rimuovere una categoria inutilizzata svuota solo la scelta provvisoria,
-- senza azzerare la famiglia della riga sorgente.
ALTER TABLE import_rows DROP CONSTRAINT import_row_category;
ALTER TABLE import_rows ADD CONSTRAINT import_row_category
    FOREIGN KEY (family_id,category_id) REFERENCES merchant_categories(family_id,id)
    ON DELETE SET NULL (category_id);
