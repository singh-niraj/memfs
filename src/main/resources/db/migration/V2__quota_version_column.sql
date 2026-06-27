-- Optimistic locking column for quota_usage
ALTER TABLE quota_usage ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
