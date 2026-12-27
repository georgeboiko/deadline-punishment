CREATE TABLE users (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    display_name TEXT NOT NULL CHECK (btrim(display_name) <> ''),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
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
    planned_on    DATE,
    completed_at  TIMESTAMPTZ,
    list_id       BIGINT,
    folder_id     BIGINT,
    list_position INTEGER,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CHECK ((list_id IS NULL) = (list_position IS NULL)),
    CHECK (list_position > 0),

    FOREIGN KEY (user_id, list_id) REFERENCES collections (user_id, id),
    FOREIGN KEY (user_id, folder_id) REFERENCES collections (user_id, id)
);

CREATE INDEX tasks_calendar_idx ON tasks (user_id, planned_on);
CREATE INDEX tasks_folder_idx ON tasks (user_id, folder_id);