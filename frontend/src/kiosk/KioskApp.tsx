import { useEffect, useState } from 'react'
import '@fontsource-variable/manrope'
import { ArrowLeft, Construction } from 'lucide-react'
import { AddressScreen } from './AddressScreen'
import { CashScreen } from './CashScreen'
import { cancelTx, getActiveTx, type Tx } from './api'
import { format } from '../shared/format'
import { zec } from './address'
import './kiosk.css'

type Step = { name: 'address' } | { name: 'cash'; tx: Tx } | { name: 'review'; tx: Tx }



/** Киоск для клиента: адрес → купюры → (подтверждение и результат — следующие экраны). */
export function KioskApp() {
  const [step, setStep] = useState<Step>({ name: 'address' })
  const [error, setError] = useState<string | null>(null)
  const [restoring, setRestoring] = useState(true)

  // Если на терминале уже открыта операция (страницу обновили), возвращаемся к ней, а не к вводу адреса.
  useEffect(() => {
    getActiveTx()
      .then(tx => { if (tx) setStep({ name: 'cash', tx }) })
      .catch(() => {})
      .finally(() => setRestoring(false))
  }, [])

  if (restoring) return <main className="kiosk"/>

  async function cancel(tx: Tx) {
    try {
      await cancelTx(tx.id)
      setStep({ name: 'address' })
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return <main className="kiosk">
    {step.name === 'address' && <AddressScreen onStarted={tx => setStep({ name: 'cash', tx })}/>}

    {step.name === 'cash' && <CashScreen tx={step.tx}
      onDone={tx => setStep({ name: 'review', tx })}
      onCancelled={() => setStep({ name: 'address' })}/>}

    {step.name === 'review' && <div className="kiosk-screen">
      <section className="kiosk-left">
        <h1>Подтверждение</h1>
        <p className="kiosk-muted">Внесено {format(step.tx.amountKzt)} ₸ ≈ {zec(step.tx.amountZec)} ZEC.</p>
        <p className="kiosk-muted">Экран «Всё верно?» — следующий шаг разработки. Приём купюр пока открыт.</p>
        {error && <p className="kiosk-error" role="alert">{error}</p>}
        <div className="kiosk-actions">
          <button className="kiosk-secondary" onClick={() => setStep({ name: 'cash', tx: step.tx })}>
            <ArrowLeft size={18}/> Назад
          </button>
          <button className="kiosk-secondary" onClick={() => cancel(step.tx)}>Вернуть купюры</button>
        </div>
      </section>
      <section className="kiosk-right">
        <div className="kiosk-placeholder"><Construction size={40}/><p>Скоро</p></div>
      </section>
    </div>}
  </main>
}
