import { spawn } from 'node:child_process'
import { existsSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { networkInterfaces } from 'node:os'

const here = path => fileURLToPath(new URL(path, import.meta.url))
const lan = process.argv.includes('--lan')
const exe = ['build/Release/cim-service.exe', 'build/cim-service.exe', 'build/cim-service']
  .map(here).find(path => existsSync(path))
const vite = here('../frontend/node_modules/vite/bin/vite.js')
if (!exe || !existsSync(vite) || !existsSync(here('../frontend/dist/index.html'))) {
  console.error('Сначала соберите cim-service и frontend по инструкции cim-service/README.md.')
  process.exit(1)
}

const children = new Set()
let stopping = false
function stop(code) {
  if (stopping) return
  stopping = true
  process.exitCode = code
  for (const child of children) child.kill()
}
function run(command, args, cwd) {
  const child = spawn(command, args, { cwd, stdio: 'inherit', windowsHide: true })
  children.add(child)
  child.once('error', error => {
    console.error(error.message)
    stop(1)
  })
  child.once('exit', code => {
    children.delete(child)
    stop(code ?? 1)
  })
}
process.on('SIGINT', () => stop(0))
process.on('SIGTERM', () => stop(0))
run(exe, lan ? ['--lan'] : [], here('.'))
run(process.execPath, [vite, 'preview', '--host', lan ? '0.0.0.0' : '127.0.0.1',
  '--port', '5173', '--strictPort'], here('../frontend'))
console.log('Управление  http://127.0.0.1:5173/admin')
console.log('Пульт       http://127.0.0.1:5173/panel')
console.log('Слайд       http://127.0.0.1:5173/hardware')
if (lan) {
  console.log('Используйте только доверенную сеть. Пульт доступен без пароля.')
  for (const ip of Object.values(networkInterfaces()).flat()) {
    if (ip.family === 'IPv4' && !ip.internal) console.log('Телефон     http://' + ip.address + ':5173/panel')
  }
}
