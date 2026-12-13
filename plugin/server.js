import { createServer } from 'node:http'
import { randomUUID, timingSafeEqual } from 'node:crypto'

export const PROTOCOL_VERSION = 1
export const CLIENT_STALE_MS = 15_000
const MAX_BODY_BYTES = 8 * 1024
const MAX_PORT_ATTEMPTS = 20

class RequestError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

function sendJson(res, status, value) {
  const body = JSON.stringify(value)
  secureHeaders(res)
  res.writeHead(status, {
    'Cache-Control': 'no-store',
    'Content-Length': String(Buffer.byteLength(body)),
    'Content-Type': 'application/json; charset=utf-8',
  })
  res.end(body)
}

function sendEmpty(res, status) {
  secureHeaders(res)
  res.writeHead(status, { 'Cache-Control': 'no-store' })
  res.end()
}

function secureHeaders(res) {
  res.setHeader('X-Content-Type-Options', 'nosniff')
  res.setHeader('Referrer-Policy', 'no-referrer')
  res.setHeader('X-Frame-Options', 'DENY')
}

function methodNotAllowed(res, allow) {
  res.setHeader('Allow', allow)
  sendJson(res, 405, { error: 'method-not-allowed' })
}

async function readJsonBody(req, limit = MAX_BODY_BYTES) {
  const chunks = []
  let size = 0
  for await (const chunk of req) {
    const buffer = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)
    size += buffer.byteLength
    if (size > limit) throw new RequestError(413, 'body-too-large')
    chunks.push(buffer)
  }
  if (chunks.length === 0) return {}
  try {
    const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'))
    if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
      throw new RequestError(400, 'body-must-be-an-object')
    }
    return parsed
  } catch (error) {
    if (error instanceof RequestError) throw error
    throw new RequestError(400, 'malformed-json')
  }
}

function validClientId(value) {
  return typeof value === 'string' && value.length > 0 && value.length <= 128
}

function queryBoolean(value) {
  if (value === '1' || value === 'true') return true
  if (value === '0' || value === 'false') return false
  return undefined
}

function settingsFromQuery(url) {
  const layout = url.searchParams.get('layout')
  const size = url.searchParams.get('size')
  if (!['horizontal', 'vertical'].includes(layout)) return undefined
  if (!['small', 'medium', 'large'].includes(size)) return undefined
  const showFrame = queryBoolean(url.searchParams.get('frame'))
  const queue = url.searchParams.get('queue')
  const placement = url.searchParams.get('placement')
  const blinkRunning = queryBoolean(url.searchParams.get('blinkRunning'))
  const blinkAttention = queryBoolean(url.searchParams.get('blinkAttention'))
  const blinkCompleted = queryBoolean(url.searchParams.get('blinkCompleted'))
  const sizePx = Number(url.searchParams.get('sizePx'))
  const showIndex = queryBoolean(url.searchParams.get('showIndex'))
  const showTitle = queryBoolean(url.searchParams.get('title'))
  const glassOpacity = Number(url.searchParams.get('glass'))
  if (showFrame === undefined || showIndex === undefined || showTitle === undefined) return undefined
  if (!Number.isFinite(glassOpacity) || glassOpacity < 0 || glassOpacity > 1) return undefined
  if (!['always', 'attention', 'hidden'].includes(queue)) return undefined
  if (!['floating', 'status'].includes(placement)) return undefined
  if (blinkRunning === undefined || blinkAttention === undefined || blinkCompleted === undefined) return undefined
  if (!Number.isInteger(sizePx) || sizePx < 10 || sizePx > 160) return undefined
  return { layout, size, sizePx, showFrame, glassOpacity, queue, placement, showIndex, showTitle, blinkRunning, blinkAttention, blinkCompleted }
}

/**
 * Loopback HTTP bridge. It serves state snapshots, records desktop-client
 * presence, and carries the small plugin->client command queue. It never
 * exposes session content and has no CORS headers, so a web page cannot read
 * it even if it guesses the port.
 */
