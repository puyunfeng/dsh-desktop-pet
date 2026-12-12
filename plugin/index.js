import { randomBytes } from 'node:crypto'
import { registerAdminRoutes } from './admin.js'
import { TestState } from './test-state.js'
import { normalizeConfig } from './config.js'
import { StateProjection } from './projection.js'
import { BridgeServer } from './server.js'
import { Installer } from './desktop/install.js'
import { DesktopManager } from './desktop/manager.js'
import { refreshBridgeFileIfOwned, removeBridgeFileIfOwned, writeBridgeFile } from './paths.js'

export const name = 'dsh-pet-bridge'
export const inject = ['agents', 'sessions']

function fallbackLogger() {
  return {
    info: (...args) => console.info('[dsh-pet-bridge]', ...args),
    warn: (...args) => console.warn('[dsh-pet-bridge]', ...args),
    debug: () => {},
  }
}

function cwdTitle(session) {
  const cwd = session?.header?.cwd
  if (typeof cwd !== 'string') return ''
  const parts = cwd.replace(/\\/g, '/').replace(/\/+$/, '').split('/').filter(Boolean)
  return parts.at(-1) || ''
}

function eventsOf(session) {
  try {
    if (typeof session?.snapshotEvents === 'function') return session.snapshotEvents()
    if (Array.isArray(session?.events)) return session.events
  } catch {
    // A session can disappear between list() and the log read.
  }
  return []
}

/**
 * Host-only Cordis plugin. All DSH-specific wiring lives here; the projection,
 * server, installer and launcher are plain modules that are tested without a
 * running Harness.
 */
