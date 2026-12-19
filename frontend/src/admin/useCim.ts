import { useEffect, useRef, useState } from 'react'

type Phase = 'offline' | 'idle' | 'starting' | 'reading' | 'closing' | 'blocked' | 'full'
type Frame = {
  header: { name: string, type: string, requestId?: number, completionCode?: string, status?: string }
  payload: { errorCode?: string, reason?: string }
}
type Entry = { frame: Frame, time: string, key: number }
type Action = 'CashInStart' | 'CashInEnd' | 'CashInRollback'

export function useCim() {
  const [phase, setPhase] = useState<Phase>('offline')
  const [entries, setEntries] = useState<Entry[]>([])
  const [notice, setNotice] = useState('')
  const control = useRef<(action: Action) => void>(() => {})

  useEffect(() => {
    let active = true
    let retry: number
    let sequence = 0
    let socket: WebSocket
    let current: Phase = 'offline'

    function change(next: Phase) {
      current = next
      setPhase(next)
    }
    function log(frame: Frame) {
      const entry = { frame, time: new Date().toLocaleTimeString('ru-RU'), key: ++sequence }
      setEntries(old => [entry, ...old].slice(0, 150))
    }

    function connect() {
      socket = new WebSocket('ws://127.0.0.1:5846/xfs4iot/v1.0/cashacceptor')
      let id = 0
      function send(name: string) {
        const frame = { header: { name, type: 'command', requestId: ++id, version: '2.0' }, payload: {} }
        socket.send(JSON.stringify(frame))
        log(frame)
      }
      control.current = action => {
        if (socket.readyState !== WebSocket.OPEN) return
        if (action === 'CashInStart' ? current !== 'idle' :
            !(current === 'reading' || current === 'full' ||
              (current === 'blocked' && action === 'CashInRollback'))) return
        change(action === 'CashInStart' ? 'starting' : 'closing')
        setNotice('')
        send('CashAcceptor.' + action)
      }
      socket.onopen = () => {
        change('idle')
        send('Common.Status')
        send('Common.Capabilities')
        send('CashManagement.GetBankNoteTypes')
      }
      socket.onmessage = ({data}) => {
        const frame: Frame = JSON.parse(data)
        log(frame)
        const { header, payload } = frame
        if (header.status) {
          setNotice(header.status)
          socket.close()
          return
        }
        if (header.type !== 'completion' || !header.name.startsWith('CashAcceptor.')) return
        const op = header.name.split('.')[1]
        // Closing cancels the outstanding read. Only the final command can close the session.
        if (op === 'CashIn' && current === 'closing') return
        if (header.completionCode) {
          change(op === 'CashInStart' || payload.errorCode === 'noCashInActive' ? 'idle'
            : payload.errorCode === 'tooManyItems' ? 'full' : 'blocked')
          setNotice(payload.errorCode ?? header.completionCode)
          return
        }
        if (op === 'CashInEnd' || op === 'CashInRollback') {
          change('idle')
          setNotice(op === 'CashInEnd' ? 'Купюры в кассете' : 'Возврат выполнен')
        } else {
          change('reading')
          send('CashAcceptor.CashIn')
        }
      }
      socket.onclose = () => {
        if (!active) return
        if (current !== 'idle' && current !== 'offline') {
          setNotice('Связь прервалась. Проверьте кассету перед новой операцией.')
        }
        change('offline')
        retry = window.setTimeout(connect, 1500)
      }
    }
    function warnOnExit(event: BeforeUnloadEvent) {
      if (current !== 'idle' && current !== 'offline') {
        event.preventDefault()
        event.returnValue = true
      }
    }
    window.addEventListener('beforeunload', warnOnExit)
    connect()
    return () => {
      window.removeEventListener('beforeunload', warnOnExit)
      active = false
      clearTimeout(retry)
      socket.close()
    }
  }, [])
  return { phase, notice, entries, run: (action: Action) => control.current(action) }
}
