import { useState } from 'react'
import '@fontsource-variable/manrope'
import { Banknote } from 'lucide-react'
import { AddressScreen } from './AddressScreen'
import { cancelTx, type Tx } from './api'
import { shortAddress } from './address'
import './kiosk.css'

/** Киоск для клиента. Пока готов первый экран; дальше — внесение купюр, подтверждение, результат. */
export function KioskApp() {
  const [tx, setTx] = useState<Tx | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function cancel() {
    if (!tx) return
    try {
      await cancelTx(tx.id)
      setTx(null)
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return <main className="kiosk">
    {!tx
      ? <AddressScreen onStarted={setTx}/>
      : <div className="kiosk-screen kiosk-next">
          <section className="kiosk-left">
            <h1>Адрес принят</h1>
            <p className="kiosk-muted">ZEC придут на <code>{shortAddress(tx.address)}</code></p>
            <p className="kiosk-muted">Приём купюр открыт. Экран внесения купюр — следующий шаг разработки.</p>
            {error && <p className="kiosk-error" role="alert">{error}</p>}
            <div className="kiosk-actions">
              <button className="kiosk-secondary" onClick={cancel}>Отменить операцию</button>
            </div>
          </section>
          <section className="kiosk-right">
            <div className="kiosk-placeholder"><Banknote size={40}/><p>Купюроприёмник готов</p></div>
          </section>
        </div>}
  </main>
}
