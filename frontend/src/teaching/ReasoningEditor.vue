<script setup>
import { computed, ref } from 'vue'
import { tagLabels, relationLabels } from './shared'
import { ElMessage } from 'element-plus'
const props = defineProps({ modelValue: { type: Object, required: true }, body: { type: String, default: '' }, mode: { type: String, default: 'FULL_GRAPH' }, readonly: Boolean, columns: Boolean })
const emit = defineEmits(['update:modelValue'])
const root = ref(null), selection = ref(null), selectionError = ref(''), dragging = ref(null)
const propositions = computed(() => props.modelValue.propositions || []), relations = computed(() => props.modelValue.relations || [])
const full = computed(() => props.mode === 'FULL_GRAPH'), segment = computed(() => full.value || props.mode === 'SEGMENTATION')
function update(fn) { const copy = structuredClone(JSON.parse(JSON.stringify(props.modelValue))); fn(copy); emit('update:modelValue', copy) }
function capture() {
  if (props.readonly || !segment.value) return
  const s = window.getSelection(); if (!s?.rangeCount || !root.value?.contains(s.anchorNode) || !root.value?.contains(s.focusNode)) return
  const r = s.getRangeAt(0), prefix = document.createRange(); prefix.selectNodeContents(root.value); prefix.setEnd(r.startContainer, r.startOffset)
  const raw = r.toString(), text = raw.trim(); if (!text) return
  const start = prefix.toString().length + raw.indexOf(text); selection.value = { startPos: start, endPos: start + text.length, text }; selectionError.value = ''
}
function nextId(list, field, prefix) { let i = 1; while (list.some(p => p[field] === `${prefix}${i}`)) i++; return `${prefix}${i}` }
function addSegment() {
  if (!selection.value) return
  if (propositions.value.some(p => p.startPos === selection.value.startPos && p.endPos === selection.value.endPos)) { selectionError.value = '该片段已经添加'; return }
  update(a => { a.propositions ||= []; a.propositions.push({ ...selection.value, propId: nextId(a.propositions, 'propId', 'P'), tag: '' }); a.propositions.sort((x, y) => x.startPos - y.startPos) })
  selection.value = null; window.getSelection()?.removeAllRanges()
}
function removeProp(id) { update(a => { a.propositions = a.propositions.filter(p => p.propId !== id); a.relations = (a.relations || []).filter(r => !r.members?.includes(id)) }) }
function changeProp(id, tag) { update(a => a.propositions.find(p => p.propId === id).tag = tag) }
function addRelation() { update(a => { a.relations ||= []; a.relations.push({ relId: nextId(a.relations, 'relId', 'R'), type: 'S', members: [] }) }) }
function changeRel(id, key, value) {
  const relation = relations.value.find(r => r.relId === id)
  const type = key === 'type' ? value : relation.type
  const members = key === 'members' ? value : relation.members
  if (['S', 'A', 'M'].includes(type) && members?.length > 2) {
    ElMessage.warning('支持、反驳、匹配关系只能选择两个成员；请先移除多余成员')
    return
  }
  update(a => a.relations.find(r => r.relId === id)[key] = value)
}
function removeRel(id) { update(a => { const deleted = new Set([id]); let changed = true; while (changed) { changed = false; for (const r of a.relations) if (!deleted.has(r.relId) && r.members?.some(m => deleted.has(m))) { deleted.add(r.relId); changed = true } } a.relations = a.relations.filter(r => !deleted.has(r.relId)) }) }
const graphWidth = computed(() => props.columns ? 430 : 720)
const paperSegments = computed(() => {
  const segments = []
  let cursor = 0
  for (const p of [...propositions.value].sort((a, b) => a.startPos - b.startPos)) {
    if (p.startPos < cursor) continue
    if (p.startPos > cursor) segments.push({ text: props.body.slice(cursor, p.startPos), prop: null })
    segments.push({ text: props.body.slice(p.startPos, p.endPos), prop: p })
    cursor = p.endPos
  }
  if (cursor < props.body.length) segments.push({ text: props.body.slice(cursor), prop: null })
  return segments
})
const nodes = computed(() => {
  if (props.columns) return [
    ...propositions.value.map((p, i) => ({ id: p.propId, label: p.propId, x: 75 + (i % 3) * 140, y: 30 + Math.floor(i / 3) * 56, relation: false })),
    ...relations.value.map((r, i) => ({ id: r.relId, label: r.relId, x: 75 + ((propositions.value.length + i) % 3) * 140, y: 30 + Math.floor((propositions.value.length + i) / 3) * 56, relation: true }))
  ]
  return [
    ...propositions.value.map((p, i) => ({ id: p.propId, label: `${p.propId} ${p.text || props.body.slice(p.startPos, p.endPos)}`, x: 120 + (i % 3) * 240, y: 55 + Math.floor(i / 3) * 80, relation: false })),
    ...relations.value.map((r, i) => ({ id: r.relId, label: `${r.relId} ${relationLabels[r.type] || '待选择'}`, x: 120 + (i % 3) * 240, y: 55 + Math.ceil(propositions.value.length / 3) * 80 + Math.floor(i / 3) * 80, relation: true }))
  ].map(n => ({ ...n, ...(props.modelValue.graphPositions?.[n.id] || {}) }))
})
const height = computed(() => Math.max(250, ...nodes.value.map(n => n.y + 50)))
const edges = computed(() => relations.value.flatMap(r => (r.members || []).map((member, i) => ({ from: nodes.value.find(n => n.id === member), to: nodes.value.find(n => n.id === r.relId), target: i === (r.members.length - 1) && ['S', 'A', 'M'].includes(r.type), id: `${r.relId}-${i}` }))).filter(e => e.from && e.to))
function move(e) { if (!dragging.value || props.readonly) return; const box = e.currentTarget.getBoundingClientRect(); const x = Math.max(60, Math.min(660, (e.clientX - box.left) * 720 / box.width)), y = Math.max(30, Math.min(height.value - 30, (e.clientY - box.top) * height.value / box.height)); update(a => { a.graphPositions ||= {}; a.graphPositions[dragging.value] = { x, y } }) }
</script>
<template>
  <div v-if="columns" class="re-columns">
    <section class="teaching-card re-col">
      <h2>裁判文书原文</h2>
      <div class="teaching-body re-paper"><template v-for="(seg, i) in paperSegments" :key="i"><mark v-if="seg.prop" class="re-mark" :class="`tone-${seg.prop.tag?.slice(0, 2) || 'empty'}`">{{ seg.text }}<sup class="re-mark-id">{{ seg.prop.propId }}</sup></mark><template v-else>{{ seg.text }}</template></template></div>
    </section>
    <section class="teaching-card re-col">
      <h2>文书要素</h2>
      <div class="re-col-scroll">
        <div v-for="p in propositions" :key="p.propId" class="re-prop">
          <p class="re-prop-text"><strong>{{ p.propId }}</strong><span v-if="p.tag" class="re-tag" :class="`t-${p.tag.slice(0, 2)}`">{{ p.tag }} · {{ tagLabels[p.tag] || p.tag }}</span><span v-else class="re-tag t-empty">待定性</span>{{ p.text || body.slice(p.startPos, p.endPos) }}</p>
        </div>
        <p v-if="!propositions.length" class="re-empty">暂无要素</p>
      </div>
    </section>
    <section class="teaching-card re-col">
      <h2>论证关系与图示</h2>
      <div class="re-col-scroll">
        <div v-for="r in relations" :key="r.relId" class="re-rel">
          <p class="re-rel-line"><strong>{{ r.relId }}</strong><span class="re-tag t-rel">{{ r.type }} · {{ relationLabels[r.type] || '待选择' }}</span><span class="re-rel-members">{{ r.members?.join(' → ') || '暂无成员' }}</span></p>
        </div>
        <p v-if="!relations.length" class="re-empty">暂无关系</p>
        <svg v-if="nodes.length" class="teaching-graph re-graph" :style="{ aspectRatio: `${graphWidth} / ${height}` }" :viewBox="`0 0 ${graphWidth} ${height}`" role="img" aria-label="法律论证结构图">
          <defs><marker id="teaching-arrow-columns" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto-start-reverse"><path d="M0,0 L8,4 L0,8 Z" fill="#779ac6" /></marker></defs>
          <line v-for="e in edges" :key="e.id" :x1="e.target ? e.to.x : e.from.x" :y1="e.target ? e.to.y : e.from.y" :x2="e.target ? e.from.x : e.to.x" :y2="e.target ? e.from.y : e.to.y" marker-end="url(#teaching-arrow-columns)" />
          <g v-for="n in nodes" :key="n.id"><rect :x="n.x - 27" :y="n.y - 13" width="54" height="26" rx="13" :fill="n.relation ? '#e6f4ea' : '#e8f0fe'" stroke="#9ab7d9" /><text :x="n.x" :y="n.y + 4" text-anchor="middle" :fill="n.relation ? '#1e8e3e' : '#174ea6'">{{ n.id }}</text></g>
        </svg>
      </div>
    </section>
  </div>
  <div v-else class="teaching-list">
    <section class="teaching-card">
      <h2>裁判文书原文</h2>
      <div ref="root" class="teaching-body" tabindex="0" aria-label="裁判文书原文" @mouseup="capture" @touchend="capture" @keyup="capture">{{ body }}</div>
      <div v-if="selection" class="teaching-question"><p>已选：{{ selection.text }}</p><el-button type="primary" @click="addSegment">添加要素</el-button></div>
      <p v-if="selectionError" class="teaching-error">{{ selectionError }}</p>
    </section>
    <section class="teaching-card">
      <h2>{{ mode === 'LABEL' ? '标签选择' : '文书要素' }}</h2>
      <div v-for="p in propositions" :key="p.propId" class="teaching-question">
        <p><strong>{{ p.propId }}</strong> {{ p.text || body.slice(p.startPos, p.endPos) }}</p>
        <div class="teaching-actions">
          <el-select v-if="mode !== 'SEGMENTATION'" :model-value="p.tag" :disabled="readonly || mode === 'RELATION'" placeholder="选择命题性质" :aria-label="`${p.propId} 的标签`" style="width:220px" @update:model-value="changeProp(p.propId, $event)"><el-option v-for="(label, value) in tagLabels" :key="value" :label="`${value} · ${label}`" :value="value" /></el-select>
          <span class="muted">原文 {{ p.startPos }}—{{ p.endPos }}</span>
          <el-button v-if="segment && !readonly" text type="danger" @click="removeProp(p.propId)">移除</el-button>
        </div>
      </div>
    </section>
    <section v-if="full || mode === 'RELATION'" class="teaching-card">
      <div class="teaching-heading"><h2>论证关系与图示</h2><el-button v-if="full && !readonly" @click="addRelation">添加关系</el-button></div>
      <div v-for="r in relations" :key="r.relId" class="teaching-question">
        <h3>{{ r.relId }}</h3>
        <div class="teaching-actions">
          <el-select :model-value="r.type" :disabled="readonly" placeholder="选择关系" :aria-label="`${r.relId} 的关系类型`" style="width:160px" @update:model-value="changeRel(r.relId, 'type', $event)"><el-option v-for="(label, value) in relationLabels" :key="value" :label="`${value} · ${label}`" :value="value" :disabled="['S', 'A', 'M'].includes(value) && r.members?.length > 2" /></el-select>
          <el-select v-if="full" :model-value="r.members" multiple :multiple-limit="['J', 'I'].includes(r.type) ? 0 : 2" :disabled="readonly" :aria-label="`${r.relId} 的成员和方向`" placeholder="按顺序选择节点" style="min-width:240px;flex:1" @update:model-value="changeRel(r.relId, 'members', $event)"><el-option v-for="n in nodes.filter(n => n.id !== r.relId)" :key="n.id" :label="n.label.slice(0, 35)" :value="n.id" /></el-select>
          <span v-else>{{ r.members?.join(' → ') }}</span>
          <el-button v-if="mode === 'RELATION' && !readonly" @click="changeRel(r.relId, 'members', [...r.members].reverse())">反转方向</el-button>
          <el-button v-if="full && !readonly" text type="danger" @click="removeRel(r.relId)">移除</el-button>
        </div>
        <p class="muted">{{ r.type || '?' }}（{{ r.members?.join('，') }}）</p>
      </div>
      <svg v-if="nodes.length" class="teaching-graph" :style="{ height: `${Math.min(height, 500)}px` }" :viewBox="`0 0 720 ${height}`" role="img" aria-label="法律论证结构图，可拖动节点" @pointermove="move" @pointerup="dragging = null" @pointerleave="dragging = null"><defs><marker id="teaching-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto-start-reverse"><path d="M0,0 L8,4 L0,8 Z" fill="#779ac6" /></marker></defs><line v-for="e in edges" :key="e.id" :x1="e.target ? e.to.x : e.from.x" :y1="e.target ? e.to.y : e.from.y" :x2="e.target ? e.from.x : e.to.x" :y2="e.target ? e.from.y : e.to.y" marker-end="url(#teaching-arrow)" /><g v-for="n in nodes" :key="n.id" style="cursor:move" @pointerdown.prevent="dragging = n.id"><rect :x="n.x - 90" :y="n.y - 16" width="180" height="34" :rx="n.relation ? 17 : 5" :fill="n.relation ? '#e6f4ea' : '#e8f0fe'" stroke="#9ab7d9" /><text :x="n.x" :y="n.y + 5" text-anchor="middle">{{ n.label.slice(0, 19) }}</text></g></svg>
    </section>
  </div>
