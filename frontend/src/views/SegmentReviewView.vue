<template>
  <div v-if="review" class="review-page segment-review-page">
    <header class="review-header">
      <div class="review-header-left">
        <el-button class="review-back-btn" @click="goHeaderBack">← {{ compareMode ? '返回切割裁定' : '返回文书列表' }}</el-button>
        <span class="mf-wb-badge">{{ compareMode ? '切割结果比对' : '文本切割裁定' }}</span>
        <h1>{{ currentDoc?.document?.title || '选择文书' }}</h1>
      </div>
      <div class="review-header-right">
        <el-button v-if="currentDoc && !compareMode" type="primary" plain @click="compareMode = true">多人差异比对</el-button>
        <el-select
          v-model="currentDocId"
          class="review-doc-select"
          placeholder="切换文书"
          @change="selectDefaultVersion"
        >
          <el-option
            v-for="item in review.documents"
            :key="item.document.id"
            :label="item.document.title"
            :value="item.document.id"
          />
        </el-select>
      </div>
    </header>

    <div v-if="currentDoc && compareMode" ref="compareWorkspace" class="segment-compare-workspace" :style="compareWorkspaceStyle">
      <div class="segment-compare-toolbar">
        <span class="segment-compare-toolbar-label">比对版本</span>
        <el-select v-model="compareLeftKey" size="small" class="segment-compare-select" placeholder="选择标注员1">
          <el-option v-for="item in comparisonVersions" :key="item.key" :label="item.label" :value="item.key" :disabled="item.key === compareRightKey" />
        </el-select>
        <el-button size="small" @click="swapComparison" :disabled="!compareLeftKey || !compareRightKey">交换</el-button>
        <el-select v-model="compareRightKey" size="small" class="segment-compare-select" placeholder="选择标注员2">
          <el-option v-for="item in comparisonVersions" :key="item.key" :label="item.label" :value="item.key" :disabled="item.key === compareLeftKey" />
        </el-select>
        <el-checkbox v-model="onlyDifferent">只显示不一致内容</el-checkbox>
      </div>
      <section v-for="side in compareSides.slice(0, 1)" :key="side.key" class="segment-compare-source review-block" :class="`segment-compare-source--${side.key}`">
        <header class="compare-panel-header">
          <strong><span class="segment-side-dot"></span>{{ side.label }}</strong>
          <el-tag size="small">{{ side.propositions.length }} 个要素</el-tag>
        </header>
        <div :ref="(el) => setCompareSourceRef(side.key, el)" class="review-original source-text segment-review-source" @scroll="syncCompareScroll(side.key)">
          <template v-for="(part, idx) in side.parts" :key="`${side.key}-${idx}`">
            <span v-if="part.props.length && !(onlyDifferent && part.props.every((p) => !p.diff))" class="segment-overlap-part" :class="{ 'is-different': part.props.some((p) => p.diff), 'is-same': part.props.every((p) => !p.diff) }" :data-range="`${part.start}-${part.end}`" :data-prop-ranges="part.props.map((p) => `${p.startPos}-${p.endPos}`).join('|')">
              <span class="segment-overlap-labels"><mark v-for="prop in part.props.filter((item) => !onlyDifferent || item.diff)" :key="prop.uid" class="annotation-mark" :class="{ 'is-consistent': !prop.diff }" :data-prop-id="prop.uid">{{ prop.label }}</mark></span><span class="annotation-text">{{ part.text }}</span>
            </span><template v-else>{{ part.text }}</template>
          </template>
        </div>
      </section>
      <section v-for="side in compareSides.slice(1)" :key="`${side.key}-duplicate`" class="segment-compare-source review-block segment-compare-source--duplicate" :class="`segment-compare-source--${side.key}`">
        <header class="compare-panel-header">
          <strong><span class="segment-side-dot"></span>{{ side.label }}</strong>
          <el-tag size="small">{{ side.propositions.length }} 个要素</el-tag>
        </header>
        <div :ref="(el) => setCompareSourceRef(side.key, el)" class="review-original source-text segment-review-source" @scroll="syncCompareScroll(side.key)">
          <template v-for="(part, idx) in side.parts" :key="`${side.key}-resize-${idx}`">
            <span v-if="part.props.length && !(onlyDifferent && part.props.every((p) => !p.diff))" class="segment-overlap-part" :data-prop-ranges="part.props.map((p) => `${p.startPos}-${p.endPos}`).join('|')"><span class="segment-overlap-labels"><mark v-for="prop in part.props.filter((item) => !onlyDifferent || item.diff)" :key="prop.uid" class="annotation-mark" :class="{ 'is-consistent': !prop.diff }">{{ prop.label }}</mark></span><span class="annotation-text">{{ part.text }}</span></span><template v-else>{{ part.text }}</template>
          </template>
        </div>
      </section>
      <div class="resize-handle resize-handle--column segment-compare-resize" @pointerdown="startCompareResize($event)"></div>
      <section class="segment-diff-panel review-block">
        <header class="compare-panel-header">
          <strong>文本切割比对</strong>
          <span>{{ compareSummary.same }} 一致 / {{ compareSummary.different }} 不一致</span>
        </header>
        <div class="segment-diff-list">
          <button v-for="row in visibleCompareRows" :key="row.key" type="button" class="segment-diff-row" :class="{ 'is-same': row.exact }" @click="focusCompareRow(row)">
            <div class="segment-diff-row-head"><el-tag size="small" :type="row.exact ? 'success' : 'danger'" effect="plain">{{ row.statusLabel }}</el-tag></div>
            <p><b class="segment-left-text">{{ compareSides[0]?.label || '标注员1' }}：</b>{{ row.left?.text || '未切割' }}</p><p><b class="segment-right-text">{{ compareSides[1]?.label || '标注员2' }}：</b>{{ row.right?.text || '未切割' }}</p>
          </button>
          <el-empty v-if="!visibleCompareRows.length" :description="onlyDifferent ? '暂无不一致切割' : '暂无文本切割'" :image-size="64" />
        </div>
      </section>
    </div>

    <div v-else-if="currentDoc" class="review-body segment-resizable-body" :style="segmentBodyStyle">
      <aside class="review-lists segment-review-lists">
        <div class="review-block segment-proposition-block">
          <div class="segment-block-head">
            <h3>要素列表</h3>
            <el-tag size="small">{{ propositions.length }}</el-tag>
          </div>
          <el-table :data="propositions" size="small" stripe empty-text="暂无要素" @row-click="focusProposition">
            <el-table-column label="序号" width="72" align="center" header-align="center">
              <template #default="{ row }">{{ circledNo(row) }}</template>
            </el-table-column>
            <el-table-column prop="text" label="内容" min-width="120" align="center" header-align="center" show-overflow-tooltip />
          </el-table>
        </div>
      </aside>

      <div
        class="resize-handle resize-handle--column segment-column-resize"
        @pointerdown="startSegmentResize"
      ></div>

      <main class="review-main graph-collapsed segment-review-main">
        <div class="review-block review-text-block">
          <div class="review-text-head">
            <h3>原文展示区</h3>
            <el-tag :type="currentDoc.allAnnotatorsSubmitted ? 'success' : 'warning'" size="small">
              {{ currentDoc.allAnnotatorsSubmitted ? '可裁定' : '等待全员提交' }}
            </el-tag>
          </div>
          <div
            ref="sourceEl"
            class="review-original source-text segment-review-source"
          >
            <template v-for="(part, idx) in annotatedParts" :key="idx">
              <template v-if="part.type === 'text'">{{ part.text }}</template>
              <template v-else>
                <mark class="annotation-mark" :data-prop-id="part.propId">{{ part.label }}</mark><span class="annotation-text" :data-prop-id="part.propId">{{ part.text }}</span>
              </template>
            </template>
          </div>
        </div>
      </main>

      <div class="segment-sidebar-gap" aria-hidden="true"></div>

      <aside class="review-sidebar">
        <h3>标注员列表</h3>
        <div class="review-sidebar-list">
          <button
            v-for="item in sidebarItems"
            :key="item.key"
            type="button"
            class="review-sidebar-item segment-sidebar-item"
            :class="{ active: selectedKey === item.key }"
            @click="selectSidebarItem(item)"
          >
            <span class="review-sidebar-icon">{{ item.icon }}</span>
            <span class="segment-sidebar-meta">
              <span class="segment-sidebar-label">{{ item.label }}</span>
              <span class="segment-sidebar-count">{{ item.countText }}</span>
            </span>
          </button>
        </div>

        <footer v-if="showPendingActions" class="review-actions review-sidebar-actions">
          <p class="review-action-hint">当前统一切割结果尚未最终确认，确认后所有标注者都将使用该文本切割。</p>
          <el-button @click="cancelPending">取消</el-button>
          <el-button @click="partialModify">继续修改</el-button>
          <el-button type="primary" :disabled="!canConfirmFinal" @click="confirmFinal">确认</el-button>
        </footer>
        <footer v-else class="review-actions review-sidebar-actions">
          <p v-if="hasPartialSubmission" class="review-action-hint">
            已提交 {{ submittedAnnotatorCount }}/{{ annotatorCount }}，可部分修改或不予采纳；全部提交后才可全部采纳或确认最终结果。
          </p>
          <el-button :disabled="!canAdopt" @click="adopt">全部采纳</el-button>
          <el-button type="danger" :disabled="!canReject" @click="openRejectDialog">不予采纳</el-button>
          <el-button type="primary" :disabled="!canModify" @click="partialModify">部分修改</el-button>
        </footer>
      </aside>
    </div>

    <el-dialog
      v-model="rejectDialogVisible"
      title="不予采纳"
      width="520px"
      class="reject-reason-dialog"
      :close-on-click-modal="true"
      destroy-on-close
      @closed="resetRejectDialog"
    >
      <p class="reject-dialog-hint">请填写不予采纳理由，标注员将看到该理由并重新切割。</p>
      <el-input
        v-model="rejectReasonInput"
        type="textarea"
        class="reject-dialog-textarea"
        :rows="4"
        placeholder="请输入理由..."
        resize="none"
      />
      <template #footer>
        <el-button @click="rejectDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="rejectSubmitting" @click="confirmReject">确认退回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { buildAnnotatedParts, circledNo } from '../utils/reviewHelpers'

