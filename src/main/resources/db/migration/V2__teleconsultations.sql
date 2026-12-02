CREATE TABLE patient_identity (
    unit_id uuid NOT NULL,
    patient_id uuid NOT NULL,
    subject varchar(255) NOT NULL,
    PRIMARY KEY (unit_id, patient_id),
    UNIQUE (unit_id, subject),
    FOREIGN KEY (unit_id, patient_id) REFERENCES patient
);

CREATE TABLE teleconsultation (
    id uuid PRIMARY KEY,
    unit_id uuid NOT NULL,
    patient_id uuid NOT NULL,
    physician_id uuid REFERENCES professional,
    encounter_id uuid,
    status varchar(20) NOT NULL CHECK (status IN ('WAITING', 'PREPARING', 'READY', 'CLOSING', 'CLOSED', 'CANCELLED')),
    room_sid varchar(34) UNIQUE,
    requested_at timestamptz NOT NULL DEFAULT now(),
    finished_at timestamptz,
    FOREIGN KEY (unit_id, patient_id) REFERENCES patient,
    FOREIGN KEY (unit_id, encounter_id) REFERENCES encounter,
    CHECK (
        (status = 'WAITING' AND physician_id IS NULL AND encounter_id IS NULL AND room_sid IS NULL) OR
        (status = 'CANCELLED' AND encounter_id IS NULL AND room_sid IS NULL) OR
        (status = 'PREPARING' AND physician_id IS NOT NULL AND encounter_id IS NULL AND room_sid IS NULL) OR
        (status IN ('READY', 'CLOSING', 'CLOSED') AND physician_id IS NOT NULL AND encounter_id IS NOT NULL AND room_sid IS NOT NULL)
    )
);

CREATE INDEX teleconsultation_waiting ON teleconsultation (unit_id, requested_at, id) WHERE status = 'WAITING';
CREATE UNIQUE INDEX teleconsultation_active_patient ON teleconsultation (unit_id, patient_id)
    WHERE status IN ('WAITING', 'PREPARING', 'READY', 'CLOSING');
CREATE UNIQUE INDEX teleconsultation_active_physician ON teleconsultation (physician_id)
    WHERE status IN ('PREPARING', 'READY', 'CLOSING');
