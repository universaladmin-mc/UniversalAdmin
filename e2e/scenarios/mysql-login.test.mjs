import { ANY, assert, onDatabase, t } from '../lib/harness.mjs'
import { TRUST_STORE_PASSWORD } from '../lib/certificate.mjs'

const TRUST_STORE = process.env.E2E_DATABASE_TRUST_STORE
const NO_CERTIFICATE = !TRUST_STORE && 'needs a database with a certificate, see "A database" in e2e/README.md'
const trusting = TRUST_STORE ? [`-Djavax.net.ssl.trustStore=${TRUST_STORE}`, `-Djavax.net.ssl.trustStorePassword=${TRUST_STORE_PASSWORD}`] : []

// Written from docs/user/database.md, "Using MySQL or MariaDB" and "SSL". Each scenario is a start of its own, with a user
// nobody has logged in as: MySQL lets those in more easily who have been there since its own start.
onDatabase('mysql-login', { start: false }, ({ server, database, schema, scenario }) => {
  scenario('a user made as in the documentation logs in without SSL on the same machine', async () => {
    await login('e2e_plain', { ssl: false })
    await assertInUse('PlainGuest')
  })

  scenario('with SSL the same kind of user logs in, and the connection is encrypted', async () => {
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

  async function login (user, { ssl, only = '', password = 'a-real-password' }) {
    await server.stop()
    await database.query(`DROP USER IF EXISTS '${user}'@'%'; CREATE USER '${user}'@'%' IDENTIFIED BY 'a-real-password' ${only};
      GRANT ALL PRIVILEGES ON ${schema}.* TO '${user}'@'%'; FLUSH PRIVILEGES`)
    const [[plugin, version]] = await database.query(`SELECT plugin, version() FROM mysql.user WHERE user = '${user}'`)
    // Otherwise this would not test what it is for.
    if (!/mariadb/i.test(version)) assert.equal(plugin, 'caching_sha2_password')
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