const route = useRoute()
const router = useRouter()
const taskId = Number(route.params.taskId)

const review = ref(null)
const currentDocId = ref(null)
const selectedKey = ref('')
const propositions = ref([])
const sourceEl = ref(null)
const rejectDialogVisible = ref(false)
const rejectReasonInput = ref('')
const rejectSubmitting = ref(false)
const segmentListWidth = ref(300)
const activeSegmentResize = ref(null)
const compareMode = ref(route.query.compare === '1')
const compareSourceRefs = ref({ left: null, right: null })
const compareLeftKey = ref('')
const compareRightKey = ref('')
const onlyDifferent = ref(false)
const compareScrollSource = ref('')
const compareWorkspace = ref(null)
const compareSourceWidth = ref(null)
const activeCompareResize = ref(null)

const currentDoc = computed(() =>
  review.value?.documents?.find((d) => d.document.id === currentDocId.value)
)
const segmentBodyStyle = computed(() => ({
  gridTemplateColumns: `${segmentListWidth.value}px 14px minmax(360px, 1fr) 14px 240px`,
  columnGap: '0'
}))
const compareWorkspaceStyle = computed(() => {
  const source = compareSourceWidth.value == null ? 'minmax(260px, 1fr)' : `${compareSourceWidth.value}px`
  return { gridTemplateColumns: `${source} ${source} 14px minmax(300px, 1.1fr)`, columnGap: '0' }
})

