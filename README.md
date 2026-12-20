# Cash → ZEC терминал

MVP для хакатона **Zcash Build Day**: банкомат принимает наличные тенге (KZT) и отправляет клиенту эквивалент в ZEC на его Zcash-адрес. Работает в **Zcash testnet** (монеты TAZ).

📄 Полная архитектура, роли, контракты и план: [документ команды](https://claude.ai/artifact/8juRfywygjGBafMqJVjGUr)

## Как это работает

```
React-киоск ──REST+SSE──► Java backend ──WebSocket (XFS4IoT CIM)──► C++ cim-service ◄── пульт /panel
                               │
                               └──JSON-RPC──► zallet (кошелёк) ──► Zebra (нода) ──► Zcash testnet
```

1. Клиент вводит или сканирует свой адрес `utest1…` на экране киоска.
2. Вставляет купюры. CIM-сервис (виртуальный купюроприёмник) сообщает о каждой.
3. Клиент подтверждает. Backend фиксирует купюры (`CashInEnd`) и только потом отправляет ZEC через zallet.
4. Киоск показывает txid и ссылку на эксплорер.

## Структура репозитория

| Папка | Что внутри | Кто |
|---|---|---|
| [`backend/`](backend/) | Java 21 + Spring Boot: логика транзакции, кошелёк, курс, REST+SSE | backend-разработчик |
| [`frontend/`](frontend/) | React + TypeScript (Vite): киоск `/` и пульт купюр `/panel` | backend-разработчик (киоск), Арс (пульт) |
| [`cim-service/`](cim-service/) | C++: виртуальный купюроприёмник, XFS4IoT CashAcceptor (только CIM) | Арс |
| [`contract/`](contract/) | Общие контракты: JSON-примеры CIM-сообщений и API киоска | вместе |
| [`infra/`](infra/) | Docker: Zebra, zallet, PostgreSQL; примеры конфигов | backend-разработчик |
| [`tools/dashboard/`](tools/dashboard/) | Страница состояния ноды и кошелька | — |
| [`docs/`](docs/) | Картинки и заметки | — |

## Запуск одной командой

```powershell
node tools/run-all.mjs
```

Скрипт по порядку поднимает: Docker → PostgreSQL → нода Zebra (и кошелёк zallet, если нода уже догнала сеть) →
C++ купюроприёмник → Java-бэкенд → киоск (Vite) → дашборд, ждёт, пока каждая часть ответит, и печатает адреса:

| Что | Адрес |
|---|---|
| Киоск (экран клиента) | http://127.0.0.1:5173/ |
| Пульт купюр | http://127.0.0.1:5173/panel |
| Дашборд (нода, кошелёк, курс) | http://127.0.0.1:8090/ |

Что уже запущено, скрипт не трогает. Если C++ сервис не собран или кошелёк не готов, вместо них работают заглушки (mock) — скрипт пишет об этом.
Флаги: `--mock` — всё на заглушках, `--lan` — пульт с телефона в той же Wi-Fi, `--build` — пересобрать бэкенд.
Ctrl+C останавливает запущенное скриптом (контейнеры Docker продолжают работать).

## Быстрый старт (по шагам)

Нужно: Docker, JDK 21, Node.js 18+, CMake + компилятор C++ (для cim-service).

```powershell
# 1. Нода и кошелёк (один раз, синхронизация testnet занимает несколько часов)
#    см. infra/README.md

# 2. База данных
docker compose -f infra/docker-compose.yml up -d   # PostgreSQL на 127.0.0.1:5433

# 3. Backend (по умолчанию mock-купюроприёмник и mock-кошелёк)
cd backend; mvn spring-boot:run

# 4. Frontend
cd frontend; npm install; npm run dev

# 5. Дашборд состояния ноды: http://127.0.0.1:8090
node tools/dashboard/server.js
```

Для отдельной демонстрации купюроприёмника и пульта без Java, Docker и кошелька
см. [запуск CIM и демо-клиента](cim-service/README.md). Для пульта нужен Node.js 22.13+.
После сборки запустите `node cim-service/run-demo.mjs`, откройте [управление](http://127.0.0.1:5173/admin) и [пульт](http://127.0.0.1:5173/panel). Для телефона добавьте `--lan`.

Режимы backend переключаются в `backend/src/main/resources/application.yml`:
- `terminal.cash.mode`: `mock` (без C++ сервиса) или `cim`;
- `terminal.wallet.mode`: `mock` (без ноды) или `rpc` (настоящий zallet).

Так каждый может работать, не дожидаясь других.

## Секреты

В git **не попадают** `infra/zallet/rpc.env`, `infra/zallet/zallet.toml`, seed-фразы и ключи (см. `.gitignore`). В репозитории только `*.example` с `CHANGE_ME`.

## Ветки

`main` — рабочая версия. Задачи в своих ветках (`backend/...`, `cim/...`, `frontend/...`) и через pull request.

## CI

GitHub Actions (`.github/workflows/ci.yml`) запускается на каждый пуш и pull request:

| Job | Что делает |
|---|---|
| Backend | `./mvnw verify` в `backend/` (Java 21). Live-тесты кошелька пропускаются: на GitHub нет `rpc.env` |
| Frontend | `npm ci && npm run build` — включится сам, когда появится `frontend/package.json` |
| CIM service | `cmake` + сборка + `ctest` — включится сам, когда появится `cim-service/CMakeLists.txt` |

Результат — вкладка **Actions** на GitHub и значок ✅/❌ у коммита. CD нет: демо запускается локально.
