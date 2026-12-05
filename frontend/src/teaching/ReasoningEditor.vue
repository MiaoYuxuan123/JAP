<script setup>
import { computed, ref } from 'vue'
import { tagLabels, relationLabels } from './shared'
import { ElMessage } from 'element-plus'
const props = defineProps({ modelValue: { type: Object, required: true }, body: { type: String, default: '' }, mode: { type: String, default: 'FULL_GRAPH' }, readonly: Boolean })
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
const nodes = computed(() => [
  ...propositions.value.map((p, i) => ({ id: p.propId, label: `${p.propId} ${p.text || props.body.slice(p.startPos, p.endPos)}`, x: 120 + (i % 3) * 240, y: 55 + Math.floor(i / 3) * 80, relation: false })),
  ...relations.value.map((r, i) => ({ id: r.relId, label: `${r.relId} ${relationLabels[r.type] || '待选择'}`, x: 120 + (i % 3) * 240, y: 55 + Math.ceil(propositions.value.length / 3) * 80 + Math.floor(i / 3) * 80, relation: true }))
].map(n => ({ ...n, ...(props.modelValue.graphPositions?.[n.id] || {}) })))
const height = computed(() => Math.max(250, ...nodes.value.map(n => n.y + 50)))
const edges = computed(() => relations.value.flatMap(r => (r.members || []).map((member, i) => ({ from: nodes.value.find(n => n.id === member), to: nodes.value.find(n => n.id === r.relId), target: i === (r.members.length - 1) && ['S', 'A', 'M'].includes(r.type), id: `${r.relId}-${i}` }))).filter(e => e.from && e.to))
function move(e) { if (!dragging.value || props.readonly) return; const box = e.currentTarget.getBoundingClientRect(); const x = Math.max(60, Math.min(660, (e.clientX - box.left) * 720 / box.width)), y = Math.max(30, Math.min(height.value - 30, (e.clientY - box.top) * height.value / box.height)); update(a => { a.graphPositions ||= {}; a.graphPositions[dragging.value] = { x, y } }) }
</script>
<template><div class="teaching-list"><section class="teaching-card"><h2>裁判文书原文</h2><p v-if="segment && !readonly" class="muted">选中原文片段后添加为要素；移动端也可长按选词。</p><div ref="root" class="teaching-body" tabindex="0" aria-label="裁判文书原文" @mouseup="capture" @touchend="capture" @keyup="capture">{{ body }}</div><div v-if="selection" class="teaching-question"><p>已选：{{ selection.text }}</p><el-button type="primary" @click="addSegment">添加要素</el-button></div><p v-if="selectionError" class="teaching-error">{{ selectionError }}</p></section>
  <section class="teaching-card"><h2>{{ mode === 'LABEL' ? '标签选择' : '文书要素' }}</h2><p v-if="!propositions.length" class="muted">{{ readonly ? '暂无命题' : '请先从原文中选取语义片段。' }}</p><div v-for="p in propositions" :key="p.propId" class="teaching-question"><p><strong>{{ p.propId }}</strong> {{ p.text || body.slice(p.startPos, p.endPos) }}</p><div class="teaching-actions"><el-select v-if="mode !== 'SEGMENTATION'" :model-value="p.tag" :disabled="readonly || mode === 'RELATION'" placeholder="选择命题性质" :aria-label="`${p.propId} 的标签`" style="width:220px" @update:model-value="changeProp(p.propId, $event)"><el-option v-for="(label, value) in tagLabels" :key="value" :label="`${value} · ${label}`" :value="value" /></el-select><span class="muted">原文 {{ p.startPos }}—{{ p.endPos }}</span><el-button v-if="segment && !readonly" text type="danger" @click="removeProp(p.propId)">移除</el-button></div></div></section>
  <section v-if="full || mode === 'RELATION'" class="teaching-card"><div class="teaching-heading"><h2>论证关系与图示</h2><el-button v-if="full && !readonly" @click="addRelation">添加关系</el-button></div><p class="muted">S 支持、A 反驳、J 组合、M 匹配、I 同一；有向关系按成员顺序由理由指向结论。关系可引用其他关系。S、A、M 必须恰好有两个成员；J、I 允许两个及以上成员。</p><div v-for="r in relations" :key="r.relId" class="teaching-question"><h3>{{ r.relId }}</h3><div class="teaching-actions"><el-select :model-value="r.type" :disabled="readonly" placeholder="选择关系" :aria-label="`${r.relId} 的关系类型`" style="width:160px" @update:model-value="changeRel(r.relId, 'type', $event)"><el-option v-for="(label, value) in relationLabels" :key="value" :label="`${value} · ${label}`" :value="value" :disabled="['S', 'A', 'M'].includes(value) && r.members?.length > 2" /></el-select><el-select v-if="full" :model-value="r.members" multiple :multiple-limit="['J', 'I'].includes(r.type) ? 0 : 2" :disabled="readonly" :aria-label="`${r.relId} 的成员和方向`" placeholder="按顺序选择节点" style="min-width:240px;flex:1" @update:model-value="changeRel(r.relId, 'members', $event)"><el-option v-for="n in nodes.filter(n => n.id !== r.relId)" :key="n.id" :label="n.label.slice(0, 35)" :value="n.id" /></el-select><span v-else>{{ r.members?.join(' → ') }}</span><el-button v-if="mode === 'RELATION' && !readonly" @click="changeRel(r.relId, 'members', [...r.members].reverse())">反转方向</el-button><el-button v-if="full && !readonly" text type="danger" @click="removeRel(r.relId)">移除</el-button></div><p class="muted">{{ r.type || '?' }}（{{ r.members?.join('，') }}）</p></div>
    <svg v-if="nodes.length" class="teaching-graph" :style="{ height: `${Math.min(height, 500)}px` }" :viewBox="`0 0 720 ${height}`" role="img" aria-label="法律论证结构图，可拖动节点" @pointermove="move" @pointerup="dragging = null" @pointerleave="dragging = null"><defs><marker id="teaching-arrow" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto-start-reverse"><path d="M0,0 L8,4 L0,8 Z" fill="#779ac6" /></marker></defs><line v-for="e in edges" :key="e.id" :x1="e.target ? e.to.x : e.from.x" :y1="e.target ? e.to.y : e.from.y" :x2="e.target ? e.from.x : e.to.x" :y2="e.target ? e.from.y : e.to.y" marker-end="url(#teaching-arrow)" /><g v-for="n in nodes" :key="n.id" style="cursor:move" @pointerdown.prevent="dragging = n.id"><rect :x="n.x - 90" :y="n.y - 16" width="180" height="34" :rx="n.relation ? 17 : 5" :fill="n.relation ? '#e6f4ea' : '#e8f0fe'" stroke="#9ab7d9" /><text :x="n.x" :y="n.y + 5" text-anchor="middle">{{ n.label.slice(0, 19) }}</text></g></svg>
  </section></div></template>
