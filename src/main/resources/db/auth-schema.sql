CREATE TABLE IF NOT EXISTS app_user (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    username             TEXT NOT NULL COLLATE NOCASE UNIQUE,
    display_name         TEXT NOT NULL,
    password_hash        TEXT NOT NULL,
    role                 TEXT NOT NULL CHECK (role IN ('ADMIN', 'OPERATOR', 'VIEWER')),
    enabled              INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    must_change_password INTEGER NOT NULL DEFAULT 1 CHECK (must_change_password IN (0, 1)),
    session_version      INTEGER NOT NULL DEFAULT 0 CHECK (session_version >= 0)
);

CREATE TABLE IF NOT EXISTS security_audit (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    actor_user_id INTEGER REFERENCES app_user(id),
    action        TEXT NOT NULL,
    target        TEXT NOT NULL,
    result        TEXT NOT NULL CHECK (result IN ('SUCCESS', 'DENIED')),
    created_at    TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
