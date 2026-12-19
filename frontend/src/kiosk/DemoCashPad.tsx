import { useState } from 'react'
import { useSimulator } from '../panel/sim'
import { format, notes } from '../shared/format'

/**
 * Демо-кнопки «вставить купюру» прямо на экране киоска (только на этом компьютере).
 * Если запущен C++ cim-service — шлют купюру в его симулятор, как пульт /panel.
 * Если бэкенд в режиме mock (без C++) — вызывают /api/dev/cash/{id}/… .
 */
export function DemoCashPad({ txId }: { txId: string }) {
  const { state, send } = useSimulator()
  const [mockError, setMockError] = useState<string | null>(null)
  const viaSimulator = !!state
  const ready = viaSimulator ? state.cashInActive && state.ready && !state.jammed : true

  async function mock(path: string, body?: unknown) {
    setMockError(null)
    const res = await fetch(`/api/dev/cash/${txId}/${path}`, {
      method: 'POST',
      headers: body ? { 'Content-Type': 'application/json' } : undefined,
      body: body ? JSON.stringify(body) : undefined,
    }).catch(() => null)
    if (!res || !res.ok) setMockError('Купюроприёмник не отвечает. Запустите cim-service или бэкенд в режиме mock.')
  }

  const insert = (denomination: number) =>
    viaSimulator ? send({ action: 'insert', denomination }) : mock('insert', { denomination })
  const fake = () => (viaSimulator ? send({ action: 'fake' }) : mock('fake'))
  const jam = () => (viaSimulator ? send({ action: 'jam' }) : mock('jam'))

  return <div className="kiosk-demo">
    <p className="kiosk-demo-title">Демо: вставить купюру</p>
    <div className="kiosk-demo-notes">
      {notes.map(n => <button key={n} onClick={() => insert(n)} disabled={!ready}>{format(n)} ₸</button>)}
    </div>
    <div className="kiosk-demo-faults">
      <button onClick={fake} disabled={!ready}>Фальшивка</button>
      <button onClick={jam} disabled={!ready}>Замятие</button>
    </div>
    <p className="kiosk-demo-hint">
      {mockError ?? (viaSimulator
        ? (state.jammed ? 'Замятие — верните купюры' : ready ? 'Эмулятор купюроприёмника на связи' : 'Купюра обрабатывается…')
        : 'Режим mock: купюры идут прямо в бэкенд')}
      <br/>На настоящем терминале этих кнопок нет — купюры кладут в щель.
    </p>
  </div>
}
