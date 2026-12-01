CREATE TABLE IF NOT EXISTS pipelines(id VARCHAR(36) PRIMARY KEY, created_at BIGINT NOT NULL, definition TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS executions(id VARCHAR(36) PRIMARY KEY, pipeline_id VARCHAR(36) NOT NULL REFERENCES pipelines(id), status VARCHAR(16) NOT NULL, queued_at BIGINT NOT NULL, snapshot TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS execution_status_time ON executions(status,queued_at);
CREATE INDEX IF NOT EXISTS execution_pipeline_time ON executions(pipeline_id,queued_at);
