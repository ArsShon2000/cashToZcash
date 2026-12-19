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
docker compose -f ../infra/docker-compose.yml up -d   # PostgreSQL на 127.0.0.1:5433
mvn spring-boot:run
```

Для режима `rpc` задайте переменные из `infra/zallet/rpc.env` и `ZALLET_ACCOUNT_UUID`.

## Состояния транзакции

`CREATED → ACCEPTING → CASH_COMMITTED → SENDING → COMPLETED`, иначе `ROLLED_BACK` / `FAILED`.
ZEC отправляются только из `CASH_COMMITTED`; переход в `SENDING` — атомарный `UPDATE ... WHERE state = 'CASH_COMMITTED'`, чтобы не отправить дважды.

## Кошелёк (zallet)

`terminal.wallet.mode: rpc` включает `RpcZcashWallet` (пакет `wallet.rpc`). Проверено на zallet 0.1.0-beta.5:

| Задача | RPC | Заметка |
|---|---|---|
| Проверить адрес `utest1…` | `z_listunifiedreceivers` | `validateaddress` понимает только прозрачные адреса |
| Проверить адрес `tm…` | `validateaddress` | mainnet-адреса (`t1…`, `u1…`) отклоняются |
| Баланс | `z_getbalanceforaccount [uuid, 1]` | до синхронизации — ошибка -10 → `WalletNotReadyException` |
| Отправка | `z_sendfromaccount [uuid, "orchard", [...], 1, policy]` | синхронно, сразу возвращает txid |

Адреса только Sapling (`ztestsapling1…`) не принимаются: zallet не умеет их проверять.

Тесты:
- `RpcZcashWalletTest` — с поддельным zallet, всегда;
- `ZalletLiveTest` — против настоящего zallet. Пароль берёт из `../infra/zallet/rpc.env` (или из `ZALLET_RPC_PASSWORD`); без них пропускается. Ничего не отправляет.

## Профили запуска

База во всех режимах — **PostgreSQL** в Docker (`docker compose -f ../infra/docker-compose.yml up -d`, 127.0.0.1:5433).

| `SPRING_PROFILES_ACTIVE` | Купюроприёмник | Кошелёк | Когда |
|---|---|---|---|
| `dev` | mock | mock | разработка без устройств; тестовый перевод с дашборда |
| `dev,cim` | **C++ cim-service** (127.0.0.1:5846) | mock | купюроприёмник Арса, кошелёк — заглушка |
| `dev,zallet` | mock | **настоящий zallet** | проверка кошелька |
| `dev,cim,zallet` | **C++ cim-service** | **настоящий zallet** | всё настоящее (IntelliJ: **Backend (cim + zallet)**) |

Аккаунт кошелька ищется по имени `terminal` (`terminal.wallet.account-name`), UUID задавать не нужно — он меняется при восстановлении кошелька.
Профиль `zallet` сам читает пароль RPC из `../infra/zallet/rpc.env`, поэтому запускать нужно из папки `backend/`
(в IntelliJ: **Working directory** = `…/cashToZcash/backend`). Вписывать пароль в IntelliJ не нужно.

Проверка связи с кошельком: http://127.0.0.1:8080/actuator/health → `components.zallet`
(`nodeTip`, `walletTip`, `synced`). Бэкенд слушает только `127.0.0.1`.

Конфигурации IntelliJ лежат в `backend/.run/`: **Backend (mock)**, **Backend (zallet)**, **Backend (postgres)**, **Backend (postgres + zallet)**, **Wallet live test**.

### PostgreSQL

```powershell
docker compose -f ../infra/docker-compose.yml up -d
```

Контейнер `terminal-postgres`, порт **5433** (5432 часто занят локальным PostgreSQL), база/логин/пароль `terminal`. Таблицы создаёт Flyway при запуске бэкенда. Другие настройки — через `DB_URL`, `DB_USER`, `DB_PASSWORD`.

## Купюроприёмник (cim-service)

`terminal.cash.mode: cim` (профиль `cim`) включает `CimCashAcceptor` — клиент XFS4IoT CashAcceptor по WebSocket
к C++ сервису Арса (`ws://127.0.0.1:5846/xfs4iot/v1.0/cashacceptor`, контракт — `contract/cim`).

