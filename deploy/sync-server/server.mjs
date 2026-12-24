// RemBrowse sync server: keeps the encrypted documents of a person's devices and hands them to the
// others. It never sees what is in them, nor the key they are encrypted with. Plain Node, nothing
// to install. See README.md.
import { createServer } from 'node:http'
import { createHash, timingSafeEqual } from 'node:crypto'
import { mkdir, readdir, readFile, rename, rm, rmdir, writeFile } from 'node:fs/promises'
import { join } from 'node:path'

const LIMITS = {
  docBytes: 2 * 1024 * 1024,
  docsPerRoom: 40,
  rooms: 50,
  pairBytes: 4096,
  pairs: 20,
  pairMillis: 10 * 60_000,
  pairMissesPerMinute: 30,
  waitSeconds: 50,
  waiting: 200,
}
const ROOM = /^[a-f0-9]{32}$/
const DOC = /^[a-f0-9]{16}-[a-z]{1,12}$/
const SLOT = /^[a-f0-9]{32}$/

export async function startSyncServer({ key, dir, port = 8080, host = '0.0.0.0', now = Date.now, limits = {} }) {
  if (!key || key.length < 24) throw new Error('SYNC_KEY must be at least 24 characters. Make one with: openssl rand -hex 24')
  const max = { ...LIMITS, ...limits }
  const digest = (text) => createHash('sha256').update(text).digest()
  const keyDigest = digest(key)

  /** room -> Map(doc -> { seq, data }) */
  const rooms = new Map()
  /** slot -> { data, until } ; in memory only, so a restart forgets them */
  const pairs = new Map()
  const waiting = new Set()
  let pairMisses = 0
  let missesSince = 0
  let lastSeq = 0
  // Grows over a restart and after a document is deleted, without being stored apart
  const nextSeq = () => (lastSeq = Math.max(lastSeq + 1, now()))

  // A file is its document's number (8 bytes) and then its bytes
  await mkdir(dir, { recursive: true })
  for (const room of await readdir(dir)) {
    if (!ROOM.test(room)) continue
    const docs = new Map()
    for (const name of await readdir(join(dir, room))) {
      if (!DOC.test(name)) { await rm(join(dir, room, name), { force: true }); continue }
      const bytes = await readFile(join(dir, room, name))
      if (bytes.length < 8) continue
      const seq = Number(bytes.readBigUInt64BE(0))
      lastSeq = Math.max(lastSeq, seq)
      docs.set(name, { seq, data: bytes.subarray(8) })
    }
    if (docs.size) rooms.set(room, docs)
  }

  // Writes of one document follow one another
  let writes = Promise.resolve()
  const inTurn = (work) => (writes = writes.then(work, work))

  async function store(room, name, seq, data) {
    const folder = join(dir, room)
    await mkdir(folder, { recursive: true, mode: 0o700 })
    const head = Buffer.alloc(8)
    head.writeBigUInt64BE(BigInt(seq))
    const part = join(folder, `${name}.part`)
    await writeFile(part, Buffer.concat([head, data]), { mode: 0o600 })
    await rename(part, join(folder, name))
  }

  function changes(room, since) {
    const docs = rooms.get(room) ?? new Map()
    let seq = 0
    for (const doc of docs.values()) seq = Math.max(seq, doc.seq)
    return {
      seq,
      // Every document there is, so a device sees which are gone
      ids: [...docs.keys()],
      docs: [...docs].filter(([, d]) => d.seq > since).map(([id, d]) => ({ id, seq: d.seq, data: d.data.toString('base64') })),
    }
  }

  function wake(room) {
    for (const waiter of [...waiting]) if (waiter.room === room) waiter.answer()
  }

  const authorized = (request) => {
    const given = /^Bearer (.+)$/.exec(request.headers.authorization ?? '')?.[1]
    return given !== undefined && timingSafeEqual(digest(given), keyDigest)
  }

  function send(response, status, body) {
    const bytes = body === undefined ? Buffer.alloc(0) : Buffer.isBuffer(body) ? body : Buffer.from(JSON.stringify(body))
    response.writeHead(status, {
      'Content-Type': Buffer.isBuffer(body) ? 'application/octet-stream' : 'application/json',
      'Content-Length': bytes.length,
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
    })
    response.end(bytes)
  }

  async function bodyOf(request, limit) {
    const parts = []
    let size = 0
    for await (const part of request) {
      size += part.length
      if (size > limit) return null
      parts.push(part)
    }
    return Buffer.concat(parts)
  }

  async function handle(request, response) {
    if (!URL.canParse(request.url, 'http://sync')) return send(response, 400, { error: 'address' })
    const url = new URL(request.url, 'http://sync')
    const path = url.pathname.split('/').slice(1)
    const method = request.method
    if (method === 'GET' && url.pathname === '/healthz') return send(response, 200, { ok: true })
    if (path[0] !== 'v1') return send(response, 404, { error: 'not found' })

    if (path[1] === 'pair' && path.length === 3 && SLOT.test(path[2])) {
      const slot = path[2]
      for (const [id, pair] of pairs) if (pair.until <= now()) pairs.delete(id)
      if (method === 'GET') {
        // Asked without the server's key, which a new device doesn't have yet: the slot's name
        // comes from the one-time code. A right one is always answered, so that nobody can keep
        // others from pairing; of 60 random bits none is found by trying.
        const pair = pairs.get(slot)
        if (!pair) {
          if (now() - missesSince >= 60_000) { missesSince = now(); pairMisses = 0 }
          if (++pairMisses > max.pairMissesPerMinute) return send(response, 429, { error: 'too many tries' })
          return send(response, 404, { error: 'no such code' })
        }
        pairs.delete(slot)
        return send(response, 200, pair.data)
      }
      if (!authorized(request)) return send(response, 401, { error: 'wrong key' })
      if (method === 'DELETE') { pairs.delete(slot); return send(response, 204) }
      if (method !== 'PUT') return send(response, 405, { error: 'method' })
      const data = await bodyOf(request, max.pairBytes)
      if (!data) return send(response, 413, { error: 'too large' })
      if (pairs.size >= max.pairs && !pairs.has(slot)) return send(response, 507, { error: 'full' })
      pairs.set(slot, { data, until: now() + max.pairMillis })
      return send(response, 204)
    }

    if (!authorized(request)) return send(response, 401, { error: 'wrong key' })
    if (path[1] !== 'rooms' || !ROOM.test(path[2] ?? '')) return send(response, 404, { error: 'not found' })
    const room = path[2]

    if (path.length === 3 && method === 'GET') {
      const since = Math.max(0, Number(url.searchParams.get('since')) || 0)
      const known = url.searchParams.get('count')
      const wait = Math.min(max.waitSeconds, Math.max(0, Number(url.searchParams.get('wait')) || 0))
      const first = changes(room, since)
      // A number from before the server was set up anew is ahead of it: start over
      if (since > first.seq) return send(response, 200, changes(room, 0))
      const isNews = first.docs.length > 0 || (known !== null && Number(known) !== first.ids.length)
      if (isNews || wait === 0 || waiting.size >= max.waiting) return send(response, 200, first)
      const waiter = {
        room,
        answer() {
          clearTimeout(timer)
          waiting.delete(waiter)
          if (!response.writableEnded && !response.destroyed) send(response, 200, changes(room, since))
        },
      }
      const timer = setTimeout(() => waiter.answer(), wait * 1000)
      waiting.add(waiter)
      response.on('close', () => { clearTimeout(timer); waiting.delete(waiter) })
      return
    }

    if (path.length === 5 && path[3] === 'docs' && DOC.test(path[4])) {
      const name = path[4]
      if (method === 'PUT') {
        const data = await bodyOf(request, max.docBytes)
        if (!data) return send(response, 413, { error: 'too large' })
        const status = await inTurn(async () => {
          if (!rooms.has(room) && rooms.size >= max.rooms) return 507
          const docs = rooms.get(room) ?? new Map()
          if (!docs.has(name) && docs.size >= max.docsPerRoom) return 507
          const seq = nextSeq()
          await store(room, name, seq, data)
          docs.set(name, { seq, data })
          rooms.set(room, docs)
          return { seq }
        })
        if (status === 507) return send(response, 507, { error: 'full' })
        send(response, 200, status)
        return wake(room)
      }
      if (method === 'DELETE') {
        await inTurn(async () => {
          await rm(join(dir, room, name), { force: true })
          const docs = rooms.get(room)
          docs?.delete(name)
          if (docs?.size === 0) {
            rooms.delete(room)
            await rmdir(join(dir, room)).catch(() => {})
          }
        })
        send(response, 204)
        return wake(room)
      }
    }
    return send(response, 404, { error: 'not found' })
  }

  const server = createServer({ connectionsCheckingInterval: 2_000, headersTimeout: 10_000, requestTimeout: 60_000 }, (request, response) => {
    handle(request, response).catch((error) => {
      if (error.code !== 'ECONNRESET') console.error(error.message)
      if (!response.headersSent) send(response, 500, { error: 'server' })
      else response.destroy()
    })
  })
  server.maxConnections = 500
  await new Promise((resolve, reject) => server.once('error', reject).listen(port, host, resolve))
  return server
}

if (import.meta.main ?? process.argv[1]?.endsWith('server.mjs')) {
  const port = Number(process.env.PORT) || 8080
  const server = await startSyncServer({ key: process.env.SYNC_KEY, dir: process.env.DATA_DIR || './data', port })
  console.log(`RemBrowse sync server on port ${port}`)
  for (const signal of ['SIGTERM', 'SIGINT']) {
    process.on(signal, () => { server.close(() => process.exit(0)); server.closeAllConnections() })
  }
}
