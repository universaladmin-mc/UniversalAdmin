// Pictures of a page with the Chrome, Chromium or Edge that is already on this computer, through its debugging port.

import { spawn } from 'node:child_process'
import { existsSync, mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { homedir, tmpdir } from 'node:os'
import { join } from 'node:path'
import { until } from '../lib/wait.mjs'

const PROGRAMS = {
  win32: ['PROGRAMFILES', 'PROGRAMFILES(X86)', 'LOCALAPPDATA'].filter(name => process.env[name]).flatMap(name =>
    ['Google/Chrome/Application/chrome.exe', 'Microsoft/Edge/Application/msedge.exe', 'Chromium/Application/chrome.exe'].map(path => join(process.env[name], path))),
  darwin: ['Google Chrome', 'Chromium', 'Microsoft Edge'].flatMap(name => ['/Applications', join(homedir(), 'Applications')].map(folder => `${folder}/${name}.app/Contents/MacOS/${name}`)),
  linux: ['google-chrome', 'google-chrome-stable', 'chromium', 'chromium-browser', 'microsoft-edge'].flatMap(name => ['/usr/bin', '/usr/local/bin', '/snap/bin'].map(folder => join(folder, name)))
}

export class Browser {
  /** @returns {Promise<Browser | null>} null if there is no browser */
  static async start () {
    const program = [process.env.CHROME_PATH, ...(PROGRAMS[process.platform] ?? PROGRAMS.linux)].find(path => path && existsSync(path))
    if (!program) return null
    const browser = new Browser()
    // A profile of its own: the browser somebody uses is not touched.
    browser.profile = mkdtempSync(join(tmpdir(), 'menu-gallery-'))
    browser.process = spawn(program, ['--headless=new', '--remote-debugging-port=0', `--user-data-dir=${browser.profile}`, '--no-first-run', '--no-default-browser-check',
      '--disable-extensions', '--disable-background-networking', '--disable-gpu', '--hide-scrollbars', 'about:blank'], { stdio: 'ignore', windowsHide: true })
    const file = join(browser.profile, 'DevToolsActivePort')
    const port = await until(() => existsSync(file) && readFileSync(file, 'utf8').split('\n')[0], { timeout: 30_000, message: 'the browser to start' })
    const target = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find(({ type }) => type === 'page')
    await browser.#connect(target.webSocketDebuggerUrl)
    return browser
  }

  #connect (url) {
    this.asked = 0
    this.waiting = new Map()
    this.events = []
    this.socket = new WebSocket(url)
    this.socket.onmessage = ({ data }) => {
      const { id, result, error, method } = JSON.parse(data)
      if (method) this.events.push(method)
      const promise = this.waiting.get(id)
      this.waiting.delete(id)
      if (error) promise?.reject(new Error(error.message))
      else promise?.resolve(result)
    }
    return new Promise((resolve, reject) => {
      this.socket.onopen = resolve
      this.socket.onerror = () => reject(new Error('The browser cannot be reached.'))
    })
  }

  #send (method, params = {}) {
    return new Promise((resolve, reject) => {
      this.waiting.set(++this.asked, { resolve, reject })
      this.socket.send(JSON.stringify({ id: this.asked, method, params }))
    })
  }

  async open (url, width) {
    await this.#send('Page.enable')
    await this.#send('Emulation.setDeviceMetricsOverride', { width, height: 1000, deviceScaleFactor: 1, mobile: false })
    await this.#send('Page.navigate', { url })
    await until(() => this.events.includes('Page.loadEventFired'), { timeout: 30_000, message: `the browser to load ${url}` })
  }

  async evaluate (expression) {
    const { result, exceptionDetails } = await this.#send('Runtime.evaluate', { expression, returnByValue: true })
    if (exceptionDetails) throw new Error(exceptionDetails.exception?.description ?? exceptionDetails.text)
    return result.value
  }

  /** @returns {Promise<Buffer>} a PNG of this part of the page */
  async screenshot (area) {
    const { data } = await this.#send('Page.captureScreenshot', { format: 'png', clip: { ...area, scale: 1 }, captureBeyondViewport: true })
    return Buffer.from(data, 'base64')
  }

  async close () {
    const ended = new Promise(resolve => this.process.once('exit', resolve))
    // Asked to, it ends its helpers as well; they would keep files of the profile open.
    this.#send('Browser.close').catch(() => {})
    const timer = setTimeout(() => this.process.kill(), 10_000)
    await ended
    clearTimeout(timer)
    // A helper may need a moment longer. A folder left in the temporary ones is no reason to fail.
    await until(() => {
      rmSync(this.profile, { recursive: true, force: true })
      return true
    }, { timeout: 15_000, message: 'the browser to let go of its profile' }).catch(error => console.log(error.message))
  }
}
