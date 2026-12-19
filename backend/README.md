# backend — Java 21, Spring Boot 3

Модульный монолит. Каждый пакет — отдельная зона ответственности, общаются через интерфейсы.

```
src/main/java/com/cashtozcash/terminal/
├── TerminalApplication.java
├── transaction/          стейт-машина транзакции
│   ├── api/              REST + SSE для киоска
│   ├── domain/           TxState, Transaction (без Spring)
│   ├── service/          сценарий: купюры → подтверждение → отправка ZEC
│   └── persistence/      JPA-сущности и репозитории
├── cash/                 порт CashAcceptor + CashEventListener
│   ├── cim/              WebSocket-клиент к C++ cim-service (XFS4IoT CIM)
│   └── mock/             заглушка для разработки
├── wallet/               порт ZcashWallet
│   ├── rpc/              JSON-RPC клиент к zallet
│   └── mock/             заглушка
├── rate/                 курс KZT→ZEC, комиссия 3%, лимит 50 000 ₸
└── common/               конфиг, ошибки, деньги
src/main/resources/
├── application.yml
└── db/migration/V1__init.sql   transactions, transaction_notes, transaction_events
```

Правило: `transaction` зависит от `cash`, `wallet`, `rate` только через интерфейсы; реализация выбирается настройкой `terminal.cash.mode` / `terminal.wallet.mode`.

## Запуск

```powershell
docker compose -f ../infra/docker-compose.yml up -d   # PostgreSQL
mvn spring-boot:run
```

Для режима `rpc` задайте переменные из `infra/zallet/rpc.env` и `ZALLET_ACCOUNT_UUID`.

## Состояния транзакции

`CREATED → ACCEPTING → CASH_COMMITTED → SENDING → COMPLETED`, иначе `ROLLED_BACK` / `FAILED`.
ZEC отправляются только из `CASH_COMMITTED`; переход в `SENDING` — атомарный `UPDATE ... WHERE state = 'CASH_COMMITTED'`, чтобы не отправить дважды.
