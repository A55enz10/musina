ALTER TABLE family_memberships ADD CONSTRAINT membership_family_user_unique UNIQUE (family_id, user_id);

CREATE TABLE import_batches (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    account_id UUID NOT NULL,
    created_by UUID NOT NULL,
    importer_id VARCHAR(80) NOT NULL,
    parser_version VARCHAR(20) NOT NULL,
    file_sha256 VARCHAR(64) NOT NULL CHECK (file_sha256 ~ '^[a-f0-9]{64}$'),
    original_content BYTEA NOT NULL CHECK (octet_length(original_content) BETWEEN 1 AND 5242880),
    status VARCHAR(12) NOT NULL CHECK (status IN ('PREVIEW', 'CONFIRMED')),
    version INTEGER NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    confirmed_at TIMESTAMPTZ,
    valid_rows INTEGER NOT NULL CHECK (valid_rows >= 0),
    info_rows INTEGER NOT NULL CHECK (info_rows >= 0),
    error_rows INTEGER NOT NULL CHECK (error_rows >= 0),
    first_date DATE,
    last_date DATE,
    UNIQUE (family_id, account_id, id),
    UNIQUE (family_id, account_id, file_sha256),
    FOREIGN KEY (family_id, account_id) REFERENCES accounts(family_id, id),
    FOREIGN KEY (family_id, created_by) REFERENCES family_memberships(family_id, user_id),
    CHECK ((first_date IS NULL AND last_date IS NULL) OR first_date <= last_date),
    CHECK ((status = 'CONFIRMED') = (confirmed_at IS NOT NULL))
);
CREATE TABLE import_rows (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    account_id UUID NOT NULL,
    batch_id UUID NOT NULL,
    source_position INTEGER NOT NULL CHECK (source_position > 0),
    payload JSONB NOT NULL,
    UNIQUE (family_id, account_id, id),
    UNIQUE (batch_id, source_position),
    FOREIGN KEY (family_id, account_id, batch_id) REFERENCES import_batches(family_id, account_id, id) ON DELETE CASCADE
);
CREATE TABLE movements (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    account_id UUID NOT NULL,
    booking_date DATE,
    value_date DATE,
    operation_date DATE,
    description VARCHAR(4000) NOT NULL CHECK (length(trim(description)) > 0),
    amount NUMERIC(19,2) NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (family_id, account_id, id),
    FOREIGN KEY (family_id, account_id) REFERENCES accounts(family_id, id),
    CHECK (booking_date IS NOT NULL OR value_date IS NOT NULL OR operation_date IS NOT NULL)
);
CREATE INDEX movements_booking_idx ON movements(family_id, account_id, booking_date, id);
CREATE INDEX movements_value_idx ON movements(family_id, account_id, value_date, id);
CREATE INDEX movements_operation_idx ON movements(family_id, account_id, operation_date, id);
CREATE TABLE movement_sources (
    family_id UUID NOT NULL,
    account_id UUID NOT NULL,
    source_row_id UUID PRIMARY KEY,
    movement_id UUID NOT NULL,
    FOREIGN KEY (family_id, account_id, source_row_id) REFERENCES import_rows(family_id, account_id, id) ON DELETE CASCADE,
    FOREIGN KEY (family_id, account_id, movement_id) REFERENCES movements(family_id, account_id, id)
);
CREATE INDEX movement_sources_movement_idx ON movement_sources(family_id, account_id, movement_id);
