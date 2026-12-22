<template>
  <div v-if="review" class="review-page results-page">
    <header class="review-header">
      <div class="review-header-left">
        <el-button class="review-back-btn" @click="$router.push(`/tasks/${taskId}/data`)">← 返回文书列表</el-button>
        <span class="mf-wb-badge">定稿结果与导出</span>
        <h1>{{ currentDoc?.document?.title || '选择文书' }}</h1>
      </div>
      <div class="review-header-right">
        <div class="mf-mode-switch" role="tablist" aria-label="结果视图切换">
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: resultLayoutPreset === 'standard' }"
            @click="applyResultPreset('standard')"
          >
            完整视图
          </button>
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: resultLayoutPreset === 'text' }"
            @click="applyResultPreset('text')"
          >
            专注原文
          </button>
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: resultLayoutPreset === 'graph' }"
            @click="applyResultPreset('graph')"
          >
            全景图谱
          </button>
        </div>
        <el-button type="primary" plain @click="openComparison">版本差异比对</el-button>
        <el-select v-model="currentDocId" class="review-doc-select" placeholder="切换文书">
          <el-option
            v-for="item in review.documents"
            :key="item.document.id"
            :label="item.document.title"
            :value="item.document.id"
          />
        </el-select>
        <el-button type="primary" :disabled="!canExport || exporting" :loading="exporting" @click="exportData">
          导出 ZIP
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="!canExport"
      class="results-alert"
      title="仅任务参与者可查看与导出结果。"
      type="info"
      show-icon
      :closable="false"
    />
    <el-alert
      v-if="exportMessage"
      class="results-alert"
      :title="exportMessage"
      type="success"
      show-icon
      @close="exportMessage = ''"
    />

    <div class="review-body results-resizable-body" :style="resultsBodyStyle">
      <aside v-if="showResultLists" class="review-lists results-resizable-stack">
        <div v-if="showResultPropositions" class="review-block" :style="resultPropositionStyle">
          <h3>要素列表</h3>
          <el-table :data="activeData.propositions" size="small" stripe empty-text="暂无要素">
            <el-table-column label="序号" width="54" align="center" header-align="center">
              <template #default="{ row }">{{ circledNo(row) }}</template>
            </el-table-column>
            <el-table-column prop="text" label="内容" min-width="120" align="center" header-align="center" show-overflow-tooltip />
            <el-table-column prop="tag" label="类型" width="72" align="center" header-align="center" />
          </el-table>
        </div>

        <div
          v-if="showResultPropositions && showResultRelations"
          class="resize-handle resize-handle--row"
          @pointerdown="startResultStackResize('lists', $event)"
        ></div>

        <div v-if="showResultRelations" class="review-block results-relation-list-block">
          <h3>关系列表</h3>
          <el-table
            class="review-relation-table"
            :data="relationRows"
            :row-class-name="relationRowClassName"
            size="small"
            stripe
            empty-text="暂无关系"
            @row-click="focusRelation"
          >
            <el-table-column label="序号" width="72" align="center" header-align="center">
              <template #default="{ row }">{{ row.relId }}</template>
            </el-table-column>
            <el-table-column label="内容" min-width="120" align="center" header-align="center">
              <template #default="{ row }">
                <code class="review-formula">{{ row.formula }}</code>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="58" align="center" header-align="center">
              <template #default="{ row }">{{ row.typeText }}</template>
            </el-table-column>
          </el-table>
        </div>
      </aside>

      <div
        v-if="showResultLists && showResultMain"
        class="resize-handle resize-handle--column results-column-resize"
        @pointerdown="startResultColumnResize"
      ></div>

      <main
        v-if="showResultMain"
        class="review-main results-resizable-main"
        :class="{ 'graph-collapsed': !showResultGraph }"
        :style="resultsMainStyle"
      >
        <div v-if="showResultText" class="review-block review-text-block">
          <div class="review-text-head">
            <h3>原文展示区</h3>
          </div>
          <div class="review-original source-text">
            <template v-for="(part, idx) in annotatedParts" :key="idx">
              <template v-if="part.type === 'text'">{{ part.text }}</template>
              <template v-else>
                <mark class="annotation-mark" :class="tagTone(propTagById.get(part.propId))">{{ part.label }}</mark><span class="annotation-text" :class="tagTone(propTagById.get(part.propId))">{{ part.text }}</span>
              </template>
            </template>
          </div>
        </div>

        <div
          v-if="showResultText && showResultGraph"
          class="resize-handle resize-handle--row"
          @pointerdown="startResultStackResize('main', $event)"
        ></div>

        <div v-if="showResultGraph" class="review-block review-graph-block">
          <div class="review-block-title">
            <h3>图示区</h3>
          </div>
          <component
            :is="GraphCanvas"
            v-if="showGraph && GraphCanvas"
            :key="`${currentDocId}-${selectedKey}`"
            :propositions="activeData.propositions"
            :relations="activeData.relations"
            :active-relation-id="activeRelationId"
            :active-relation-key="activeRelationKey"
            :layout-override="activeData.graphLayout"
          />
        </div>
      </main>

      <div class="results-sidebar-gap" aria-hidden="true"></div>

      <aside class="review-sidebar">
        <h3>标注员列表</h3>
        <div class="review-sidebar-list">
          <button
            v-for="item in sidebarItems"
            :key="item.key"
            type="button"
            class="review-sidebar-item"
            :class="{ active: selectedKey === item.key }"
            @click="selectedKey = item.key"
          >
            <span class="review-sidebar-icon">{{ item.icon }}</span>
            <span class="review-sidebar-meta">
              <span class="review-sidebar-label">{{ item.label }}</span>
              <span class="review-sidebar-count">{{ item.countText }}</span>
            </span>
          </button>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElLoading, ElMessage, ElTable, ElTableColumn } from 'element-plus'
