import { useEffect, useState } from 'react'
import { AlertTriangle, ArrowLeft, Clock, Eye, EyeOff, Info, Lock, RotateCcw } from 'lucide-react'
import { cancelTx, confirmTx, getTx, rateSourceName, subscribeTx, type Tx } from './api'
import { shortAddress, zec } from './address'
import { format } from '../shared/format'
import { KioskHeader } from './KioskHeader'

/** Экран 3: «Всё верно?» — сумма, курс, адрес. После подтверждения купюры уходят в кассету и ZEC отправляются. */
export function ReviewScreen({ tx: initial, onBack, onConfirmed, onCancelled }: {
  tx: Tx
  onBack: (tx: Tx) => void
  onConfirmed: (tx: Tx) => void
  onCancelled: () => void
}) {
  const [tx, setTx] = useState(initial)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const shielded = tx.address.startsWith('utest1')

  // Пока экран открыт, приём купюр ещё идёт: если клиент успел вставить купюру, сумма обновится.
  useEffect(() => {
    getTx(initial.id).then(setTx).catch(() => {})
    return subscribeTx(initial.id, setTx, e => {
      if (e.type === 'NOTE_ACCEPTED') {
        getTx(initial.id).then(setTx).catch(() => {})
      }
    })
  }, [initial.id])

  async function confirm() {
    setBusy(true)
    setError(null)
    try {
      onConfirmed(await confirmTx(tx.id))
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  async function giveBack() {
    setBusy(true)
    try {
      await cancelTx(tx.id)
      onCancelled()
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return <div className="kiosk-screen">
    <section className="kiosk-left">
      <KioskHeader/>
      <h1>Всё верно?</h1>
      <dl className="kiosk-kv">
        <dt>Внесено</dt><dd>{format(tx.amountKzt)} ₸</dd>
        <dt>Комиссия {format(tx.feePercent)}%</dt><dd>− {format(tx.feeKzt)} ₸</dd>
        <dt>К обмену</dt><dd>{format(tx.netKzt)} ₸</dd>
        <dt>Курс</dt><dd>1 ZEC = {format(Math.round(tx.kztPerZec))} ₸ <span className="kiosk-src">{rateSourceName(tx.rateSource)}</span></dd>
        <dt>Адрес</dt><dd><code>{shortAddress(tx.address)}</code></dd>
      </dl>
      <div className="kiosk-total">
        <span>Вы получите</span>
        <strong>{zec(tx.amountZec)} ZEC</strong>
      </div>

      {error && <p className="kiosk-error" role="alert"><AlertTriangle size={16}/> {error}</p>}

      <div className="kiosk-actions">
        {error
          ? <button className="kiosk-secondary" onClick={giveBack} disabled={busy}><RotateCcw size={18}/> Вернуть купюры</button>
          : <button className="kiosk-secondary" onClick={() => onBack(tx)} disabled={busy}><ArrowLeft size={18}/> Назад</button>}
        <button className="kiosk-primary kiosk-wide" onClick={confirm} disabled={busy || !!error}>
          {busy ? 'Отправляем…' : 'Подтвердить и отправить'}
        </button>
      </div>
    </section>

    <section className="kiosk-right kiosk-facts-side">
      <div className="kiosk-notice">
        <AlertTriangle size={20}/>
        <span>После подтверждения купюры останутся в терминале — вернуть их будет нельзя.</span>
      </div>
      <ul className="kiosk-facts">
        {shielded
          ? <li><EyeOff size={18}/> Перевод приватный (shielded): сумма и адрес скрыты в блокчейне</li>
          : <li><Eye size={18}/> Прозрачный адрес: перевод будет виден в блокчейне</li>}
        <li><Clock size={18}/> ZEC придут через 1–3 минуты</li>
        <li><Lock size={18}/> Курс фиксируется в момент подтверждения{tx.rateSource === 'fixed' ? ' (сейчас нет связи с биржей — курс фиксированный)' : ''}</li>
        <li><Info size={18}/> Комиссию сети Zcash оплачивает терминал</li>
      </ul>
    </section>
  </div>
}
