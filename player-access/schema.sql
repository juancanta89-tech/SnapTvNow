CREATE TABLE IF NOT EXISTS player_accounts (
    id TEXT PRIMARY KEY,
    expires_at_ms INTEGER NOT NULL,
    suspended INTEGER NOT NULL DEFAULT 0 CHECK (suspended IN (0, 1)),
    activation_hash TEXT UNIQUE,
    activation_until_ms INTEGER,
    device_token_hash TEXT UNIQUE,
    initial_duration_ms INTEGER
);