const annotatorCount = computed(() => currentDoc.value?.annotatorCount || 0)
const submittedAnnotatorCount = computed(() => currentDoc.value?.submittedAnnotatorCount || 0)
const allAnnotatorsSubmitted = computed(() => Boolean(currentDoc.value?.allAnnotatorsSubmitted))
const hasPartialSubmission = computed(() =>
  submittedAnnotatorCount.value > 0 && !allAnnotatorsSubmitted.value
)

const hasFinal = computed(() =>
  Boolean(currentDoc.value?.finalSegmentation && typeof currentDoc.value.finalSegmentation === 'object')
)

const selectedResult = computed(() =>
  currentDoc.value?.segmentationResults?.find((r) => `annotator-${r.userId}` === selectedKey.value)
)

const selectedFinal = computed(() => selectedKey.value === 'final' && hasFinal.value)
const pendingFinal = computed(() => selectedFinal.value && !currentDoc.value?.finalConfirmed)

const sidebarItems = computed(() => {
  const results = currentDoc.value?.segmentationResults || []
  const items = results.map((result, index) => ({
    key: `annotator-${result.userId}`,
    label: annotatorName(result.userId, index),
    icon: '👤',
    type: 'annotator',
    result,
    countText: `${result.propositions?.length || 0} 个要素${result.draft ? ' / 草稿' : ''}`
  }))
  if (hasFinal.value) {
    const finalResult = currentDoc.value.finalSegmentation
    items.push({
      key: 'final',
      label: currentDoc.value.finalConfirmed ? '统一切割结果' : '统一切割结果（待确认）',
      icon: currentDoc.value.finalConfirmed ? '✓' : '⏳',
      type: 'final',
      countText: `${finalResult.propositions?.length || 0} 个要素`
    })
  }
  return items
})

