ALTER TABLE tickets ADD COLUMN assignee_id BIGINT REFERENCES app_users(id);
CREATE INDEX idx_tickets_assignee ON tickets(assignee_id);
