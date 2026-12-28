CREATE TABLE users (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    display_name  TEXT NOT NULL CHECK (btrim(display_name) <> ''),
    email         TEXT NOT NULL UNIQUE CHECK (email = lower(btrim(email)) AND email <> ''),
    password_hash TEXT NOT NULL CHECK (btrim(password_hash) <> ''),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE revoked_access_tokens (
    jti        UUID PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE collections (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind       TEXT NOT NULL CHECK (kind IN ('list', 'folder')),
    name       TEXT NOT NULL CHECK (btrim(name) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    UNIQUE (user_id, id)
);

CREATE TABLE tasks (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title         TEXT NOT NULL CHECK (btrim(title) <> ''),
    scheduled_on  DATE,
    starts_at     TIMESTAMPTZ,
    ends_at       TIMESTAMPTZ,
    is_event      BOOLEAN NOT NULL DEFAULT FALSE,
    completed_at  TIMESTAMPTZ,
    list_id       BIGINT,
    folder_id     BIGINT,
    list_position INTEGER,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT tasks_schedule_shape CHECK (
        (NOT is_event AND scheduled_on IS NOT NULL AND starts_at IS NULL AND ends_at IS NULL)
        OR
        (is_event AND scheduled_on IS NULL AND starts_at IS NOT NULL AND ends_at IS NOT NULL AND starts_at < ends_at)
    ),
    CHECK ((list_id IS NULL) = (list_position IS NULL)),
    CHECK (list_position > 0),

    FOREIGN KEY (user_id, list_id) REFERENCES collections (user_id, id),
    FOREIGN KEY (user_id, folder_id) REFERENCES collections (user_id, id)
);
