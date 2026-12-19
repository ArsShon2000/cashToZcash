import { useEffect, useRef, useState } from 'react'
import { AlertTriangle, ArrowBigDown, ArrowRight, Banknote, RotateCcw, ShieldCheck, Wallet } from 'lucide-react'
import { cancelTx, getRate, subscribeTx, type Tx } from './api'
import { shortAddress, zec } from './address'
import { format, local, notes as denominations } from '../shared/format'

/** Экран 2: клиент вставляет купюры. Сумма растёт по событиям бэкенда (SSE). */
export function CashScreen({ tx, onDone, onCancelled }: {
  tx: Tx
  onDone: (tx: Tx) => void
  onCancelled: () => void
}) {
  const [amountKzt, setAmountKzt] = useState(tx.amountKzt)
  const [quote, setQuote] = useState(tx.amountZec)
  const [accepted, setAccepted] = useState<number[]>([])
  const [flash, setFlash] = useState<string | null>(null)
  const [deviceError, setDeviceError] = useState<string | null>(null)
  const [limit, setLimit] = useState<number | null>(null)
  const [fee, setFee] = useState<number | null>(null)
  const [overLimit, setOverLimit] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const flashTimer = useRef<number>()

  useEffect(() => {
    getRate().then(r => { setLimit(r.maxAmountKzt); setFee(r.feePercent) }).catch(() => {})
    return subscribeTx(tx.id,
      snap => { setAmountKzt(snap.amountKzt); setQuote(snap.amountZec) },
      e => {
        const p = e.payload
        if (e.type === 'NOTE_ACCEPTED') {
          setAmountKzt(p.totalKzt as number)
          setQuote(p.quoteZec as string)
          setAccepted(a => [...a, p.denomination as number])
          show(null)
        } else if (e.type === 'NOTE_REJECTED') {
          show(`${capitalize(p.reason as string)}. Вставьте другую купюру.`)
        } else if (e.type === 'LIMIT_EXCEEDED') {
          setOverLimit(true)
        } else if (e.type === 'DEVICE_ERROR') {
          setDeviceError(p.message as string)
        }
      })
  }, [tx.id])

  useEffect(() => () => window.clearTimeout(flashTimer.current), [])

  function show(message: string | null) {
    window.clearTimeout(flashTimer.current)
    setFlash(message)
    if (message) flashTimer.current = window.setTimeout(() => setFlash(null), 4000)
  }

  async function giveBack() {
    setBusy(true)
    setError(null)
    try {
      await cancelTx(tx.id)
      onCancelled()
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  const canFinish = amountKzt > 0 && !overLimit && !deviceError && !busy

  return <div className="kiosk-screen">
    <section className="kiosk-left">
      <header className="kiosk-head">
        <span className="kiosk-brand"><ShieldCheck size={22}/> Cash → ZEC</span>
        <span className="kiosk-chip">testnet</span>
      </header>

      <h1>Вставьте купюры</h1>

      <p className="kiosk-label">Внесено</p>
      <p className="kiosk-amount" aria-live="polite">{format(amountKzt)} ₸</p>
      <p className="kiosk-quote">≈ {zec(quote)} ZEC{fee ? <span className="kiosk-src"> с учётом комиссии {format(fee)}%</span> : null}</p>

      {accepted.length > 0 && <div className="kiosk-notes" aria-label="Принятые купюры">
        {accepted.map((n, i) => <span key={i} className="kiosk-note">{format(n)}</span>)}
      </div>}

      <p className="kiosk-muted kiosk-to"><Wallet size={16}/> На адрес <code>{shortAddress(tx.address)}</code></p>

      {flash && <p className="kiosk-warn" role="status">{flash}</p>}
      {overLimit && <p className="kiosk-error" role="alert">
        Превышен лимит {limit ? format(limit) : ''} ₸ за одну операцию. Верните купюры и внесите меньше.
      </p>}
      {deviceError && <p className="kiosk-error" role="alert">
        <AlertTriangle size={16}/> {capitalize(deviceError)}. Нажмите «Вернуть купюры».
      </p>}
      {error && <p className="kiosk-error" role="alert">{error}</p>}

      <div className="kiosk-actions">
        <button className="kiosk-secondary" onClick={giveBack} disabled={busy}>
          <RotateCcw size={18}/> {amountKzt > 0 ? 'Вернуть купюры' : 'Отмена'}
        </button>
        <button className="kiosk-primary" onClick={() => onDone({ ...tx, amountKzt, amountZec: quote })} disabled={!canFinish}>
          Готово <ArrowRight size={18}/>
        </button>
      </div>
    </section>

    {local
      ? <section className="kiosk-right kiosk-pult-side">
          <p className="kiosk-pult-title">Демо: купюроприёмник (пульт Арса)</p>
          <iframe className="kiosk-pult" src="/panel" title="Пульт купюроприёмника"/>
        </section>
      : <section className="kiosk-right kiosk-slot-side">
          <div className="kiosk-slot" aria-hidden="true"/>
          <ArrowBigDown className="kiosk-slot-arrow" size={40}/>
          <Banknote size={40} color="#bbcaca"/>
          <p className="kiosk-slot-title">Купюроприёмник ниже экрана</p>
          <p className="kiosk-slot-sub">
            {denominations.map(format).join(' · ')} ₸
            {limit && <><br/>до {format(limit)} ₸ за операцию</>}
          </p>
        </section>}
  </div>
}

const capitalize = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