import client from '../api/client'
import { tagTone } from '../teaching/shared'
import { useAuthStore } from '../stores/auth'
import { buildAnnotatedParts, circledNo, relationDisplayRows, relationSemanticKey } from '../utils/reviewHelpers'
import { canAccessAllTaskResults, exportTaskZip, resolveExportAnnotatorId } from '../utils/taskZipExport'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const taskId = computed(() => Number(route.params.taskId))
const resultPanelOptions = [
  { value: 'propositions', label: '要素列表' },
  { value: 'relations', label: '关系列表' },
  { value: 'text', label: '原文展示区' },
  { value: 'graph', label: '图示区' }
]

const review = ref(null)
const taskDetail = ref(null)
const currentDocId = ref(null)
const selectedKey = ref('')
const resultLayoutPreset = ref('standard')
const visibleResultPanels = ref(resultPanelOptions.map((panel) => panel.value))

function applyResultPreset(mode) {
  resultLayoutPreset.value = mode
  if (mode === 'text') {
    visibleResultPanels.value = ['propositions', 'relations', 'text']
  } else if (mode === 'graph') {
    visibleResultPanels.value = ['text', 'graph']
  } else {
    visibleResultPanels.value = resultPanelOptions.map((panel) => panel.value)
  }
}
const resultWorkspaceSizes = reactive({ lists: 300, proposition: 300, text: 320 })
const activeResultResize = ref(null)
const exportMessage = ref('')
const exporting = ref(false)
const showGraph = ref(false)
const GraphCanvas = shallowRef(null)
const activeRelationId = ref('')

const currentDoc = computed(() => review.value?.documents.find((d) => d.document.id === currentDocId.value))
function openComparison() {
  router.push({
    path: `/review/${taskId.value}/compare`,
    query: { docId: currentDocId.value, select: 'final', return: 'results' }
  })
}
const showResultPropositions = computed(() => visibleResultPanels.value.includes('propositions'))
const showResultRelations = computed(() => visibleResultPanels.value.includes('relations'))
const showResultText = computed(() => visibleResultPanels.value.includes('text'))
const showResultGraph = computed(() => visibleResultPanels.value.includes('graph'))
const showResultLists = computed(() => showResultPropositions.value || showResultRelations.value)
const showResultMain = computed(() => showResultText.value || showResultGraph.value)
const resultsBodyStyle = computed(() => {
  const columns = []
  if (showResultLists.value) {
    columns.push(showResultMain.value ? `${resultWorkspaceSizes.lists}px` : 'minmax(360px, 1fr)')
  }
  if (showResultLists.value && showResultMain.value) columns.push('14px')
  if (showResultMain.value) columns.push('minmax(360px, 1fr)')
  columns.push('14px', '240px')
  return { gridTemplateColumns: columns.join(' '), columnGap: '0' }
})
const resultPropositionStyle = computed(() => {
  if (!showResultPropositions.value || !showResultRelations.value) return { flex: '1 1 0' }
  return { flex: `0 0 ${resultWorkspaceSizes.proposition}px` }
})
const resultsMainStyle = computed(() => {
  if (showResultText.value && showResultGraph.value) {
    return { gridTemplateRows: `${resultWorkspaceSizes.text}px 14px minmax(240px, 1fr)`, rowGap: '0' }
  }
  return { gridTemplateRows: 'minmax(0, 1fr)', rowGap: '0' }
})

