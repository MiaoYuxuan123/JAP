<script setup>
import { computed, ref, watch } from 'vue'
import client from '../api/client'
import { usesDecodedReviewOffsets } from './reviewOffsets'
import { reviewDisplay } from './reviewNumbering'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'

const props = defineProps({ item: { type: Object, required: true }, answered: Boolean })
defineEmits(['capture'])
const report = ref(null)
const loading = ref(false)
const missing = computed(() => !context.value.body || !context.value.answer)
const answerSnapshot = computed(() => props.item.latestAnswer ?? report.value?.answer)
async function loadContext(item, _, onCleanup) {
  report.value = null
  loading.value = false
  if (item.body && item.latestAnswer || !item.latestSubmissionId) return
  let active = true
  onCleanup(() => { active = false })
  loading.value = true
  const endpoint = !item.practice ? 'submissions'
    : item.practice.origin === 'MATERIAL' ? 'practice/attempts' : 'practice/training-attempts'
  try {
    const data = await client.get(`/teaching/${endpoint}/${item.latestSubmissionId}`, { _silentError: true })
    if (active) report.value = data
  } catch {
    // Keep the question usable when the report is unavailable.
  } finally {
    if (active) loading.value = false
  }
}
const standard = computed(() => props.item.standardPropositions || report.value?.standard?.propositions)
const standardRelations = computed(() => props.item.standardRelations || report.value?.standard?.relations)
const display = computed(() => reviewDisplay(props.item, answerSnapshot.value, standard.value, props.answered, standardRelations.value))

const context = computed(() => {
  const original = props.item.body || report.value?.body || ''
  const answer = display.value.answer
  const breaks = /\\r\\n|\\n|\\r|\r\n|\r/g
  const body = original.replace(breaks, '\n')
  if (!answer) return { body, answer }

  const decodedOffsets = usesDecodedReviewOffsets(original, body,
    standard.value, answer.propositions)
  const offset = position => original.slice(0, position).replace(breaks, '\n').length
  const propositions = (answer.propositions || []).map(prop => {
    if (!Number.isInteger(prop.startPos) || !Number.isInteger(prop.endPos)) return prop
    if (decodedOffsets) {
      return { ...prop, text: body.slice(prop.startPos, prop.endPos) }
    }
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
watch(() => props.item, loadContext, { immediate: true })
</script>

<template>
  <div class="mistake-workspace">
    <div v-if="!missing" class="review-context">
      <AnnotationWorkbench readonly :model-value="context.answer" :body="context.body"
        :guide="item.guideConfig || report?.guideConfig" :initial-selection="display.target" :segmentation="item.mode === 'SEGMENTATION'"
        :allow-capture="!answered && item.drill?.type === 'segment'"
        @capture="$emit('capture', $event)" />
    </div>
    <p v-else-if="loading" class="muted" role="status">正在加载原答卷工作台…</p>
    <p v-else class="muted" role="status">这道错题缺少可读取的原文或作答记录，可继续完成下方复习题。</p>
    <slot :headline="display.headline" :miniGraph="display.miniGraph" :advice="display.advice" :explanation="display.explanation" :preview="display.preview" />
  </div>
</template>

<style scoped>
.review-context { display:flex; flex-direction:column; height:clamp(440px,60vh,740px); margin-bottom:12px; }
.mistake-workspace { min-width:0; }
</style>
