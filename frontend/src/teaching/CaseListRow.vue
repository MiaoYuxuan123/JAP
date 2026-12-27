<script setup>
import { computed } from 'vue'
import CaseTagList from './CaseTagList.vue'

const props = defineProps({
  material: { type: Object, required: true },
  index: { type: Number, required: true },
  teacher: Boolean
})
defineEmits(['open', 'practice'])

const tags = computed(() => [...new Set(props.material.tags || [])])
const snippet = computed(() => {
  const text = props.material.snippet?.replace(/\s+/g, ' ').trim() || ''
  const title = props.material.title?.replace(/\s+/g, ' ').trim()
  return title && text.startsWith(title) ? text.slice(title.length).trimStart() : text
})
</script>

<template>
  <article class="case-row case-list-row" @click="$emit('open', material)">
    <span class="case-index">{{ String(index).padStart(2, '0') }}</span>
    <span class="case-number" :title="material.caseNo">{{ material.caseNo || '—' }}</span>
    <div class="case-copy">
      <button type="button" :title="material.title" @click.stop="$emit('open', material)">{{ material.title }}</button>
      <span>{{ snippet }}</span>
    </div>
    <div class="case-tags">
      <CaseTagList :tags="tags" />
    </div>
    <div class="case-actions">
      <span v-if="!material.hasStandard">待标答案</span>
      <button v-if="!teacher && material.hasStandard" type="button" class="case-list-action is-primary" @click.stop="$emit('practice', material)">自选练习</button>
      <button v-if="!teacher" type="button" class="case-list-action" @click.stop="$emit('open', material)">查看案例</button>
      <button v-if="teacher" type="button" class="case-list-action is-primary teacher-view" @click.stop="$emit('open', material)">查看</button>
    </div>
  </article>
</template>

<style scoped>
.case-row { grid-template-columns: 3ch minmax(90px, 16%) minmax(0,1fr) minmax(120px,19%) auto; cursor: pointer; }
.case-index { font-variant-numeric:tabular-nums; text-align:right }
button:not(.case-list-action) { padding:0; font:inherit; color:inherit; background:transparent; border:0; cursor:pointer; min-height:32px }
.case-copy, .case-actions { display:flex; align-items:center; min-width:0; gap:6px }
.case-number,.case-copy > * { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
.case-copy button { text-align:left; font-size:15px; font-weight:600; color:#202124; flex-shrink:0; max-width:100% }
.case-actions { justify-content:flex-end; min-width:150px; white-space:nowrap;gap:8px }
.teacher-view { min-width: 112px; }
@container (max-width:760px) {
  .case-row { grid-template-columns:3ch minmax(0,1fr) auto; grid-template-rows:1fr 1fr; gap:0 8px; padding:4px 8px; height:78px }
  .case-index { grid-row:1 / 3 }
  .case-copy { grid-column:2 / 4; grid-row:1 }
  .case-number { grid-column:2; grid-row:2; max-width:42% }
  .case-tags { grid-column:2; grid-row:2; margin-left:45% }
  .case-actions { grid-column:3; grid-row:1 / 3; flex-direction:column;align-items:stretch;gap:3px;min-width:92px }
}
@container (max-width:460px) {
  .case-row { gap:0 4px; font-size:12px; grid-template-columns:2.5ch minmax(0,1fr) auto }
  .case-tags { margin-left:36% }
  .case-number { max-width:34% }
}
</style>
