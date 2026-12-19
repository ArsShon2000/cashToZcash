# CashAcceptor для Java и C++

Рабочие примеры для совместного ревью. Каждый файл в [examples](examples) — массив кадров
одного запроса. Отправляйте каждый объект отдельным текстовым сообщением WebSocket.
Служебные объекты с action относятся только к пульту. Клиент Java их не отправляет.

| Направление | Адрес или тип кадра |
| --- | --- |
| Клиент → CIM | ws://127.0.0.1:5846/xfs4iot/v1.0/cashacceptor · command |
| CIM → клиент | acknowledge, event, completion, unsolicited |
| Пульт → симулятор | ws://127.0.0.1:5847/sim · action |
| Симулятор → пульт | state, error |

Сохраните одно соединение на всю операцию. Назначайте положительные requestId.
При непустом header.status в acknowledge завершения не будет. Коррелируйте ответы
по requestId, кроме unsolicited. При успехе header.completionCode равен null,
payload.completionCode дублирует результат строкой success по договорённости демо.
Команды версии 2.0. Ответы Common.Status и Common.Capabilities версии 3.0.

## Порядок воспроизведения

1. [Статус](examples/status.json), [возможности](examples/capabilities.json)
   и [номиналы](examples/banknotetypes.json). Постройте справочник по ключам items.
2. [Начало](examples/cashinstart.json) и [приём 5 000 ₸](examples/cashin-note-accepted.json).
   После InsertItemsEvent ожидайте completion. Для следующей купюры снова отправьте CashIn.
   Умножайте items[key].fit на cashItem.value. Счётчики CashIn относятся к одной попытке.
3. [Подделка](examples/cashin-fake.json) и [неизвестный номинал](examples/cashin-invalid.json).
   InputRefuseEvent означает отказ. При items = null не меняйте сумму.
4. [Подтверждение](examples/cashinend.json). Сверьте storage.unit1.deposited с принятой суммой.
   При ожидающем CashIn сначала придёт его canceled. Дождитесь именно CashInEnd.
5. [Новая сессия](examples/restart.json), [2 000 ₸](examples/second-note.json),
   [замятие](examples/cashin-jam.json), [блокировка подтверждения](examples/blocked-end.json).
   NoteErrorEvent сообщает otherNoteError. Остановите цикл CashIn при hardwareError.
6. [Возврат](examples/cashinrollback.json) завершает сессию и снимает виртуальное замятие.
   При непустом накопителе после completion приходит ItemsTakenEvent без requestId.
7. [Неподдерживаемая команда](examples/unsupported.json) и [восстановление](examples/recovered.json).

При потере соединения не повторяйте подтверждение автоматически. Если ответ на CashInEnd
потерян, исход операции неизвестен клиенту. Сервис не хранит журнал восстановления.

## Сверка

На свободном экземпляре симулятора запустите из корня `node cim-service/tests/contract.mjs`
с JDK 21 и Node.js 22.13+. Проверка выполняет две виртуальные операции и добавляет 5 000 ₸
в кассету. Вариант с флагом `--record` заменяет примеры фактическими кадрами сервиса.
Изменения контракта проходят ревью обеих сторон команды.
