-- Rebuild the parent and both referencing tables together so foreign keys stay enabled.
-- No live or deleted records are discarded. Keep column order identical to the V5 database.
CREATE TABLE new_plans (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    start_date TEXT NOT NULL,
    end_date TEXT NOT NULL CHECK (end_date >= start_date),
    limit_amount INTEGER NOT NULL CHECK (limit_amount > 0),
    currency TEXT NOT NULL CHECK (currency IN ('USD', 'ILS', 'RUB', 'TRY', 'EUR')),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 1
);
INSERT INTO new_plans SELECT * FROM budget_plans;
CREATE TABLE new_links (
    plan_id TEXT NOT NULL REFERENCES new_plans (id),
    category_id TEXT NOT NULL REFERENCES categories (id),
    PRIMARY KEY (plan_id, category_id)
);
INSERT INTO new_links SELECT * FROM budget_plan_categories;
CREATE TABLE new_entries (
    id          TEXT PRIMARY KEY,
    account_id  TEXT REFERENCES accounts (id),
    category_id TEXT    NOT NULL REFERENCES categories (id),
    type        TEXT    NOT NULL CHECK (type IN ('INCOME', 'EXPENSE')),
    amount      INTEGER NOT NULL CHECK (amount > 0),                  -- minor units
    currency    TEXT    NOT NULL,
    occurred_on TEXT    NOT NULL,                                     -- date, YYYY-MM-DD
    note        TEXT,
    created_at  TEXT    NOT NULL,
    updated_at  TEXT    NOT NULL,
    deleted     INTEGER NOT NULL DEFAULT 0,
    version     INTEGER NOT NULL DEFAULT 1,
    sync_state  TEXT    NOT NULL DEFAULT 'PENDING' CHECK (sync_state IN ('PENDING', 'SYNCED')),
    budget_plan_id TEXT REFERENCES new_plans (id)
);
INSERT INTO new_entries SELECT * FROM transactions;
DROP TABLE budget_plan_categories;
DROP TABLE transactions;
DROP TABLE budget_plans;
ALTER TABLE new_plans RENAME TO budget_plans;
ALTER TABLE new_entries RENAME TO transactions;
ALTER TABLE new_links RENAME TO budget_plan_categories;
CREATE INDEX idx_tx_date ON transactions (occurred_on);
CREATE INDEX idx_tx_category ON transactions (category_id, occurred_on);
CREATE INDEX idx_tx_budget_plan ON transactions (budget_plan_id, occurred_on) WHERE deleted = 0;
CREATE TABLE new_bills (
    id           TEXT PRIMARY KEY,
    category_id  TEXT    NOT NULL REFERENCES categories (id),
    amount       INTEGER NOT NULL CHECK (amount > 0),
    day_of_month INTEGER NOT NULL CHECK (day_of_month BETWEEN 1 AND 31),
    note         TEXT,
    active       INTEGER NOT NULL DEFAULT 1,
    created_at   TEXT    NOT NULL,
    updated_at   TEXT    NOT NULL,
    deleted      INTEGER NOT NULL DEFAULT 0,
    version      INTEGER NOT NULL DEFAULT 1,
    name TEXT,
    currency TEXT CHECK (currency IN ('USD', 'ILS', 'RUB', 'TRY', 'EUR'))
);
INSERT INTO new_bills SELECT * FROM recurring_payments;
DROP TABLE recurring_payments;
ALTER TABLE new_bills RENAME TO recurring_payments;
CREATE TABLE new_goals (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    target_amount INTEGER NOT NULL CHECK (target_amount > 0),
    saved_amount INTEGER NOT NULL DEFAULT 0 CHECK (saved_amount >= 0),
    currency TEXT NOT NULL CHECK (currency IN ('USD', 'ILS', 'RUB', 'TRY', 'EUR')),
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 1
);
INSERT INTO new_goals SELECT * FROM savings_goals;
DROP TABLE savings_goals;
ALTER TABLE new_goals RENAME TO savings_goals;

-- A reset restores the original names and colours, even for renamed or removed categories.
CREATE TABLE category_defaults (
    id TEXT PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, color_index INTEGER NOT NULL, built_in INTEGER NOT NULL
);
INSERT INTO category_defaults SELECT id, name, kind, color_index, built_in
FROM (
    SELECT 'a87a6066-c95c-48d4-b8c7-849a88bcab1f' AS id, 'Food' AS name, 'EXPENSE' AS kind, 0 AS color_index, 0 AS built_in
    UNION ALL SELECT 'baa5872b-84d2-4d48-b6f0-a5bd9051e341', 'Rent',          'EXPENSE', 1,  0
    UNION ALL SELECT '6259165f-d796-48e0-a505-3c861b02e114', 'Shopping',      'EXPENSE', 2,  0
    UNION ALL SELECT 'f39f7642-42bd-45e0-bde0-639e1e3a090f', 'Transport',     'EXPENSE', 3,  0
    UNION ALL SELECT '816015e5-df17-4751-bafa-48f3b4f3185b', 'Entertainment', 'EXPENSE', 4,  0
    UNION ALL SELECT '3be8525e-82ad-49ae-b0dc-19b789ff2f6a', 'Subscriptions', 'EXPENSE', 5,  0
    UNION ALL SELECT '85e8c087-43da-4b4f-8800-5b7afb5a2592', 'Other',         'EXPENSE', 6,  1
    UNION ALL SELECT '8ef40db2-169b-41ad-80eb-55312f02c840', 'Health',        'EXPENSE', 7,  0
    UNION ALL SELECT 'ee0d97a3-17cf-4704-ad63-4fe0a9cd69bb', 'Salary',        'INCOME',  8,  0
    UNION ALL SELECT 'bc80ba0f-b779-4321-96f4-aeada52bef68', 'Freelance',     'INCOME',  9,  0
    UNION ALL SELECT 'd9417abf-d031-43ef-bf00-cf67abf03e24', 'Other income',  'INCOME',  13, 1
);
