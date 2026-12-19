export type TxState = 'CREATED' | 'ACCEPTING' | 'CASH_COMMITTED' | 'SENDING' | 'COMPLETED' | 'ROLLED_BACK' | 'FAILED'

export interface Tx {
  id: string
  state: TxState
  address: string
  amountKzt: number
  amountZec: string
  amountZecFinal: boolean
  kztPerZec: number
  txid: string | null
  explorerUrl: string | null
  error: string | null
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
