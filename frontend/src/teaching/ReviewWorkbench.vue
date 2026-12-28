<script setup>
import { computed } from 'vue'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'

const props = defineProps({ item: { type: Object, required: true }, answered: Boolean })
defineEmits(['capture'])
const target = computed(() => props.item.miniGraph?.studentRel?.relId || props.item.stuProp?.propId ||
  props.item.miniGraph?.members?.find(m => props.item.latestAnswer?.propositions?.some(p => p.propId === m.propId))?.propId || '')

const context = computed(() => {
  const original = props.item.body || ''
  const answer = props.item.latestAnswer
  const breaks = /\\r\\n|\\n|\\r|\r\n|\r/g
  const body = original.replace(breaks, '\n')
  if (!answer) return { body, answer }

  const offset = position => original.slice(0, position).replace(breaks, '\n').length
  const propositions = (answer.propositions || []).map(prop => {
    if (!Number.isInteger(prop.startPos) || !Number.isInteger(prop.endPos)) return prop
    let startPos = offset(prop.startPos)
    let endPos = offset(prop.endPos)
    const text = String(prop.text || '').replace(breaks, '\n').trim()

    // Older snapshots can store offsets against a different newline encoding.
    if (text && body.slice(startPos, endPos) !== text) {
      const first = body.indexOf(text)
      if (body.startsWith(text, prop.startPos)) {
        startPos = prop.startPos
        endPos = startPos + text.length
      } else if (first >= 0 && body.indexOf(text, first + 1) < 0) {
        startPos = first
        endPos = first + text.length
      }
    }
    return { ...prop, startPos, endPos, text: body.slice(startPos, endPos) }
  })
  return { body, answer: { ...answer, propositions } }
})
</script>

<template>
  <div class="mistake-workspace">
    <div v-if="item.body && item.latestAnswer" class="review-context">
      <AnnotationWorkbench readonly inline-settings :model-value="context.answer" :body="context.body"
        :guide="item.guideConfig" :initial-selection="target" :segmentation="item.mode === 'SEGMENTATION'"
        :allow-capture="!answered && item.drill?.type === 'segment'"
        @capture="$emit('capture', $event)" />
    </div>
    <slot />
  </div>
</template>

<style scoped>
.review-context { display:flex; flex-direction:column; height:clamp(440px,60vh,740px); margin-bottom:12px; }
.mistake-workspace { min-width:0; }
</style>
