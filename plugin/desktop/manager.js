import { launchDesktop } from './launch.js'

const ONE_HOUR_MS = 60 * 60 * 1000

/**
 * Owns the install/launch lifecycle. It never kills the desktop app and never
 * blocks the Host: failures are logged, surfaced through health, and retried
 * under a cooldown. A user-requested quit suppresses launches until the next
 * attention episode.
 */
export class DesktopManager {
  constructor({
    config,
    installer,
    platform = process.platform,
    hasClient = () => false,
    launch = launchDesktop,
    logger = console,
    now = Date.now,
  }) {
    this.config = config
    this.installer = installer
    this.platform = platform
    this.hasClient = hasClient
    this.launch = launch
    this.logger = logger
    this.now = now
    this.disposed = false
    this.userClosed = false
    this.lastLaunchAt = 0
    this.attempts = []
    this.lastError = undefined
    this.task = undefined
  }

  ensureRunning(reason = 'startup') {
    if (this.disposed) return Promise.resolve()
    if (this.task !== undefined) return this.task
    if (this.safeHasClient()) {
      this.userClosed = false
      return Promise.resolve()
    }
    if (reason === 'startup' && !this.config.launch.onLoad) return Promise.resolve()
    if (reason === 'attention' && !this.config.launch.relaunchOnNextAttention) return Promise.resolve()
    if (this.userClosed && reason !== 'attention') return Promise.resolve()
    // Startup is idempotent: without a live client we cannot tell whether the
    // app is still booting, so do not spawn a second instance for the same
    // plugin lifetime. A later attention episode owns the retry.
    if (reason === 'startup' && this.lastLaunchAt !== 0) return Promise.resolve()

    const now = this.now()
    this.attempts = this.attempts.filter(at => now - at < ONE_HOUR_MS)
    if (this.attempts.length >= this.config.launch.maxAttemptsPerHour) {
      this.logger.warn?.(
        `DSH desktop pet launch suppressed: ${this.attempts.length} attempts in the last hour`,
      )
      return Promise.resolve()
    }
    const cooldownBypass = reason === 'attention' && this.userClosed
    if (!cooldownBypass && this.lastLaunchAt !== 0 && now - this.lastLaunchAt < this.config.launch.cooldownMs) {
      return Promise.resolve()
    }

    this.task = this.run(reason).finally(() => { this.task = undefined })
    return this.task
  }

  async run(reason) {
    try {
      const installed = await this.installer.ensureInstalled()
      if (this.disposed) return
      await this.launch(installed.entryPath, { platform: this.platform, logger: this.logger })
      this.lastLaunchAt = this.now()
      this.attempts.push(this.lastLaunchAt)
      this.userClosed = false
      this.lastError = undefined
      this.logger.info?.(`DSH desktop pet launched (${reason}) from ${installed.entryPath}`)
    } catch (error) {
      this.lastError = error instanceof Error ? error.message : String(error)
      this.logger.warn?.(`Failed to start the DSH desktop pet (${reason})`, error)
    }
  }

  onClientConnected() {
    this.userClosed = false
    this.lastError = undefined
  }

  onClientGoodbye() {
    this.userClosed = true
  }

  onAttentionChange(previous, next) {
    if (previous === 0 && next > 0) {
      void this.ensureRunning('attention')
    }
  }

  health() {
    const now = this.now()
    return {
      install: this.installer.health(),
      launch: {
        userClosed: this.userClosed,
        lastLaunchAt: this.lastLaunchAt,
        attemptsLastHour: this.attempts.filter(at => now - at < ONE_HOUR_MS).length,
        lastError: this.lastError,
      },
    }
  }

  safeHasClient() {
    try {
      return this.hasClient() === true
    } catch {
      return false
    }
  }

  dispose() {
    this.disposed = true
    this.installer.dispose?.()
  }
}
