// A certificate for a database on this machine, and a trust store in which Java knows it:
// node e2e/lib/certificate.mjs <folder> <keytool>

import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, rmSync } from 'node:fs'
import { delimiter, join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

/** Of trust stores with nothing secret in them, the usual one. */
export const TRUST_STORE_PASSWORD = 'changeit'

/**
 * Creates cert.pem, key.pem and trust.p12 in `folder`, valid for 127.0.0.1 and for two days.
 *
 * @returns {{cert: string, key: string, trustStore: string} | null} null if there is no openssl on this machine
 */
export function createCertificate (folder, keytool = 'keytool') {
  const openssl = findOpenssl()
  if (!openssl) return null
  mkdirSync(folder, { recursive: true })
  const [cert, key, trustStore] = ['cert.pem', 'key.pem', 'trust.p12'].map(name => join(folder, name))
  execFileSync(openssl, ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '2', '-subj', '/CN=127.0.0.1',
    '-addext', 'subjectAltName=IP:127.0.0.1,DNS:localhost', '-keyout', key, '-out', cert], { stdio: 'pipe' })
  rmSync(trustStore, { force: true })
  execFileSync(keytool, ['-importcert', '-noprompt', '-alias', 'database', '-file', cert, '-keystore', trustStore,
    '-storetype', 'PKCS12', '-storepass', TRUST_STORE_PASSWORD], { stdio: 'pipe' })
  return { cert, key, trustStore }
}

function findOpenssl () {
  const name = process.platform === 'win32' ? 'openssl.exe' : 'openssl'
  // Git for Windows brings one that is only on the PATH of its own shell.
  return [...(process.env.PATH ?? '').split(delimiter), join(process.env.ProgramFiles ?? '', 'Git', 'usr', 'bin')]
    .map(folder => join(folder, name)).find(existsSync)
}

if (import.meta.url === pathToFileURL(resolve(process.argv[1] ?? '')).href) {
  const [, , folder, keytool] = process.argv
  if (!createCertificate(folder, keytool)) throw new Error('There is no openssl on this machine.')
}
