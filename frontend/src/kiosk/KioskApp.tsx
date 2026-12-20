import { useCallback, useEffect, useState } from 'react'
import '@fontsource-variable/manrope'
import { AddressScreen } from './AddressScreen'
import { CashScreen } from './CashScreen'
import { ReviewScreen } from './ReviewScreen'
import { ResultScreen } from './ResultScreen'
import { IdleGuard } from './IdleGuard'
import { getActiveTx, type Tx } from './api'
import './kiosk.css'

type Step =
  | { name: 'address' }
  | { name: 'cash'; tx: Tx }
  | { name: 'review'; tx: Tx }
  | { name: 'result'; tx: Tx }

/** Киоск для клиента: адрес → купюры → «Всё верно?» → отправка и результат. */
export function KioskApp() {
  const [step, setStep] = useState<Step>({ name: 'address' })
  const [restoring, setRestoring] = useState(true)
  const toStart = useCallback(() => setStep({ name: 'address' }), [])

  // Если на терминале уже открыта операция (страницу обновили), возвращаемся к ней, а не к вводу адреса.
  useEffect(() => {
    getActiveTx()
      .then(tx => { if (tx) setStep({ name: 'cash', tx }) })
      .catch(() => {})
      .finally(() => setRestoring(false))
  }, [])

  if (restoring) return <main className="kiosk"/>

  return <main className="kiosk">
    {step.name === 'address' && <AddressScreen onStarted={tx => setStep({ name: 'cash', tx })}/>}

    {step.name === 'cash' && <CashScreen tx={step.tx}
      onDone={tx => setStep({ name: 'review', tx })}
      onCancelled={toStart}/>}

    {step.name === 'review' && <ReviewScreen tx={step.tx}
      onBack={tx => setStep({ name: 'cash', tx })}
      onConfirmed={tx => setStep({ name: 'result', tx })}
      onCancelled={toStart}/>}

    {step.name === 'result' && <ResultScreen tx={step.tx} onFinish={toStart}/>}

    {(step.name === 'cash' || step.name === 'review') && <IdleGuard key={step.tx.id} txId={step.tx.id}
      onSent={tx => setStep({ name: 'result', tx })}
      onClosed={toStart}/>}
  </main>
}
