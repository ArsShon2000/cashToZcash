// Запуск всего терминала одной командой (из корня репозитория, Node.js 22+):
//
//   node tools/run-all.mjs             купюроприёмник Арса (C++) + кошелёк: настоящий, если он готов, иначе mock
//   node tools/run-all.mjs --mock      всё на заглушках, без C++ и без кошелька (нужен только Docker с Postgres)
//   node tools/run-all.mjs --lan       пульт доступен с телефона в той же сети Wi-Fi
//   node tools/run-all.mjs --build     пересобрать бэкенд и фронтенд перед запуском
//
// Что делает по порядку: Docker → PostgreSQL → нода Zebra (+ zallet, если нода догнала сеть) → C++ cim-service →
// Java-бэкенд → киоск (Vite) → дашборд. Что уже запущено, не трогает. Ctrl+C останавливает то, что запустил скрипт
// (контейнеры Docker продолжают работать).
import { spawn, spawnSync } from 'node:child_process'
import { existsSync, readdirSync, statSync } from 'node:fs'
import net from 'node:net'
import { networkInterfaces } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const args = new Set(process.argv.slice(2))
const MOCK = args.has('--mock')
const LAN = args.has('--lan')
const BUILD = args.has('--build')
const WALLET_BIRTHDAY = 4761000
const win = process.platform === 'win32'

const children = new Set()
const c = { ok: '\x1b[32m✓\x1b[0m', no: '\x1b[31m✗\x1b[0m', warn: '\x1b[33m!\x1b[0m', dim: s => `\x1b[2m${s}\x1b[0m` }
const say = (mark, text) => console.log(`${mark} ${text}`)
const sleep = ms => new Promise(r => setTimeout(r, ms))

function fail(text, hint) {
  say(c.no, text)
  if (hint) console.log('  ' + hint)
  stopAll(1)
}

function stopAll(code = 0) {
  for (const child of children) child.kill()
  process.exit(code)
}
process.on('SIGINT', () => { console.log('\nОстанавливаю то, что запустил скрипт…'); stopAll(0) })

// mvnw.cmd внутри вызывает powershell: в некоторых окнах терминала его нет в PATH — добавляем системные папки.
const childEnv = { ...process.env }
if (win) {
  const sys = process.env.SystemRoot || 'C:\\Windows'
  childEnv.Path = [childEnv.Path || childEnv.PATH || '', path.join(sys, 'System32'),
    path.join(sys, 'System32', 'WindowsPowerShell', 'v1.0')].join(';')
  delete childEnv.PATH
}

function sh(cmd, cmdArgs, opts = {}) {
  return spawnSync(cmd, cmdArgs, { encoding: 'utf8', shell: win, windowsHide: true, env: childEnv, ...opts })
}

function portOpen(port, host = '127.0.0.1') {
  return new Promise(resolve => {
    const s = net.connect({ port, host })
    s.setTimeout(800)
    s.once('connect', () => { s.destroy(); resolve(true) })
    s.once('timeout', () => { s.destroy(); resolve(false) })
    s.once('error', () => resolve(false))
  })
}

async function waitFor(check, seconds, label) {
  for (let i = 0; i < seconds; i++) {
    if (await check()) return true
    if (i > 0 && i % 15 === 0) say(c.dim('…'), c.dim(`${label}: жду ${i} с`))
    await sleep(1000)
  }
  return false
}

async function httpOk(url) {
  try {
    const res = await fetch(url, { signal: AbortSignal.timeout(2000) })
    return res.ok
  } catch {
    return false
  }
}

async function rpc(url, method, params = []) {
  try {
    const res = await fetch(url, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }), signal: AbortSignal.timeout(3000),
    })
    return (await res.json()).result
  } catch {
    return undefined
  }
}

function start(name, cmd, cmdArgs, cwd, env) {
  const child = spawn(cmd, cmdArgs, {
    cwd, env: { ...childEnv, ...env }, shell: win && !path.isAbsolute(cmd), windowsHide: true,
    stdio: ['ignore', 'pipe', 'pipe'],
  })
  children.add(child)
  const prefix = c.dim(`[${name}]`)
  const forward = data => {
    for (const line of String(data).split(/\r?\n/)) {
      // «Error reading HTTP request line» — это наша проверка порта (TCP без HTTP), не ошибка сервиса.
      if (line.trim() && /error|exception|failed|ошибк/i.test(line) && !/reading HTTP request line/.test(line)) console.log(`${prefix} ${line}`)
    }
  }
  child.stdout.on('data', forward)
  child.stderr.on('data', forward)
  child.once('exit', code => {
    children.delete(child)
    if (code) say(c.no, `${name} завершился с кодом ${code}`)
  })
  return child
}

