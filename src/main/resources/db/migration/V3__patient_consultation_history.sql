CREATE INDEX patient_identity_subject ON patient_identity (subject, unit_id);
CREATE INDEX teleconsultation_patient_history
    ON teleconsultation (unit_id, patient_id, requested_at DESC, id DESC)
    WHERE status IN ('CLOSED', 'CANCELLED');
