<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import PracticeHistory from './PracticeHistory.vue'
import { libraryContext } from './reportNavigation'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { isTeacher, useRequest } from './shared'

const router = useRouter()
const route = useRoute(), teacher = isTeacher(), { busy, error, run } = useRequest()
const libraryPath = route.path
const historyTab = computed(() => !teacher && route.query.tab === 'history')
function switchTab(history) {
  if (history === historyTab.value) return
  router.push({ path: libraryPath, query: { ...libraryContext(route.query), tab: history ? 'history' : undefined } })
}
const query = ref(''), tag = ref(''), results = ref([]), materials = ref([])
const view = computed(() => route.query.view === 'graph' ? 'graph' : 'list')
const graph = ref({ nodes: [], edges: [] })
const selected = computed({
  get: () => graph.value.nodes.find(n => String(n.id) === route.query.node)?.id ?? graph.value.nodes[0]?.id ?? null,
  set: id => changeQuery({ node: id })
})
const pageSize = 12
const page = computed({
  get: () => Math.min(Math.max(1, parseInt(route.query.page, 10) || 1), Math.max(1, Math.ceil(results.value.length / pageSize))),
  set: v => changeQuery({ page: v > 1 ? v : undefined })
})
const paged = computed(() => results.value.slice((page.value - 1) * pageSize, page.value * pageSize))
const hoveredNodeId = ref(null)
const focusOnlyEdges = computed({
  get: () => route.query.focusOnly === '1',
  set: v => changeQuery({ focusOnly: v ? '1' : undefined })
})
function changeQuery(changes) {
  return router.replace({ path: libraryPath, query: { ...libraryContext(route.query), ...changes } })
}
const searchBusy = ref(false)
const graphBusy = ref(false)
let searchSeq = 0
let graphSeq = 0

const tags = computed(() => [...new Set(materials.value.flatMap(m => m.tags))])

const activeFocusId = computed(() => hoveredNodeId.value ?? selected.value)

const nodes = computed(() => {
  const list = graph.value.nodes || []
  const cx = 440, cy = 230, rx = 215, ry = 152
  return list.map((n, i, all) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / Math.max(all.length, 1)
    const cos = Math.cos(angle)
    const sin = Math.sin(angle)
    const x = cx + cos * rx
    const y = cy + sin * ry
    const labelDist = 30
    const lx = cx + cos * (rx + labelDist)
    const ly = cy + sin * (ry + labelDist)
    const anchor = Math.abs(cos) < 0.22 ? 'middle' : cos > 0 ? 'start' : 'end'
    const shortTitle = n.title.length > 13 ? `${n.title.slice(0, 12)}…` : n.title
    return { ...n, index: i + 1, x, y, lx, ly, anchor, shortTitle }
  })
})

const nodeMap = computed(() => new Map(nodes.value.map(n => [n.id, n])))

// 合并无向展示连线（同一对文书保留较高相似度，避免双向重绘成一团）
const allVisualEdges = computed(() => {
  const byPair = new Map()
  for (const e of graph.value.edges || []) {
    const a = String(e.source), b = String(e.target)
    const key = a < b ? `${a}|${b}` : `${b}|${a}`
    const prev = byPair.get(key)
    if (!prev || Number(e.score || 0) > Number(prev.score || 0)) {
      byPair.set(key, { ...e, pairKey: key })
    }
  }
  return [...byPair.values()].map(e => {
    const from = nodeMap.value.get(e.source)
    const to = nodeMap.value.get(e.target)
    const score = Number(e.score || 0)
    return {
      ...e,
      from,
      to,
      score,
      mx: from && to ? (from.x + to.x) / 2 : 0,
      my: from && to ? (from.y + to.y) / 2 : 0,
      pct: Math.round(score * 100)
    }
  }).filter(e => e.from && e.to)
})

const neighborSet = computed(() => {
  const fid = activeFocusId.value
  const set = new Set()
  if (fid == null) return set
  set.add(fid)
  for (const e of allVisualEdges.value) {
    if (e.source === fid) set.add(e.target)
    if (e.target === fid) set.add(e.source)
  }
  return set
})

