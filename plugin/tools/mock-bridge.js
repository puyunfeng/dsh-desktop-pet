#!/usr/bin/env node
/**
 * Standalone protocol mock for testing the desktop app without DSH and without
 * installing the plugin. It implements the documented v1 endpoints only.
 *
 *   node tools/mock-bridge.js --bridge-file /tmp/dsh-wakelamp-mock/bridge.json
 *
 * The state timeline loops every 26 seconds:
 *   0–4s   running 2
 *   4–8s   running 1 + attention 1
 *   8–13s  running 1 + completion (10s hold)
 *   13–18s running 0 + completion
 *   18–26s idle
 */
import { createServer } from 'node:http'
import { mkdir, writeFile, unlink } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { homedir } from 'node:os'
import { randomBytes } from 'node:crypto'

const args = process.argv.slice(2)
function arg(name, fallback) {
  const index = args.indexOf(`--${name}`)
  if (index === -1 || index + 1 >= args.length) return fallback
  return args[index + 1]
}

const port = Number(arg('port', '47999'))
const token = arg('token', randomBytes(24).toString('base64url'))
const bridgeFile = resolve(arg('bridge-file', `${homedir()}/.dsh/dsh-wakelamp/bridge-mock.json`))
const startedAt = Date.now()
const clients = new Map()
const commands = new Map()

function stateAt(now) {
  const cycle = (now - startedAt) % 26_000
  if (cycle < 4_000) {
    return {
      runningCount: 2,
      attentionCount: 0,
      completion: null,
      tasks: [
        { id: 'task-a', state: 'running' },
        { id: 'task-b', state: 'running' },
      ],
    }
  }
  if (cycle < 8_000) {
    return {
      runningCount: 1,
      attentionCount: 1,
      completion: null,
      tasks: [
        { id: 'task-a', state: 'attention' },
        { id: 'task-b', state: 'running' },
      ],
    }
  }
  if (cycle < 13_000) {
    const elapsed = cycle - 8_000
    const remainingMs = Math.max(0, 10_000 - elapsed)
    const completedAt = now - elapsed
    return {
      runningCount: 1,
      attentionCount: 0,
      completion: { at: completedAt, remainingMs },
      tasks: [
        { id: 'task-a', state: 'completed', remainingMs },
        { id: 'task-b', state: 'running' },
      ],
    }
  }
  if (cycle < 18_000) {
    const elapsed = cycle - 8_000
    const remainingMs = Math.max(0, 10_000 - elapsed)
    const completedAt = now - elapsed
    return {
      runningCount: 0,
      attentionCount: 0,
      completion: { at: completedAt, remainingMs },
      tasks: [
        { id: 'task-a', state: 'completed', remainingMs },
      ],
    }
  }
  return { runningCount: 0, attentionCount: 0, completion: null, tasks: [] }
}

function authorized(req) {
  return req.headers.authorization === `Bearer ${token}`
}

class MockError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

async function body(req) {
  const chunks = []
  let size = 0
  for await (const chunk of req) {
    size += chunk.length
    if (size > 8 * 1024) throw new MockError(413, 'body-too-large')
    chunks.push(chunk)
  }
  if (chunks.length === 0) return {}
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'))
  } catch {
    throw new MockError(400, 'malformed-json')
  }
}

function json(res, status, value) {
  const text = JSON.stringify(value)
  res.writeHead(status, {
    'Cache-Control': 'no-store',
    'Content-Length': Buffer.byteLength(text),
    'Content-Type': 'application/json; charset=utf-8',
  })
  res.end(text)
}

const routes = new Map([
  ['/v1/hello', 'POST'],
  ['/v1/state', 'GET'],
  ['/v1/goodbye', 'POST'],
  ['/v1/commands/ack', 'POST'],
  ['/v1/health', 'GET'],
])

const server = createServer(async (req, res) => {
  try {
    if (!authorized(req)) return json(res, 401, { error: 'unauthorized' })
    const path = new URL(req.url ?? '/', 'http://127.0.0.1').pathname
    const method = routes.get(path)
    if (method === undefined) return json(res, 404, { error: 'not-found' })
    if (req.method !== method) {
      res.setHeader('Allow', method)
      return json(res, 405, { error: 'method-not-allowed' })
    }
    if (path === '/v1/hello') {
      const input = await body(req)
      if (input.protocol !== 1 || typeof input.clientId !== 'string') {
        return json(res, 400, { error: 'bad-hello' })
      }
      clients.set(input.clientId, { ...input, lastSeen: Date.now() })
      return json(res, 200, {
        protocol: 1,
        serverTime: Date.now(),
        completionHoldMs: 10_000,
        commands: [...commands.values()],
      })
    }
    if (path === '/v1/state') {
      const clientId = req.headers['x-dsh-wakelamp-client']
      if (typeof clientId === 'string' && clients.has(clientId)) {
        clients.get(clientId).lastSeen = Date.now()
      }
      return json(res, 200, {
        protocol: 1,
        seq: Math.floor((Date.now() - startedAt) / 500),
        generatedAt: Date.now(),
        ...stateAt(Date.now()),
        commands: [...commands.values()],
      })
    }
    if (path === '/v1/goodbye') {
      const input = await body(req)
      if (typeof input.clientId === 'string') clients.delete(input.clientId)
      res.writeHead(204, { 'Cache-Control': 'no-store' })
      res.end()
      return
    }
    if (path === '/v1/commands/ack') {
      const input = await body(req)
      commands.delete(input.commandId)
      return json(res, 200, { acknowledged: true })
    }
    return json(res, 200, {
      protocol: 1,
      pid: process.pid,
      uptimeMs: Date.now() - startedAt,
      bridge: { bridgeFile, port: server.address()?.port ?? port },
      clients: [...clients.entries()].map(([clientId, client]) => ({
        clientId,
        lastSeen: client.lastSeen,
      })),
      install: { state: 'mock', detail: 'mock bridge' },
      launch: { userClosed: false },
    })
  } catch (error) {
    const status = error instanceof MockError ? error.status : 500
    return json(res, status, {
      error: status === 500 ? 'mock-failure' : error.message,
      ...(status === 500 ? { detail: String(error) } : {}),
    })
  }
})

await mkdir(dirname(bridgeFile), { recursive: true, mode: 0o700 })
server.listen(port, '127.0.0.1', async () => {
  const actualPort = server.address().port
  await writeFile(bridgeFile, `${JSON.stringify({
    version: 1,
    host: '127.0.0.1',
    port: actualPort,
    token,
    pid: process.pid,
    updatedAt: Date.now(),
  }, null, 2)}\n`, { mode: 0o600 })
  console.log(`[dsh-wakelamp-mock] http://127.0.0.1:${actualPort}`)
  console.log(`[dsh-wakelamp-mock] bridge file: ${bridgeFile}`)
  console.log(`[dsh-wakelamp-mock] token: ${token}`)
})

async function shutdown() {
  await unlink(bridgeFile).catch(() => {})
  server.close(() => process.exit(0))
}
process.once('SIGINT', () => { void shutdown() })
process.once('SIGTERM', () => { void shutdown() })
