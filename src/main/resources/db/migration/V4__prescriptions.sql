CREATE TABLE prescription (
    unit_id uuid NOT NULL,
    encounter_id uuid NOT NULL,
    id uuid NOT NULL,
    physician_id uuid NOT NULL REFERENCES professional,
    clinic_name varchar(150) NOT NULL,
    patient_name varchar(150) NOT NULL,
    physician_name varchar(150) NOT NULL,
    registration varchar(40) NOT NULL,
    registration_region varchar(2) NOT NULL,
    medication jsonb NOT NULL,
    issued_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (unit_id, encounter_id, id),
    FOREIGN KEY (unit_id, encounter_id) REFERENCES encounter
);