const visibleEdges = computed(() => {
  const fid = activeFocusId.value
  return allVisualEdges.value
    .filter(e => !focusOnlyEdges.value || fid == null || e.source === fid || e.target === fid)
    .map(e => {
      const highlighted = fid != null && (e.source === fid || e.target === fid)
      const dimmed = fid != null && !highlighted
      const width = highlighted ? (2.2 + e.score * 4.2) : (1.1 + e.score * 2.4)
      return { ...e, highlighted, dimmed, width }
    })
    .sort((a, b) => Number(a.highlighted) - Number(b.highlighted))
})

const selectedNode = computed(() => nodeMap.value.get(selected.value) || null)
const isDenseGraph = computed(() => nodes.value.length > 12)

const related = computed(() => {
  const sid = selected.value
  if (sid == null) return []
  return allVisualEdges.value
    .filter(e => e.source === sid || e.target === sid)
    .map(e => {
      const targetId = e.source === sid ? e.target : e.source
      return { ...e, target: targetId, node: nodeMap.value.get(targetId) }
    })
    .filter(e => e.node)
    .sort((a, b) => b.score - a.score)
})

function showNodeLabel(n) {
  if (!isDenseGraph.value) return true
  return selected.value === n.id || hoveredNodeId.value === n.id || neighborSet.value.has(n.id)
}

function path(id) { return { path: `${libraryPath}/${id}`, query: libraryContext(route.query) } }
function practiceRoute(m, mode = 'XRAY') {
  if (m.seedCode) return { path: `/learn/workbench/${m.seedCode}`, query: { ...libraryContext(route.query), from: 'library', mode } }
  return { path: `/learn/material/${m.id}`, query: { ...libraryContext(route.query), from: 'library', mode } }
}

const applied = ref('')
function clearFilters() {
  query.value = ''
  tag.value = ''
  search()
}

function search() {
  const q = query.value.trim()
  if (view.value === 'list' && q === (route.query.q || '') && tag.value === (route.query.tag || '') && !route.query.page) {
    return fetchResults()
  }
  if (q === (route.query.q || '') && (tag.value || '') === (route.query.tag || '')) query.value = q
  changeQuery({ q: q || undefined, tag: tag.value || undefined, page: undefined, view: undefined, node: undefined, focusOnly: undefined })
}

let lastSearch = null
async function fetchResults() {
  const params = { query: String(route.query.q || ''), tag: String(route.query.tag || '') }
  query.value = params.query
  tag.value = params.tag
  lastSearch = JSON.stringify(params)
  const seq = ++searchSeq
  searchBusy.value = true
  error.value = ''
  try {
    const res = await client.get('/teaching/search', { params })
    if (seq === searchSeq) {
      results.value = res
      if (!historyTab.value && Number(route.query.page) > page.value && route.path === libraryPath) changeQuery({ page: page.value })
      applied.value = [params.query, params.tag].filter(Boolean).join(' · ')
    }
  } catch (e) {
    if (seq === searchSeq) { results.value = []; lastSearch = null }
    if (seq === searchSeq) error.value = e.response?.data?.message || e.message || '搜索失败，请重试'
  } finally {
    if (seq === searchSeq) searchBusy.value = false
  }
}

function showGraph(id = null) {
  if (view.value === 'graph' && id == null) return fetchGraph()
  changeQuery({ view: 'graph', node: id || route.query.node })
}
async function fetchGraph() {
  const seq = ++graphSeq
  graphBusy.value = true
  error.value = ''
  try {
    const res = await client.get('/teaching/graph')
    if (seq !== graphSeq) return
    graph.value = res
  } catch (e) {
    if (seq === graphSeq) error.value = e.response?.data?.message || e.message || '图谱加载失败，请重试'
  } finally {
    if (seq === graphSeq) graphBusy.value = false
  }
}
async function removeMaterial(m) {
  try { await ElMessageBox.confirm(`删除「${m.title}」后不可恢复。已被班级任务使用的案例不能删除。`, '删除案例', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }) } catch { return }
  await run(async () => { await client.delete(`/teaching/materials/${m.id}`); ElMessage.success('案例已删除') })
  if (!error.value) await loadLibrary()
}
async function loadLibrary() {
  await run(async () => { materials.value = await client.get('/teaching/materials') })
  if (!error.value) await syncView(true)
}
async function syncView(force = false) {
  if (route.path !== libraryPath || historyTab.value) return
  const key = JSON.stringify({ query: String(route.query.q || ''), tag: String(route.query.tag || '') })
  if (force || key !== lastSearch) await fetchResults()
  if (route.path !== libraryPath || historyTab.value || error.value) return
  if (view.value === 'graph') {
    if (force || !graph.value.nodes.length) await fetchGraph()
  } else {
    ++graphSeq
    graphBusy.value = false
  }
}
watch([() => route.query.q, () => route.query.tag, view, historyTab], () => {
  if (route.path === libraryPath) {
    error.value = ''
    if (!historyTab.value && lastSearch === null) loadLibrary()
    else syncView()
  }
})
onMounted(() => { if (!historyTab.value) loadLibrary() })
</script>

