// Ждёт, пока нода Zebra пройдёт блок рождения кошелька, запускает контейнер zallet и восстанавливает
// аккаунт "terminal" с этой датой рождения. Пока нода догоняет сеть, zallet можно держать остановленным:
// он ест процессор и тормозит синхронизацию.
//
//   node tools/recover-wallet.js [infra/zallet/rpc.env]
//
// Ничего секретного не печатает: пароль RPC читается из rpc.env.
const fs = require('fs');
const http = require('http');
const { execFileSync } = require('child_process');
const path = require('path');

const BIRTHDAY = 4761000;
const SEEDFP = 'zip32seedfp18fvpds6rdwgphme2p4k7e84srzquyxk9dnem0qx53lc95gnw009syjgyx2';
const envFile = process.argv[2] || path.join(__dirname, '..', 'infra', 'zallet', 'rpc.env');
const env = Object.fromEntries(fs.readFileSync(envFile, 'utf8').split(/\r?\n/)
  .filter((l) => l.includes('=')).map((l) => [l.slice(0, l.indexOf('=')).trim(), l.slice(l.indexOf('=') + 1).trim()]));

function rpc(url, method, params, auth) {
  return new Promise((resolve) => {
    const headers = { 'Content-Type': 'application/json' };
    if (auth) headers.Authorization = 'Basic ' + Buffer.from(auth).toString('base64');
    const req = http.request(url, { method: 'POST', headers, timeout: 15000 }, (res) => {
      let d = ''; res.on('data', (c) => (d += c));
      res.on('end', () => { try { resolve(JSON.parse(d)); } catch { resolve({ error: { message: d } }); } });
    });
    req.on('error', (e) => resolve({ error: { message: e.message } }));
    req.on('timeout', () => req.destroy(new Error('timeout')));
    req.end(JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }));
  });
}
const zallet = (m, p) => rpc(env.ZALLET_RPC_URL, m, p, `${env.ZALLET_RPC_USER}:${env.ZALLET_RPC_PASSWORD}`);
const stamp = () => new Date().toLocaleTimeString('ru-RU');
const sleep = (ms) => new Promise((s) => setTimeout(s, ms));

(async () => {
  // 1. Ждём ноду.
  for (;;) {
    const h = (await rpc('http://127.0.0.1:18232', 'getblockcount', [])).result || 0;
    if (h > BIRTHDAY + 10) break;
    console.log(`${stamp()} нода на блоке ${h.toLocaleString('ru-RU')}, жду ${BIRTHDAY.toLocaleString('ru-RU')}… (zallet остановлен)`);
    await sleep(5 * 60 * 1000);
  }

  // 2. Запускаем zallet.
  console.log(`${stamp()} нода прошла блок рождения — запускаю zallet`);
  try {
    execFileSync('docker', ['start', 'zallet'], { stdio: 'ignore' });
  } catch (e) {
    console.log(`${stamp()} не удалось запустить контейнер zallet: ${e.message}`);
    process.exit(1);
  }
  for (let i = 0; ; i++) {
    const s = await zallet('getwalletstatus', []);
    if (s.result) break;
    if (i % 6 === 0) console.log(`${stamp()} жду, пока zallet ответит… (${s.error && s.error.message})`);
    await sleep(10 * 1000);
  }

  // 3. Восстанавливаем аккаунт с датой рождения (если уже есть — zallet его пропустит).
  const existing = ((await zallet('z_listaccounts', [])).result || []).find((a) => a.name === 'terminal');
  if (!existing) {
    const res = await zallet('z_recoveraccounts', [[{ name: 'terminal', seedfp: SEEDFP, zip32_account_index: 0, birthday_height: BIRTHDAY }]]);
    console.log(`${stamp()} z_recoveraccounts: ${JSON.stringify(res.result || res.error)}`);
  }
  const acc = ((await zallet('z_listaccounts', [])).result || []).map((a) => ({ name: a.name, uuid: a.account_uuid }));
  console.log(`${stamp()} аккаунты: ${JSON.stringify(acc)}`);
  console.log('Готово. Кошелёк досканирует несколько тысяч блоков и покажет баланс.');
})();
