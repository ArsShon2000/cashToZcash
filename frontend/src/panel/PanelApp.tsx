import { ArrowLeft, Banknote, ExternalLink } from 'lucide-react'
import '@fontsource-variable/manrope'
import { useSimulator } from './sim'
import './panel.css'

import { format, notes, local } from '../shared/format'
import { NoteButton } from './components/NoteButton'
import { FaultButton } from './components/FaultButton'

export function PanelApp() {
  const {state, send, error} = useSimulator()
  const ready = !!state?.cashInActive && state.ready && !state.jammed
  const total = state?.escrow.reduce((sum, note) => sum + note, 0)
  const hint = !state ? 'Подключение к устройству…'
    : state.jammed ? 'Замятие. Верните купюры на экране управления.'
    : state.escrow.length >= state.capacity ? 'Накопитель заполнен. Завершите приём.'
    : state.refusal ? 'Купюра отклонена. Вставьте другую.'
    : ready ? 'Вставьте купюру'
    : state.cashInActive ? 'Ожидание команды приёма'
    : 'Ожидание начала приёма'

  return <main className="panel">
    <header>
      <span className="brand"><Banknote size={24}/> Cash → ZEC</span>
      <span className={state ? 'online' : 'offline'}>{state ? 'На связи' : 'Нет связи'}</span>
    </header>
    <h1>Пульт купюроприёмника</h1>
    <section className="device" aria-live="polite">
      <div className="summary">
        <span>Внесено</span>
        <span>Купюр · {state?.escrow.length ?? '—'}</span>
      </div>
      <strong>{total === undefined ? '—' : format(total)} ₸</strong>
      <div className={ready ? 'slot ready' : 'slot'} />
      <div className="hint">{error || hint}</div>
    </section>
    <h2>Купюры</h2>
    <div className="grid">
      {notes.map(n =>
        <NoteButton key={n} value={n} disabled={!ready}
          onClick={() => send({action:'insert', denomination:n})} />
      )}
    </div>
    <h2>Имитация ошибок</h2>
    <div className="grid">
      <FaultButton fault="fake" disabled={!ready} onClick={() => send({action:'fake'})} />
      <FaultButton fault="jam" disabled={!ready} onClick={() => send({action:'jam'})} />
    </div>
    {local && !embedded && <a href="/"><ArrowLeft size={15}/> Вернуться к терминалу</a>}
    {local && !embedded && <a href="/admin" target="cim-admin">Управление приёмом <ExternalLink size={15}/></a>}
  </main>
}

/** Пульт встроен в экран киоска (iframe) — ссылки на навигацию там не нужны. */
const embedded = window.self !== window.top