function newest(dir) {
  let t = 0
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name)
    t = Math.max(t, e.isDirectory() ? newest(p) : statSync(p).mtimeMs)
  }
  return t
}

// ---------------------------------------------------------------- 1. Docker
console.log('\nCash → ZEC: запуск терминала' + (MOCK ? ' (всё на заглушках)' : '') + '\n')

if (sh('docker', ['info', '--format', '{{.ServerVersion}}']).status !== 0) {
  const desktop = 'C:\\Program Files\\Docker\\Docker\\Docker Desktop.exe'
  if (win && existsSync(desktop)) {
    say(c.warn, 'Docker не запущен — запускаю Docker Desktop')
    spawn(desktop, [], { detached: true, stdio: 'ignore' }).unref()
    const up = await waitFor(async () => sh('docker', ['info']).status === 0, 180, 'Docker')
    if (!up) fail('Docker Desktop не запустился за 3 минуты', 'Откройте Docker Desktop вручную и запустите скрипт снова.')
  } else {
    fail('Docker не запущен', 'Запустите Docker и повторите.')
  }
}
say(c.ok, 'Docker работает')

// ---------------------------------------------------------------- 2. PostgreSQL
sh('docker', ['compose', '-f', path.join(root, 'infra', 'docker-compose.yml'), 'up', '-d'])
const pgUp = await waitFor(async () =>
  sh('docker', ['exec', 'terminal-postgres', 'pg_isready', '-U', 'terminal', '-d', 'terminal']).status === 0, 60, 'PostgreSQL')
if (!pgUp) fail('PostgreSQL не поднялся', 'docker logs terminal-postgres')
say(c.ok, 'PostgreSQL       127.0.0.1:5433')

// ---------------------------------------------------------------- 3. Нода и кошелёк
let walletReady = false
if (!MOCK) {
  const hasZebra = sh('docker', ['inspect', 'zebra-testnet']).status === 0
  if (!hasZebra) {
    say(c.warn, 'Нода Zebra не установлена (контейнер zebra-testnet) — кошелёк будет mock. Как поднять: infra/README.md')
  } else {
    sh('docker', ['start', 'zebra-testnet'])
    const height = await (async () => {
      for (let i = 0; i < 30; i++) {
        const h = await rpc('http://127.0.0.1:18232', 'getblockcount')
        if (typeof h === 'number') return h
        await sleep(2000)
      }
      return undefined
    })()
    if (height === undefined) {
      say(c.warn, 'Нода Zebra запускается (открывает базу) — кошелёк пока mock, перезапустите скрипт позже')
    } else if (height <= WALLET_BIRTHDAY) {
      say(c.warn, `Нода Zebra на блоке ${height.toLocaleString('ru-RU')}, кошельку нужен ${WALLET_BIRTHDAY.toLocaleString('ru-RU')} — кошелёк пока mock`)
    } else {
      sh('docker', ['start', 'zallet'])
      walletReady = await waitFor(async () => (await portOpen(28232)), 60, 'zallet')
      say(walletReady ? c.ok : c.warn, walletReady
        ? `Нода Zebra (блок ${height.toLocaleString('ru-RU')}) и кошелёк zallet — настоящие TAZ`
        : 'zallet не отвечает — кошелёк будет mock')
    }
  }
}

// ---------------------------------------------------------------- 4. C++ купюроприёмник
let cimReady = false
if (!MOCK) {
  if (await portOpen(5846)) {
    cimReady = true
    say(c.ok, 'Купюроприёмник  уже запущен (5846/5847)')
  } else {
    const exe = ['build/Release/cim-service.exe', 'build/cim-service.exe', 'build/cim-service']
      .map(p => path.join(root, 'cim-service', p)).find(existsSync)
    if (!exe) {
      say(c.warn, 'cim-service не собран — купюроприёмник будет mock. Сборка: cim-service/README.md')
    } else {
      start('cim-service', exe, LAN ? ['--lan'] : [], path.join(root, 'cim-service'))
      cimReady = await waitFor(() => portOpen(5846), 20, 'cim-service')
      say(cimReady ? c.ok : c.warn, cimReady ? 'Купюроприёмник  C++ cim-service (5846, пульт 5847)' : 'cim-service не запустился — купюроприёмник mock')
    }
  }
}