const canDecide = computed(() => !currentDoc.value?.finalConfirmed)
const canAdopt = computed(() =>
  canDecide.value && allAnnotatorsSubmitted.value && selectedResult.value && !selectedResult.value.draft
)
const canReject = computed(() =>
  canDecide.value && selectedResult.value && !selectedResult.value.draft
)
const canModify = computed(() =>
  canDecide.value && ((Boolean(selectedResult.value) && !selectedResult.value.draft) || selectedFinal.value)
)
const showPendingActions = computed(() => pendingFinal.value)
const canConfirmFinal = computed(() => showPendingActions.value && allAnnotatorsSubmitted.value)

const annotatedParts = computed(() =>
  buildAnnotatedParts(currentDoc.value?.document?.content || '', propositions.value)
)

const comparisonVersions = computed(() => {
  const items = (currentDoc.value?.segmentationResults || []).filter((result) => !result.draft).map((result, index) => ({
    key: `annotator-${result.userId}`,
    label: annotatorName(result.userId, index),
    result
  }))
  const final = currentDoc.value?.finalSegmentation
  if (final && typeof final === 'object' && Array.isArray(final.propositions)) {
    items.push({
      key: 'final',
      label: currentDoc.value?.finalConfirmed ? '最终裁定结果' : '裁定结果（临时）',
      result: final
    })
  }
  return items
})
const compareDataForKey = (key) => comparisonVersions.value.find((item) => item.key === key)?.result || { propositions: [] }
const compareSides = computed(() => {
  const left = compareDataForKey(compareLeftKey.value)
  const right = compareDataForKey(compareRightKey.value)
  const leftProps = clonePropositions(left.propositions)
  const rightProps = clonePropositions(right.propositions)
  const leftLabel = comparisonVersions.value.find((item) => item.key === compareLeftKey.value)?.label || '标注员1'
  const rightLabel = comparisonVersions.value.find((item) => item.key === compareRightKey.value)?.label || '标注员2'
  return [
    { key: 'left', label: leftLabel, propositions: leftProps, parts: buildCompareParts(leftProps, rightProps) },
    { key: 'right', label: rightLabel, propositions: rightProps, parts: buildCompareParts(rightProps, leftProps) }
  ]
})
const allCompareRows = computed(() => {
  const left = compareSides.value[0]?.propositions || []
  const right = compareSides.value[1]?.propositions || []
  const rangeOf = (p) => `${p.startPos}:${p.endPos}`
  const textOf = (p) => currentDoc.value?.document?.content?.slice(p.startPos, p.endPos) || p.text || ''
  const decorate = (p, i, side) => ({ ...p, text: textOf(p), uid: `${side}-${i}`, key: rangeOf(p) })
  const leftMap = new Map(left.map((p, i) => [rangeOf(p), decorate(p, i, 'left')]))
  const rightMap = new Map(right.map((p, i) => [rangeOf(p), decorate(p, i, 'right')]))
  const rows = [...new Set([...leftMap.keys(), ...rightMap.keys()])].map((key) => {
    const l = leftMap.get(key); const r = rightMap.get(key)
    const exact = Boolean(l && r)
    return { key, left: l, right: r, exact, statusLabel: exact ? '一致' : l ? '仅左侧标注' : '仅右侧标注', rangeLabel: `${l?.startPos ?? r?.startPos}-${l?.endPos ?? r?.endPos}` }
  })
  return rows.sort((a, b) => {
    if (a.exact !== b.exact) return a.exact ? 1 : -1
    return (Number(a.left?.startPos ?? a.right?.startPos) || 0) - (Number(b.left?.startPos ?? b.right?.startPos) || 0)
  })
})
const visibleCompareRows = computed(() => onlyDifferent.value ? allCompareRows.value.filter((row) => !row.exact) : allCompareRows.value)
const compareSummary = computed(() => ({
  leftTotal: compareSides.value[0]?.propositions.length || 0,
  rightTotal: compareSides.value[1]?.propositions.length || 0,
  same: allCompareRows.value.filter((row) => row.exact).length,
  different: allCompareRows.value.filter((row) => !row.exact).length
}))

