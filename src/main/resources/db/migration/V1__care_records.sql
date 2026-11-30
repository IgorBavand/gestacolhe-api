CREATE TABLE care_unit (
    id uuid PRIMARY KEY,
    name varchar(150) NOT NULL
);

CREATE TABLE professional (
    id uuid PRIMARY KEY,
    identity_subject varchar(255) NOT NULL UNIQUE,
    display_name varchar(150) NOT NULL,
    council varchar(20),
    registration varchar(40),
    registration_region varchar(2),
    active boolean NOT NULL DEFAULT false,
    CHECK (num_nonnulls(council, registration, registration_region) IN (0, 3)),
    UNIQUE (council, registration, registration_region)
);

CREATE TABLE unit_membership (
    unit_id uuid NOT NULL REFERENCES care_unit,
    professional_id uuid NOT NULL REFERENCES professional,
    role varchar(20) NOT NULL CHECK (role IN ('ADMIN', 'CLINICIAN')),
    active boolean NOT NULL DEFAULT false,
    PRIMARY KEY (unit_id, professional_id)
);

CREATE TABLE patient (
    unit_id uuid NOT NULL REFERENCES care_unit,
    id uuid NOT NULL,
    full_name varchar(150) NOT NULL,
    birth_date date NOT NULL,
    PRIMARY KEY (unit_id, id)
);

CREATE INDEX patient_search_idx ON patient (unit_id, lower(full_name), id);

CREATE TABLE encounter (
    unit_id uuid NOT NULL,
    id uuid NOT NULL,
    patient_id uuid NOT NULL,
    opened_by uuid NOT NULL REFERENCES professional,
    assigned_to uuid REFERENCES professional,
    status varchar(20) NOT NULL CHECK (status IN ('WAITING', 'IN_TRIAGE', 'TRIAGED', 'CLOSED')),
    version bigint NOT NULL DEFAULT 0,
    opened_at timestamptz NOT NULL DEFAULT now(),
    closed_at timestamptz,
    PRIMARY KEY (unit_id, id),
    FOREIGN KEY (unit_id, patient_id) REFERENCES patient
);

CREATE INDEX encounter_queue_idx ON encounter (unit_id, status, opened_at, id);

CREATE TABLE triage_record (
    unit_id uuid NOT NULL,
    encounter_id uuid NOT NULL,
    id uuid NOT NULL,
    professional_id uuid NOT NULL REFERENCES professional,
    operation_id uuid NOT NULL,
    clinical_input jsonb NOT NULL,
    result jsonb NOT NULL,
    decision varchar(20),
    decision_reason varchar(500),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (unit_id, encounter_id, id),
    UNIQUE (unit_id, encounter_id, operation_id),
    FOREIGN KEY (unit_id, encounter_id) REFERENCES encounter
);

CREATE TABLE sbar_draft (
    unit_id uuid NOT NULL,
    encounter_id uuid NOT NULL,
    triage_id uuid NOT NULL,
    content jsonb NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    updated_by uuid NOT NULL REFERENCES professional,
    approved_by uuid REFERENCES professional,
    approved_at timestamptz,
    PRIMARY KEY (unit_id, encounter_id, triage_id),
    FOREIGN KEY (unit_id, encounter_id, triage_id) REFERENCES triage_record
);

CREATE TABLE prenatal_history (
    unit_id uuid NOT NULL,
    patient_id uuid NOT NULL,
    cycle_id uuid NOT NULL,
    item_id varchar(80) NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('COMPLETED', 'NOT_COMPLETED', 'UNKNOWN')),
    updated_by uuid NOT NULL REFERENCES professional,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (unit_id, patient_id, cycle_id, item_id),
    FOREIGN KEY (unit_id, patient_id) REFERENCES patient
);

CREATE TABLE access_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    unit_id uuid NOT NULL REFERENCES care_unit,
    actor_id uuid NOT NULL REFERENCES professional,
    action varchar(40) NOT NULL,
    entity_id uuid,
    occurred_at timestamptz NOT NULL DEFAULT now()
);
