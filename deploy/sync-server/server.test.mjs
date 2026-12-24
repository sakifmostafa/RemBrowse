// node --test deploy/sync-server/
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readdir, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { connect } from 'node:net'
import { startSyncServer } from './server.mjs'

const KEY = 'k'.repeat(32)
const ROOM = 'a'.repeat(32)
const DOC = '0123456789abcdef-tabs'
const SLOT = 'b'.repeat(32)

async function withServer(options, work) {
  const dir = options.dir ?? await mkdtemp(join(tmpdir(), 'sync-'))
  const server = await startSyncServer({ key: KEY, dir, port: 0, host: '127.0.0.1', ...options, dir })
  const base = `http://127.0.0.1:${server.address().port}`
  const call = (method, path, { body, key = KEY } = {}) =>
    fetch(base + path, { method, body, headers: key ? { Authorization: `Bearer ${key}` } : {} })
  try { return await work(call, dir) } finally {
    server.closeAllConnections()
    await new Promise((done) => server.close(done))
    if (!options.dir) await rm(dir, { recursive: true })
  }
}
const read = async (call, query = '') => (await call('GET', `/v1/rooms/${ROOM}${query}`)).json()

test('a short key is refused', async () => {
  await assert.rejects(startSyncServer({ key: 'short', dir: tmpdir() }))
  await assert.rejects(startSyncServer({ key: undefined, dir: tmpdir() }))
})

test('nothing but health and a code is answered without the key', () => withServer({}, async (call) => {
  for (const key of [null, 'wrong', KEY + 'x']) {
    assert.equal((await call('GET', `/v1/rooms/${ROOM}`, { key })).status, 401)
    assert.equal((await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { key, body: 'x' })).status, 401)
    assert.equal((await call('DELETE', `/v1/rooms/${ROOM}/docs/${DOC}`, { key })).status, 401)
    assert.equal((await call('PUT', `/v1/pair/${SLOT}`, { key, body: 'x' })).status, 401)
  }
  assert.equal((await call('GET', '/healthz', { key: null })).status, 200)
}))

test('documents are kept, listed, replaced and deleted', () => withServer({}, async (call) => {
  assert.deepEqual(await read(call), { seq: 0, ids: [], docs: [] })
  const { seq } = await (await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: Buffer.from([0, 255, 7]) })).json()
  let all = await read(call)
  assert.equal(all.seq, seq)
  assert.deepEqual([...Buffer.from(all.docs[0].data, 'base64')], [0, 255, 7])
  assert.deepEqual((await read(call, `?since=${seq}`)).docs, [])
  assert.deepEqual((await read(call, `?since=${seq}`)).ids, [DOC])
  await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'two' })
  assert.equal(Buffer.from((await read(call, `?since=${seq}`)).docs[0].data, 'base64').toString(), 'two')
  assert.equal((await call('DELETE', `/v1/rooms/${ROOM}/docs/${DOC}`)).status, 204)
  assert.deepEqual((await read(call)).ids, [])
  // Another room has its own
  assert.deepEqual((await (await call('GET', `/v1/rooms/${'c'.repeat(32)}`)).json()).ids, [])
}))

test('a waiting device hears of a change, and of a document deleted', () => withServer({}, async (call) => {
  const { seq } = await (await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'one' })).json()
  const started = Date.now()
  const change = read(call, `?since=${seq}&count=1&wait=20`)
  await new Promise((r) => setTimeout(r, 100))
  await call('PUT', `/v1/rooms/${ROOM}/docs/fedcba9876543210-tabs`, { body: 'other' })
  assert.equal((await change).docs[0].id, 'fedcba9876543210-tabs')
  const now = (await read(call)).seq
  const gone = read(call, `?since=${now}&count=2&wait=20`)
  await new Promise((r) => setTimeout(r, 100))
  await call('DELETE', `/v1/rooms/${ROOM}/docs/${DOC}`)
  assert.deepEqual((await gone).ids, ['fedcba9876543210-tabs'])
  assert.ok(Date.now() - started < 5000)
  assert.deepEqual((await read(call, `?since=${now}&count=1&wait=1`)).docs, [])
}))

