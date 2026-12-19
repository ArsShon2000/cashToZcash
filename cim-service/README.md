# cim-service — C++, виртуальный купюроприёмник (XFS4IoT CIM)

Реализует **только CIM** (CashAcceptor / CashManagement) из XFS4IoT, CWA 17852. Физического устройства нет: купюры «вставляются» с пульта `/panel`.

| Порт | Кто подключается | Что |
|---|---|---|
| `5846` — `ws://127.0.0.1:5846/xfs4iot/v1.0` | Java backend | XFS4IoT: CashInStart, CashIn, CashInEnd, CashInRollback, GetBankNoteTypes, Common.Status |
| `5847` — `ws://<host>:5847/sim` | пульт `/panel` | `{"action":"insert","denomination":5000}`, `fake`, `jam` |

Примеры сообщений: [`../contract/cim/`](../contract/cim/). Стек и структура — на усмотрение Арса (предложение: CMake, IXWebSocket или Boost.Beast, nlohmann/json).
