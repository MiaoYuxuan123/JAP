import { reactive, watch, toValue } from 'vue'

const defaults = { left: 290, graph: 360, proposition: 320, centerSplit: 56, font: '黑体', size: 17, list: true, relations: true, source: true, builder: true, showGraph: true }

export function useWorkbenchLayout(userId) {
  const settings = reactive({ ...defaults })
  const key = () => 'jap:workbench:' + (toValue(userId) || 'guest')
  function reset() { Object.assign(settings, defaults) }
  watch(key, () => {
    let saved = {}
    try { saved = JSON.parse(localStorage.getItem(key())) || {} } catch { /* Storage disabled */ }
    reset()
    for (const [name, value] of Object.entries(defaults)) {
      if (typeof saved[name] === typeof value) settings[name] = saved[name]
    }
    if (saved.relations === undefined) settings.relations = settings.list
  }, { immediate: true })
  watch(settings, () => {
    try { localStorage.setItem(key(), JSON.stringify(settings)) } catch { /* Session only */ }
  })
  return { settings, reset }
}
