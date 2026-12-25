import { computed, shallowRef, toValue } from 'vue'
import { applyAnnotationEdit } from '../utils/annotationEdits'

export function useAnnotationEditor({ initial, permissions, guide }) {
  const state = shallowRef()
  const past = shallowRef([])
  const future = shallowRef([])

  function reset(value) {
    const propositions = value?.propositions || []
    state.value = {
      propositions, relations: value?.relations || [], graphLayout: value?.graphLayout || null,
      selectedId: '', manualOrder: propositions.some((p,i) => i && p.startPos < propositions[i - 1].startPos)
    }
    past.value = []
    future.value = []
  }
  reset(toValue(initial))

  function dispatch(command) {
    const config = toValue(guide)
    if (command.kind === 'relation' && config?.relationTypes?.length &&
        !config.relationTypes.some(t => (t.shortName || t.code) === command.type)) throw new Error('请选择本任务的关系类型')
    const next = applyAnnotationEdit(state.value, command, toValue(permissions))
    past.value = [...past.value.slice(-99), state.value]
    future.value = []
    state.value = next
  }

  function restore(from, to) {
    if (!from.value.length || toValue(permissions)?.readonly) return
    to.value = [...to.value, state.value]
    state.value = from.value.at(-1)
    from.value = from.value.slice(0, -1)
  }

  return {
    state, dispatch, reset,
    canUndo: computed(() => past.value.length > 0),
    canRedo: computed(() => future.value.length > 0),
    undo: () => restore(past, future),
    redo: () => restore(future, past)
  }
}