export class BridgeServer {
  constructor({
    token,
    port = 47821,
    host = '127.0.0.1',
    getState,
    getHealth = () => ({}),
    getHelloPayload = () => ({}),
    onHello = () => {},
    onGoodbye = () => {},
    onPoll = () => {},
    onCommandAck = () => {},
    now = Date.now,
    logger = console,
  }) {
    this.token = token
    this.requestedPort = port
    this.host = host
    this.getState = getState
    this.getHealth = getHealth
    this.getHelloPayload = getHelloPayload
    this.onHello = onHello
    this.onGoodbye = onGoodbye
    this.onPoll = onPoll
    this.onCommandAck = onCommandAck
    this.now = now
    this.logger = logger
    this.server = undefined
    this.port = undefined
    this.startedAt = undefined
    this.clients = new Map()
    this.settings = new Map()
    this.commands = new Map()
    this.sockets = new Set()
  }

  async start() {
    if (this.server !== undefined) return this.port
    const server = createServer((req, res) => {
      this.handle(req, res).catch(error => {
        if (error instanceof RequestError) {
          if (!res.headersSent) sendJson(res, error.status, { error: error.message })
          else res.destroy()
          return
        }
        if (!res.headersSent) {
          sendJson(res, 500, { error: 'internal-error' })
        } else {
          res.destroy()
        }
        this.logger.warn?.('Wake Lamp bridge request failed', error)
      })
    })
    server.on('connection', socket => {
      this.sockets.add(socket)
      socket.once('close', () => { this.sockets.delete(socket) })
    })

    let attempt = 0
    while (true) {
      const candidate = this.requestedPort === 0 ? 0 : this.requestedPort + attempt
      try {
        await new Promise((resolve, reject) => {
          const onError = error => {
            server.off('listening', onListening)
            reject(error)
          }
          const onListening = () => {
            server.off('error', onError)
            resolve()
          }
          server.once('error', onError)
          server.once('listening', onListening)
          server.listen(candidate, this.host)
        })
        this.server = server
        this.port = server.address().port
        this.startedAt = this.now()
        return this.port
      } catch (error) {
        if (error?.code !== 'EADDRINUSE' || this.requestedPort === 0 || attempt >= MAX_PORT_ATTEMPTS) {
          try {
            server.close()
          } catch {
            // The server never reached the listening state.
          }
          throw error
        }
        attempt += 1
      }
    }
  }

  async stop() {
    const server = this.server
    this.server = undefined
    if (server === undefined) return
    for (const socket of this.sockets) {
      try {
        socket.destroy()
      } catch {
        // Already gone.
      }
    }
    this.sockets.clear()
    await new Promise(resolve => {
      server.close(() => resolve())
      setTimeout(resolve, 500).unref?.()
    })
  }

  hasConnectedClient() {
    return this.connectedClients().length > 0
  }

  connectedClients(now = this.now()) {
    const clients = []
    for (const [clientId, client] of this.clients) {
      if (now - client.lastSeen <= CLIENT_STALE_MS) {
        clients.push({ clientId, ...client, settings: this.settings.get(clientId) })
      }
    }
    return clients
  }

  latestSettings() {
    let latest
    for (const settings of this.settings.values()) {
      if (latest === undefined || settings.updatedAt > latest.updatedAt) latest = settings
    }
    return latest
  }

  enqueueCommand(type, payload = {}) {
    const id = randomUUID()
    this.commands.set(id, { id, type, ...payload })
    return id
  }

  ackCommand(id) {
    return this.commands.delete(String(id))
  }

  pendingCommands() {
    return [...this.commands.values()]
  }

  privateTouch(clientId) {
    if (!validClientId(clientId)) return
    const now = this.now()
    const existing = this.clients.get(clientId)
    if (existing === undefined) {
      this.clients.set(clientId, { firstSeen: now, lastSeen: now })
    } else {
      existing.lastSeen = now
    }
    this.onPoll(clientId)
  }