<template>
  <div class="teaching-page" v-loading="!historyTab && (busy || searchBusy || graphBusy)">
    <header class="teaching-heading">
      <div>
        <h1>{{ teacher ? '案例素材库' : '案例学习' }}</h1>
      </div>
      <RouterLink v-if="teacher" :to="path('new')"><el-button type="primary">新建案例</el-button></RouterLink>
      <div v-else class="mf-lock-pills" role="group" aria-label="案例学习内容">
        <button type="button" class="mf-lock-pill" :class="{ active: !historyTab }" :aria-pressed="!historyTab" @click="switchTab(false)">浏览案例</button>
        <button type="button" class="mf-lock-pill" :class="{ active: historyTab }" :aria-pressed="historyTab" @click="switchTab(true)">练习记录</button>
      </div>
    </header>
    <PracticeHistory v-if="historyTab" @browse="switchTab(false)" />
    <template v-else>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}
      <el-button link type="primary" @click="view === 'graph' ? showGraph() : loadLibrary()">重新加载</el-button>
    </p>

    <section class="teaching-card">
      <form class="teaching-actions" @submit.prevent="search">
        <el-input v-model="query" clearable @clear="search" placeholder="案号、标题、正文关键词" aria-label="搜索案例" style="max-width:420px" />
        <el-select v-model="tag" clearable filterable aria-label="按文书标签筛选" @change="search" placeholder="文书标签" style="width:180px">
          <el-option v-for="t in tags" :key="t" :label="t" :value="t" />
        </el-select>
        <el-button type="primary" native-type="submit">搜索</el-button>
        <el-button v-if="query || tag || applied" text @click="clearFilters">重置</el-button>
        <div class="mf-lock-pills lib-view-switch" role="group" aria-label="切换案例列表与相似文书图谱">
          <button type="button" class="mf-lock-pill" :class="{ active: view === 'list' }" :aria-pressed="view === 'list'" @click="changeQuery({ view: undefined })">
            列表 <span class="mf-lock-count">{{ results.length }}</span>
          </button>
          <button type="button" class="mf-lock-pill" :class="{ active: view === 'graph' }" :aria-pressed="view === 'graph'" @click="showGraph()">
            相似文书图谱
          </button>
        </div>
      </form>
      <p v-if="view === 'list' && applied && !searchBusy && !error" class="lib-filter-note" role="status">“{{ applied }}” 匹配 {{ results.length }} 篇案例</p>
      <p v-else-if="view === 'graph'" class="lib-filter-note">图谱包含全部可用案例。切回列表可继续查看筛选结果。</p>
    </section>

    <template v-if="view === 'list'">
      <div class="teaching-grid">
        <article v-for="m in paged" :key="m.id" class="teaching-card lib-card">
          <div>
            <div class="lib-card-top">
              <div class="teaching-tags" style="margin: 0">
                <button v-for="t in m.tags" :key="t" type="button" class="case-tag" :aria-pressed="tag === t"
                  @click="tag = tag === t ? '' : t; search()">{{ t }}</button>
              </div>
              <span v-if="!teacher && m.studied" class="studied-label">已学习</span>
              <span v-if="m.hasStandard" class="lib-stat-chip">{{ m.propCount }} 命题 · {{ m.relCount }} 关系</span>
              <span v-else class="lib-stat-chip empty">待标答案</span>
            </div>
            <h2 class="lib-title">{{ m.title }}</h2>
            <p v-if="m.caseNo" class="muted lib-caseno">{{ m.caseNo }}</p>
            <p class="teaching-snippet">{{ m.snippet }}</p>
          </div>
          <div class="teaching-actions lib-actions">
            <RouterLink :to="path(m.id)">
              <el-button type="primary" plain size="small">{{ teacher ? '查看 / 维护' : '查看示范标注' }}</el-button>
            </RouterLink>
            <RouterLink v-if="m.hasStandard" :to="practiceRoute(m, teacher ? 'XRAY' : 'ELEMENT_QUIZ')">
              <el-button size="small" :type="teacher ? '' : 'primary'">{{ teacher ? '透视预览' : '自选练习' }}</el-button>
            </RouterLink>
            <el-button size="small" text type="primary" @click="showGraph(m.id)">相似案例</el-button>
            <el-button v-if="teacher && m.canEdit" size="small" type="danger" plain @click="removeMaterial(m)">删除</el-button>
          </div>
        </article>
      </div>
      <div v-if="!busy && !searchBusy && !error && !results.length" class="teaching-card teaching-empty">
        <template v-if="applied">未找到匹配案例。<el-button link type="primary" @click="clearFilters">清除筛选</el-button></template>
        <span v-else>{{ teacher ? '暂无可用案例，点击「新建案例」添加文书。' : '暂无公开案例，请稍后再来查看。' }}</span>
      </div>
      <el-pagination v-if="results.length > pageSize" v-model:current-page="page" :page-size="pageSize" :total="results.length" layout="prev, pager, next" :pager-count="5" background class="teaching-pager" />
      <section v-if="teacher && materials.some(m => m.archived)" class="teaching-card">
        <h2>已归档素材</h2>
        <div v-for="m in materials.filter(m => m.archived)" :key="m.id" class="teaching-row">
          <span>{{ m.title }}</span>
          <RouterLink v-if="m.canEdit" :to="path(m.id)">查看 / 恢复</RouterLink>
        </div>
      </section>
    </template>

    <!-- 升级版：焦点-语境相似文书关系网络 -->
    <section v-else class="sim-graph-layout">
      <div class="teaching-card sim-canvas-card">
        <div class="teaching-heading" style="margin-bottom: 10px !important">
          <div>
            <h2 style="margin: 0">相似文书关联网络</h2>
            <p class="muted">{{ graph.method }}。连线越粗表示案情与法源语义越接近。</p>
          </div>
          <el-switch v-model="focusOnlyEdges" active-text="仅看聚焦关联" inactive-text="显示全网" size="small" />
        </div>

        <svg v-if="nodes.length" class="sim-svg" viewBox="0 0 880 460" role="img" aria-label="相似文书知识图谱">
          <!-- 背景引导环 -->
          <ellipse cx="440" cy="230" rx="215" ry="152" class="sim-orbit" />

          <!-- 动态粗细与高亮连线 -->
          <g>
            <line
              v-for="e in visibleEdges"
              :key="e.pairKey"
              :x1="e.from.x"
              :y1="e.from.y"
              :x2="e.to.x"
              :y2="e.to.y"
              :stroke-width="e.width"
              class="sim-edge"
              :class="{ highlighted: e.highlighted, dimmed: e.dimmed }"
            />
          </g>

          <!-- 聚焦连线的相似度百分比标签 -->
          <g v-for="e in visibleEdges.filter(x => x.highlighted)" :key="`lbl-${e.pairKey}`" class="sim-edge-badge">
            <rect :x="e.mx - 20" :y="e.my - 10" width="40" height="20" rx="10" />
            <text :x="e.mx" :y="e.my + 4" text-anchor="middle">{{ e.pct }}%</text>
          </g>

          <!-- 案例节点与外扩放射状标签 -->
          <g
            v-for="n in nodes"
            :key="n.id"
            class="sim-node"
            :class="{
              selected: selected === n.id,
              neighbor: selected !== n.id && neighborSet.has(n.id),
              dimmed: activeFocusId != null && !neighborSet.has(n.id)
            }"
            role="button"
            tabindex="0"
            :aria-label="n.title"
            @click="selected = n.id"
            @mouseenter="hoveredNodeId = n.id"
            @mouseleave="hoveredNodeId = null"
            @keydown.enter="selected = n.id"
            @keydown.space.prevent="selected = n.id"
          >
            <title>{{ n.title }}</title>
            <circle :cx="n.x" :cy="n.y" :r="selected === n.id ? 22 : 17" class="sim-node-circle" />
            <text :x="n.x" :y="n.y + 4" text-anchor="middle" class="sim-node-num">{{ n.index }}</text>
            <text v-if="showNodeLabel(n)" :x="n.lx" :y="n.ly + 4" :text-anchor="n.anchor" class="sim-node-label">{{ n.shortTitle }}</text>
          </g>
        </svg>
        <p v-else-if="!graphBusy && !error" class="teaching-empty">暂无可建立关联的案例。</p>

        <div class="sim-legend">
          <span><i class="lg-dot primary" /> 当前选中案例</span>
          <span><i class="lg-dot neighbor" /> 直接相似案例</span>
          <span><i class="lg-line" /> 线宽 = 语义与标签综合相似度</span>
        </div>
      </div>

      <!-- 右侧：当前选中案例 & 相似文书排序详情 -->
      <aside class="teaching-card sim-detail-card">
        <template v-if="selectedNode">
          <div class="sim-selected-head">
            <span class="sim-sel-badge">当前聚焦 #{{ selectedNode.index }}</span>
            <h3>{{ selectedNode.title }}</h3>
            <p v-if="selectedNode.caseNo" class="muted" style="margin: 2px 0 8px">{{ selectedNode.caseNo }}</p>
            <div class="teaching-tags" style="margin: 0 0 10px">
              <el-tag v-for="t in selectedNode.tags" :key="t" size="small">{{ t }}</el-tag>
            </div>
            <div class="teaching-actions">
              <RouterLink :to="path(selectedNode.id)">
                <el-button type="primary" plain size="small">{{ teacher ? '查看 / 维护' : '查看示范标注' }}</el-button>
              </RouterLink>
              <RouterLink v-if="selectedNode.hasStandard" :to="practiceRoute(selectedNode, 'XRAY')">
                <el-button type="primary" size="small">说理透视</el-button>
              </RouterLink>
            </div>
          </div>

          <h4 class="sim-rel-heading">最相似文书（{{ related.length }}）</h4>
          <div v-if="related.length" class="sim-rel-list">
            <div
              v-for="e in related"
              :key="e.target"
              class="sim-rel-card"
              @click="selected = e.target"
              @mouseenter="hoveredNodeId = e.target"
              @mouseleave="hoveredNodeId = null"
            >
              <div class="sim-rel-top">
                <RouterLink :to="path(e.target)" @click.stop>{{ e.node.title }}</RouterLink>
                <strong>{{ (e.score * 100).toFixed(1) }}%</strong>
              </div>
              <div class="sim-rel-track">
                <i :style="{ width: `${Math.max(10, Math.round(e.score * 100))}%` }" />
              </div>
              <p class="sim-rel-meta">
                <span v-if="e.sharedTags?.length">共享标签：{{ e.sharedTags.join('、') }}</span>
                <span v-if="e.sharedTags?.length && e.keywords?.length"> · </span>
                <span v-if="e.keywords?.length">关键词：{{ e.keywords.join('、') }}</span>
              </p>
            </div>
          </div>
          <p v-else class="muted">当前案例暂无高相似关联文书。</p>
        </template>
        <p v-else-if="!graphBusy && !error" class="teaching-empty">点击左侧图谱中的任意节点查看相似文书分析。</p>
      </aside>
    </section>
    </template>
  </div>
