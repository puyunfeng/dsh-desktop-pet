import test from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { BridgeServer } from '../server.js'
import { StateProjection } from '../projection.js'
import { removeBridgeFileIfOwned, writeBridgeFile } from '../paths.js'

const TOKEN = 'test-token'

async function makeServer(overrides = {}) {
  const projection = new StateProjection({ now: () => 10_000 })
  projection.registerSession('root', {})
  projection.apply('root', { seq: 1, time: 10_000, type: 'turn/start', data: {} })
  const server = new BridgeServer({
    token: TOKEN,
    port: 0,
    getState: () => projection.snapshot(),
    getHealth: () => ({ install: { state: 'idle' }, launch: { userClosed: false } }),
    getHelloPayload: () => ({ completionHoldMs: 10_000 }),
    now: () => 10_000,
    ...overrides,
  })
  const port = await server.start()
  return { server, projection, url: `http://127.0.0.1:${port}` }
}

function auth(extra = {}) {
  return { Authorization: `Bearer ${TOKEN}`, ...extra }
}

test('rejects requests without the bearer token', async () => {
  const { server, url } = await makeServer()
  try {
    const response = await fetch(`${url}/v1/state`)
    assert.equal(response.status, 401)
  } finally {
    await server.stop()
  }
})

test('registers a client, serves state and tracks commands', async () => {
  const hellos = []
  const { server, url } = await makeServer({ onHello: clientId => hellos.push(clientId) })
  try {
    const hello = await fetch(`${url}/v1/hello`, {
      method: 'POST',
      headers: auth({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({ protocol: 1, clientId: 'c1', appVersion: '1.0', platform: 'test', pid: 42 }),
    })
    assert.equal(hello.status, 200)
    const helloBody = await hello.json()
    assert.equal(helloBody.protocol, 1)
    assert.deepEqual(hellos, ['c1'])
    assert.equal(server.hasConnectedClient(), true)

    const state = await fetch(`${url}/v1/state`, { headers: auth({ 'X-DSH-Wakelamp-Client': 'c1' }) })
    assert.equal(state.status, 200)
    const body = await state.json()
    assert.equal(body.runningCount, 1)
    assert.equal(body.attentionCount, 0)
    assert.deepEqual(body.commands, [])

    server.enqueueCommand('reconnect')
    const withCommand = await (await fetch(`${url}/v1/state`, { headers: auth({ 'X-DSH-Wakelamp-Client': 'c1' }) })).json()
    assert.equal(withCommand.commands.length, 1)
    assert.equal(withCommand.commands[0].type, 'reconnect')

    const ack = await fetch(`${url}/v1/commands/ack`, {
      method: 'POST',
      headers: auth({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({ clientId: 'c1', commandId: withCommand.commands[0].id }),
    })
    assert.equal(ack.status, 200)
    assert.equal((await ack.json()).acknowledged, true)
    const afterAck = await (await fetch(`${url}/v1/state`, { headers: auth({ 'X-DSH-Wakelamp-Client': 'c1' }) })).json()
    assert.deepEqual(afterAck.commands, [])
  } finally {
    await server.stop()
  }
})

test('goodbye removes the client', async () => {
  let goodbye
  const { server, url } = await makeServer({ onGoodbye: clientId => { goodbye = clientId } })
  try {
    await fetch(`${url}/v1/hello`, {
      method: 'POST',
      headers: auth({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({ protocol: 1, clientId: 'c1', appVersion: '1', platform: 'test' }),
    })
    const response = await fetch(`${url}/v1/goodbye`, {
      method: 'POST',
      headers: auth({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({ clientId: 'c1', reason: 'user' }),
    })
    assert.equal(response.status, 204)
    assert.equal(goodbye, 'c1')
    assert.equal(server.hasConnectedClient(), false)
  } finally {
    await server.stop()
  }
})

test('health includes install, launch and clients', async () => {
  const { server, url } = await makeServer()
  try {
    const response = await fetch(`${url}/v1/health`, { headers: auth() })
    assert.equal(response.status, 200)
    const body = await response.json()
    assert.equal(body.protocol, 1)
    assert.equal(body.install.state, 'idle')
    assert.equal(body.launch.userClosed, false)
    assert.ok(Array.isArray(body.clients))
  } finally {
    await server.stop()
  }
})

test('method and path errors are explicit', async () => {
  const { server, url } = await makeServer()
  try {
    const wrongMethod = await fetch(`${url}/v1/state`, { method: 'POST', headers: auth() })
    assert.equal(wrongMethod.status, 405)
    assert.equal(wrongMethod.headers.get('allow'), 'GET')
    const missing = await fetch(`${url}/v1/nope`, { headers: auth() })
    assert.equal(missing.status, 404)
  } finally {
    await server.stop()
  }
})

test('malformed and oversized bodies use the documented status codes', async () => {
  const { server, url } = await makeServer()
  try {
    const send = body => fetch(`${url}/v1/hello`, {
      method: 'POST',
      headers: auth({ 'Content-Type': 'application/json' }),
      body,
    })

    assert.equal((await send('{not json')).status, 400)
    assert.equal((await send('[]')).status, 400)

    const oversized = JSON.stringify({ protocol: 1, clientId: 'x'.repeat(9000) })
    assert.equal((await send(oversized)).status, 413)
  } finally {
    await server.stop()
  }
})

test('discovery file is atomic and owned removal protects newer instances', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-discovery-'))
  const file = join(directory, 'bridge.json')
  try {
    await writeBridgeFile(file, { port: 1234, token: 'one', pid: 1 })
    const written = JSON.parse(await readFile(file, 'utf8'))
    assert.equal(written.port, 1234)
    assert.equal(written.version, 1)

    assert.equal(await removeBridgeFileIfOwned(file, { token: 'other', pid: 2 }), false)
    assert.equal(await removeBridgeFileIfOwned(file, { token: 'one', pid: 1 }), true)
    assert.equal(await removeBridgeFileIfOwned(file, { token: 'one', pid: 1 }), false)
  } finally {
    await rm(directory, { recursive: true, force: true })
  }
})