  async handle(req, res) {
    if (!this.authorized(req)) {
      sendJson(res, 401, { error: 'unauthorized' })
      return
    }
    const url = new URL(req.url ?? '/', 'http://127.0.0.1')
    const path = url.pathname

    if (path === '/v1/hello') {
      if (req.method !== 'POST') return methodNotAllowed(res, 'POST')
      const body = await readJsonBody(req)
      if (body.protocol !== PROTOCOL_VERSION) {
        sendJson(res, 400, { error: 'unsupported-protocol', protocol: PROTOCOL_VERSION })
        return
      }
      if (!validClientId(body.clientId)) {
        sendJson(res, 400, { error: 'clientId-required' })
        return
      }
      const now = this.now()
      this.clients.set(body.clientId, {
        firstSeen: this.clients.get(body.clientId)?.firstSeen ?? now,
        lastSeen: now,
        appVersion: typeof body.appVersion === 'string' ? body.appVersion.slice(0, 64) : 'unknown',
        platform: typeof body.platform === 'string' ? body.platform.slice(0, 64) : 'unknown',
        pid: Number.isInteger(body.pid) ? body.pid : undefined,
      })
      this.onHello(body.clientId, this.clients.get(body.clientId))
      sendJson(res, 200, {
        protocol: PROTOCOL_VERSION,
        serverTime: now,
        completionHoldMs: this.getHelloPayload().completionHoldMs ?? 10_000,
        commands: this.pendingCommands(),
      })
      return
    }

    if (path === '/v1/state') {
      if (req.method !== 'GET') return methodNotAllowed(res, 'GET')
      const clientId = req.headers['x-dsh-wakelamp-client']
      this.privateTouch(clientId)
      const settings = settingsFromQuery(url)
      if (settings !== undefined && validClientId(clientId)) {
        this.settings.set(clientId, { ...settings, updatedAt: this.now() })
      }
      sendJson(res, 200, { ...this.getState(), commands: this.pendingCommands() })
      return
    }

    if (path === '/v1/goodbye') {
      if (req.method !== 'POST') return methodNotAllowed(res, 'POST')
      const body = await readJsonBody(req)
      const clientId = validClientId(body.clientId) ? body.clientId : undefined
      if (clientId !== undefined) {
        this.clients.delete(clientId)
        this.settings.delete(clientId)
      }
      this.onGoodbye(clientId, body.reason)
      sendEmpty(res, 204)
      return
    }

    if (path === '/v1/commands/ack') {
      if (req.method !== 'POST') return methodNotAllowed(res, 'POST')
      const body = await readJsonBody(req)
      if (!validClientId(body.commandId)) {
        sendJson(res, 400, { error: 'commandId-required' })
        return
      }
      const removed = this.ackCommand(body.commandId)
      this.onCommandAck(body.commandId, body.clientId)
      sendJson(res, 200, { acknowledged: removed })
      return
    }

    if (path === '/v1/health') {
      if (req.method !== 'GET') return methodNotAllowed(res, 'GET')
      sendJson(res, 200, {
        protocol: PROTOCOL_VERSION,
        pid: process.pid,
        uptimeMs: this.startedAt === undefined ? 0 : this.now() - this.startedAt,
        ...this.getHealth(),
        clients: this.connectedClients(),
      })
      return
    }

    sendJson(res, 404, { error: 'not-found' })
  }

  authorized(req) {
    const header = req.headers.authorization
    if (typeof header !== 'string') return false
    const expected = `Bearer ${this.token}`
    const actualBuffer = Buffer.from(header)
    const expectedBuffer = Buffer.from(expected)
    return actualBuffer.length === expectedBuffer.length && timingSafeEqual(actualBuffer, expectedBuffer)
  }
}

export { RequestError }