function buildCompareParts(props, otherProps) {
  const content = currentDoc.value?.document?.content || ''
  const valid = props.filter((p) => p.startPos != null && p.endPos > p.startPos)
  const boundaries = [...new Set([0, content.length, ...valid.flatMap((p) => [Math.max(0, p.startPos), Math.min(content.length, p.endPos)])])].sort((a, b) => a - b)
  const keyOf = (p) => `${p.startPos}:${p.endPos}`
  const otherKeys = new Set(otherProps.map(keyOf))
  return boundaries.slice(0, -1).map((start, i) => {
    const end = boundaries[i + 1]
    const active = valid.filter((p) => p.startPos < end && p.endPos > start)
    return { start, end, text: content.slice(start, end), props: active.map((p, j) => ({ ...p, uid: `${start}-${end}-${j}`, label: p.propId || `P${p.sequenceNo || ''}`, diff: !otherKeys.has(keyOf(p)) })) }
  }).filter((part) => part.text)
}

function setCompareSourceRef(key, el) { compareSourceRefs.value[key] = el }
function syncCompareScroll(sourceKey) {
  if (compareScrollSource.value) return
  const source = compareSourceRefs.value[sourceKey]
  const targetKey = sourceKey === 'left' ? 'right' : 'left'
  const target = compareSourceRefs.value[targetKey]
  if (!source || !target) return
  compareScrollSource.value = sourceKey
  target.scrollTop = source.scrollTop
  target.scrollLeft = source.scrollLeft
  requestAnimationFrame(() => { compareScrollSource.value = '' })
}
function startCompareResize(event) {
  event.preventDefault()
  stopCompareResize()
  const panel = compareWorkspace.value?.querySelector('.segment-compare-source--left')
  activeCompareResize.value = { startX: event.clientX, startSize: panel?.getBoundingClientRect().width || 300 }
  window.addEventListener('pointermove', moveCompareResize)
  window.addEventListener('pointerup', stopCompareResize)
  document.body.classList.add('resizing-workspace')
}
function moveCompareResize(event) {
  const state = activeCompareResize.value
  if (!state) return
  const width = compareWorkspace.value?.clientWidth || window.innerWidth
  const max = Math.max(260, (width - 14 - 300) / 2)
  const delta = event.clientX - state.startX
  compareSourceWidth.value = Math.max(260, Math.min(max, state.startSize + delta / 2))
}
function stopCompareResize() {
  if (!activeCompareResize.value) return
  activeCompareResize.value = null
  window.removeEventListener('pointermove', moveCompareResize)
  window.removeEventListener('pointerup', stopCompareResize)
  document.body.classList.remove('resizing-workspace')
}
function focusCompareRow(row) {
  let primaryTarget = null
  for (const [key, prop] of [['left', row.left], ['right', row.right]]) {
    if (!prop) continue
    const container = compareSourceRefs.value[key]
    const range = `${prop.startPos}-${prop.endPos}`
    const target = Array.from(container?.querySelectorAll('[data-prop-ranges]') || [])
      .find((el) => el.dataset.propRanges?.split('|').includes(range))
    if (!target) continue
    container.querySelectorAll('.annotation-text.locating, .annotation-mark.locating').forEach((el) => el.classList.remove('locating'))
    target.querySelectorAll('.annotation-text, .annotation-mark').forEach((el) => el.classList.add('locating'))
    window.setTimeout(() => target.querySelectorAll('.annotation-text, .annotation-mark').forEach((el) => el.classList.remove('locating')), 1600)
    if (!primaryTarget || key === 'left') primaryTarget = target
  }
  if (primaryTarget) {
    const container = primaryTarget.closest('.segment-review-source')
    if (container) {
      const targetRect = primaryTarget.getBoundingClientRect()
      const containerRect = container.getBoundingClientRect()
      const top = container.scrollTop + targetRect.top - containerRect.top - (container.clientHeight - targetRect.height) / 2
      container.scrollTo({ top: Math.max(0, top), behavior: 'smooth' })
    }
  }
}

