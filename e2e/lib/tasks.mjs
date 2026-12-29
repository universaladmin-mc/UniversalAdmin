// Tasks of the schedule, planned through the menu like staff do.

import { ANY, t } from './texts.mjs'

/** What the kinds of tasks are called in the texts, and two times to run them. */
export const ANNOUNCEMENT = 'server.task.announcement'
export const RESTART = 'server.task.restart'
export const COMMANDS = 'schedule.commands'
export const EVERY_MINUTE = ['every', { amount: '1', unit: 'minutes' }]
export const AT_FOUR = ['daily', { times: '04:00' }]

/** Goes through the menu to the last form of a new task and sends it. */
export async function fillInTask (player, kind, answers, [when, plan]) {
  await player.open('/admin schedule', t('schedule.gui.title'))
  await player.menu.open(t('schedule.gui.new'), t('schedule.gui.new-title'))
  await player.menu.click(t(`${kind}.name`))
  ;(await player.asked(t('schedule.form.title.new', ANY))).submit(answers)
  await player.menu.shown(t('schedule.gui.when-title', answers.task_name))
  await player.menu.click(t(`schedule.gui.plan.${when}`))
  ;(await player.asked(t('schedule.form.title.when', answers.task_name))).submit(plan)
}

/** The same, and waits until the task is there. */
export async function planTask (player, kind, answers, when) {
  const since = player.now()
  await fillInTask(player, kind, answers, when)
  await player.sees(t('schedule.done.created', answers.task_name, ANY), { since })
}
