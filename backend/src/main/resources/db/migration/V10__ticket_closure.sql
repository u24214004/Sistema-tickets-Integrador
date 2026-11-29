-- CERRADO: the client confirmed the solution of a RESUELTO ticket. Final, like CANCELADO.
ALTER TABLE tickets DROP CONSTRAINT tickets_status_check;
ALTER TABLE tickets ADD CONSTRAINT tickets_status_check CHECK (status IN
    ('ABIERTO', 'EN_PROCESO', 'EN_ESPERA', 'RESUELTO', 'CANCELADO', 'CERRADO'));

ALTER TABLE tickets ADD COLUMN closed_by BIGINT REFERENCES app_users(id);
ALTER TABLE tickets ADD COLUMN closed_at TIMESTAMP WITH TIME ZONE;
-- Both are set together, exactly when (and only when) the ticket is closed.
ALTER TABLE tickets ADD CONSTRAINT tickets_closure_check CHECK (
    (status = 'CERRADO' AND closed_by IS NOT NULL AND closed_at IS NOT NULL)
    OR (status <> 'CERRADO' AND closed_by IS NULL AND closed_at IS NULL));
