/**
 * Pure in-memory projection from DSH session/agent events to the small state
 * surface the desktop pet needs. Nothing here imports Cordis: the Host wiring
 * lives in index.js, so this file can be tested without a running Harness.
 */

export const PROTOCOL_VERSION = 1

/** Tools that block on a human answer even when the waterfall observer is bypassed. */
export const QUESTION_TOOLS = new Set(['ask_user_question', 'exit_plan_mode'])

const MAX_BOOTSTRAP_EVENTS = 2000

function sessionIdOf(value) {
  return value === undefined || value === null ? undefined : String(value)
}

function isRootOrigin(origin) {
  return origin !== 'subagent'
}

function cleanTitle(value) {
  if (typeof value !== 'string') return ''
  const title = value.trim()
  return title.length > 80 ? title.slice(0, 80) : title
}

/**
 * @typedef {object} ProjectionOptions
 * @property {number} [completionHoldMs]
 * @property {() => number} [now]
 * @property {(previous: number, next: number) => void} [onAttentionChange]
 */

export class StateProjection {
  /** @param {ProjectionOptions} options */
  constructor({ completionHoldMs = 10_000, now = Date.now, onAttentionChange = () => {} } = {}) {
    this.completionHoldMs = completionHoldMs
    this.now = now
    this.onAttentionChange = onAttentionChange
    /** @type {Map<string, {id: string, root: boolean, lastSeq: number, running: boolean, attention: Set<string>}>} */
    this.sessions = new Map()
    this.seq = 0
    this.completionAt = null
    this.attentionCount = 0
    this.questionSeq = 0
  }

  /** Register or refresh a session's routing metadata. Runtime state is preserved. */
  registerSession(id, { origin, title } = {}) {
    const sessionId = sessionIdOf(id)
    if (sessionId === undefined) return undefined
    let record = this.sessions.get(sessionId)
    if (record === undefined) {
      record = {
        id: sessionId,
        root: isRootOrigin(origin),
        lastSeq: -1,
        running: false,
        attention: new Set(),
        completedAt: null,
        title: cleanTitle(title),
      }
      this.sessions.set(sessionId, record)
    } else {
      if (origin !== undefined) record.root = isRootOrigin(origin)
      const nextTitle = cleanTitle(title)
      if (nextTitle) record.title = nextTitle
    }
    return record
  }

  removeSession(id) {
    const sessionId = sessionIdOf(id)
    if (sessionId === undefined) return false
    const record = this.sessions.get(sessionId)
    if (record === undefined) return false
    const previous = this.attentionCount
    this.sessions.delete(sessionId)
    this.recountAttention(previous)
    return true
  }

  /**
   * Adopt an already-live session after the plugin starts. The log is scanned
   * backwards only to the current turn's start for approvals that are still
   * awaiting a decision; no historical event is replayed into the counters.
   */
  bootstrapSession({ id, origin, title }, events = [], { running = false } = {}) {
    const record = this.registerSession(id, { origin, title })
    if (record === undefined) return
    if (record.root && running) record.running = true
    const list = Array.isArray(events) ? events : []
    const recent = list.slice(-MAX_BOOTSTRAP_EVENTS)
    const decided = new Set()
    for (let index = recent.length - 1; index >= 0; index -= 1) {
      const event = recent[index]
      if (event === null || typeof event !== 'object') continue
      if (event.type === 'turn/start') break
      if (event.type === 'session/title') {
        const title = cleanTitle(event.data?.title)
        if (title) record.title = title
      } else if (event.type === 'approval/decided') {
        decided.add(String(event.data?.id))
      } else if (event.type === 'approval/asked') {
        const approvalId = String(event.data?.id)
        if (!decided.has(approvalId)) record.attention.add(`approval:${approvalId}`)
        decided.delete(approvalId)
      }
    }
    const last = recent.at(-1)
    if (last !== undefined && Number.isInteger(last.seq)) record.lastSeq = last.seq
    const previous = this.attentionCount
    this.recountAttention(previous)
  }

