export type TxState = 'CREATED' | 'ACCEPTING' | 'CASH_COMMITTED' | 'SENDING' | 'COMPLETED' | 'ROLLED_BACK' | 'FAILED'

export interface Tx {
  id: string
  state: TxState
  address: string
  amountKzt: number
  feePercent: number
  feeKzt: number
  netKzt: number
  amountZec: string
  amountZecFinal: boolean
  kztPerZec: number
  rateSource: string
  txid: string | null
  explorerUrl: string | null
  error: string | null
  /** Через сколько секунд бездействия операция закроется сама; null — операция уже не открыта. */
  idleSecondsLeft: number | null
  /** За сколько секунд до закрытия спросить «Вы ещё здесь?». */
  idleWarningSeconds: number
  /** Лимит этой операции, ₸: меньшее из лимита терминала и того, на что хватает кошелька. */
  maxAmountKzt: number
  /** Блок, в который вошла транзакция; null — ещё не вошла. */
  minedHeight: number | null
  minedAt: string | null
}

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  let res: Response
  try {
    res = await fetch(path, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : undefined,
      body: body ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new Error('Нет связи с терминалом. Попробуйте ещё раз.')
  }
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw new Error(data.error ?? (res.status === 502 || res.status === 504
    ? 'Сервер терминала не запущен.' : `Ошибка ${res.status}`))
  return data as T
}

export const createTx = (address: string) => call<Tx>('POST', '/api/tx', { address })
export const cancelTx = (id: string) => call<Tx>('POST', `/api/tx/${id}/cancel`)

export const getTx = (id: string) => call<Tx>('GET', `/api/tx/${id}`)
/** Открытая операция терминала или null. */
export const getActiveTx = async (): Promise<Tx | null> => {
  const res = await fetch('/api/tx/active')
  return res.status === 200 ? res.json() : null
}
export const confirmTx = (id: string) => call<Tx>('POST', `/api/tx/${id}/confirm`)
/** Клиент ещё здесь: отложить закрытие операции по бездействию. */
export const touchTx = (id: string) => call<Tx>('POST', `/api/tx/${id}/touch`)
export interface RateInfo {
  kztPerZec: number
  source: string
  updatedAt: string | null
  fixed: boolean
  feePercent: number
  /** Лимит следующей операции с учётом баланса кошелька. */
  maxAmountKzt: number
  configMaxAmountKzt: number
  /** false — терминал сейчас не принимает наличные (кошелёк пуст или синхронизируется), причина в reason. */
  accepting: boolean
  reason: string | null
}
export const getRate = () => call<RateInfo>('GET', '/api/rate')

export const rateSourceName = (s: string) =>
  s === 'coingecko' ? 'CoinGecko' : s === 'binance×nbk' ? 'Binance × Нацбанк РК' : 'фиксированный'

export interface TxEvent {
  type: string
  state: TxState
  payload: Record<string, unknown>
  at: string
}

const EVENT_TYPES = ['NOTE_ACCEPTED', 'NOTE_REJECTED', 'LIMIT_EXCEEDED', 'DEVICE_ERROR', 'AMOUNT_MISMATCH',
  'CASH_COMMITTED', 'SENDING', 'DONE', 'ERROR', 'ROLLED_BACK', 'IDLE_TIMEOUT', 'INSUFFICIENT_FUNDS', 'MINED']

/** Подписка на события операции (SSE). SNAPSHOT приходит первым и после каждого переподключения. */
export function subscribeTx(id: string, onSnapshot: (tx: Tx) => void, onEvent: (e: TxEvent) => void): () => void {
  const source = new EventSource(`/api/tx/${id}/events`)
  source.addEventListener('SNAPSHOT', e => onSnapshot(JSON.parse((e as MessageEvent).data)))
  for (const type of EVENT_TYPES) {
    source.addEventListener(type, e => onEvent(JSON.parse((e as MessageEvent).data)))
  }
  return () => source.close()
}