test('documents outlive a restart, and numbers keep growing', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'sync-'))
  const first = await withServer({ dir }, async (call) => (await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'kept' })).json())
  await withServer({ dir, now: () => 5 }, async (call) => {
    assert.equal(Buffer.from((await read(call)).docs[0].data, 'base64').toString(), 'kept')
    const next = await (await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'new' })).json()
    assert.ok(next.seq > first.seq)
    await call('DELETE', `/v1/rooms/${ROOM}/docs/${DOC}`)
  })
  assert.deepEqual(await readdir(dir), [])
  // A device ahead of a server set up anew gets everything
  await withServer({ dir, now: () => 5 }, async (call) => {
    await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'x' })
    assert.equal((await read(call, `?since=${first.seq}`)).docs.length, 1)
  })
  await rm(dir, { recursive: true })
})

test('a code works once, for ten minutes, and guesses are limited', async () => {
  let time = 1_000_000
  await withServer({ now: () => time }, async (call) => {
    await call('PUT', `/v1/pair/${SLOT}`, { body: 'sealed' })
    assert.equal(await (await call('GET', `/v1/pair/${SLOT}`, { key: null })).text(), 'sealed')
    assert.equal((await call('GET', `/v1/pair/${SLOT}`, { key: null })).status, 404)
    await call('PUT', `/v1/pair/${SLOT}`, { body: 'sealed' })
    time += 10 * 60_000
    assert.equal((await call('GET', `/v1/pair/${SLOT}`, { key: null })).status, 404)
    for (let i = 0; i < 40; i++) await call('GET', `/v1/pair/${SLOT}`, { key: null })
    assert.equal((await call('GET', `/v1/pair/${SLOT}`, { key: null })).status, 429)
    // Someone guessing keeps nobody else from pairing
    await call('PUT', `/v1/pair/${SLOT}`, { body: 'sealed' })
    assert.equal((await call('GET', `/v1/pair/${SLOT}`, { key: null })).status, 200)
  })
})

test('a connection that says nothing is ended, and a bad address is not an error', { timeout: 20_000 }, () => withServer({}, async (call) => {
  const { port } = new URL((await call('GET', '/healthz')).url)
  const ends = (text) => new Promise((done) => {
    let got = ''
    const socket = connect(port, '127.0.0.1', () => socket.write(text))
    socket.on('data', (d) => { got += d }).on('close', () => done(got)).on('error', () => {})
  })
  assert.match(await ends('GET // HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n'), /^HTTP\/1.1 400/)
  const started = Date.now()
  await ends('GET / HTTP/1.1\r\n')
  assert.ok(Date.now() - started < 15_000)
}))

test('sizes, counts and names have limits', () => withServer({ limits: { docBytes: 10, docsPerRoom: 1, rooms: 1, pairBytes: 4 } }, async (call) => {
  assert.equal((await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'x'.repeat(11) })).status, 413)
  assert.equal((await call('PUT', `/v1/pair/${SLOT}`, { body: 'x'.repeat(5) })).status, 413)
  assert.equal((await call('PUT', `/v1/rooms/${ROOM}/docs/${DOC}`, { body: 'x' })).status, 200)
  assert.equal((await call('PUT', `/v1/rooms/${ROOM}/docs/fedcba9876543210-tabs`, { body: 'x' })).status, 507)
  assert.equal((await call('PUT', `/v1/rooms/${'c'.repeat(32)}/docs/${DOC}`, { body: 'x' })).status, 507)
  for (const path of [`/v1/rooms/..%2f..%2fetc/docs/${DOC}`, `/v1/rooms/${ROOM}/docs/..%2fx`, `/v1/rooms/${ROOM}/docs/x.part`, '/', '/v1/rooms/', '/v2/x']) {
    assert.equal((await call('PUT', path, { body: 'x' })).status, 404, path)
  }
}))
