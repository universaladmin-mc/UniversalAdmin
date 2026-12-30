// Sites the server believes it reaches on the internet: server.flags = sites.flags once they run.

import { execFileSync } from 'node:child_process'
import { mkdirSync, readFileSync, rmSync } from 'node:fs'
import { createServer as createProxy } from 'node:http'
import { createServer } from 'node:https'
import { dirname, join } from 'node:path'
import { RUN } from './config.mjs'

const PASSWORD = 'changeit'

/**
 * The server reaches them like the real ones, by name and with HTTPS: this is the server's proxy and answers in their
 * place, with a certificate only this server trusts. Everything else stays unreachable, as on every test server.
 */
export class Sites {
  /**
   * @param {string} name its folder is .server/run/sites-<name>, next to those of the servers
   * @param {Record<string, (request, response) => void>} hosts who answers for which one, e.g. {'github.com': ...}
   */
  constructor (name, hosts) {
    this.hosts = hosts
    this.folder = join(RUN, `sites-${name}`)
    /** Every host the server wanted to connect to, whether it is one of these or not. */
    this.wanted = []
    rmSync(this.folder, { recursive: true, force: true })
    mkdirSync(this.folder, { recursive: true })
    this.keystore = join(this.folder, 'sites.p12')
  }

  async start () {
    const names = Object.keys(this.hosts)
    execFileSync(join(dirname(process.env.E2E_JAVA), 'keytool'), ['-genkeypair', '-alias', 'sites', '-keyalg', 'RSA',
      '-dname', 'CN=Sites of the end-to-end tests', '-ext', `san=${names.map(host => `dns:${host}`).join(',')}`, '-validity', '2',
      '-keystore', this.keystore, '-storetype', 'PKCS12', '-storepass', PASSWORD], { stdio: 'pipe' })
    this.site = createServer({ pfx: readFileSync(this.keystore), passphrase: PASSWORD }, (request, response) => {
      Promise.resolve(this.hosts[request.headers.host.split(':')[0]](request, response)).catch(error => {
        console.error(error)
        response.destroy()
      })
    })
    this.proxy = createProxy()
    this.proxy.on('connect', (request, socket) => {
      socket.on('error', () => {})
      const [host, port] = request.url.split(':')
      this.wanted.push(host)
      if (!this.hosts[host] || port !== '443') {
        socket.end('HTTP/1.1 403 Forbidden\r\n\r\n')
        return
      }
      socket.write('HTTP/1.1 200 OK\r\n\r\n')
      this.site.emit('connection', socket)
    })
    await new Promise((resolve, reject) => this.proxy.once('error', reject).listen(0, '127.0.0.1', resolve))
    this.port = this.proxy.address().port
  }

  /** So that neither the process nor a connection stays. */
  stop () {
    this.site?.closeAllConnections()
    this.proxy?.close()
    this.proxy?.closeAllConnections()
  }

  /** What the server's JVM needs to find these instead of the real ones. */
  get flags () {
    return [`-Dhttps.proxyPort=${this.port}`, `-Djavax.net.ssl.trustStore=${this.keystore}`, `-Djavax.net.ssl.trustStorePassword=${PASSWORD}`]
  }
}
