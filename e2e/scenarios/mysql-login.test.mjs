import { ANY, assert, onDatabase, t, until } from '../lib/harness.mjs'
import { TRUST_STORE_PASSWORD } from '../lib/certificate.mjs'
import { DatabaseServer } from '../lib/database.mjs'

const TRUST_STORE = process.env.E2E_DATABASE_TRUST_STORE
const NO_CERTIFICATE = !TRUST_STORE && 'needs a database with a certificate, see "A database" in e2e/README.md'
const [[oldLogin]] = await new DatabaseServer(process.env.E2E_DATABASE).query(
  "SELECT plugin_status FROM information_schema.plugins WHERE plugin_name = 'mysql_native_password'")
const NO_OLD_LOGIN = oldLogin !== 'ACTIVE' && 'needs a database with mysql_native_password switched on'
const trusting = TRUST_STORE ? [`-Djavax.net.ssl.trustStore=${TRUST_STORE}`, `-Djavax.net.ssl.trustStorePassword=${TRUST_STORE_PASSWORD}`] : []

// Written from docs/user/database.md, "Using MySQL or MariaDB" and "SSL". Each scenario is a start of its own, with a user
// nobody has logged in as: MySQL lets those in more easily who have been there since its own start.
onDatabase('mysql-login', { start: false }, ({ server, database, schema, scenario }) => {
  scenario('a user made as in the documentation logs in without SSL on the same machine', async () => {
    await login('e2e_plain', { ssl: false })
    await assertInUse('PlainGuest')
  })

  scenario('connections that are closed because nobody uses them are a hint in the log, and no outage', async () => {
    const log = server.log.length
    // The pool does not look at a connection that was in use a moment ago.
    const inUse = async () => (await database.query(
      `SELECT id FROM information_schema.processlist WHERE db = '${schema}' AND (command <> 'Sleep' OR time < 2)`)).flat()
    await until(async () => !(await inUse()).length, { interval: 500, message: 'nobody to use a connection' })
    await server.line.drop()
    await until(async () => {
      await (await server.join('IdleGuest')).quit()
      return server.log.slice(log).some(({ text }) => /Failed to validate connection .* shorter maxLifetime value/.test(text))
    }, { interval: 1_000, message: 'the hint that maxLifetime is too long' })
    assert.ok(!server.log.slice(log).some(({ text }) => text.includes('The database cannot be reached')), 'it was taken for an outage')
  })

  scenario('a user with the login from before MySQL 8 gets in as well', async () => {
    await login('e2e_old', { ssl: false, old: true })
    await assertInUse('OldLoginGuest')
  }, { skip: NO_OLD_LOGIN })

  scenario('with SSL a user as in the documentation logs in, and the connection is encrypted', async () => {
    server.flags = trusting
    // This user is refused by the database without encryption.
    await login('e2e_ssl', { ssl: true, only: 'REQUIRE SSL' })
    await assertInUse('SslGuest')
  }, { skip: NO_CERTIFICATE })

  scenario('a password that is wrong is a clear error in the log, and the server starts without the plugin', async () => {
    server.flags = []
    server.allowError(/Access denied for user|Error occurred while enabling UniversalAdmin|database/i)
    await login('e2e_wrong', { ssl: false, password: 'not the password' })
    assert.ok(server.log.some(({ text }) => text.includes('Access denied for user')), server.tail())
  })

  async function login (user, { ssl, old = false, only = '', password = 'a-real-password' }) {
    await server.stop()
    await database.createUser(user, 'a-real-password', schema, { old, only })
    const [[plugin]] = await database.query(`SELECT plugin FROM mysql.user WHERE user = '${user}'`)
    // Otherwise this would not test what it is for.
    if (await database.isMySql8()) assert.equal(plugin, old ? 'mysql_native_password' : 'caching_sha2_password')
    server.configure({ 'database.username': user, 'database.password': password, 'database.ssl': ssl })
    await server.start()
  }

  /** Something is written and read again, by the plugin and in the database. */
  async function assertInUse (name) {
    await (await server.join(name)).quit()
    await server.command(`ban ${name} written to MySQL`, t('moderation.result.ban', name, 'written to MySQL', ANY, ANY))
    assert.match((await server.tryJoin(name)).refused, /written to MySQL/)
    assert.deepEqual(await database.query(`SELECT reason FROM punishments WHERE target_last_known_name = '${name}'`, schema), [['written to MySQL']])
  }
})
