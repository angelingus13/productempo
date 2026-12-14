-- Referencia de la migración aditiva aplicada por DatabaseHelper en una transacción.
-- No modifica los datos de topics, categories ni history.
CREATE TABLE IF NOT EXISTS suite_items (
    id TEXT PRIMARY KEY,
    kind TEXT NOT NULL,
    data TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_suite_kind ON suite_items(kind);
CREATE TABLE IF NOT EXISTS suite_meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
-- SQLiteOpenHelper actualiza user_version a 3 al confirmar la transacción.
