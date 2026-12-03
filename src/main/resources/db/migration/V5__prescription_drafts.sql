UPDATE prescription SET medication = jsonb_build_array(medication)
WHERE jsonb_typeof(medication) = 'object';

ALTER TABLE prescription
    ADD COLUMN draft_version bigint,
    ADD CONSTRAINT prescription_medication_array CHECK (jsonb_typeof(medication) = 'array');

CREATE TABLE prescription_draft (
    unit_id uuid NOT NULL,
    encounter_id uuid NOT NULL,
    version bigint NOT NULL CHECK (version > 0),
    medications jsonb NOT NULL CHECK (jsonb_typeof(medications) = 'array'),
    PRIMARY KEY (unit_id, encounter_id),
    FOREIGN KEY (unit_id, encounter_id) REFERENCES encounter
);
