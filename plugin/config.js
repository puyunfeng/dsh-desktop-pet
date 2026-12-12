import { homedir } from 'node:os'
import { isAbsolute, join, resolve } from 'node:path'

export const DEFAULT_PORT = 47821
export const DEFAULT_COMPLETION_HOLD_MS = 10_000
export const PROTOCOL_VERSION = 1

/** Expand a leading `~` and return an absolute path. */
export function expandPath(value) {
  if (typeof value !== 'string' || value.length === 0) return value
  if (value === '~') return homedir()
  if (value.startsWith('~/')) return join(homedir(), value.slice(2))
  return isAbsolute(value) ? value : resolve(value)
}

export function dshHome(env = process.env) {
  const configured = typeof env.DSH_HOME === 'string' ? env.DSH_HOME.trim() : ''
  return configured.length > 0 ? expandPath(configured) : join(homedir(), '.dsh')
}

export function defaultBridgeFile(env = process.env) {
  const override = typeof env.DSH_WAKELAMP_BRIDGE_FILE === 'string'
    ? env.DSH_WAKELAMP_BRIDGE_FILE.trim()
    : ''
  if (override.length > 0) return expandPath(override)
  return join(dshHome(env), 'dsh-wakelamp', 'bridge.json')
}

export function defaultManagedRoot(env = process.env) {
  return join(dshHome(env), 'dsh-wakelamp', 'app')
}

export function defaultLocalRoot(env = process.env) {
  return join(dshHome(env), 'dsh-wakelamp', 'dist')
}

export function platformKey(platform = process.platform, arch = process.arch) {
  if (platform === 'darwin') return `macos-${arch === 'x64' ? 'x64' : 'arm64'}`
  if (platform === 'win32') return `windows-${arch === 'x64' ? 'x64' : arch}`
  return `${platform}-${arch}`
}

function integer(value, fallback, min, max) {
  if (!Number.isInteger(value) || value < min || value > max) return fallback
  return value
}

function boolean(value, fallback) {
  return typeof value === 'boolean' ? value : fallback
}

function nonEmptyString(value, fallback = '') {
  return typeof value === 'string' && value.trim().length > 0 ? value.trim() : fallback
}

/**
 * Validate and normalize the Cordis row config. Unknown keys are ignored so a
 * newer patch layer can add fields without breaking an older plugin build.
 */
export function normalizeConfig(raw = {}, env = process.env) {
  raw = raw ?? {}
  const launch = raw && typeof raw.launch === 'object' && raw.launch !== null ? raw.launch : {}
  const install = raw && typeof raw.install === 'object' && raw.install !== null ? raw.install : {}
  const source = install.source === 'remote' ? 'remote' : 'local'
  const manifestUrl = nonEmptyString(install.manifestUrl)
  const allowInsecureLocalhost = boolean(install.allowInsecureLocalhost, false)
  const executable = nonEmptyString(install.executable)
  const configuredBridgeFile = nonEmptyString(raw.bridgeFile)
  const configuredManagedRoot = nonEmptyString(install.managedRoot)
  const configuredLocalRoot = nonEmptyString(install.localRoot)

  return {
    port: integer(raw.port, DEFAULT_PORT, 0, 65_535),
    completionHoldMs: integer(raw.completionHoldMs, DEFAULT_COMPLETION_HOLD_MS, 0, 86_400_000),
    bridgeFile: configuredBridgeFile ? expandPath(configuredBridgeFile) : defaultBridgeFile(env),
    platformKey: platformKey(),
    launch: {
      onLoad: boolean(launch.onLoad, true),
      relaunchOnNextAttention: boolean(launch.relaunchOnNextAttention, true),
      cooldownMs: integer(launch.cooldownMs, 60_000, 0, 3_600_000),
      maxAttemptsPerHour: integer(launch.maxAttemptsPerHour, 10, 1, 1000),
    },
    install: {
      source,
      manifestUrl,
      localRoot: configuredLocalRoot ? expandPath(configuredLocalRoot) : defaultLocalRoot(env),
      managedRoot: configuredManagedRoot ? expandPath(configuredManagedRoot) : defaultManagedRoot(env),
      executable: executable ? expandPath(executable) : '',
      allowInsecureLocalhost,
    },
  }
}
