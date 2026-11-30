CREATE TABLE merchant_keyword_rules (
    family_id UUID NOT NULL REFERENCES families(id),
    keywords VARCHAR(160) NOT NULL CHECK (length(trim(keywords)) > 0),
    category_id UUID NOT NULL,
    updated_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (family_id,keywords),
    FOREIGN KEY (family_id,category_id) REFERENCES merchant_categories(family_id,id) ON DELETE CASCADE,
    FOREIGN KEY (family_id,updated_by) REFERENCES family_memberships(family_id,user_id)
);
