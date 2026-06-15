CREATE SEQUENCE IF NOT EXISTS iban_import_task_seq START WITH 1 INCREMENT BY 1;

CREATE SEQUENCE IF NOT EXISTS iban_import_error_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE iban_import_task
(
    id              BIGINT                      NOT NULL,
    file_name       VARCHAR(255)                NOT NULL,
    status          VARCHAR(20)                 NOT NULL DEFAULT 'PENDING',
    total_lines     BIGINT                      NOT NULL DEFAULT 0,
    processed_lines BIGINT                      NOT NULL DEFAULT 0,
    success_count   BIGINT                      NOT NULL DEFAULT 0,
    error_count     BIGINT                      NOT NULL DEFAULT 0,
    user_id         BIGINT                      NOT NULL,
    created_at      TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    finished_at     TIMESTAMP WITHOUT TIME ZONE,
    error_message   TEXT,
    CONSTRAINT pk_iban_import_task PRIMARY KEY (id)
);

CREATE TABLE iban_import_error
(
    id          BIGINT NOT NULL,
    task_id     BIGINT NOT NULL,
    line_number BIGINT NOT NULL,
    line_content VARCHAR(255),
    error_reason VARCHAR(500),
    CONSTRAINT pk_iban_import_error PRIMARY KEY (id)
);

ALTER TABLE iban_import_error
    ADD CONSTRAINT fk_iban_import_error_task FOREIGN KEY (task_id) REFERENCES iban_import_task (id);

CREATE INDEX idx_iban_import_error_task ON iban_import_error (task_id);
CREATE INDEX idx_iban_import_task_user ON iban_import_task (user_id);
CREATE INDEX idx_iban_import_task_status ON iban_import_task (status);
