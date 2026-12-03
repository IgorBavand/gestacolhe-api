CREATE TABLE medication_catalog (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(120) NOT NULL UNIQUE CHECK (btrim(name) <> '')
);
