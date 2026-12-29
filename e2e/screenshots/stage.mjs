// A stage for one project: a server with everything the project needs and a real client on it.

import { join } from 'node:path'
import { RUN } from '../lib/config.mjs'
import { Client } from './client.mjs'
import { PROPERTIES, VIEWER, fill, populate, welcome } from './content.mjs'
import { prepare } from './environment.mjs'
import { StageServer } from './server.mjs'

/**
 * @param project a file of projects/, see README.md
 * @param {{launcher: string, paper?: string, jars?: string}} options as on the command line
 */
export async function open (project, options, log = console.log) {
  const { jdk, jar, files } = await prepare({ ...options, project })
  if (project.core !== false) log(`UniversalAdmin: ${jar}`)
  const server = new StageServer('screenshots', files.packets, { core: project.core, config: project.config, properties: { ...PROPERTIES, ...project.properties } })
  const stage = {
    server,
    client: null,
    async close () {
      await stage.client?.stop()
      await server.stop()
    }
  }
  try {
    await project.before?.(server)
    await server.start()
    if (project.history) {
      log('Some weeks of a small server ...')
      await fill(server)
      await server.start()
    }
    await project.setup?.(server)
    await populate(server)
    await project.populate?.(server)
    stage.client = new Client(jdk, files, join(RUN, 'screenshots-client'), {
      username: VIEWER, port: server.port, options: project.options, settings: project.clientSettings
    })
    await stage.client.start()
    await welcome(server)
    await stage.client.settled()
    await project.arrived?.(server, stage.client)
    return stage
  } catch (error) {
    await stage.close()
    throw error
  }
}