function swapComparison() {
  const left = compareLeftKey.value
  compareLeftKey.value = compareRightKey.value
  compareRightKey.value = left
}

function goHeaderBack() {
  if (compareMode.value) {
    compareMode.value = false
    return
  }
  router.push(`/tasks/${taskId}/data`)
}

watch(sidebarItems, (items) => {
  if (!items.length) {
    selectedKey.value = ''
    propositions.value = []
    return
  }
  if (!items.some((item) => item.key === selectedKey.value)) {
    selectSidebarItem(items[0])
  }
})

watch(currentDocId, initializeComparison)

function annotatorName(id, index = 0) {
  const user = review.value?.annotators?.find((u) => u.id === id)
  return user?.realName || user?.username || `标注员 ${String.fromCharCode(65 + index)}`
}

function selectSidebarItem(item) {
  if (!item) return
  selectedKey.value = item.key
  if (item.type === 'final') {
    propositions.value = clonePropositions(currentDoc.value.finalSegmentation.propositions)
  } else {
    propositions.value = clonePropositions(item.result.propositions)
  }
}

function selectDefaultVersion() {
  const items = sidebarItems.value
  const final = items.find((item) => item.type === 'final')
  selectSidebarItem(final || items[0])
}

function clonePropositions(items) {
  return JSON.parse(JSON.stringify(items || []))
}

function startSegmentResize(event) {
  event.preventDefault()
  stopSegmentResize()
  activeSegmentResize.value = {
    startX: event.clientX,
    startSize: segmentListWidth.value
  }
  window.addEventListener('pointermove', moveSegmentResize)
  window.addEventListener('pointerup', stopSegmentResize)
  document.body.classList.add('resizing-workspace')
}

function moveSegmentResize(event) {
  const state = activeSegmentResize.value
  if (!state) return
  segmentListWidth.value = Math.max(240, Math.min(560, state.startSize + event.clientX - state.startX))
}

function stopSegmentResize() {
  if (!activeSegmentResize.value) return
  activeSegmentResize.value = null
  window.removeEventListener('pointermove', moveSegmentResize)
  window.removeEventListener('pointerup', stopSegmentResize)
  document.body.classList.remove('resizing-workspace')
}

function partialModify() {
  if (!canModify.value) return
  const query = {
    mode: 'segmentation-arbitration',
    returnTo: `/segment-review/${taskId}?docId=${currentDocId.value}&select=final`
  }
  if (selectedResult.value?.userId) {
    query.fromUserId = String(selectedResult.value.userId)
  } else if (selectedFinal.value) {
    query.fromFinal = '1'
  }
  router.push({
    path: `/segment/${taskId}/${currentDocId.value}`,
    query
  })
}