const annotatorNameMap = computed(() => {
  const map = new Map()
  for (const a of taskDetail.value?.annotators || []) {
    map.set(a.id, a.realName || a.username)
  }
  return map
})

const exportAnnotatorId = computed(() => resolveExportAnnotatorId(taskDetail.value, auth.user))

const visibleAnnotatorResults = computed(() => {
  const results = currentDoc.value?.annotatorResults || []
  const scopeId = exportAnnotatorId.value
  if (scopeId == null) return results
  return results.filter((r) => r.userId === scopeId)
})

const sidebarItems = computed(() => {
  const items = visibleAnnotatorResults.value.map((r, index) => {
    const props = r.propositions || []
    const rels = r.relations || []
    const isMine = exportAnnotatorId.value != null && r.userId === exportAnnotatorId.value
    return {
      key: `annotator-${r.userId}`,
      label: isMine ? '我的标注' : (annotatorNameMap.value.get(r.userId) || `标注员 ${String.fromCharCode(65 + index)}`),
      icon: '👤',
      countText: `${props.length} 要素 / ${rels.length} 关系`
    }
  })
  const final = currentDoc.value?.finalResult
  if (final && typeof final === 'object' && final.propositions && final.finalResult !== false) {
    const props = final.propositions || []
    const rels = final.relations || []
    items.push({
      key: 'final',
      label: '最终裁定结果',
      icon: '✓',
      countText: `${props.length} 要素 / ${rels.length} 关系`
    })
  }
  return items
})

const activeData = computed(() => {
  if (!currentDoc.value) return { propositions: [], relations: [], graphLayout: null }
  if (selectedKey.value === 'final') {
    const f = currentDoc.value.finalResult
    return {
      propositions: f.propositions || [],
      relations: f.relations || [],
      graphLayout: f.graphLayout || null
    }
  }
  const userId = Number(selectedKey.value.replace('annotator-', ''))
  const result = visibleAnnotatorResults.value.find((r) => r.userId === userId)
  return {
    propositions: result?.propositions || [],
    relations: result?.relations || [],
    graphLayout: result?.graphLayout || null
  }
})

const annotatedParts = computed(() => {
  const content = currentDoc.value?.document?.content || ''
  return buildAnnotatedParts(content, activeData.value.propositions)
})
const propTagById = computed(() => new Map((activeData.value.propositions || []).map((p) => [p.propId, p.tag || ''])))

const relationRows = computed(() =>
  relationDisplayRows(
    activeData.value.relations || [],
    activeData.value.propositions || []
  )
)

const activeRelationKey = computed(() => {
  const relation = activeData.value.relations.find((item) => item.relId === activeRelationId.value)
  return relationSemanticKey(relation, activeData.value.relations, activeData.value.propositions)
})

const canExport = computed(() => {
  const userId = auth.user?.id
  return (
    canAccessAllTaskResults(taskDetail.value, auth.user) ||
    taskDetail.value?.annotators?.some((u) => u.id === userId)
  )
})

watch(sidebarItems, (items) => {
  if (!items.length) return
  if (!items.some((i) => i.key === selectedKey.value)) {
    selectedKey.value = items[0].key
  }
})

async function waitForLayout() {
  await nextTick()
  await new Promise((resolve) => {
    requestAnimationFrame(() => requestAnimationFrame(resolve))
  })
}

async function refreshGraph() {
  showGraph.value = false
  if (!showResultGraph.value || !selectedKey.value || !activeData.value.propositions?.length) return
  await waitForLayout()
  if (!GraphCanvas.value) {
    GraphCanvas.value = (await import('../components/GraphCanvas.vue')).default
  }
  showGraph.value = true
}

function normalizeVisibleResultPanels(value) {
  if (value?.length) return
  visibleResultPanels.value = ['text']
  ElMessage.info('至少保留一个结果区域')
}

function clampResultSize(value, min, max) {
  return Math.max(min, Math.min(max, value))
}

function startResultColumnResize(event) {
  event.preventDefault()
  stopResultResize()
  activeResultResize.value = {
    kind: 'column',
    startX: event.clientX,
    startSize: resultWorkspaceSizes.lists
  }
  window.addEventListener('pointermove', moveResultResize)
  window.addEventListener('pointerup', stopResultResize)
  document.body.classList.add('resizing-workspace')
}

function startResultStackResize(target, event) {
  event.preventDefault()
  stopResultResize()
  activeResultResize.value = {
    kind: 'stack',
    target,
    startY: event.clientY,
    startSize: target === 'lists' ? resultWorkspaceSizes.proposition : resultWorkspaceSizes.text
  }
  window.addEventListener('pointermove', moveResultResize)
  window.addEventListener('pointerup', stopResultResize)
  document.body.classList.add('resizing-workspace')
}

