CREATE TABLE IF NOT EXISTS logs (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_time TIMESTAMPTZ NOT NULL,
    level      TEXT        NOT NULL,
    logger     TEXT        NOT NULL,
    thread     TEXT        NOT NULL,
    message    TEXT        NOT NULL,
    exception  TEXT
);

CREATE INDEX IF NOT EXISTS logs_event_time_idx ON logs (event_time);
