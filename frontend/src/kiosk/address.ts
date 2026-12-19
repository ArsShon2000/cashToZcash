/**
 * Достаёт адрес из того, что дал QR или ввод: голый адрес или ссылку ZIP 321 «zcash:адрес?amount=…».
 * Возвращает адрес и подсказку, если он явно не подходит (окончательно проверяет бэкенд через кошелёк).
 */
export function parseAddress(raw: string): { address: string; problem?: string } {
  let s = raw.trim()
  if (/^zcash:/i.test(s)) s = s.slice(6)
  s = s.split(/[?#]/)[0].trim()
  if (!s) return { address: s, problem: 'Введите адрес' }
  if (/^(u1|t1|t3|zs1)/i.test(s)) {
    return { address: s, problem: 'Это адрес основной сети Zcash. Терминал работает в testnet: нужен адрес utest1… или tm…' }
  }
  if (/^ztestsapling1/i.test(s)) {
    return { address: s, problem: 'Адреса только Sapling не поддерживаются. Возьмите unified-адрес utest1…' }
  }
  if (!/^(utest1[0-9a-z]{60,}|tm[1-9A-HJ-NP-Za-km-z]{33})$/.test(s)) {
    return { address: s, problem: 'Это не похоже на Zcash testnet-адрес (utest1… или tm…)' }
  }
  return { address: s }
}

export const shortAddress = (a: string) => (a.length > 20 ? `${a.slice(0, 10)}…${a.slice(-6)}` : a)

/** 0.03333333 → «0,03333333»; лишние нули в конце убираем, но не меньше 4 знаков. */
export function zec(value: string): string {
  const [i, f = ''] = value.split('.')
  const trimmed = f.replace(/0+$/, '').padEnd(4, '0')
  return `${i},${trimmed}`
}