</template>

<style scoped>
.teaching-page {
  gap: 16px;
}
.teaching-page h1 {
  margin-bottom: 0;
}
.lib-view-switch {
  margin-left: auto;
}
.lib-actions {
  justify-content: center;
}
.lib-actions :deep(.el-button) {
  border-radius: 999px;
}
.lib-card {
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.lib-card:hover {
  border-color: #c2d7fa;
  box-shadow: 0 4px 16px rgba(26, 115, 232, 0.08);
}
.lib-card-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 10px;
}
.lib-stat-chip {
  flex: none;
  font-size: 11.5px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  font-weight: 500;
}
.lib-stat-chip.empty {
  background: #f1f3f4;
  color: #5f6368;
}
.lib-title {
  margin: 0 0 4px !important;
  font-size: 16.5px !important;
  line-height: 1.45;
  color: #1f1f1f;
}
.lib-caseno {
  margin: 0 0 8px !important;
  font-size: 12px !important;
}
.lib-actions a,
.sim-selected-head a {
  text-decoration: none;
}

/* 相似文书网络可视化 */
.sim-graph-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(300px, 1fr);
  gap: 18px;
  align-items: start;
}
.sim-svg {
  width: 100%;
  height: auto;
  min-height: 360px;
  background: radial-gradient(circle at center, #ffffff 0%, #f5f9ff 100%);
  border: 1px solid #e0e3e7;
  border-radius: 14px;
  display: block;
}
.sim-orbit {
  fill: none;
  stroke: #e2e8f0;
  stroke-dasharray: 4 5;
  stroke-width: 1;
}
.sim-edge {
  stroke: #b6cbe8;
  stroke-linecap: round;
  opacity: 0.55;
  transition: opacity 0.2s ease, stroke 0.2s ease, stroke-width 0.2s ease;
}
.sim-edge.highlighted {
  stroke: #1a73e8;
  opacity: 0.92;
}
.sim-edge.dimmed {
  opacity: 0.12;
}
.sim-edge-badge rect {
  fill: #ffffff;
  stroke: #1a73e8;
  stroke-width: 1.2;
}
.sim-edge-badge text {
  font-size: 10.5px;
  font-weight: 700;
  fill: #0b57d0;
}
.sim-node {
  cursor: pointer;
  transition: opacity 0.2s ease;
}
.sim-node.dimmed {
  opacity: 0.28;
}
.sim-node-circle {
  fill: #eef4fe;
  stroke: #669df6;
  stroke-width: 2;
  transition: fill 0.18s ease, stroke 0.18s ease, stroke-width 0.18s ease;
}
.sim-node.neighbor .sim-node-circle {
  fill: #d2e3fc;
  stroke: #1a73e8;
  stroke-width: 2.5;
}
.sim-node.selected .sim-node-circle {
  fill: #1a73e8;
  stroke: #0b57d0;
  stroke-width: 3.5;
}
.sim-node-num {
  font-size: 12px;
  font-weight: 700;
  fill: #174ea6;
  pointer-events: none;
}
.sim-node.selected .sim-node-num {
  fill: #ffffff;
}
.sim-node-label {
  font-size: 12px;
  font-weight: 500;
  fill: #3c4043;
}
.sim-node.selected .sim-node-label {
  font-weight: 700;
  fill: #0b57d0;
}
.sim-legend {
  margin-top: 10px;
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  font-size: 12px;
  color: #5f6368;
}
.sim-legend span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.lg-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  display: inline-block;
}
.lg-dot.primary { background: #1a73e8; }
.lg-dot.neighbor { background: #d2e3fc; border: 1.5px solid #1a73e8; }
.lg-line {
  width: 18px;
  height: 3px;
  border-radius: 999px;
  background: #1a73e8;
  display: inline-block;
}

.sim-selected-head {
  padding-bottom: 14px;
  border-bottom: 1px solid #eef0f3;
}
.sim-selected-head h3 {
  margin: 6px 0 4px !important;
  font-size: 16px;
}
.sim-sel-badge {
  display: inline-block;
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
}
.sim-rel-heading {
  margin: 14px 0 10px;
  font-size: 14px;
  color: #1f1f1f;
}
.sim-rel-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 340px;
  overflow-y: auto;
}
.sim-rel-card {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  background: #fafbfc;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}
.sim-rel-card:hover {
  border-color: #1a73e8;
  background: #f0f6ff;
}
.sim-rel-top {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 6px;
}
.sim-rel-top a {
  font-size: 13.5px;
  font-weight: 600;
  color: #0b57d0;
  text-decoration: none;
}
.sim-rel-top strong {
  font-size: 13px;
  color: #174ea6;
  white-space: nowrap;
}
.sim-rel-track {
  height: 5px;
  border-radius: 999px;
  background: #e2e8f0;
  overflow: hidden;
  margin-bottom: 6px;
}
.sim-rel-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #669df6, #1a73e8);
}
.sim-rel-meta {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
  line-height: 1.45;
}

@media (max-width: 1020px) {
  .sim-graph-layout {
    grid-template-columns: 1fr;
  }
}
.lib-filter-note { margin: 10px 0 0; color: #475569; font-size: 13px; overflow-wrap: anywhere; }
.case-tag { color: #174ea6; border: 1px solid #d5e3fa; border-radius: 6px; background: #f2f7ff; padding: 4px 8px; cursor: pointer; overflow-wrap: anywhere; }
.case-tag:hover, .case-tag[aria-pressed=true] { background: #174ea6; color: white; }
.lib-card { display: flex; flex-direction: column; justify-content: space-between; }
.lib-card-top { flex-wrap: wrap; }
.lib-title { overflow-wrap: anywhere; }
.studied-label { color: #137333; white-space: nowrap; font-size: 13px; font-weight: 600; }
.lib-card-top { flex-wrap: wrap; }
</style>