function focusProposition(prop) {
  const container = sourceEl.value
  const propId = prop?.propId || (prop?.sequenceNo ? `P${prop.sequenceNo}` : '')
  if (!container || !propId) return
  const selector = `[data-prop-id="${CSS.escape(propId)}"]`
  const target = container.querySelector(`${selector}.annotation-text`) || container.querySelector(selector)
  if (!target) return
  container.querySelectorAll('.annotation-text.locating, .annotation-mark.locating').forEach((el) => {
    el.classList.remove('locating')
  })
  container.querySelectorAll(selector).forEach((el) => el.classList.add('locating'))
  target.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' })
  window.setTimeout(() => {
    container.querySelectorAll(selector).forEach((el) => el.classList.remove('locating'))
  }, 1600)
}

async function adopt() {
  if (!canAdopt.value) return
  await ElMessageBox.confirm(
    `确认采纳${annotatorName(selectedResult.value.userId)}的文本切割？`,
    '全部采纳',
    { type: 'warning' }
  )
  await client.post('/segmentation-reviews/adopt', {
    taskId,
    dataId: currentDocId.value,
    annotatorId: selectedResult.value.userId
  })
  ElMessage.success('统一文本切割已确认')
  await load()
}

async function confirmFinal() {
  if (!canConfirmFinal.value) return
  await ElMessageBox.confirm(
    '确认后所有标注者都将使用该文本切割，且不可再次修改。',
    '确认统一结果',
    { type: 'warning' }
  )
  await client.post('/segmentation-reviews/confirm', { taskId, dataId: currentDocId.value })
  ElMessage.success('统一文本切割已确认')
  await load()
  selectedKey.value = 'final'
  selectSidebarItem(sidebarItems.value.find((item) => item.key === 'final'))
}

async function cancelPending() {
  if (!showPendingActions.value) return
  await ElMessageBox.confirm('取消后将丢弃本次部分修改的统一切割草稿，是否继续？', '取消裁定', { type: 'warning' })
  await client.post('/segmentation-reviews/cancel-pending', { taskId, dataId: currentDocId.value })
  ElMessage.info('已取消待确认的统一切割结果')
  await load()
}

function openRejectDialog() {
  if (!canReject.value) return
  rejectReasonInput.value = ''
  rejectDialogVisible.value = true
}

function resetRejectDialog() {
  rejectReasonInput.value = ''
  rejectSubmitting.value = false
}

async function confirmReject() {
  const reason = rejectReasonInput.value.trim()
  if (!reason) {
    ElMessage.warning('请填写理由')
    return
  }
  rejectSubmitting.value = true
  try {
    await client.post('/segmentation-reviews/reject', {
      taskId,
      dataId: currentDocId.value,
      annotatorId: selectedResult.value.userId,
      reason
    })
    rejectDialogVisible.value = false
    ElMessage.success('已退回，等待标注员重新切割')
    await load()
  } finally {
    rejectSubmitting.value = false
  }
}

async function load() {
  review.value = await client.get(`/segmentation-reviews/${taskId}`)
  if (!currentDocId.value) {
    currentDocId.value = Number(route.query.docId) || review.value.documents[0]?.document.id
  }
  selectDefaultVersion()
  initializeComparison()
}

function initializeComparison() {
  const items = comparisonVersions.value
  if (!items.some((item) => item.key === compareLeftKey.value)) compareLeftKey.value = items[0]?.key || ''
  if (!items.some((item) => item.key === compareRightKey.value) || compareRightKey.value === compareLeftKey.value) {
    compareRightKey.value = items.find((item) => item.key !== compareLeftKey.value)?.key || ''
  }
}

onMounted(load)

onUnmounted(() => {
  stopSegmentResize()
  stopCompareResize()
})
</script>

<style scoped>
.segment-resizable-body {
  gap: 0;
}

.segment-column-resize {
  min-height: 0;
  margin: 0;
}

