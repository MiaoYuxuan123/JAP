<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { isTeacher, useRequest } from './shared'
const route = useRoute(), teacher = isTeacher(), { busy, error, run } = useRequest()
const query = ref(String(route.query.q || '')), tag = ref(''), view = ref('list'), results = ref([]), graph = ref({ nodes: [], edges: [] }), materials = ref([]), selected = ref(null), page = ref(1)
const pageSize = 12
const paged = computed(() => results.value.slice((page.value - 1) * pageSize, page.value * pageSize))
const tags = computed(() => [...new Set(materials.value.flatMap(m => m.tags))])
const nodes = computed(() => graph.value.nodes.map((n, i, all) => ({ ...n, x: 400 + Math.cos(2 * Math.PI * i / all.length) * 270, y: 185 + Math.sin(2 * Math.PI * i / all.length) * 130 })))
const coords = id => nodes.value.find(n => n.id === id)
const edges = computed(() => graph.value.edges.filter(e => !selected.value || e.source === selected.value).slice(0, 100))
const related = computed(() => graph.value.edges.filter(e => e.source === selected.value).map(e => ({ ...e, node: graph.value.nodes.find(n => n.id === e.target) })))
function path(id) { return `${teacher ? '/teaching/materials' : '/learning/cases'}/${id}` }
async function search() { page.value = 1; await run(async () => { results.value = await client.get('/teaching/search', { params: { query: query.value, tag: tag.value } }) }) }
async function showGraph() { view.value = 'graph'; await run(async () => { graph.value = await client.get('/teaching/graph'); selected.value = graph.value.nodes[0]?.id }) }
async function removeMaterial(m) {
  try { await ElMessageBox.confirm(`删除「${m.title}」后不可恢复。已被班级任务使用的案例不能删除。`, '删除案例', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }) } catch { return }
  await run(async () => { await client.delete(`/teaching/materials/${m.id}`); ElMessage.success('案例已删除') })
  await run(async () => { materials.value = await client.get('/teaching/materials') }); await search()
}
onMounted(async () => { await run(async () => { materials.value = await client.get('/teaching/materials') }); await search() })
</script>
<template><div class="teaching-page" v-loading="busy"><header class="teaching-heading"><div><h1>案例库</h1></div><RouterLink v-if="teacher" to="/teaching/materials/new"><el-button type="primary">新建案例</el-button></RouterLink></header><p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
  <section class="teaching-card"><form class="teaching-actions" @submit.prevent="search"><el-input v-model="query" clearable placeholder="案号、标题、正文关键词" aria-label="搜索案例" style="max-width:420px" /><el-select v-model="tag" clearable placeholder="文书标签" style="width:180px"><el-option v-for="t in tags" :key="t" :label="t" :value="t" /></el-select><el-button type="primary" native-type="submit" @click="view = 'list'">搜索</el-button><el-button @click="view = 'list'">列表</el-button><el-button @click="showGraph">相似文书图谱</el-button></form></section>
  <template v-if="view === 'list'"><div class="teaching-grid"><article v-for="m in paged" :key="m.id" class="teaching-card" :class="{ 'case-studied': m.studied }"><div class="teaching-tags"><el-tag v-for="t in m.tags" :key="t">{{ t }}</el-tag><span v-if="m.studied" class="studied-pill">已学习</span></div><h2>{{ m.title }}</h2><p class="muted">{{ m.caseNo }}</p><p class="teaching-snippet">{{ m.snippet }}</p><div class="teaching-actions"><RouterLink :to="path(m.id)"><el-button type="primary" plain>{{ teacher ? '查看 / 维护案例' : '查看示范标注' }}</el-button></RouterLink><RouterLink v-if="!teacher && m.seedCode" :to="`/learn/workbench/${m.seedCode}`"><el-button>自选练习</el-button></RouterLink><el-button v-if="teacher && m.canEdit" type="danger" plain @click="removeMaterial(m)">删除</el-button></div></article></div><el-pagination v-if="results.length > pageSize" v-model:current-page="page" :page-size="pageSize" :total="results.length" layout="prev, pager, next, jumper" background class="teaching-pager" /><p v-if="!busy && !results.length" class="teaching-card teaching-empty">未找到匹配案例。</p>
  <section v-if="teacher && materials.some(m => m.archived)" class="teaching-card"><h2>已归档素材</h2><div v-for="m in materials.filter(m => m.archived)" :key="m.id" class="teaching-row"><span>{{ m.title }}</span><RouterLink v-if="m.canEdit" :to="path(m.id)">查看 / 恢复</RouterLink></div></section></template>

  <section v-else class="teaching-card"><h2>相似文书关系</h2><svg v-if="nodes.length" class="teaching-graph" viewBox="0 0 800 370" role="img" aria-label="相似文书知识图谱"><line v-for="e in edges" :key="`${e.source}-${e.target}`" :x1="coords(e.source)?.x" :y1="coords(e.source)?.y" :x2="coords(e.target)?.x" :y2="coords(e.target)?.y" /><g v-for="(n, i) in nodes" :key="n.id" class="teaching-graph-node" role="button" tabindex="0" :aria-label="n.title" @click="selected = n.id" @keydown.enter="selected = n.id" @keydown.space.prevent="selected = n.id"><circle :cx="n.x" :cy="n.y" :r="selected === n.id ? 23 : 17" /><text :x="n.x" :y="n.y + 4" text-anchor="middle">{{ i + 1 }}</text><text :x="n.x" :y="n.y + 38" text-anchor="middle">{{ n.title.slice(0, 14) }}</text></g></svg><p v-else class="teaching-empty">暂无可建立关联的案例。</p><div class="teaching-tags"><el-button v-for="n in nodes" :key="n.id" size="small" @click="selected = n.id">{{ n.title.slice(0, 16) }}</el-button></div><h3 v-if="selected">相关案例</h3><div v-for="e in related" :key="e.target" class="teaching-row"><div><RouterLink :to="path(e.target)">{{ e.node?.title }}</RouterLink><p class="muted">共享标签：{{ e.sharedTags.join('、') || '无' }}；关键词：{{ e.keywords.join('、') }}</p></div><strong>{{ (e.score * 100).toFixed(1) }}%</strong></div><p v-if="selected && !related.length" class="muted">没有相似文书关联。</p></section>
</div></template>
<style scoped>
.teaching-page { gap: 16px; }
.teaching-page h1 { margin-bottom: 0; }
.studied-pill { margin-left: auto; display: inline-flex; align-items: center; padding: 2px 10px; border-radius: 999px; background: #e6f4ea; color: #1e8e3e; font-size: 12px; font-weight: 700; }
.case-studied { border-color: #b7dfc3; box-shadow: 0 0 0 1px #ceead6 inset; }
</style>
