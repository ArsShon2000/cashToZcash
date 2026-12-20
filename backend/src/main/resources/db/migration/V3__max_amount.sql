-- Лимит операции на момент её начала: меньшее из terminal.rate.max-amount-kzt и того, на что хватает кошелька.
ALTER TABLE transactions ADD COLUMN max_amount_kzt INTEGER;
