-- Schema precedente: solo identità (V1). Nessun conto legacy o titolare da inventare.
CREATE TABLE persons (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL REFERENCES families(id),
    name VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (family_id, id)
);
CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL REFERENCES families(id),
    name VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0),
    ownership_type VARCHAR(10) NOT NULL CHECK (ownership_type IN ('PERSONAL', 'JOINT')),
    currency VARCHAR(3) NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (family_id, id)
);
CREATE TABLE account_owners (
    family_id UUID NOT NULL,
    account_id UUID NOT NULL,
    person_id UUID NOT NULL,
    PRIMARY KEY (family_id, account_id, person_id),
    FOREIGN KEY (family_id, account_id) REFERENCES accounts(family_id, id),
    FOREIGN KEY (family_id, person_id) REFERENCES persons(family_id, id)
);
CREATE INDEX owners_person_idx ON account_owners(family_id, person_id, account_id);
CREATE TABLE account_groups (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL REFERENCES families(id),
    name VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0),
    archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (family_id, id)
);
CREATE TABLE group_persons (
    family_id UUID NOT NULL,
    group_id UUID NOT NULL,
    person_id UUID NOT NULL,
    inserted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (family_id, group_id, person_id),
    FOREIGN KEY (family_id, group_id) REFERENCES account_groups(family_id, id),
    FOREIGN KEY (family_id, person_id) REFERENCES persons(family_id, id)
);
CREATE INDEX group_persons_person_idx ON group_persons(family_id, person_id);
CREATE TABLE group_accounts (
    family_id UUID NOT NULL,
    group_id UUID NOT NULL,
    account_id UUID NOT NULL,
    inserted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (family_id, group_id, account_id),
    FOREIGN KEY (family_id, group_id) REFERENCES account_groups(family_id, id),
    FOREIGN KEY (family_id, account_id) REFERENCES accounts(family_id, id)
);
CREATE INDEX group_accounts_account_idx ON group_accounts(family_id, account_id);

-- Aggiorna la versione dei conti prima di cambiare titolari: serializza anche
-- scritture SQL concorrenti e provoca errore di serializzazione con snapshot obsoleti.
CREATE FUNCTION lock_owned_accounts() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        UPDATE accounts SET ownership_type = ownership_type WHERE id = NEW.account_id;
    ELSIF TG_OP = 'DELETE' THEN
        UPDATE accounts SET ownership_type = ownership_type WHERE id = OLD.account_id;
    ELSE
        PERFORM id FROM accounts WHERE id IN (OLD.account_id, NEW.account_id) ORDER BY id FOR UPDATE;
        UPDATE accounts SET ownership_type = ownership_type WHERE id IN (OLD.account_id, NEW.account_id);
    END IF;
    RETURN COALESCE(NEW, OLD);
END;
$$;
CREATE TRIGGER lock_account_owners BEFORE INSERT OR UPDATE OR DELETE ON account_owners
    FOR EACH ROW EXECUTE FUNCTION lock_owned_accounts();

CREATE FUNCTION check_account_ownership() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    affected UUID[];
    target UUID;
    kind VARCHAR(10);
    owners BIGINT;
BEGIN
    IF TG_TABLE_NAME = 'accounts' THEN
        affected := ARRAY[NEW.id];
    ELSIF TG_OP = 'INSERT' THEN
        affected := ARRAY[NEW.account_id];
    ELSIF TG_OP = 'DELETE' THEN
        affected := ARRAY[OLD.account_id];
    ELSE
        affected := ARRAY[OLD.account_id, NEW.account_id];
    END IF;
    FOR target IN SELECT DISTINCT unnest(affected) ORDER BY 1 LOOP
        SELECT ownership_type INTO kind FROM accounts WHERE id = target FOR UPDATE;
        IF FOUND THEN
            SELECT count(*) INTO owners FROM account_owners WHERE account_id = target;
            IF (kind = 'PERSONAL' AND owners <> 1) OR (kind = 'JOINT' AND owners < 2) THEN
                RAISE EXCEPTION 'Titolarita del conto incoerente' USING ERRCODE = '23514';
            END IF;
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER accounts_ownership_count AFTER INSERT OR UPDATE ON accounts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_account_ownership();
CREATE CONSTRAINT TRIGGER owners_ownership_count AFTER INSERT OR UPDATE OR DELETE ON account_owners
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_account_ownership();
