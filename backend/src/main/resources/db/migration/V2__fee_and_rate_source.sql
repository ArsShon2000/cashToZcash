-- Комиссия терминала в тенге и откуда взят курс (coingecko / binance+nbk / fixed).
ALTER TABLE transactions ADD COLUMN fee_kzt INTEGER;
ALTER TABLE transactions ADD COLUMN rate_source VARCHAR(40);