  /** Apply one live session event. Duplicate or out-of-order events are ignored. */
  apply(id, event, { origin } = {}) {
    const record = this.registerSession(id, { origin })
    if (record === undefined || event === null || typeof event !== 'object') return false
    if (Number.isInteger(event.seq) && event.seq <= record.lastSeq) return false
    if (Number.isInteger(event.seq)) record.lastSeq = event.seq

    const previousAttention = this.attentionCount
    let changed = true
    const time = Number.isFinite(event.time) ? event.time : this.now()

    switch (event.type) {
      case 'turn/start':
        record.running = true
        record.attention.clear()
        record.completedAt = null
        if (record.root) this.completionAt = null
        break
      case 'session/title': {
        const title = cleanTitle(event.data?.title)
        if (title) {
          record.title = title
        } else {
          changed = false
        }
        break
      }
      case 'turn/end':
        record.running = false
        record.attention.clear()
        if (record.root && event.data?.reason?.kind === 'completed') {
          record.completedAt = time
          this.completionAt = time
        } else {
          record.completedAt = null
        }
        break
      case 'approval/asked': {
        const approvalId = event.data?.id
        if (approvalId !== undefined) record.attention.add(`approval:${String(approvalId)}`)
        break
      }
      case 'approval/decided': {
        const approvalId = event.data?.id
        if (approvalId !== undefined) record.attention.delete(`approval:${String(approvalId)}`)
        break
      }
      case 'tool/call': {
        const callId = event.data?.callId
        if (QUESTION_TOOLS.has(event.data?.name) && callId !== undefined) {
          record.attention.add(`tool:${String(callId)}`)
        }
        break
      }
      case 'tool/result': {
        const callId = event.data?.message?.source?.callId
        if (callId !== undefined) record.attention.delete(`tool:${String(callId)}`)
        break
      }
      default:
        changed = false
        break
    }

    if (changed) this.seq += 1
    this.recountAttention(previousAttention)
    return changed
  }

  /**
   * Mark a pending user-questions waterfall. Returns a token for `endQuestion`.
   * The session may be unknown (scope-filtered dispatch without an agent); a
   * synthetic root session keeps the global attention counter correct.
   */
  beginQuestion(id) {
    const record = this.registerSession(id ?? '__unknown__', {})
    if (record === undefined) return undefined
    const previous = this.attentionCount
    const key = `question:${++this.questionSeq}`
    record.attention.add(key)
    this.seq += 1
    this.recountAttention(previous)
    return { sessionId: record.id, key }
  }

  endQuestion(token) {
    if (token === undefined || token === null) return false
    const record = this.sessions.get(String(token.sessionId))
    if (record === undefined) return false
    const previous = this.attentionCount
    const removed = record.attention.delete(token.key)
    if (removed) this.seq += 1
    this.recountAttention(previous)
    return removed
  }

  runningCount() {
    let count = 0
    for (const record of this.sessions.values()) {
      if (record.root && record.running) count += 1
    }
    return count
  }

  completionView() {
    if (this.completionAt === null) return null
    const remainingMs = Math.max(0, this.completionAt + this.completionHoldMs - this.now())
    if (remainingMs <= 0) {
      this.completionAt = null
      return null
    }
    return { at: this.completionAt, remainingMs }
  }

  snapshot() {
    return {
      protocol: PROTOCOL_VERSION,
      seq: this.seq,
      generatedAt: this.now(),
      runningCount: this.runningCount(),
      attentionCount: this.attentionCount,
      completion: this.completionView(),
      tasks: this.taskViews(),
    }
  }

  taskViews() {
    const now = this.now()
    const tasks = []
    for (const record of this.sessions.values()) {
      let state
      let remainingMs = 0
      if (record.attention.size > 0) {
        state = 'attention'
      } else if (record.root && record.running) {
        state = 'running'
      } else if (record.root && record.completedAt !== null) {
        remainingMs = record.completedAt + this.completionHoldMs - now
        if (remainingMs > 0) {
          state = 'completed'
        } else {
          record.completedAt = null
        }
      }
      if (state !== undefined) {
        tasks.push({ id: record.id, title: record.title || '', state, remainingMs })
      }
    }
    return tasks
  }

  debugState() {
    return [...this.sessions.values()].map(record => ({
      id: record.id,
      root: record.root,
      running: record.running,
      attention: [...record.attention],
      title: record.title || '',
    }))
  }

  recountAttention(previous) {
    let count = 0
    for (const record of this.sessions.values()) {
      if (record.attention.size > 0) count += 1
    }
    this.attentionCount = count
    if (count !== previous) this.onAttentionChange(previous, count)
  }
}