.segment-sidebar-gap {
  width: 14px;
}

.segment-resizable-body > .review-sidebar {
  width: 240px;
  max-width: 240px;
}

.segment-review-lists > .segment-proposition-block {
  flex: 1;
}

.segment-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}

.segment-block-head h3 {
  margin: 0;
}

.segment-sidebar-item {
  align-items: flex-start;
}

.segment-sidebar-meta {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.segment-sidebar-label,
.segment-sidebar-count {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.segment-sidebar-count {
  color: var(--ink-500);
  font-size: 12px;
  font-weight: 400;
}

.review-sidebar-item.active .segment-sidebar-count {
  color: var(--cinnabar);
}

.review-action-hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.5;
  color: #5b6b86;
}

.segment-compare-workspace {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr);
  row-gap: 14px;
  height: calc(100vh - 60px);
  padding: 16px;
  box-sizing: border-box;
  background: var(--parchment, #f5f8fd);
}
.segment-compare-toolbar { grid-column: 1 / -1; display: flex; align-items: center; flex-wrap: wrap; gap: 10px; min-height: 38px; background: #fff; border: 1px solid #dde6f3; border-radius: 12px; padding: 8px 14px; }
.segment-compare-toolbar-label { color: #5b6b86; font-size: 13px; font-weight: 600; }
.segment-compare-select { width: 190px; }
.segment-compare-source,
.segment-diff-panel { min-width: 0; min-height: 0; display: flex; flex-direction: column; }
.segment-compare-source .segment-review-source { flex: 1; overflow: auto; margin: 0; }
.segment-compare-resize { min-height: 0; margin: 0; }
.compare-panel-header { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 12px 14px; border-bottom: 1px solid #e7effa; }
.segment-compare-source--left .compare-panel-header strong,
.segment-left-text { color: #1769f5; }
.segment-compare-source--right .compare-panel-header strong,
.segment-right-text { color: #7c3aed; }
.segment-compare-source--left :deep(.segment-overlap-labels .annotation-mark) { background: #1769f5; color: #fff; }
.segment-compare-source--right :deep(.segment-overlap-labels .annotation-mark) { background: #7c3aed; color: #fff; }
.segment-side-dot { display: inline-block; width: 9px; height: 9px; border-radius: 50%; margin-right: 6px; background: currentColor; }
.segment-overlap-part { display: inline; border-radius: 3px; }
.segment-overlap-labels { display: inline-flex; vertical-align: middle; gap: 2px; margin-right: 4px; }
.segment-overlap-labels .annotation-mark { margin: 0; padding: 1px 5px; font-size: 11px; line-height: 1.3; }
.segment-overlap-labels .annotation-mark.is-consistent { background: #059669; color: #fff; }
.segment-diff-stats { display: flex; flex-wrap: wrap; gap: 8px; padding: 10px 14px; color: #5b6b86; font-size: 12px; border-bottom: 1px solid #e7effa; }
.segment-diff-list { overflow: auto; padding: 10px; }
.segment-diff-row { width: 100%; text-align: left; border: 1px solid #fde68a; border-radius: 8px; background: #fffbeb; padding: 10px 12px; margin-bottom: 8px; cursor: pointer; color: inherit; transition: all 0.14s ease; }
.segment-diff-row:hover, .segment-diff-row:focus-visible { border-color: #1769f5; box-shadow: 0 2px 10px rgba(23, 105, 245, .1); }
.segment-diff-row.is-same { border-color: #a7f3d0; background: #ecfdf5; }
.segment-diff-row.is-same:hover, .segment-diff-row.is-same:focus-visible { border-color: #059669; }
.segment-diff-row-head { display: flex; justify-content: space-between; align-items: center; color: #b45309; font-size: 12px; }
.segment-diff-row p { margin: 7px 0 0; line-height: 1.45; word-break: break-word; }
@media (max-width: 1000px) {
  .segment-compare-workspace { grid-template-columns: 1fr; height: auto; }
  .segment-compare-source { min-height: 360px; }
  .segment-diff-panel { min-height: 320px; }
}
</style>
