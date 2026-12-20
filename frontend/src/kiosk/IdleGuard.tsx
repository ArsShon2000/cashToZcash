import { useEffect, useRef, useState } from 'react'
import { Hand } from 'lucide-react'
import { getRate, getTx, subscribeTx, touchTx, type Tx } from './api'
import { format } from '../shared/format'

/** Касания экрана сообщаются терминалу не чаще раза в столько миллисекунд. */
const TOUCH_EVERY_MS = 5000

/**
 * Таймаут бездействия на экранах «Вставьте купюры» и «Всё верно?».
 * Любое касание откладывает закрытие операции; за `idleWarningSeconds` до него показывается «Вы ещё здесь?».
 * Если клиент так и не ответил, терминал сам закрывает операцию: без купюр — отменяет,
 * с купюрами — отправляет ZEC на введённый адрес. Киоск переходит на итоговый экран или к началу.
 */
export function IdleGuard({ txId, onSent, onClosed }: {
  txId: string
  onSent: (tx: Tx) => void
  onClosed: () => void
}) {
  const [deadline, setDeadline] = useState<number | null>(null)
  const [warning, setWarning] = useState(30)
  const [amountKzt, setAmountKzt] = useState(0)
  const [limit, setLimit] = useState<number | null>(null)
  const [now, setNow] = useState(Date.now())
  const lastTouch = useRef(0)
  const timedOut = useRef(false)
  const handlers = useRef({ onSent, onClosed })
  handlers.current = { onSent, onClosed }

  function apply(tx: Tx) {
    setAmountKzt(tx.amountKzt)
    setWarning(tx.idleWarningSeconds)
    setDeadline(tx.idleSecondsLeft == null ? null : Date.now() + tx.idleSecondsLeft * 1000)
  }

  useEffect(() => {
    getRate().then(r => setLimit(r.maxAmountKzt)).catch(() => {})
    const refresh = () => getTx(txId).then(apply).catch(() => {})
    return subscribeTx(txId, apply, e => {
      if (e.type === 'NOTE_ACCEPTED' || e.type === 'NOTE_REJECTED') refresh()
      else if (e.type === 'IDLE_TIMEOUT') timedOut.current = true
      else if (timedOut.current && e.type === 'CASH_COMMITTED') getTx(txId).then(handlers.current.onSent).catch(() => {})
      else if (timedOut.current && e.type === 'ROLLED_BACK') handlers.current.onClosed()
    })
  }, [txId])

  // Клиент трогает экран — он здесь.
  useEffect(() => {
    function touched() {
      const t = Date.now()
      if (t - lastTouch.current < TOUCH_EVERY_MS) return
      lastTouch.current = t
      touchTx(txId).then(apply).catch(() => {})
    }
    window.addEventListener('pointerdown', touched)
    window.addEventListener('keydown', touched)
    return () => {
      window.removeEventListener('pointerdown', touched)
      window.removeEventListener('keydown', touched)
    }
  }, [txId])

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [])

  if (deadline == null) return null
  const left = Math.max(0, Math.ceil((deadline - now) / 1000))
  if (left > warning) return null

  const overLimit = limit != null && amountKzt > limit
  const outcome = amountKzt <= 0
    ? 'операция будет отменена'
    : overLimit
      ? `купюры (${format(amountKzt)} ₸) будут возвращены`
      : `${format(amountKzt)} ₸ будут обменяны и ZEC отправлены на ваш адрес`

  function stay() {
    lastTouch.current = Date.now()
    touchTx(txId).then(apply).catch(() => {})
  }

  return <div className="kiosk-idle" role="alertdialog" aria-labelledby="idle-title" aria-describedby="idle-text">
    <div className="kiosk-idle-card">
      <Hand size={36}/>
      <h2 id="idle-title">Вы ещё здесь?</h2>
      {left > 0
        ? <p id="idle-text">Через <strong className="kiosk-idle-count">{left}</strong> с {outcome}.</p>
        : <p id="idle-text">Закрываем операцию: {outcome}…</p>}
      <button className="kiosk-primary" onClick={stay} disabled={left <= 0}>Да, продолжить</button>
    </div>
  </div>
}
