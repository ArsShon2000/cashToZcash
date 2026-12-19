import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import assert from 'node:assert/strict'

const trace = execFileSync('java', [fileURLToPath(new URL('CimProbe.java', import.meta.url))],
  { encoding: 'utf8', timeout: 30000 }).trim().split(/\r?\n/).map(line => JSON.parse(line))
const names = ['status', 'capabilities', 'banknotetypes', 'cashinstart',
  'cashin-note-accepted', 'cashin-fake', 'cashin-invalid', 'cashinend',
  'restart', 'second-note', 'cashin-jam', 'blocked-end', 'cashinrollback',
  'unsupported', 'recovered']
const groups = []
for (const frame of trace) {
  if (frame.header?.type === 'command') groups.push([])
  if (groups.length) groups.at(-1).push(frame)
}
assert.equal(groups.length, names.length)
groups.forEach((frames, i) => {
  const id = i + 1
  const name = frames[0].header.name
  assert.equal(frames[1].header.type, 'acknowledge')
  assert.equal(frames.filter(f => f.header?.type === 'completion').length, 1)
  for (const {header} of frames) {
    if (!header) continue // action sent to /sim
    if (header.type === 'unsolicited') assert.equal(header.requestId, undefined)
    else assert.equal(header.requestId, id)
    if (['completion','acknowledge'].includes(header.type)) assert.equal(header.name, name)
  }
  const path = new URL('../../contract/cim/examples/' + names[i] + '.json', import.meta.url)
  if (process.argv.includes('--record')) writeFileSync(path, JSON.stringify(frames, null, 2) + '\n')
  else assert.deepEqual(frames, JSON.parse(readFileSync(path, 'utf8')), names[i])
})
console.log('Java 21 / XFS4IoT OK:', groups.length, 'commands')
