import { ArrowRight, Banknote, Cable, Server, Smartphone } from 'lucide-react'
import { useSimulator } from '../panel/sim'
import { format } from '../shared/format'
import './hardware.css'

export function Hardware() {
  const { state } = useSimulator()
  const amount = state?.escrow.reduce((sum, n) => sum + n, 0)
  return <main className="hardware">
    <header><b>Cash → ZEC</b><span>Купюроприёмник · C++17</span></header>
    <h1>Как подключить реальный купюроприёмник</h1>
    <p>Java общается с сервисом по XFS4IoT. При замене устройства меняется только адаптер C++.</p>
    <section>
      <article><Server/><b>Java</b><span>Команды приёма и возврата</span></article>
      <ArrowRight/>
      <article><Banknote/><b>Сервис CIM</b><span>WebSocket · XFS4IoT</span><code>IBillValidator</code></article>
      <ArrowRight/>
      <div>
        <article><Smartphone/><b>Виртуальный приёмник</b><span>Пульт на телефоне</span></article>
        <article><Cable/><b>Последовательный порт</b><span>Нужны протокол модели и проверка на устройстве</span></article>
      </div>
    </section>
    <footer aria-live="polite">
      <span>{!state ? 'Нет связи с симулятором' : state.jammed ? 'Замятие' :
        state.cashInActive ? 'Идёт приём' : 'Симулятор на связи'}</span>
      <b>{amount === undefined ? '—' : format(amount)} ₸ в накопителе</b>
    </footer>
  </main>
}
