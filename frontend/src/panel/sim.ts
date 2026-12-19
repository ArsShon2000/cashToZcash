import { useEffect, useRef, useState } from 'react'

type State = {
  event: 'state'
  cashInActive: boolean
  ready: boolean
  jammed: boolean
  refusal: string
  capacity: number
  cassette: Record<string, number>
  escrow: number[]
}
type Action = { action: 'insert', denomination: number } | { action: 'fake' | 'jam' }

export function useSimulator() {
  const socket = useRef<WebSocket | null>(null)
  const [state, setState] = useState<State | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    let retry: number
    let stopped = false
    function connect() {
      const host = location.hostname === 'localhost' ? '127.0.0.1' : location.hostname
      const ws = new WebSocket(`ws://${host}:5847/sim`)
      socket.current = ws
      ws.onmessage = ({ data }) => {
        const message: State | {event: 'error'} = JSON.parse(data)
        if (message.event === 'state') {
          setState(message)
          setError('')
        } else {
          setError('Действие отклонено. Дождитесь готовности.')
        }
      }
      ws.onclose = () => {
        if (stopped) return
        setState(null)
        setError('')
        retry = window.setTimeout(connect, 1500)
      }
    }
    connect()
    return () => {
      stopped = true
      clearTimeout(retry)
      socket.current?.close()
    }
  }, [])

  function send(action: Action) {
    if (!state?.cashInActive || !state.ready || socket.current?.readyState !== WebSocket.OPEN) return
    socket.current.send(JSON.stringify(action))
    setState({ ...state, ready: false })
  }
  return { state, send, error }
}
