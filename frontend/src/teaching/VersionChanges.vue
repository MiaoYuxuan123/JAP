<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { reportContext } from './reportNavigation'
import client from '../api/client'
import { buildSmartDiagnostics } from './diagnosticEngine'

const route = useRoute()
const props = defineProps({
  previous: { type: Object, required: true },
  current: { type: Object, required: true },
  issues: { type: Array, required: true },
  endpointPrefix: { type: String, default: '/teaching/submissions/' },
  routePrefix: { type: String, default: '/learning/submissions/' },
  compact: { type: Boolean, default: false }
})
const emit = defineEmits(['locate'])
const before = ref(null)
const failed = ref(false)
const filter = ref('')
async function load() {
  failed.value = false
  before.value = null
  filter.value = ''
  const id = props.previous.id
  try {
    const result = await client.get(props.endpointPrefix + id)
    if (id !== props.previous.id) return
    if (result.body !== props.current.body || (props.current.assignmentCaseId != null && result.assignmentCaseId !== props.current.assignmentCaseId)) throw Error()
    before.value = result
  } catch {
    if (id === props.previous.id) failed.value = true
  }
}
watch(() => props.previous.id, load, { immediate: true })

// 作答编号会随插入、删除变化。额外片段和关系按原文位置及成员结构匹配。
function signature(item, answer) {
  if (item.category === 'boundary' || item.category === 'missed') return 'span:' + item.targetPropId
  if (item.sourceKind !== 'answer') return item.diagnosticKey
  const cache = new Map()
  function key(id) {
    if (cache.has(id)) return cache.get(id)
    const p = answer.propositions?.find(p => p.propId === id)
    if (p) return p.startPos + ':' + p.endPos
    const rel = answer.relations?.find(r => r.relId === id)
    if (!rel) return id
    cache.set(id, id)
    const members = (rel.members || []).map(key)
    if (['I', 'J'].includes(rel.type)) members.sort()
    const result = rel.type + '(' + members.join(',') + ')'
    cache.set(id, result)
    return result
  }
  return 'extra:' + key(item.relId || item.targetPropId)
}

const groups = computed(() => {
  const prior = before.value
  if (!prior) return []
  const old = buildSmartDiagnostics({ ...prior, issues: prior.report?.issues || [] })
  const remaining = old.map(item => ({ item, key: signature(item, prior.answer) }))
  const added = [], kept = []
  for (const item of props.issues) {
    const key = signature(item, props.current.answer)
    const index = remaining.findIndex(row => row.key === key)
    if (index < 0) added.push({ item })
    else kept.push({ item, previous: remaining.splice(index, 1)[0].item })
  }
  return [
    { label: '已消除', rows: remaining, old: true },
    { label: '仍存在', rows: kept },
    { label: '新增', rows: added }
  ]
})
const selected = computed(() => groups.value.find(g => g.label === filter.value))
</script>

<template>
  <section class="changes" :class="{ 'is-compact': compact }" aria-label="前后版本错漏对比">
    <div class="summary">
      <strong>错漏变化 · V{{ previous.version }} → V{{ current.version }}</strong>
      <span v-if="failed" role="alert">上版答卷加载失败 <el-button link type="primary" @click="load">重试</el-button></span>
      <span v-else-if="!before" role="status">正在对比…</span>
      <button v-for="group in groups" :key="group.label" type="button" :disabled="!group.rows.length"
        :aria-expanded="selected === group" @click="filter = selected === group ? '' : group.label">
        {{ group.label }} {{ group.rows.length }} 项
      </button>
    </div>
    <div v-if="selected" class="rows">
      <div v-for="row in selected.rows" :key="row.item.uid" class="row">
        <span><b>{{ row.item.categoryLabel }}</b> · {{ row.previous ? row.previous.shortBadge + ' → ' : '' }}{{ row.item.shortBadge }} · {{ row.item.preview }}</span>
        <RouterLink v-if="selected.old" :to="{ path: routePrefix + previous.id, query: { ...reportContext(route.query), issueKey: row.item.rawKeys[0] } }">查看上版</RouterLink>
        <button v-else type="button" @click="emit('locate', row.item)">查看本版</button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.changes { background: white; border: 1px solid #dce3ec; border-radius: 14px; padding: 12px 16px; color: #334155; font-size: 14px; }
.changes.is-compact { background: transparent; border: 0; border-radius: 0; padding: 2px; font-size: 13px; }
.changes.is-compact .summary { gap: 8px; }
.changes.is-compact .summary strong { flex-basis: 100%; margin-right: 0; font-size: 13.5px; color: #202124; }
.summary, .row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.summary strong { margin-right: auto; }
button, a { color: #1558bd; cursor: pointer; border: none; border-radius: var(--g-radius-control); background: #edf4ff; font: inherit; padding: 5px 11px; text-decoration: none; }
button[aria-expanded=true] { background: #1558bd; color: white; }
button:disabled { color: #526174; background: #f5f6f8; cursor: default; }
.rows { max-height: 32vh; overflow: auto; margin-top: 10px; }
.row { padding: 10px 0; border-top: 1px solid #edf0f4; }
.row span { flex: 1 1 200px; overflow-wrap: anywhere; line-height: 1.6; }
</style>
