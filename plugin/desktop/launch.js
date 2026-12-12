import { spawn } from 'node:child_process'

/** Build a detached launch command. Exported for tests and for platform overrides. */
export function launchCommand(entryPath, platform = process.platform) {
  if (platform === 'darwin') {
    return {
      command: 'open',
      args: ['-a', entryPath],
      options: { detached: true, stdio: 'ignore' },
    }
  }
  return {
    command: entryPath,
    args: [],
    options: {
      detached: true,
      stdio: 'ignore',
      windowsHide: false,
    },
  }
}

export async function launchDesktop(entryPath, { platform = process.platform, logger = console } = {}) {
  const spec = launchCommand(entryPath, platform)
  const child = spawn(spec.command, spec.args, spec.options)
  child.once('error', error => {
    logger.warn?.(`Failed to launch the desktop pet at ${entryPath}`, error)
  })
  child.unref()
  return child.pid
}
