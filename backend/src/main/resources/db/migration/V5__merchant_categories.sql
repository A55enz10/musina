CREATE TABLE merchant_categories (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL REFERENCES families(id),
    name VARCHAR(80) NOT NULL CHECK (length(trim(name)) > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by UUID NOT NULL,
    UNIQUE (family_id, id),
    FOREIGN KEY (family_id, created_by) REFERENCES family_memberships(family_id, user_id)
);
CREATE UNIQUE INDEX merchant_categories_name_idx ON merchant_categories(family_id, lower(trim(name)));

ALTER TABLE movements
    ADD COLUMN merchant_category_id UUID,
    ADD COLUMN merchant_category_version INTEGER NOT NULL DEFAULT 0 CHECK (merchant_category_version >= 0),
    ADD COLUMN merchant_category_updated_at TIMESTAMPTZ,
    ADD COLUMN merchant_category_updated_by UUID,
    ADD CONSTRAINT movement_merchant_category FOREIGN KEY (family_id, merchant_category_id)
        REFERENCES merchant_categories(family_id, id),
    ADD CONSTRAINT movement_merchant_category_author FOREIGN KEY (family_id, merchant_category_updated_by)
        REFERENCES family_memberships(family_id, user_id),
    ADD CONSTRAINT movement_merchant_category_metadata CHECK (
        (merchant_category_updated_at IS NULL) = (merchant_category_updated_by IS NULL)
        AND (merchant_category_id IS NULL OR merchant_category_updated_by IS NOT NULL));
