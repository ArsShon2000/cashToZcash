-- Транзакция вошла в блок: высота и время блока (заполняет ConfirmationWatcher по данным ноды Zebra).
ALTER TABLE transactions ADD COLUMN mined_height INTEGER;
ALTER TABLE transactions ADD COLUMN mined_at TIMESTAMP WITH TIME ZONE;