</template>
<style scoped>
.re-columns { display: grid; grid-template-columns: minmax(0, 0.92fr) minmax(0, 0.92fr) minmax(0, 1.16fr); gap: 18px; align-items: stretch; }
.re-col { display: flex; flex-direction: column; min-width: 0; height: calc(100vh - 248px); min-height: 420px; padding: 18px 20px; }
.re-col h2 { flex: none; margin: 0 0 10px; }
.re-col-scroll { flex: 1; min-height: 0; overflow-y: auto; padding-right: 4px; }
.re-paper { flex: 1; min-height: 0; max-height: none; }
.re-mark { background: #e8f0fe; color: inherit; padding: 1px 3px; border-radius: 5px; box-decoration-break: clone; -webkit-box-decoration-break: clone; }
.re-mark.tone-SF { background: #e6f4ea; }
.re-mark.tone-GF { background: #c6ece6; }
.re-mark.tone-SM { background: #fef7e0; }
.re-mark.tone-empty { background: #f1f3f4; }
.re-mark-id { margin-left: 2px; font-size: 10px; font-weight: 700; color: #1a73e8; }
.re-mark.tone-SF .re-mark-id { color: #1e8e3e; }
.re-mark.tone-GF .re-mark-id { color: #0b6b62; }
.re-mark.tone-SM .re-mark-id { color: #b06000; }
.re-mark.tone-empty .re-mark-id { color: #5f6368; }
.re-prop { padding: 9px 0; border-bottom: 1px solid #eef0f3; }
.re-prop:last-of-type { border-bottom: 0; }
.re-prop-text { margin: 0; line-height: 1.7; font-size: 14px; color: #202124; overflow-wrap: anywhere; }
.re-prop-text strong { color: #174ea6; margin-right: 6px; }
.re-prop-text .re-tag { margin-right: 6px; vertical-align: 1px; }
.re-tag { display: inline-flex; align-items: center; padding: 2px 9px; border-radius: 999px; font-size: 11.5px; font-weight: 600; background: #e8f0fe; color: #1a73e8; }
.re-tag.t-SF { background: #e6f4ea; color: #1e8e3e; }
.re-tag.t-GF { background: #c6ece6; color: #0b6b62; }
.re-tag.t-SM { background: #fef7e0; color: #b06000; }
.re-tag.t-empty { background: #f1f3f4; color: #5f6368; }
.re-tag.t-rel { background: #e6f4ea; color: #1e8e3e; }
.re-rel { padding: 9px 0; border-bottom: 1px solid #eef0f3; }
.re-rel-line { margin: 0; display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: 13px; line-height: 1.6; color: #3c4043; }
.re-rel-line strong { color: #174ea6; }
.re-rel-members { color: #3c4043; overflow-wrap: anywhere; }
.re-graph { width: 100%; height: auto; margin-top: 12px; }
.re-empty { padding: 18px 0; text-align: center; color: #9aa0a6; font-size: 13px; }
@media (max-width: 1000px) {
  .re-columns { grid-template-columns: 1fr; }
  .re-col { height: auto; max-height: 65vh; }
}
</style>
