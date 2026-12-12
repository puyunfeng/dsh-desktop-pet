/** Deterministic desktop states used by the web test console. */
export const TEST_SCENARIOS = ['idle', 'running1', 'running2', 'attention', 'completed', 'mixed']

export class TestState {
  constructor({ completionHoldMs = 10_000, now = Date.now } = {}) {
    this.completionHoldMs = completionHoldMs
    this.now = now
    this.scenario = null
    this.since = 0
    this.counter = 0
  }

  set(scenario) {
    if (!TEST_SCENARIOS.includes(scenario)) {
      throw new Error(`Unknown test scenario: ${scenario}`)
    }
    this.scenario = scenario
    this.since = this.now()
    this.counter = 0
    return this.info()
  }

  clear() {
    this.scenario = null
    this.since = 0
    this.counter = 0
    return this.info()
  }

  get active() {
    return this.scenario !== null
  }

  info() {
    return {
      active: this.active,
      scenario: this.scenario,
      since: this.since,
    }
  }

  snapshot() {
    if (!this.active) return null
    const now = this.now()
    const tasks = []
    let runningCount = 0
    let attentionCount = 0
    let completion = null

    switch (this.scenario) {
      case 'running1':
        runningCount = 1
        tasks.push({ id: 'test-running-1', title: '任务 1', state: 'running', remainingMs: 0 })
        break
      case 'running2':
        runningCount = 2
        tasks.push({ id: 'test-running-1', title: '任务 1', state: 'running', remainingMs: 0 })
        tasks.push({ id: 'test-running-2', title: '任务 2', state: 'running', remainingMs: 0 })
        break
      case 'attention':
        runningCount = 1
        attentionCount = 1
        tasks.push({ id: 'test-attention-1', title: '待审批', state: 'attention', remainingMs: 0 })
        tasks.push({ id: 'test-running-2', title: '任务 2', state: 'running', remainingMs: 0 })
        break
      case 'completed':
        completion = { at: now, remainingMs: this.completionHoldMs }
        tasks.push({ id: 'test-completed-1', title: '已完成', state: 'completed', remainingMs: this.completionHoldMs })
        break
      case 'mixed':
        runningCount = 1
        attentionCount = 1
        completion = { at: now, remainingMs: this.completionHoldMs }
        tasks.push({ id: 'test-attention-1', title: '待审批', state: 'attention', remainingMs: 0 })
        tasks.push({ id: 'test-running-2', title: '任务 2', state: 'running', remainingMs: 0 })
        tasks.push({ id: 'test-completed-3', title: '已完成', state: 'completed', remainingMs: this.completionHoldMs })
        break
      case 'idle':
      default:
        break
    }

    this.counter += 1
    return {
      protocol: 1,
      seq: this.counter,
      generatedAt: now,
      runningCount,
      attentionCount,
      completion,
      tasks,
    }
  }
}