Порядок: `GetBankNoteTypes` → `CashInStart` → цикл `CashIn` (одна команда = одна купюра) → `CashInEnd` / `CashInRollback`.
`InputRefuseEvent` → купюра отклонена, `NoteErrorEvent` / `hardwareError` → ошибка устройства, цикл останавливается.

Ручная проверка (профиль `dev,cim`, запущены cim-service и пульт `/panel`):

| Запрос | Что делает |
|---|---|
| `POST /api/dev/cim/start` | открыть приём |
| `GET /api/dev/cim` | что Java получила: сумма и события |
| `POST /api/dev/cim/end` | положить купюры в кассету (CashInEnd) |
| `POST /api/dev/cim/rollback` | вернуть купюры |

Тесты используют тот же PostgreSQL, но отдельную схему `test`, которая пересоздаётся при каждом запуске (данные приложения в `public` не трогаются). В CI PostgreSQL поднимается как сервис.

Тесты: `CimCashAcceptorContractTest` прогоняет клиент по кадрам из `contract/cim/examples`;
`CimLiveTest` — против запущенного cim-service (иначе пропускается).

## Операция «наличные → ZEC» (API киоска)

```
CREATED → ACCEPTING → CASH_COMMITTED → SENDING → COMPLETED
             └→ ROLLED_BACK (отмена)        └→ FAILED (ошибка кошелька; наличные уже в кассете)
```

| Запрос | Что делает |
|---|---|
| `POST /api/tx {"address":"utest1…"}` | проверить адрес, открыть приём купюр (одна операция за раз) |
| `GET /api/tx/active` | открытая операция или 204 — киоск восстанавливает её после перезагрузки |
| `GET /api/tx/{id}` | состояние: внесено ₸, сколько ZEC, txid |
| `GET /api/tx/{id}/events` | SSE: `NOTE_ACCEPTED`, `NOTE_REJECTED`, `LIMIT_EXCEEDED`, `DEVICE_ERROR`, `CASH_COMMITTED`, `SENDING`, `DONE`, `ERROR`, `ROLLED_BACK` |
| `POST /api/tx/{id}/confirm` | `CashInEnd` → курс фиксируется → выдача ZEC (в фоне) |
| `POST /api/tx/{id}/cancel` | `CashInRollback`, купюры возвращаются |
| `GET /api/tx/{id}/timeline` | шаги с задержками в мс — для исследования скорости |
| `GET /api/rate` | курс и лимит |

Правила: ZEC отправляются только после `CashInEnd` и ровно один раз (атомарный переход `CASH_COMMITTED → SENDING` в БД).
Сумма к выдаче считается по тому, что подтвердило устройство; расхождение пишется событием `AMOUNT_MISMATCH`.

### Курс и комиссия (`terminal.rate.*`)

| Настройка | По умолчанию | Что это |
|---|---|---|
| `source` | `live` | `live` — рыночный курс ZEC/KZT: CoinGecko, запасной — Binance ZEC/USDT × курс USD Нацбанка РК; `fixed` — только `kzt-per-zec` |
| `kzt-per-zec` | 300 000 | фиксированный курс; в режиме `live` используется, если интернета нет |
| `fee-percent` | 3 | комиссия терминала, % от внесённой суммы |
| `max-amount-kzt` | 50 000 | лимит одной операции |
| `refresh` / `max-age` | 60 с / 30 мин | как часто обновлять рыночный курс и сколько можно жить на последнем полученном |

Расчёт: `комиссия = round(KZT × 3 %)`, `к выдаче = ⌊(KZT − комиссия) × 10⁸ / курс⌋` zatoshi (вниз).
Курс и комиссия фиксируются в операции при подтверждении (`rate_kzt_per_zec`, `rate_source`, `fee_percent`, `fee_kzt`).
Комиссию сети Zcash (ZIP 317, ~0,0001 ZEC) платит кошелёк терминала сверху — клиент получает ровно показанную сумму.

В режиме mock купюры вставляются через `POST /api/dev/cash/{id}/insert {"denomination":5000}` (`/fake`, `/jam`),
в режиме cim — на пульте `/panel`.