export function apply(ctx, rawConfig) {
  const config = normalizeConfig(rawConfig)
  const logger = typeof ctx.logger === 'function' ? ctx.logger(name) : fallbackLogger()
  const token = randomBytes(32).toString('base64url')
  const adminToken = randomBytes(16).toString('base64url')
  const testState = new TestState({ completionHoldMs: config.completionHoldMs })
  let projection
  let manager
  let bootstrapped = false
  let sessionTitleOf = () => undefined

  const installer = new Installer({
    config: { ...config.install, platformKey: config.platformKey },
    logger,
    onStatus: status => {
      if (status.state === 'failed' || status.state === 'missing-source') {
        logger.warn?.(`DSH desktop pet installation: ${status.detail}`, status.hint ? { hint: status.hint } : undefined)
      }
    },
  })

  const titleFor = session => {
    try {
      const title = sessionTitleOf(session)
      if (typeof title === 'string' && title.trim()) return title.trim()
    } catch {
      // The title service can race a closing session.
    }
    return cwdTitle(session)
  }

  const getStateSnapshot = () => (testState.active ? testState.snapshot() : projection.snapshot())

  const server = new BridgeServer({
    token,
    port: config.port,
    getState: getStateSnapshot,
    getHealth: () => {
      const health = manager?.health() ?? {}
      return {
        install: health.install,
        launch: health.launch,
        bridge: { bridgeFile: config.bridgeFile, port: server.port },
      }
    },
    getHelloPayload: () => ({ completionHoldMs: config.completionHoldMs }),
    onHello: () => manager?.onClientConnected(),
    onGoodbye: () => manager?.onClientGoodbye(),
    logger,
  })

  manager = new DesktopManager({
    config,
    installer,
    hasClient: () => server.hasConnectedClient(),
    logger,
  })

  projection = new StateProjection({
    completionHoldMs: config.completionHoldMs,
    onAttentionChange: (previous, next) => {
      if (bootstrapped) manager.onAttentionChange(previous, next)
    },
  })

  // Register listeners before the bootstrap scan. If an event lands during the
  // scan, the per-session sequence guard makes replay and live delivery idempotent.
  ctx.inject(['sessionTitle'], titleCtx => {
    sessionTitleOf = session => titleCtx.sessionTitle.get(session)?.title
  })

  ctx.on('session/created', session => {
    projection.registerSession(session.id, {
      origin: session.header?.origin,
      title: titleFor(session),
    })
  })
  ctx.on('session/event', (session, event) => {
    projection.apply(session.id, event, { origin: session.header?.origin })
  })
  ctx.on('session/disposed', session => {
    projection.removeSession(session.id)
  })
  ctx.on('agent/created', ({ agent }) => {
    projection.registerSession(agent.session?.id, {
      origin: agent.session?.header?.origin,
      title: titleFor(agent.session),
    })
  })

  // The waterfall observer makes every user-question source visible, including
  // plan review and third-party tools, without claiming the request. It must
  // always delegate so the normal UI answerer still receives it.
  ctx.on(
    'user-questions/request',
    async function observeUserQuestion(request, next) {
      let questionToken
      try {
        const sessionId = request?.agent?.session?.id ?? request?.agent?.sessionId
        questionToken = projection.beginQuestion(sessionId === undefined ? null : String(sessionId))
      } catch {
        questionToken = undefined
      }
      try {
        return typeof next === 'function' ? await next() : undefined
      } finally {
        try {
          projection.endQuestion(questionToken)
        } catch {
          // Attention cleanup must never turn into an unanswered question.
        }
      }
    },
    { prepend: true },
  )

  const adminHealth = () => ({
    ...manager.health(),
    bridge: { port: server.port, bridgeFile: config.bridgeFile },
    clients: server.connectedClients(),
  })

  ctx.inject(['webServer'], webCtx => {
    webCtx.effect(() => registerAdminRoutes({
      webServer: webCtx.webServer,
      basePath: '/dsh-pet-bridge',
      token: adminToken,
      getState: getStateSnapshot,
      getHealth: adminHealth,
      server,
      testState,
      logger,
    }), 'dsh-pet-bridge.admin')
  })

  const bootstrap = () => {
    let agents = []
    try {
      agents = ctx.agents.list()
    } catch (error) {
      logger.warn?.('Failed to list live agents for desktop-pet bootstrap', error)
    }
    const agentBySession = new Map()
    for (const agent of agents) {
      const sessionId = agent.session?.id ?? agent.sessionId
      if (sessionId === undefined) continue
      agentBySession.set(String(sessionId), agent)
      projection.registerSession(sessionId, { origin: agent.session?.header?.origin })
    }
    let sessions = []
    try {
      sessions = ctx.sessions.list()
    } catch (error) {
      logger.warn?.('Failed to list live sessions for desktop-pet bootstrap', error)
    }
    for (const session of sessions) {
      const sessionId = String(session.id)
      const agent = agentBySession.get(sessionId)
      projection.bootstrapSession(
        { id: sessionId, origin: session.header?.origin, title: titleFor(session) },
        eventsOf(session),
        { running: agent?.status === 'running' },
      )
    }
  }

  try {
    bootstrap()
  } catch (error) {
    logger.warn?.('Desktop-pet bootstrap failed', error)
  }
  bootstrapped = true

  ctx.effect(() => {
    let disposed = false
    let heartbeat
    let advertised

    void (async () => {
      try {
        const port = await server.start()
        if (disposed) {
          await server.stop()
          return
        }
        advertised = { port, token, pid: process.pid }
        await writeBridgeFile(config.bridgeFile, advertised)
        heartbeat = setInterval(() => {
          void refreshBridgeFileIfOwned(config.bridgeFile, advertised).catch(error => {
            logger.warn?.('Failed to refresh the desktop-pet discovery file', error)
          })
        }, 10_000)
        heartbeat.unref?.()
        void manager.ensureRunning('startup')
      } catch (error) {
        logger.warn?.('Failed to start the desktop-pet bridge server', error)
      }
    })()

    return () => {
      disposed = true
      if (heartbeat !== undefined) clearInterval(heartbeat)
      manager.dispose()
      void (async () => {
        await server.stop()
        if (advertised !== undefined) {
          await removeBridgeFileIfOwned(config.bridgeFile, advertised)
        }
      })()
    }
  }, 'dsh-pet-bridge.lifecycle')
}

export { StateProjection } from './projection.js'
export { BridgeServer } from './server.js'
export { Installer } from './desktop/install.js'
export { DesktopManager } from './desktop/manager.js'
