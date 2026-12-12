export declare const name: string
export declare const inject: string[]

export interface DesktopPetConfig {
  port?: number
  completionHoldMs?: number
  bridgeFile?: string
  launch?: {
    onLoad?: boolean
    relaunchOnNextAttention?: boolean
    cooldownMs?: number
    maxAttemptsPerHour?: number
  }
  install?: {
    source?: 'local' | 'remote'
    localRoot?: string
    manifestUrl?: string
    managedRoot?: string
    executable?: string
    allowInsecureLocalhost?: boolean
  }
}

export declare function apply(ctx: {
  logger?: (name: string) => unknown
  effect?: (fn: () => () => void, label?: string) => void
  on?: (name: string, listener: (...args: unknown[]) => unknown, options?: unknown) => unknown
  agents?: { list(): unknown[] }
  sessions?: { list(): unknown[] }
}, config?: DesktopPetConfig): void

export declare class StateProjection {
  constructor(options?: Record<string, unknown>)
  snapshot(): {
    protocol: number
    seq: number
    generatedAt: number
    runningCount: number
    attentionCount: number
    completion: { at: number; remainingMs: number } | null
  }
}

export declare class BridgeServer {
  constructor(options: Record<string, unknown>)
  start(): Promise<number>
  stop(): Promise<void>
  hasConnectedClient(): boolean
}

export declare class Installer {
  constructor(options: Record<string, unknown>)
  ensureInstalled(): Promise<{ version: string; entryPath: string }>
  health(): Record<string, unknown>
}

export declare class DesktopManager {
  constructor(options: Record<string, unknown>)
  ensureRunning(reason?: string): Promise<void>
  health(): Record<string, unknown>
}
