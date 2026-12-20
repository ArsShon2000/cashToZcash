import { useEffect, useState } from 'react'
import { AlertTriangle, Blocks, Check, Copy, ExternalLink, Loader2 } from 'lucide-react'
import { QRCodeSVG } from 'qrcode.react'
import { subscribeTx, type Tx } from './api'
import { zec } from './address'
import { format } from '../shared/format'
import { KioskHeader } from './KioskHeader'

const AUTO_CLOSE_SECONDS = 30
/** Если блока всё нет, через столько секунд всё равно начинаем отсчёт до нового клиента. */
const MAX_WAIT_FOR_BLOCK_SECONDS = 180

/**
 * Экран 4: «Отправляем…» → «Отправлено» с txid → «В блоке N · за X с», или ошибка отправки.
 * Через 30 с после блока (или через 3 мин ожидания) возвращает к началу.
 */
export function ResultScreen({ tx: initial, onFinish }: { tx: Tx; onFinish: () => void }) {
  const [tx, setTx] = useState(initial)
  const [left, setLeft] = useState(AUTO_CLOSE_SECONDS)
  const [copied, setCopied] = useState(false)
  const [blockSeconds, setBlockSeconds] = useState<number | null>(null)
  const [waited, setWaited] = useState(0)
  const done = tx.state === 'COMPLETED'
  const failed = tx.state === 'FAILED'
  const mined = tx.minedHeight != null
  const settled = mined || waited >= MAX_WAIT_FOR_BLOCK_SECONDS

  useEffect(() => subscribeTx(initial.id, setTx, e => {
    if (e.type === 'DONE') setTx(t => ({ ...t, state: 'COMPLETED', txid: e.payload.txid as string,
      explorerUrl: e.payload.explorerUrl as string }))
    if (e.type === 'ERROR') setTx(t => ({ ...t, state: 'FAILED', error: e.payload.error as string }))
    if (e.type === 'MINED') {
      setTx(t => ({ ...t, minedHeight: e.payload.height as number, minedAt: e.payload.blockTime as string }))
      if (typeof e.payload.secondsFromConfirm === 'number') setBlockSeconds(e.payload.secondsFromConfirm)
    }
  }), [initial.id])

  // Пока ждём блок — считаем секунды для клиента.
  useEffect(() => {
    if (!done || mined) return
    const timer = window.setInterval(() => setWaited(s => s + 1), 1000)
    return () => window.clearInterval(timer)
  }, [done, mined])

  useEffect(() => {
    if (!done || !settled) return
    const timer = window.setInterval(() => setLeft(s => s - 1), 1000)
    return () => window.clearInterval(timer)
  }, [done, settled])

  useEffect(() => { if (left <= 0) onFinish() }, [left, onFinish])

  async function copy() {
    if (!tx.txid) return
    await navigator.clipboard.writeText(tx.txid).catch(() => {})
    setCopied(true)
  }

  return <div className="kiosk-screen">
    <section className="kiosk-left">
      <KioskHeader/>
      {!done && !failed && <>
        <div className="kiosk-badge kiosk-badge-wait"><Loader2 size={26} className="kiosk-spin"/></div>
        <h1>Отправляем {zec(tx.amountZec)} ZEC</h1>
        <p className="kiosk-muted">Купюры приняты. Кошелёк терминала подписывает перевод — это займёт несколько секунд.</p>
      </>}

      {done && <>
        <div className="kiosk-badge kiosk-badge-ok"><Check size={26}/></div>
        <h1>Отправлено {zec(tx.amountZec)} ZEC</h1>
        <ol className="kiosk-progress" aria-live="polite">
          <li className="ok"><Check size={16}/> Купюры приняты</li>
          <li className="ok"><Check size={16}/> Перевод отправлен в сеть</li>
          {mined
            ? <li className="ok"><Blocks size={16}/> В блоке {format(tx.minedHeight!)}{blockSeconds != null ? ` · за ${blockSeconds} с` : ''}</li>
            : <li className="wait"><Loader2 size={16} className="kiosk-spin"/> Ждём блок… {waited} с <small>(обычно до 75 с)</small></li>}
        </ol>
        <dl className="kiosk-kv">
          <dt>Внесено</dt><dd>{format(tx.amountKzt)} ₸</dd>
          <dt>Комиссия</dt><dd>{format(tx.feeKzt)} ₸</dd>
          <dt>Курс</dt><dd>1 ZEC = {format(Math.round(tx.kztPerZec))} ₸</dd>
          <dt>txid</dt><dd><code>{tx.txid?.slice(0, 10)}…{tx.txid?.slice(-6)}</code>
            <button className="kiosk-icon" onClick={copy} aria-label="Скопировать txid">{copied ? <Check size={16}/> : <Copy size={16}/>}</button></dd>
        </dl>
      </>}

      {failed && <>
        <div className="kiosk-badge kiosk-badge-bad"><AlertTriangle size={26}/></div>
        <h1>Не удалось отправить ZEC</h1>
        <p className="kiosk-muted">Ваши {format(tx.amountKzt)} ₸ приняты и сохранены. Обратитесь к оператору терминала — назовите номер операции.</p>
        <dl className="kiosk-kv">
          <dt>Операция</dt><dd><code>{tx.id.slice(0, 8)}</code></dd>
          <dt>Причина</dt><dd>{tx.error}</dd>
        </dl>
      </>}

      <div className="kiosk-actions">
        {(done || failed) && <button className="kiosk-primary" onClick={onFinish}>
          Новая операция{done && settled ? ` · ${left} с` : ''}
        </button>}
      </div>
    </section>

    <section className="kiosk-right kiosk-facts-side">
      {done && tx.explorerUrl
        ? <div className="kiosk-explorer">
            <div className="kiosk-qr"><QRCodeSVG value={tx.explorerUrl} size={188} level="M" marginSize={2}/></div>
            <p>Отсканируйте, чтобы открыть транзакцию</p>
            <a href={tx.explorerUrl} target="_blank" rel="noreferrer"><ExternalLink size={18}/> Открыть здесь</a>
            <p className="kiosk-slot-sub">{mined
              ? `Перевод в блоке ${format(tx.minedHeight!)} — он уже виден в обозревателе.`
              : 'Перевод появится в обозревателе, когда попадёт в блок (~75 с).'}</p>
          </div>
        : <div className="kiosk-placeholder">
            {failed ? <AlertTriangle size={40}/> : <Loader2 size={40} className="kiosk-spin"/>}
            <p>{failed ? 'Деньги в кассете, ZEC не отправлены' : 'Подписываем и отправляем в сеть Zcash…'}</p>
          </div>}
    </section>
  </div>
}
