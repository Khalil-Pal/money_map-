-- Keep sync tombstones, but remove the financial values and free all active names.
UPDATE transactions SET deleted=1, version=version+1, updated_at=?, sync_state='PENDING', amount=1,
    note=NULL, account_id=NULL, budget_plan_id=NULL,
    funded_plan=NULL, funded_goal=NULL, allocated=0, credited=0, occurred_on='1970-01-01', currency='USD',
    category_id=(SELECT id FROM category_defaults WHERE built_in=1 AND kind=transactions.type);
DELETE FROM budget_plan_categories;
UPDATE budget_plans SET deleted=1, version=version+1, updated_at=?, name='', limit_amount=1,
    currency='USD', start_date='1970-01-01', end_date='1970-01-01';
UPDATE budgets SET deleted=1, version=version+1, updated_at=?, limit_amount=1, category_id=NULL, month=NULL;
UPDATE accounts SET deleted=1, version=version+1, updated_at=?, name='', initial_balance=0, currency='USD';
UPDATE recurring_payments SET deleted=1, version=version+1, updated_at=?, name=NULL, note=NULL, amount=1,
    active=0, day_of_month=1, currency='USD', category_id=(SELECT id FROM category_defaults WHERE built_in=1 AND kind='EXPENSE');
UPDATE savings_goals SET deleted=1, version=version+1, updated_at=?, name='', target_amount=1, saved_amount=0, currency='USD';
UPDATE categories SET deleted=1, version=version+1, updated_at=?, name='', icon=NULL, color_index=0;
UPDATE categories SET deleted=0, name=(SELECT name FROM category_defaults d WHERE d.id=categories.id),
    color_index=(SELECT color_index FROM category_defaults d WHERE d.id=categories.id),
    kind=(SELECT kind FROM category_defaults d WHERE d.id=categories.id),
    built_in=(SELECT built_in FROM category_defaults d WHERE d.id=categories.id)
    WHERE id IN (SELECT id FROM category_defaults);
DELETE FROM settings;
DELETE FROM sync_state;