// ---------------------------------------------------------------- 5. Java-бэкенд
const profiles = ['dev', ...(cimReady ? ['cim'] : []), ...(walletReady ? ['zallet'] : [])].join(',')
if (await portOpen(8080)) {
  say(c.warn, `Бэкенд уже запущен на 8080 — оставляю как есть (нужен режим ${profiles}? перезапустите его)`)
} else {
  const backend = path.join(root, 'backend')
  const jar = path.join(backend, 'target', 'terminal-backend-0.1.0-SNAPSHOT.jar')
  if (BUILD || !existsSync(jar) || newest(path.join(backend, 'src')) > statSync(jar).mtimeMs) {
    say(c.dim('…'), c.dim('Собираю бэкенд (mvnw package)…'))
    const r = sh(path.join(backend, win ? 'mvnw.cmd' : 'mvnw'), ['-B', '-q', 'package', '-DskipTests'], { cwd: backend, stdio: 'inherit' })
    if (r.status !== 0) fail('Бэкенд не собрался')
  }
  const java = process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', win ? 'java.exe' : 'java') : 'java'
  start('backend', java, ['-jar', jar, `--spring.profiles.active=${profiles}`], backend)
  const up = await waitFor(() => httpOk('http://127.0.0.1:8080/actuator/health'), 90, 'бэкенд')
  if (!up) fail('Бэкенд не поднялся за 90 с', 'Запустите вручную: cd backend; java -jar target/terminal-backend-0.1.0-SNAPSHOT.jar')
  say(c.ok, `Бэкенд          http://127.0.0.1:8080  (профиль ${profiles})`)
}

// ---------------------------------------------------------------- 6. Киоск (Vite)
const frontend = path.join(root, 'frontend')
if (await portOpen(5173)) {
  say(c.ok, 'Киоск           уже запущен (5173)')
} else {
  if (!existsSync(path.join(frontend, 'node_modules'))) {
    say(c.dim('…'), c.dim('Ставлю npm-пакеты фронтенда (npm ci)…'))
    if (sh('npm', ['ci', '--no-audit', '--no-fund'], { cwd: frontend, stdio: 'inherit' }).status !== 0) fail('npm ci не прошёл')
  }
  start('vite', process.execPath, [path.join(frontend, 'node_modules', 'vite', 'bin', 'vite.js'),
    '--host', LAN ? '0.0.0.0' : '127.0.0.1', '--port', '5173', '--strictPort'], frontend)
  if (!(await waitFor(() => portOpen(5173), 30, 'Vite'))) fail('Киоск (Vite) не запустился')
  say(c.ok, 'Киоск           http://127.0.0.1:5173')
}

// ---------------------------------------------------------------- 7. Дашборд
if (await portOpen(8090)) {
  say(c.ok, 'Дашборд         уже запущен (8090)')
} else {
  start('dashboard', process.execPath, [path.join(root, 'tools', 'dashboard', 'server.js')], root)
  await waitFor(() => portOpen(8090), 10, 'дашборд')
  say(c.ok, 'Дашборд         http://127.0.0.1:8090')
}

// ---------------------------------------------------------------- Готово
const lanIp = Object.values(networkInterfaces()).flat().find(i => i && i.family === 'IPv4' && !i.internal)?.address
console.log(`
Готово. Откройте:
  Киоск (клиент)        http://127.0.0.1:5173/
  Пульт купюр           http://127.0.0.1:5173/panel${LAN && lanIp ? `   с телефона: http://${lanIp}:5173/panel` : ''}
  Дашборд (нода, кошелёк) http://127.0.0.1:8090/
  Купюроприёмник: ${cimReady ? 'C++ cim-service Арса' : 'mock'}   Кошелёк: ${walletReady ? 'настоящий zallet (testnet)' : 'mock'}

Ctrl+C — остановить то, что запустил этот скрипт.`)
if (children.size === 0) process.exit(0)
