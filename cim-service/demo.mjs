// Stand-in for the Java client. No wallet or network beyond loopback.
import { createInterface } from 'node:readline'

const socket = new WebSocket('ws://127.0.0.1:5846/xfs4iot/v1.0')
let next = 1
let phase = 'idle'

function command(operation) {
  const header = { type: 'command', name: 'CashAcceptor.' + operation,
    version: '2.0', requestId: next++ }
  socket.send(JSON.stringify({ header, payload: {} }))
}

socket.onopen = () => {
  console.log('start — начать, end — подтвердить, back — вернуть, Ctrl+C — выйти')
  const input = createInterface({ input: process.stdin })
  input.on('line', line => {
    const action = line.trim()
    if (action === 'start' && phase === 'idle') {
      phase = 'starting'
      command('CashInStart')
    } else if ((action === 'end' && ['reading', 'full'].includes(phase)) ||
               (action === 'back' && ['reading', 'blocked', 'full'].includes(phase))) {
      phase = 'closing'
      command(action === 'end' ? 'CashInEnd' : 'CashInRollback')
    } else {
      console.log('Недоступно. Состояние:', phase)
    }
  })
  input.on('close', () => socket.close())
}

socket.onmessage = ({data}) => {
  const {header, payload} = JSON.parse(data)
  if (header.type === 'acknowledge' && !header.status) return
  console.log(header.name, header.type, header.status ?? JSON.stringify(payload))
  if (header.type !== 'completion') return
  if (header.name === 'CashAcceptor.CashIn' && phase === 'closing') return
  if (payload.errorCode === 'tooManyItems') {
    phase = 'full'
    console.log('Накопитель заполнен. Введите end или back')
    return
  }
  if (header.completionCode && payload.errorCode !== 'noItems') {
    phase = phase === 'starting' ? 'idle' : 'blocked'
    if (phase === 'blocked') console.log('Введите back для возврата')
    return
  }
  if (phase === 'closing' && !header.completionCode) {
    phase = 'idle'
    console.log('Для новой операции введите start')
  } else {
    phase = 'reading'
    command('CashIn')
  }
}
socket.onerror = () => console.error('Проверьте, запущен ли cim-service')
socket.onclose = () => process.exit(0)
