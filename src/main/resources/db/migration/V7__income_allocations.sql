-- Income has one optional destination. The source and credited amounts are in
-- minor units of their respective currencies. Never reprice an old allocation.
ALTER TABLE transactions ADD COLUMN funded_plan TEXT REFERENCES budget_plans(id);
ALTER TABLE transactions ADD COLUMN funded_goal TEXT REFERENCES savings_goals(id);
ALTER TABLE transactions ADD COLUMN allocated INTEGER NOT NULL DEFAULT 0;
ALTER TABLE transactions ADD COLUMN credited INTEGER NOT NULL DEFAULT 0 CHECK (
    (funded_plan IS NULL AND funded_goal IS NULL AND allocated = 0 AND credited = 0)
 OR (type = 'INCOME' AND budget_plan_id IS NULL
     AND ((funded_plan IS NULL) <> (funded_goal IS NULL))
     AND allocated BETWEEN 1 AND amount AND credited BETWEEN 1 AND 99999999999)
);
CREATE INDEX idx_fund_plan ON transactions(funded_plan) WHERE deleted = 0 AND funded_plan IS NOT NULL;
CREATE INDEX idx_fund_goal ON transactions(funded_goal) WHERE deleted = 0 AND funded_goal IS NOT NULL;

-- Only the original limit and manual savings are stored on their own rows.
-- Undo, redo and a reassignment change the totals in the same transaction.
CREATE VIEW funded_plans AS
SELECT p.*, COALESCE(f.extra, 0) AS extra, p.limit_amount + COALESCE(f.extra, 0) AS total_limit
FROM budget_plans p LEFT JOIN (
    SELECT funded_plan, SUM(credited) AS extra FROM transactions
    WHERE deleted = 0 AND funded_plan IS NOT NULL GROUP BY funded_plan
) f ON p.id = f.funded_plan;

CREATE VIEW funded_goals AS
SELECT g.*, COALESCE(f.extra, 0) AS extra, g.saved_amount + COALESCE(f.extra, 0) AS total_saved
FROM savings_goals g LEFT JOIN (
    SELECT funded_goal, SUM(credited) AS extra FROM transactions
    WHERE deleted = 0 AND funded_goal IS NOT NULL GROUP BY funded_goal
) f ON g.id = f.funded_goal;
