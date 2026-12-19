import { Banknote, Check, ExternalLink, Play, Undo2 } from 'lucide-react'
import { useSimulator } from '../panel/sim'
import { format, notes } from '../shared/format'
import { useCim } from './useCim'
import './admin.css'

export function AdminApp() {
  const { state } = useSimulator()
  const { phase, run, entries, notice } = useCim()
  const online = state && phase !== 'offline'
  const owned = phase === 'reading' || phase === 'full' || phase === 'blocked'
  const total = state?.escrow.reduce((a, b) => a + b, 0) ?? 0
  const stored = notes.reduce((sum, n) => sum + n * (state?.cassette?.[n] ?? 0), 0)
  const hint = !online ? 'Подключение к устройству…'
    : phase === 'idle' && state.cashInActive ? 'Приёмом управляет другой клиент'
    : phase === 'closing' ? 'Завершение операции…'
    : state.jammed ? 'Замятие. Верните купюры для сброса.'
    : phase === 'blocked' ? 'Приём остановлен. Выполните возврат.'
    : phase === 'full' ? 'Накопитель заполнен'
    : state.refusal ? 'Купюра отклонена'
    : phase === 'reading' ? 'Вставьте купюру на пульте'
    : phase === 'starting' ? 'Открытие приёма…'
    : notice || 'Готов к работе'

  return <main className="admin">
    <header>
      <b><Banknote /> Cash → ZEC</b>
      <nav>
        <a href="/hardware" target="_blank" rel="noreferrer">Архитектура</a>
        <a href="/panel" target="cim-panel">Пульт <ExternalLink size={16}/></a>
      </nav>
    </header>
    <h1>Управление приёмом</h1>
    <div className="layout">
      <div>
        <section className="controls">
          <div className="label">В накопителе · {state?.escrow.length ?? '—'} из {state?.capacity ?? '—'}</div>
          <strong>{state ? format(total) : '—'} ₸</strong>
          <p role="status" className={state?.jammed ? 'fault' : ''}>{hint}</p>
          <div className="actions">
            {owned || phase === 'closing' ? <>
              <button disabled={!owned} onClick={() => run('CashInRollback')}><Undo2/>Вернуть купюры</button>
              <button disabled={!owned || !total || !state || state.jammed || phase === 'blocked'}
                onClick={() => run('CashInEnd')}><Check/>Подтвердить</button>
            </> : <button disabled={!online || state.cashInActive || phase !== 'idle'}
              onClick={() => run('CashInStart')}><Play/>Начать приём</button>}
          </div>
        </section>
        <section className="inventory">
          <h2>Кассета <span>{state ? format(stored) : '—'} ₸</span></h2>
          <table>
            <thead><tr><th>Номинал</th><th>Накопитель</th><th>Кассета</th></tr></thead>
            <tbody>{notes.map(n => <tr key={n}>
              <td>{format(n)} ₸</td>
              <td>{state?.escrow.filter(x => x === n).length ?? '—'}</td>
              <td>{state ? state.cassette?.[n] ?? 0 : '—'}</td>
            </tr>)}</tbody>
          </table>
        </section>
        <p className="help">Демо без выплат. Закрытие этой вкладки вернёт неподтверждённые купюры вашей сессии.</p>
      </div>
      <section className="journal">
        <h2>Журнал XFS4IoT <small>{online ? 'На связи' : 'Нет связи'}</small></h2>
        <div className="stream">
          {entries.map(({frame, time, key}) => <details key={key}>
            <summary>
              <time>{time}</time>
              <span>{frame.header.name.split('.')[1]}<small>{frame.header.type} {frame.payload.reason ?? frame.payload.errorCode ?? frame.header.completionCode}</small></span>
              <code>{frame.header.requestId && '#' + frame.header.requestId}</code>
            </summary>
            <pre>{JSON.stringify(frame, null, 2)}</pre>
          </details>)}
        </div>
      </section>
    </div>
  </main>
}
