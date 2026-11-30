ALTER TABLE movements
    ADD COLUMN manual_operation_type VARCHAR(24),
    ADD COLUMN operation_type_version INTEGER NOT NULL DEFAULT 0 CHECK (operation_type_version >= 0),
    ADD COLUMN operation_type_updated_at TIMESTAMPTZ,
    ADD COLUMN operation_type_updated_by UUID,
    ADD CONSTRAINT movement_manual_operation_type CHECK (manual_operation_type IS NULL OR manual_operation_type IN (
        'POS','SEPA','WITHDRAWAL','TRANSFER','FEES','CARD','INTERNAL_TRANSFER','TOP_UP','TAX','INSTALLMENT','UNKNOWN')),
    ADD CONSTRAINT movement_operation_type_author FOREIGN KEY (family_id, operation_type_updated_by)
        REFERENCES family_memberships(family_id, user_id),
    ADD CONSTRAINT movement_operation_type_metadata CHECK (
        (operation_type_updated_at IS NULL) = (operation_type_updated_by IS NULL)
        AND (manual_operation_type IS NULL OR operation_type_updated_by IS NOT NULL));
