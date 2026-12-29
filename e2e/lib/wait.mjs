// Waiting for something to become true instead of sleeping: every helper and
// scenario goes through until(), so a slow CI machine only makes a run slower,
// never wrong.

const INTERVAL = 25

/** E2E_TIMEOUT_FACTOR=3 gives every wait three times as long (slow machines, a debugger). */
const FACTOR = Number(process.env.E2E_TIMEOUT_FACTOR ?? 1)

export const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

/**
 * Calls `probe` until it returns something truthy and returns that. An error it
 * throws counts as "not yet" and ends up in the message if time runs out.
 *
 * @param {() => any} probe may be async
 * @param {{timeout?: number, interval?: number, message?: string | (() => string)}} options `interval` for a probe that
 *        is work for the server
 */
export async function until (probe, { timeout = 10_000, interval = INTERVAL, message = 'the condition' } = {}) {
  const end = Date.now() + timeout * FACTOR
  let failure
  for (;;) {
    try {
      const value = await probe()
      if (value) return value
      failure = undefined
    } catch (error) {
      failure = error
    }
    if (Date.now() >= end) {
      const text = typeof message === 'function' ? message() : message
      throw new Error(`Waited ${timeout * FACTOR} ms for ${text}` + (failure ? `\n  last error: ${failure.message}` : ''))
    }
    await sleep(interval)
  }
}

/**
 * The opposite of until(): `probe` has to stay true for `duration`. Only for
 * "nothing happens" - if something else proves the same, wait for that.
 */
export async function stays (probe, { duration = 1_000, message = 'the condition' } = {}) {
  const end = Date.now() + duration
  while (Date.now() < end) {
    if (!await probe()) {
      throw new Error(`Expected to stay true for ${duration} ms: ${typeof message === 'function' ? message() : message}`)
    }
    await sleep(INTERVAL)
  }
}
