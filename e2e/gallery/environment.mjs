// What server.mjs and player.mjs of the test suite expect in the environment; the tests get it from ../run.mjs.

import { MINECRAFT_VERSION, pluginJar } from '../lib/config.mjs'
import { helperPlugin, languageFiles, paper } from '../lib/downloads.mjs'
import { findJdk, requiredJava } from '../lib/java.mjs'
import { galleryPlugin } from './server.mjs'

export async function prepare () {
  const jdk = findJdk(requiredJava(MINECRAFT_VERSION))
  const jar = pluginJar()
  const server = await paper(MINECRAFT_VERSION, jdk)
  Object.assign(process.env, {
    E2E_RUNNER: String(process.pid),
    E2E_JAVA: jdk.java,
    E2E_PAPER_JAR: server.jar,
    E2E_PAPER_REPOSITORY: server.repository,
    E2E_PLUGIN_JAR: jar,
    E2E_HELPER_JAR: helperPlugin(jdk, server.repository),
    E2E_GALLERY_JAR: galleryPlugin(jdk, server.repository, jar),
    E2E_LANG_DIR: languageFiles(jdk, jar),
    E2E_CLIENT_VERSION: MINECRAFT_VERSION
  })
  return { jar }
}