function moveResultResize(event) {
  const state = activeResultResize.value
  if (!state) return
  if (state.kind === 'column') {
    resultWorkspaceSizes.lists = clampResultSize(state.startSize + event.clientX - state.startX, 240, 560)
    return
  }
  const nextSize = state.startSize + event.clientY - state.startY
  if (state.target === 'lists') {
    resultWorkspaceSizes.proposition = clampResultSize(nextSize, 160, 620)
  } else {
    resultWorkspaceSizes.text = clampResultSize(nextSize, 180, 680)
  }
}

function stopResultResize() {
  if (!activeResultResize.value) return
  activeResultResize.value = null
  window.removeEventListener('pointermove', moveResultResize)
  window.removeEventListener('pointerup', stopResultResize)
  document.body.classList.remove('resizing-workspace')
}

function focusRelation(row) {
  activeRelationId.value = row?.relId || ''
}

function relationRowClassName({ row }) {
  return row.relId === activeRelationId.value ? 'active-relation-row' : ''
}

watch([currentDocId, selectedKey], () => {
  activeRelationId.value = ''
})

watch([currentDocId, selectedKey, () => activeData.value.propositions.length, showResultGraph], refreshGraph, { flush: 'post' })

watch(
  () => route.query.dataId,
  (dataId) => {
    if (!dataId || !review.value?.documents?.length) return
    const docId = Number(dataId)
    const exists = review.value.documents.some((d) => d.document.id === docId)
    if (exists) currentDocId.value = docId
  }
)

function resolveInitialDocId(reviewData) {
  const queryDocId = route.query.dataId ? Number(route.query.dataId) : null
  if (queryDocId != null) {
    const matched = reviewData.documents.find((d) => d.document.id === queryDocId)
    if (matched) return matched.document.id
  }
  return reviewData.documents[0]?.document.id ?? null
}

async function load() {
  showGraph.value = false
  const [reviewData, detail] = await Promise.all([
    client.get(`/reviews/${taskId.value}`),
    client.get(`/tasks/${taskId.value}`)
  ])
  review.value = reviewData
  taskDetail.value = detail
  currentDocId.value = resolveInitialDocId(reviewData)
  if (sidebarItems.value.length) {
    selectedKey.value = sidebarItems.value.find((i) => i.key === 'final')?.key || sidebarItems.value[0].key
  }
}

async function exportData() {
  if (!canExport.value || exporting.value) return
  exporting.value = true
  exportMessage.value = ''
  const loading = ElLoading.service({
    lock: true,
    text: '正在准备导出…',
    background: 'rgba(255,255,255,0.7)'
  })
  try {
    const savedName = await exportTaskZip({
      review: review.value,
      taskDetail: taskDetail.value,
      currentDocId: currentDocId.value,
      annotatorId: exportAnnotatorId.value,
      onProgress: (text) => {
        if (text) loading.setText(text)
      }
    })
    exportMessage.value = `已保存：${savedName}`
    ElMessage.success('导出完成')
  } catch (err) {
    if (err?.name === 'AbortError') return
    ElMessage.error(err?.message || '导出失败')
  } finally {
    loading.close()
    exporting.value = false
  }
}

onMounted(load)

onUnmounted(stopResultResize)
</script>

<style scoped>
.results-page .review-header-right {
  flex-wrap: wrap;
  row-gap: 8px;
}

.results-panel-select {
  width: 178px;
}

.results-resizable-body,
.results-resizable-stack,
.results-resizable-main {
  gap: 0;
}

.results-resizable-stack > .review-block,
.results-resizable-main > .review-block {
  min-height: 0;
}

.results-relation-list-block {
  flex: 1 1 0;
}

.results-column-resize {
  min-height: 0;
  margin: 0;
}

.results-sidebar-gap {
  width: 14px;
}

.results-resizable-body > .review-sidebar {
  width: 240px;
  max-width: 240px;
}

.results-alert {
  flex-shrink: 0;
  margin: 0 14px 10px;
}

.review-sidebar-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}

.review-sidebar-label {
  line-height: 1.3;
}

.review-sidebar-count {
  font-size: 11px;
  font-weight: 400;
  color: #64748b;
}

.review-sidebar-item.active .review-sidebar-count {
  color: #175cd3;
}

.review-relation-table :deep(.el-table__body tr) {
  cursor: pointer;
}

.review-relation-table :deep(.el-table__body tr.active-relation-row > td.el-table__cell) {
  background: #eaf2ff;
}
</style>
