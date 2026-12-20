import { useEffect, useState } from 'react'
import { Scanner, type IDetectedBarcode, type IScannerError } from '@yudiel/react-qr-scanner'
import { AlertTriangle, Keyboard, QrCode, ScanLine, ShieldCheck, Smartphone, X } from 'lucide-react'
import { createTx, getRate, type RateInfo, type Tx } from './api'
import { format } from '../shared/format'
import { parseAddress } from './address'

/** Экран 1: куда отправить ZEC — QR с телефона или ввод вручную. */
export function AddressScreen({ onStarted }: { onStarted: (tx: Tx) => void }) {
  const [manual, setManual] = useState(false)
  const [text, setText] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [camera, setCamera] = useState<'on' | 'off' | 'failed'>('on')
  const [rate, setRate] = useState<RateInfo | null>(null)
  const closed = rate != null && !rate.accepting

  // Принимает ли терминал наличные (хватает ли ZEC в кошельке) — проверяем при открытии и каждые 15 с.
  useEffect(() => {
    const load = () => getRate().then(setRate).catch(() => {})
    load()
    const timer = window.setInterval(load, 15000)
    return () => window.clearInterval(timer)
  }, [])

  async function submit(raw: string) {
    if (busy || closed) return
    const { address, problem } = parseAddress(raw)
    if (problem) {
      setError(problem)
      return
    }
    setBusy(true)
    setError(null)
    try {
      onStarted(await createTx(address))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  function onScan(codes: IDetectedBarcode[]) {
    const value = codes[0]?.rawValue
    if (value) void submit(value)
  }

  function onCameraError(e: IScannerError) {
    console.warn('camera', e)
    setCamera('failed')
  }

  return <div className="kiosk-screen">
    <section className="kiosk-left">
      <header className="kiosk-head">
        <span className="kiosk-brand"><ShieldCheck size={22}/> Cash → ZEC</span>
        <span className="kiosk-chip">testnet</span>
      </header>

      <h1>Куда отправить ZEC?</h1>

      {!manual && <ol className="kiosk-steps">
        <li><span>1</span>Откройте Zcash-кошелёк в телефоне</li>
        <li><span>2</span>Нажмите «Получить»</li>
        <li><span>3</span>Поднесите QR к камере справа</li>
      </ol>}

      {manual && <form className="kiosk-manual" onSubmit={e => { e.preventDefault(); void submit(text) }}>
        <label htmlFor="addr">Адрес Zcash testnet</label>
        <textarea id="addr" autoFocus rows={3} spellCheck={false}
          placeholder="utest1… или tm…" value={text}
          onChange={e => { setText(e.target.value); setError(null) }}/>
        <button className="kiosk-primary" disabled={busy || closed || !text.trim()}>
          {busy ? 'Проверяем…' : 'Продолжить'}
        </button>
      </form>}

      {closed && <p className="kiosk-error" role="alert">
        <AlertTriangle size={16}/> Терминал временно не принимает наличные: {rate.reason}. Попробуйте позже.
      </p>}
      {!closed && rate && rate.maxAmountKzt < rate.configMaxAmountKzt && <p className="kiosk-warn" role="status">
        Сейчас можно внести до {format(rate.maxAmountKzt)} ₸ за операцию.
      </p>}
      {error && <p className="kiosk-error" role="alert">{error}</p>}

      <div className="kiosk-actions">
        <button className="kiosk-secondary" onClick={() => { setManual(!manual); setError(null) }}>
          {manual ? <><QrCode size={18}/> Сканировать QR</> : <><Keyboard size={18}/> Ввести адрес</>}
        </button>
        {manual && text && <button className="kiosk-secondary" onClick={() => { setText(''); setError(null) }}>
          <X size={18}/> Стереть
        </button>}
      </div>
    </section>

    <section className="kiosk-right">
      {camera === 'on' && !manual
        ? <div className="kiosk-camera">
            <Scanner onScan={onScan} onError={onCameraError} paused={busy || closed} formats={['qr_code']}
              components={{ finder: false }} sound={false}
              styles={{ container: { width: '100%', height: '100%' }, video: { objectFit: 'cover' } }}/>
            <div className="kiosk-frame" aria-hidden="true"><i/><i/><i/><i/></div>
            <span className="kiosk-camera-hint">{busy ? 'Проверяем адрес…' : 'Ищу QR-код…'}</span>
          </div>
        : <div className="kiosk-placeholder">
            {camera === 'failed'
              ? <><ScanLine size={40}/><p>Камера недоступна.<br/>Введите адрес вручную.</p></>
              : <><Smartphone size={40}/><p>Скопируйте адрес в кошельке<br/>и вставьте слева</p></>}
          </div>}
    </section>
  </div>
}
