<template>
  <div v-if="review" class="review-page">
    <header class="review-header">
      <div class="review-header-left">
        <el-button class="review-back-btn" @click="goHeaderBack">
          ← {{ isComparePage ? (route.query.return === 'results' ? '返回定稿结果' : '返回裁定台') : '返回文书列表' }}
        </el-button>
        <span class="mf-wb-badge">{{ isComparePage ? '多人差异比对' : '冲突裁定台' }}</span>
        <h1>{{ currentDoc?.document?.title || '选择文书' }}</h1>
        <el-button v-if="guideAttachmentName" size="small" type="primary" plain @click="openAttachment">
          标注指南
        </el-button>
      </div>
      <div class="review-header-right">
        <div v-if="!isComparePage" class="mf-mode-switch" role="tablist" aria-label="裁定视图切换">
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: reviewLayoutPreset === 'standard' }"
            @click="applyReviewPreset('standard')"
          >
            完整视图
          </button>
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: reviewLayoutPreset === 'text' }"
            @click="applyReviewPreset('text')"
          >
            专注原文
          </button>
          <button
            type="button"
            class="mf-mode-btn"
            :class="{ active: reviewLayoutPreset === 'graph' }"
            @click="applyReviewPreset('graph')"
          >
            全景图谱
          </button>
        </div>
        <el-button v-if="!isComparePage" type="primary" plain @click="openComparison">多人差异比对</el-button>
        <el-select v-model="currentDocId" class="review-doc-select" placeholder="切换文书">
          <el-option
              v-for="item in review.documents"
              :key="item.document.id"
              :label="item.document.title"
              :value="item.document.id"
          />
        </el-select>
      </div>
    </header>

    <template v-if="isComparePage">
    <section class="review-compare-toolbar">
      <el-radio-group v-model="reviewViewMode" size="small" class="review-view-switch">
        <el-radio-button value="propositions">要素列表</el-radio-button>
        <el-radio-button value="relations">关系列表</el-radio-button>
        <el-radio-button value="graph">图示</el-radio-button>
      </el-radio-group>
      <el-select
        v-if="reviewViewMode !== 'graph'"
        v-model="compareCategoryFilter"
        class="review-category-filter"
        size="small"
        filterable
        placeholder="全部类别"
      >
        <el-option
          v-for="item in compareCategoryOptions"
          :key="item.value"
          :label="item.label"
          :value="item.value"
        />
      </el-select>
      <div class="review-version-picker">
        <span class="version-badge version-badge--left">A</span>
        <el-select v-model="compareLeftKey" placeholder="选择版本 A" size="small">
          <el-option v-for="item in comparisonVersions" :key="item.key" :label="item.label" :value="item.key" :disabled="item.key === compareRightKey" />
        </el-select>
      </div>
      <el-button size="small" :disabled="!compareRightKey" @click="swapComparison">交换</el-button>
      <div class="review-version-picker">
        <span class="version-badge version-badge--right">B</span>
        <el-select v-model="compareRightKey" placeholder="选择版本 B" size="small" clearable>
          <el-option v-for="item in comparisonVersions" :key="item.key" :label="item.label" :value="item.key" :disabled="item.key === compareLeftKey" />
        </el-select>
      </div>
      <el-checkbox v-if="reviewViewMode !== 'graph'" v-model="onlyDifferent">仅看不一致</el-checkbox>
      <div v-if="reviewViewMode !== 'graph'" class="review-compare-summary">
        <el-tag type="danger" effect="plain">{{ currentSummary.different }} 项差异</el-tag>
        <el-tag type="success" effect="plain">{{ currentSummary.same }} 项一致</el-tag>
      </div>
      <el-tag v-else class="review-compare-summary" type="info" effect="plain">双图并排</el-tag>
    </section>

    <main
      ref="comparisonWorkspace"
      class="review-compare-workspace"
      :class="{ 'is-graph-mode': reviewViewMode === 'graph' }"
      :style="comparisonWorkspaceStyle"
    >
      <section v-if="reviewViewMode !== 'graph'" class="compare-source-panel">
        <header class="compare-panel-header compare-source-header">
          <strong>原文</strong>
          <span class="source-legend"><i class="legend-same"></i>一致 <i class="legend-different"></i>存在差异</span>
        </header>
        <div ref="sourceEl" class="review-original compare-original source-text">
          <template v-for="(part, idx) in comparisonAnnotatedParts" :key="idx">
            <template v-if="part.type === 'text'">{{ part.text }}</template>
            <template v-else>
              <mark class="annotation-mark" :class="`comparison-${propositionStatus(part.propId)}`" :data-prop-id="part.propId">{{ part.label }}</mark><span class="annotation-text" :class="`comparison-${propositionStatus(part.propId)}`" :data-prop-id="part.propId">{{ part.text }}</span>
            </template>
          </template>
        </div>
      </section>

      <div
        v-if="reviewViewMode !== 'graph'"
        class="resize-handle resize-handle--column compare-column-resize"
        @pointerdown="startComparisonResize"
      ></div>

      <section class="compare-result-panel compare-result-panel--left">
        <header class="compare-panel-header">
          <span class="version-badge version-badge--left">A</span>
          <strong>{{ comparisonName(compareLeftKey) }}</strong>
          <span>{{ modeCount(leftComparisonData) }} 项</span>
        </header>

        <div v-if="reviewViewMode === 'propositions'" ref="leftCompareScroll" class="compare-scroll-list" @scroll="syncComparisonScroll('left')">
          <button v-for="row in visiblePropositionComparisonRows" :key="row.key" type="button" class="compare-item" :class="`is-${row.status}`" @click="focusComparedProposition(row, 'left')">
            <div class="compare-item-head">
              <strong>{{ row.left?.propId || row.right?.propId || row.key }}</strong>
              <el-tag
                size="small"
                :type="row.status === 'same' ? 'success' : 'danger'"
                effect="plain"
                :class="{ 'is-filter-hit': isMatchedComparisonTag(row.left?.tag) }"
              >
                {{ row.left?.tag || '未标注' }}
              </el-tag>
            </div>
            <p>{{ row.left?.text || '该版本无此要素' }}</p>
            <span class="compare-status">{{ comparisonStatusLabel(row.status) }}</span>
          </button>
          <el-empty v-if="!visiblePropositionComparisonRows.length" description="暂无要素" :image-size="64" />
        </div>

        <div v-else-if="reviewViewMode === 'relations'" ref="leftCompareScroll" class="compare-scroll-list" @scroll="syncComparisonScroll('left')">
          <button v-for="row in visibleRelationComparisonRows" :key="row.key" type="button" class="compare-item relation-compare-item" :class="`is-${row.status}`" @click="focusComparedRelation(row, 'left')">
            <span class="compare-member">{{ row.left?.relId || row.key }}</span>
            <div class="relation-formula-slot">
              <code v-if="row.leftFormula" class="review-formula comparison-formula">{{ row.leftFormula }}</code>
              <span v-else class="comparison-empty">该版本未标注</span>
            </div>
            <span class="compare-status">{{ comparisonStatusLabel(row.status) }}</span>
          </button>
          <el-empty v-if="!visibleRelationComparisonRows.length" description="暂无关系" :image-size="64" />
        </div>

        <component
          :is="GraphCanvas"
          v-else-if="showGraph && GraphCanvas"
          :key="`${currentDocId}-${compareLeftKey}-left`"
          :propositions="leftComparisonData.propositions"
          :relations="leftComparisonData.relations"
          :active-relation-key="activeRelationKey"
          :layout-override="leftComparisonData.graphLayout"
        />
      </section>

      <div class="compare-panel-gap" aria-hidden="true"></div>

      <section class="compare-result-panel compare-result-panel--right">
        <header class="compare-panel-header">
          <span class="version-badge version-badge--right">B</span>
          <strong>{{ comparisonName(compareRightKey) }}</strong>
          <span>{{ modeCount(rightComparisonData) }} 项</span>
        </header>

        <div v-if="reviewViewMode === 'propositions'" ref="rightCompareScroll" class="compare-scroll-list" @scroll="syncComparisonScroll('right')">
          <button v-for="row in visiblePropositionComparisonRows" :key="row.key" type="button" class="compare-item" :class="`is-${row.status}`" @click="focusComparedProposition(row, 'right')">
            <div class="compare-item-head">
              <strong>{{ row.right?.propId || row.left?.propId || row.key }}</strong>
              <el-tag
                size="small"
                :type="row.status === 'same' ? 'success' : 'danger'"
                effect="plain"
                :class="{ 'is-filter-hit': isMatchedComparisonTag(row.right?.tag) }"
              >
                {{ row.right?.tag || '未标注' }}
              </el-tag>
            </div>
            <p>{{ row.right?.text || '该版本无此要素' }}</p>
            <span class="compare-status">{{ comparisonStatusLabel(row.status) }}</span>
          </button>
          <el-empty v-if="!visiblePropositionComparisonRows.length" description="暂无要素" :image-size="64" />
        </div>

        <div v-else-if="reviewViewMode === 'relations'" ref="rightCompareScroll" class="compare-scroll-list" @scroll="syncComparisonScroll('right')">
          <button v-for="row in visibleRelationComparisonRows" :key="row.key" type="button" class="compare-item relation-compare-item" :class="`is-${row.status}`" @click="focusComparedRelation(row, 'right')">
            <span class="compare-member">{{ row.right?.relId || row.key }}</span>
            <div class="relation-formula-slot">
              <code v-if="row.rightFormula" class="review-formula comparison-formula">{{ row.rightFormula }}</code>
              <span v-else class="comparison-empty">该版本未标注</span>
            </div>
            <span class="compare-status">{{ comparisonStatusLabel(row.status) }}</span>
          </button>
          <el-empty v-if="!visibleRelationComparisonRows.length" description="暂无关系" :image-size="64" />
        </div>

        <component
          :is="GraphCanvas"
          v-else-if="showGraph && GraphCanvas"
          :key="`${currentDocId}-${compareRightKey}-right`"
          :propositions="rightComparisonData.propositions"
          :relations="rightComparisonData.relations"
          :active-relation-key="activeRelationKey"
          :layout-override="rightComparisonData.graphLayout"
        />
      </section>
    </main>
    </template>

    <div v-else class="review-body review-resizable-body" :style="reviewBodyStyle">
      <aside v-if="showReviewLists" class="review-lists review-resizable-stack">
        <div v-if="showReviewPropositions" class="review-block" :style="reviewPropositionStyle">
          <h3>要素列表</h3>
          <el-table :data="activeData.propositions" size="small" stripe empty-text="暂无要素" @row-click="focusProposition">
            <el-table-column label="序号" width="54" align="center" header-align="center">
              <template #default="{ row }">{{ circledNo(row) }}</template>
            </el-table-column>
            <el-table-column prop="text" label="内容" min-width="120" align="center" header-align="center" show-overflow-tooltip />
            <el-table-column prop="tag" label="类型" width="72" align="center" header-align="center" />
          </el-table>
        </div>

        <div
          v-if="showReviewPropositions && showReviewRelations"
          class="resize-handle resize-handle--row"
          @pointerdown="startReviewStackResize('lists', $event)"
        ></div>

        <div v-if="showReviewRelations" class="review-block review-relation-list-block">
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
              <template #default="{ row }"><code class="review-formula">{{ row.formula }}</code></template>
            </el-table-column>
            <el-table-column label="类型" width="58" align="center" header-align="center">
              <template #default="{ row }">{{ row.typeText }}</template>
            </el-table-column>
          </el-table>
        </div>
      </aside>

      <div
        v-if="showReviewLists && showReviewMain"
        class="resize-handle resize-handle--column review-column-resize"
        @pointerdown="startReviewColumnResize"
      ></div>

      <main
        v-if="showReviewMain"
        class="review-main review-resizable-main"
        :class="{ 'graph-collapsed': !showReviewGraph }"
        :style="reviewMainStyle"
      >
        <div v-if="showReviewText" class="review-block review-text-block">
          <div class="review-text-head">
            <h3>原文展示区</h3>
          </div>
          <div ref="sourceEl" class="review-original source-text">
            <template v-for="(part, idx) in annotatedParts" :key="idx">
              <template v-if="part.type === 'text'">{{ part.text }}</template>
              <template v-else>
                <mark class="annotation-mark" :class="tagTone(propTagById.get(part.propId))" :data-prop-id="part.propId">{{ part.label }}</mark><span class="annotation-text" :class="tagTone(propTagById.get(part.propId))" :data-prop-id="part.propId">{{ part.text }}</span>
              </template>
            </template>
          </div>
        </div>

        <div
          v-if="showReviewText && showReviewGraph"
          class="resize-handle resize-handle--row"
          @pointerdown="startReviewStackResize('main', $event)"
        ></div>

        <div v-if="showReviewGraph" class="review-block review-graph-block">
          <div class="review-block-title"><h3>图示区</h3></div>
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

      <div class="review-sidebar-gap" aria-hidden="true"></div>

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
            <span>{{ item.label }}</span>
          </button>
        </div>
        <footer v-if="showPendingActions" class="review-actions review-sidebar-actions">
          <p v-if="!allAnnotatorsSubmitted" class="review-action-hint">尚有 {{ pendingAnnotatorHint }} 未提交</p>
          <el-button @click="cancelPending">取消</el-button>
          <el-button @click="partialModify">继续修改</el-button>
          <el-button type="primary" :disabled="!canConfirmFinal" @click="confirmFinal">确认</el-button>
        </footer>
        <footer v-else class="review-actions review-sidebar-actions">
          <p v-if="hasPartialSubmission" class="review-action-hint">已提交 {{ submittedAnnotatorCount }}/{{ annotatorCount }}</p>
          <el-button :disabled="!canAdopt" @click="adoptAll">全部采纳</el-button>
          <el-button type="danger" :disabled="!canReject" @click="openRejectDialog">不予采纳</el-button>
          <el-button type="primary" :disabled="!canEdit" @click="partialModify">部分修改</el-button>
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
  <el-dialog v-model="previewVisible" title="标注指南附件预览" width="80%" :close-on-click-modal="true">
    <div style="height:70vh">
      <template v-if="isPreviewable">
        <iframe v-if="previewUrl" :key="previewUrl" :src="previewUrl" style="width:100%;height:100%;border:none" />
      </template>
      <div v-else style="display:flex;align-items:center;justify-content:center;height:100%;color:#a8a29e;font-size:16px">
        该文件类型不支持在线预览，请下载后查看
      </div>
    </div>
    <template #footer>
      <el-button @click="previewVisible=false">关闭</el-button>
      <el-button type="primary" @click="downloadAttachment">下载</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElTable, ElTableColumn } from 'element-plus'
import client from '../api/client'
import { tagTone } from '../teaching/shared'
import { getToken } from '../utils/authStorage'
import { buildAnnotatedParts, buildPropositionComparison, buildRelationComparison, circledNo, relationDisplayRows, relationSemanticKey } from '../utils/reviewHelpers'
import { allAnnotatorsSubmitted as checkAllAnnotatorsSubmitted, countSubmittedAnnotators } from '../utils/taskRows'

const route = useRoute()
const router = useRouter()
const taskId = computed(() => Number(route.params.taskId))
const isComparePage = computed(() => route.path.endsWith('/compare'))
const reviewPanelOptions = [
  { value: 'propositions', label: '要素列表' },
  { value: 'relations', label: '关系列表' },
  { value: 'text', label: '原文展示区' },
  { value: 'graph', label: '图示区' }
]

const review = ref(null)
const taskDetail = ref(null)
const currentDocId = ref(null)
const guideAttachmentName = ref(''), guideVersionId = ref(null)
const previewVisible = ref(false), previewUrl = ref('')
const isPreviewable = computed(() => guideAttachmentName.value.toLowerCase().endsWith('.pdf') || guideAttachmentName.value.toLowerCase().endsWith('.txt'))
const selectedKey = ref('')
const reviewViewMode = ref('propositions')
const compareLeftKey = ref('')
const compareRightKey = ref('')
const compareCategoryFilter = ref('')
const onlyDifferent = ref(false)
const reviewLayoutPreset = ref('standard')
const visibleReviewPanels = ref(reviewPanelOptions.map((panel) => panel.value))

function applyReviewPreset(mode) {
  reviewLayoutPreset.value = mode
  if (mode === 'text') {
    visibleReviewPanels.value = ['propositions', 'relations', 'text']
  } else if (mode === 'graph') {
    visibleReviewPanels.value = ['text', 'graph']
  } else {
    visibleReviewPanels.value = reviewPanelOptions.map((panel) => panel.value)
  }
}
const reviewWorkspaceSizes = reactive({ lists: 300, proposition: 300, text: 320 })
const activeReviewResize = ref(null)
const comparisonWorkspace = ref(null)
const comparisonSourceWidth = ref(null)
const activeComparisonResize = ref(null)
const showGraph = ref(false)
const GraphCanvas = shallowRef(null)
const rejectDialogVisible = ref(false)
const rejectReasonInput = ref('')
const rejectSubmitting = ref(false)
const sourceEl = ref(null)
const activeRelationId = ref('')
const comparisonFocusSide = ref('left')
const leftCompareScroll = ref(null)
const rightCompareScroll = ref(null)
let comparisonScrollSource = ''

const currentDoc = computed(() => review.value?.documents.find((d) => d.document.id === currentDocId.value))
const showReviewPropositions = computed(() => visibleReviewPanels.value.includes('propositions'))
const showReviewRelations = computed(() => visibleReviewPanels.value.includes('relations'))
const showReviewText = computed(() => visibleReviewPanels.value.includes('text'))
const showReviewGraph = computed(() => visibleReviewPanels.value.includes('graph'))
const showReviewLists = computed(() => showReviewPropositions.value || showReviewRelations.value)
const showReviewMain = computed(() => showReviewText.value || showReviewGraph.value)
const reviewBodyStyle = computed(() => {
  const columns = []
  if (showReviewLists.value) {
    columns.push(showReviewMain.value ? `${reviewWorkspaceSizes.lists}px` : 'minmax(360px, 1fr)')
  }
  if (showReviewLists.value && showReviewMain.value) columns.push('14px')
  if (showReviewMain.value) columns.push('minmax(360px, 1fr)')
  columns.push('14px', '240px')
  return { gridTemplateColumns: columns.join(' '), columnGap: '0' }
})
const reviewPropositionStyle = computed(() => {
  if (!showReviewPropositions.value || !showReviewRelations.value) return { flex: '1 1 0' }
  return { flex: `0 0 ${reviewWorkspaceSizes.proposition}px` }
})
const reviewMainStyle = computed(() => {
  if (showReviewText.value && showReviewGraph.value) {
    return { gridTemplateRows: `${reviewWorkspaceSizes.text}px 14px minmax(240px, 1fr)`, rowGap: '0' }
  }
  return { gridTemplateRows: 'minmax(0, 1fr)', rowGap: '0' }
})
const comparisonWorkspaceStyle = computed(() => {
  if (reviewViewMode.value === 'graph') {
    return {
      gridTemplateColumns: 'minmax(360px, 1fr) 12px minmax(360px, 1fr)',
      columnGap: '0'
    }
  }
  const sourceColumn = comparisonSourceWidth.value == null
    ? 'minmax(340px, 1.08fr)'
    : `${comparisonSourceWidth.value}px`
  return {
    gridTemplateColumns: `${sourceColumn} 14px minmax(260px, 1fr) 12px minmax(260px, 1fr)`,
    columnGap: '0'
  }
})

const annotatorNameMap = computed(() => {
  const map = new Map()
  for (const a of taskDetail.value?.annotators || []) {
    map.set(a.id, a.realName || a.username)
  }
  return map
})

const sidebarItems = computed(() => {
  const items = (currentDoc.value?.annotatorResults || []).map((r, index) => ({
    key: `annotator-${r.userId}`,
    label: annotatorNameMap.value.get(r.userId) || `标注员 ${String.fromCharCode(65 + index)}`,
    icon: '👤',
    type: 'annotator',
    userId: r.userId,
    draft: Boolean(r.draft)
  })).sort((a, b) => Number(a.draft) - Number(b.draft))
  const final = currentDoc.value?.finalResult
  if (final && typeof final === 'object' && final.propositions) {
    const pending = final.finalResult === false
    items.push({
      key: 'final',
      label: pending ? '裁定结果（待确认）' : '裁定结果',
      icon: pending ? '⏳' : '✓',
      type: 'final',
      pending
    })
  }
  return items
})

const comparisonVersions = computed(() => sidebarItems.value)

function dataForKey(key) {
  if (!currentDoc.value || !key) return { propositions: [], relations: [] }
  if (key === 'final') {
    const final = currentDoc.value.finalResult
    return final && typeof final === 'object'
      ? final
      : { propositions: [], relations: [] }
  }
  const userId = Number(String(key).replace('annotator-', ''))
  return currentDoc.value.annotatorResults.find((result) => result.userId === userId)
    || { propositions: [], relations: [] }
}

const leftComparisonData = computed(() => dataForKey(compareLeftKey.value))
const rightComparisonData = computed(() => dataForKey(compareRightKey.value))
const primaryTagNameMap = computed(() => new Map(
  (taskDetail.value?.configSnapshot?.primaryTags || []).map((tag) => [tag.shortName, tag.name || tag.shortName])
))
const propositionCategoryOptions = computed(() => {
  const primary = taskDetail.value?.configSnapshot?.primaryTags || []
  const secondary = taskDetail.value?.configSnapshot?.secondaryTags || []
  const options = [
    ...primary.map((tag) => ({
      value: tag.shortName,
      label: `${tag.name || tag.shortName}（${tag.shortName}）`
    })),
    ...secondary.map((tag) => {
      const parentName = primaryTagNameMap.value.get(tag.parentTag)
      const fullName = parentName ? `${parentName}-${tag.name || tag.shortName}` : (tag.name || tag.shortName)
      return {
        value: tag.shortName,
        label: `${fullName}（${tag.shortName}）`
      }
    })
  ]
  return [{ value: '', label: '全部要素类别' }, ...options]
})
const relationCategoryOptions = computed(() => {
  const relationTypes = taskDetail.value?.configSnapshot?.relationTypes || []
  return [
    { value: '', label: '全部关系类型' },
    ...relationTypes.map((type) => ({
      value: type.shortName || type.code,
      label: `${(type.name || type.shortName || type.code || '').replace(/关系$/, '')}（${type.shortName || type.code}）`
    }))
  ]
})
const compareCategoryOptions = computed(() =>
  reviewViewMode.value === 'relations' ? relationCategoryOptions.value : propositionCategoryOptions.value
)
const propositionComparisonRows = computed(() => buildPropositionComparison(
  leftComparisonData.value,
  rightComparisonData.value
))
const filteredPropositionComparisonRows = computed(() => {
  const selectedTag = compareCategoryFilter.value
  if (!selectedTag) return propositionComparisonRows.value
  return propositionComparisonRows.value.filter((row) =>
    row.left?.tag === selectedTag || row.right?.tag === selectedTag
  )
})
const visiblePropositionComparisonRows = computed(() => onlyDifferent.value
  ? filteredPropositionComparisonRows.value.filter((row) => row.status !== 'same')
  : filteredPropositionComparisonRows.value
)
const relationComparisonRows = computed(() => buildRelationComparison(
  leftComparisonData.value,
  rightComparisonData.value
))
const filteredRelationComparisonRows = computed(() => {
  const selectedType = compareCategoryFilter.value
  if (!selectedType) return relationComparisonRows.value
  return relationComparisonRows.value.filter((row) =>
    row.left?.type === selectedType || row.right?.type === selectedType
  )
})
const visibleRelationComparisonRows = computed(() => onlyDifferent.value
  ? filteredRelationComparisonRows.value.filter((row) => row.status !== 'same')
  : filteredRelationComparisonRows.value
)
const relationSummary = computed(() => filteredRelationComparisonRows.value.reduce((summary, row) => {
  if (row.status === 'same') summary.same += 1
  else summary.different += 1
  return summary
}, { same: 0, different: 0 }))
const propositionSummary = computed(() => filteredPropositionComparisonRows.value.reduce((summary, row) => {
  if (row.status === 'same') summary.same += 1
  else summary.different += 1
  return summary
}, { same: 0, different: 0 }))
const currentSummary = computed(() => reviewViewMode.value === 'relations'
  ? relationSummary.value
  : propositionSummary.value
)

const comparisonPropositions = computed(() => {
  const merged = new Map()
  const primary = comparisonFocusSide.value === 'right'
    ? rightComparisonData.value.propositions || []
    : leftComparisonData.value.propositions || []
  const secondary = comparisonFocusSide.value === 'right'
    ? leftComparisonData.value.propositions || []
    : rightComparisonData.value.propositions || []
  for (const prop of secondary) merged.set(prop.propId, prop)
  for (const prop of primary) merged.set(prop.propId, prop)
  const rows = filteredPropositionComparisonRows.value
  const allowed = new Set(rows.map((row) => row.left?.propId || row.right?.propId || row.key))
  return [...merged.values()].filter((prop) =>
    reviewViewMode.value !== 'propositions' || !compareCategoryFilter.value || allowed.has(prop.propId)
  )
})
const comparisonAnnotatedParts = computed(() => buildAnnotatedParts(
  currentDoc.value?.document?.content || '',
  comparisonPropositions.value
))
const propositionStatusMap = computed(() => new Map(
  filteredPropositionComparisonRows.value.map((row) => [row.left?.propId || row.right?.propId || row.key, row.status])
))

const activeData = computed(() => {
  if (!currentDoc.value) return { propositions: [], relations: [], userId: null, type: null, draft: true }
  if (selectedKey.value === 'final') {
    const f = currentDoc.value.finalResult
    return {
      propositions: f.propositions || [],
      relations: f.relations || [],
      graphLayout: f.graphLayout || null,
      userId: null,
      type: 'final',
      draft: false
    }
  }
  const userId = Number(selectedKey.value.replace('annotator-', ''))
  const result = currentDoc.value.annotatorResults.find((r) => r.userId === userId)
  return {
    propositions: result?.propositions || [],
    relations: result?.relations || [],
    graphLayout: result?.graphLayout || null,
    userId: result?.userId,
    type: 'annotator',
    draft: Boolean(result?.draft)
  }
})

const activeRelationKey = computed(() => {
  const relation = activeData.value.relations.find((item) => item.relId === activeRelationId.value)
  return relationSemanticKey(relation, activeData.value.relations, activeData.value.propositions)
})

const annotatedParts = computed(() => buildAnnotatedParts(
  currentDoc.value?.document?.content || '',
  activeData.value.propositions
))
const propTagById = computed(() => new Map((activeData.value.propositions || []).map((p) => [p.propId, p.tag || ''])))

const relationRows = computed(() =>
  relationDisplayRows(
    activeData.value.relations || [],
    activeData.value.propositions || []
  )
)

const pendingFinal = computed(() => {
  const f = currentDoc.value?.finalResult
  return f && typeof f === 'object' && f.propositions && f.finalResult === false
})

const annotatorCount = computed(() => {
  if (currentDoc.value?.annotatorCount != null) return currentDoc.value.annotatorCount
  return taskDetail.value?.annotators?.length || 0
})

const submittedAnnotatorCount = computed(() => {
  if (currentDoc.value?.submittedAnnotatorCount != null) {
    return currentDoc.value.submittedAnnotatorCount
  }
  return countSubmittedAnnotators(currentDoc.value)
})

const allAnnotatorsSubmitted = computed(() => {
  if (currentDoc.value?.allAnnotatorsSubmitted != null) {
    return currentDoc.value.allAnnotatorsSubmitted
  }
  return checkAllAnnotatorsSubmitted(currentDoc.value, annotatorCount.value)
})

const hasPartialSubmission = computed(() =>
  submittedAnnotatorCount.value > 0 && !allAnnotatorsSubmitted.value
)

const pendingAnnotatorHint = computed(() => {
  const pending = annotatorCount.value - submittedAnnotatorCount.value
  return pending > 0 ? `${pending} 名标注员` : '标注员'
})

const showPendingActions = computed(() => selectedKey.value === 'final' && pendingFinal.value)

const canAdopt = computed(() =>
  allAnnotatorsSubmitted.value &&
  activeData.value.type === 'annotator' &&
  activeData.value.userId &&
  !activeData.value.draft
)
const canReject = computed(() =>
  activeData.value.type === 'annotator' && activeData.value.userId && !activeData.value.draft
)
const canEdit = computed(() => {
  if (selectedKey.value === 'final' && pendingFinal.value) return true
  return canReject.value
})
const canConfirmFinal = computed(() => showPendingActions.value && allAnnotatorsSubmitted.value)

watch(sidebarItems, (items) => {
  if (!items.length) return
  if (!items.some((i) => i.key === selectedKey.value)) {
    selectedKey.value = preferredSidebarItem(items).key
  }
})

watch(
    () => route.query.docId,
    (docId) => {
      if (docId) currentDocId.value = Number(docId)
    }
)

async function waitForLayout() {
  await nextTick()
  await new Promise((resolve) => {
    requestAnimationFrame(() => requestAnimationFrame(resolve))
  })
}

async function refreshGraph() {
  showGraph.value = false
  if (isComparePage.value) {
    if (reviewViewMode.value !== 'graph'
        || (!leftComparisonData.value.propositions?.length && !rightComparisonData.value.propositions?.length)) return
  } else if (!showReviewGraph.value || !activeData.value.propositions?.length) {
    return
  }
  await waitForLayout()
  if (!GraphCanvas.value) {
    GraphCanvas.value = (await import('../components/GraphCanvas.vue')).default
  }
  showGraph.value = true
}

function normalizeVisibleReviewPanels(value) {
  if (value?.length) return
  visibleReviewPanels.value = ['text']
  ElMessage.info('至少保留一个裁定结果区域')
}

function clampReviewSize(value, min, max) {
  return Math.max(min, Math.min(max, value))
}

function startReviewColumnResize(event) {
  event.preventDefault()
  stopReviewResize()
  activeReviewResize.value = {
    kind: 'column',
    startX: event.clientX,
    startSize: reviewWorkspaceSizes.lists
  }
  window.addEventListener('pointermove', moveReviewResize)
  window.addEventListener('pointerup', stopReviewResize)
  document.body.classList.add('resizing-workspace')
}

function startReviewStackResize(target, event) {
  event.preventDefault()
  stopReviewResize()
  activeReviewResize.value = {
    kind: 'stack',
    target,
    startY: event.clientY,
    startSize: target === 'lists' ? reviewWorkspaceSizes.proposition : reviewWorkspaceSizes.text
  }
  window.addEventListener('pointermove', moveReviewResize)
  window.addEventListener('pointerup', stopReviewResize)
  document.body.classList.add('resizing-workspace')
}

function moveReviewResize(event) {
  const state = activeReviewResize.value
  if (!state) return
  if (state.kind === 'column') {
    reviewWorkspaceSizes.lists = clampReviewSize(state.startSize + event.clientX - state.startX, 240, 560)
    return
  }
  const nextSize = state.startSize + event.clientY - state.startY
  if (state.target === 'lists') {
    reviewWorkspaceSizes.proposition = clampReviewSize(nextSize, 160, 620)
  } else {
    reviewWorkspaceSizes.text = clampReviewSize(nextSize, 180, 680)
  }
}

function stopReviewResize() {
  if (!activeReviewResize.value) return
  activeReviewResize.value = null
  window.removeEventListener('pointermove', moveReviewResize)
  window.removeEventListener('pointerup', stopReviewResize)
  document.body.classList.remove('resizing-workspace')
}

function comparisonContentWidth() {
  return Math.max(0, (comparisonWorkspace.value?.clientWidth || window.innerWidth) - 24)
}

function startComparisonResize(event) {
  event.preventDefault()
  stopComparisonResize()
  const sourcePanel = comparisonWorkspace.value?.querySelector('.compare-source-panel')
  activeComparisonResize.value = {
    startX: event.clientX,
    startSize: sourcePanel?.getBoundingClientRect().width || 340
  }
  window.addEventListener('pointermove', moveComparisonResize)
  window.addEventListener('pointerup', stopComparisonResize)
  document.body.classList.add('resizing-workspace')
}

function moveComparisonResize(event) {
  const state = activeComparisonResize.value
  if (!state) return
  const available = comparisonContentWidth()
  const max = available - 14 - 12 - 2 * 260
  comparisonSourceWidth.value = clampReviewSize(
    state.startSize + event.clientX - state.startX,
    260,
    Math.max(260, max)
  )
}

function stopComparisonResize() {
  if (!activeComparisonResize.value) return
  activeComparisonResize.value = null
  window.removeEventListener('pointermove', moveComparisonResize)
  window.removeEventListener('pointerup', stopComparisonResize)
  document.body.classList.remove('resizing-workspace')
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

async function focusComparedProposition(row, side) {
  comparisonFocusSide.value = side
  const proposition = side === 'left' ? row.left || row.right : row.right || row.left
  await nextTick()
  focusProposition(proposition)
}

function focusRelation(row) {
  activeRelationId.value = row?.relId || ''
}

function relationRowClassName({ row }) {
  return row.relId === activeRelationId.value ? 'active-relation-row' : ''
}

function focusComparedRelation(row, side) {
  const relation = side === 'left' ? row.left : row.right
  const data = side === 'left' ? leftComparisonData.value : rightComparisonData.value
  const key = side === 'left' ? compareLeftKey.value : compareRightKey.value
  if (key) selectedKey.value = key
  focusRelation(relation)
  const propId = firstRelationPropositionId(relation, data.relations, data.propositions)
  const proposition = data.propositions.find((item) => item.propId === propId)
  if (proposition) focusProposition(proposition)
}

function firstRelationPropositionId(relation, relations = [], propositions = [], visited = new Set()) {
  if (!relation || visited.has(relation.relId)) return ''
  visited.add(relation.relId)
  const propositionIds = new Set(propositions.map((item) => item.propId))
  const members = relation.members?.length
    ? relation.members
    : [relation.source, relation.target].filter(Boolean)
  for (const member of members) {
    if (propositionIds.has(member)) return member
    const child = relations.find((item) => item.relId === member)
    const nestedId = firstRelationPropositionId(child, relations, propositions, visited)
    if (nestedId) return nestedId
  }
  return ''
}

function comparisonStatusLabel(status) {
  return {
    same: '一致',
    different: reviewViewMode.value === 'propositions' ? '标签不同' : '关系类型不同',
    'left-only': '仅 A 标注',
    'right-only': '仅 B 标注'
  }[status] || '待核对'
}

function propositionStatus(propId) {
  return propositionStatusMap.value.get(propId) || 'same'
}

function isMatchedComparisonTag(tag) {
  return reviewViewMode.value === 'propositions'
    && Boolean(compareCategoryFilter.value)
    && tag === compareCategoryFilter.value
}

function modeCount(data) {
  const filter = compareCategoryFilter.value
  if (reviewViewMode.value === 'relations') {
    const rows = data.relations || []
    return filter ? rows.filter((relation) => relation.type === filter).length : rows.length
  }
  const rows = data.propositions || []
  return filter ? rows.filter((prop) => prop.tag === filter).length : rows.length
}

function comparisonName(key) {
  return comparisonVersions.value.find((item) => item.key === key)?.label || '未选择'
}

function initializeComparison() {
  const items = comparisonVersions.value
  compareLeftKey.value = items[0]?.key || ''
  compareRightKey.value = items.find((item) => item.key !== compareLeftKey.value)?.key || ''
  if (selectedKey.value !== 'final' && compareLeftKey.value) selectedKey.value = compareLeftKey.value
}

function swapComparison() {
  const left = compareLeftKey.value
  compareLeftKey.value = compareRightKey.value
  compareRightKey.value = left
}

function syncComparisonScroll(sourceSide) {
  if (comparisonScrollSource && comparisonScrollSource !== sourceSide) return
  const source = sourceSide === 'left' ? leftCompareScroll.value : rightCompareScroll.value
  const target = sourceSide === 'left' ? rightCompareScroll.value : leftCompareScroll.value
  if (!source || !target) return
  const sourceRange = Math.max(0, source.scrollHeight - source.clientHeight)
  const targetRange = Math.max(0, target.scrollHeight - target.clientHeight)
  const progress = sourceRange > 0 ? source.scrollTop / sourceRange : 0
  comparisonScrollSource = sourceSide
  target.scrollTop = progress * targetRange
  requestAnimationFrame(() => {
    comparisonScrollSource = ''
  })
}

async function resetComparisonScroll() {
  await nextTick()
  if (leftCompareScroll.value) leftCompareScroll.value.scrollTop = 0
  if (rightCompareScroll.value) rightCompareScroll.value.scrollTop = 0
}

watch([currentDocId, selectedKey], () => {
  activeRelationId.value = ''
})

watch(currentDocId, initializeComparison, { flush: 'sync' })

watch([currentDocId, compareLeftKey, compareRightKey, reviewViewMode, onlyDifferent, compareCategoryFilter], resetComparisonScroll, {
  flush: 'post'
})

watch(reviewViewMode, (mode) => {
  compareCategoryFilter.value = ''
  if (mode === 'graph') refreshGraph()
  else showGraph.value = false
})

watch(isComparePage, refreshGraph, { flush: 'post' })

watch([
  currentDocId,
  compareLeftKey,
  compareRightKey,
  selectedKey,
  showReviewGraph,
  () => leftComparisonData.value.propositions.length,
  () => rightComparisonData.value.propositions.length,
  () => activeData.value.propositions.length
], refreshGraph, { flush: 'post' })

function goHeaderBack() {
  if (isComparePage.value) {
    if (route.query.return === 'results') {
      router.push({ path: `/results/${taskId.value}`, query: { dataId: currentDocId.value } })
      return
    }
    router.push({ path: `/review/${taskId.value}`, query: { docId: currentDocId.value, select: selectedKey.value === 'final' ? 'final' : undefined } })
    return
  }
  router.push(`/tasks/${taskId.value}/data`)
}

function openComparison() {
  reviewViewMode.value = 'propositions'
  comparisonSourceWidth.value = null
  router.push({
    path: `/review/${taskId.value}/compare`,
    query: { docId: currentDocId.value, select: selectedKey.value === 'final' ? 'final' : undefined }
  })
}

async function load() {
  showGraph.value = false
  const [reviewData, detail] = await Promise.all([
    client.get(`/reviews/${taskId.value}`),
    client.get(`/tasks/${taskId.value}`)
  ])
  review.value = reviewData
  taskDetail.value = detail
  const snap = detail.configSnapshot
  guideVersionId.value = snap?.id || null
  guideAttachmentName.value = snap?.attachmentName || ''
  const queryDoc = route.query.docId ? Number(route.query.docId) : null
  currentDocId.value = queryDoc || reviewData.documents[0]?.document.id
  if (route.query.select === 'final' && currentDoc.value?.finalResult) {
    selectedKey.value = 'final'
  } else if (sidebarItems.value.length) {
    selectedKey.value = preferredSidebarItem(sidebarItems.value).key
  }
  initializeComparison()
  if (route.query.select === 'final' && comparisonVersions.value.some((item) => item.key === 'final')) {
    compareRightKey.value = 'final'
    compareLeftKey.value = comparisonVersions.value.find((item) => item.key !== 'final')?.key || ''
  }
}

function preferredSidebarItem(items) {
  return items.find((item) => item.type === 'annotator' && !item.draft)
    || items.find((item) => item.type === 'final' && item.pending)
    || items[0]
}

async function adoptAll() {
  if (!canAdopt.value) return
  await ElMessageBox.confirm('确认将该标注员结果作为最终裁定版？', '全部采纳', { type: 'warning' })
  await client.post('/reviews/adopt', {
    taskId: taskId.value,
    dataId: currentDocId.value,
    annotatorId: activeData.value.userId
  })
  ElMessage.success('已采纳为最终裁定版')
  router.push(`/tasks/${taskId.value}/data`)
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
    await client.post('/reviews/reject', {
      taskId: taskId.value,
      dataId: currentDocId.value,
      annotatorId: activeData.value.userId,
      reason
    })
    rejectDialogVisible.value = false
    ElMessage.success('已退回，等待标注员重新标注')
    router.push(`/tasks/${taskId.value}/data`)
  } finally {
    rejectSubmitting.value = false
  }
}

async function confirmFinal() {
  if (!canConfirmFinal.value) return
  await ElMessageBox.confirm('确认将该裁定结果作为最终版？', '确认裁定', { type: 'warning' })
  await client.post('/reviews/confirm', { taskId: taskId.value, dataId: currentDocId.value })
  ElMessage.success('裁定结果已确认')
  router.push(`/tasks/${taskId.value}/data`)
}

async function cancelPending() {
  if (!showPendingActions.value) return
  await ElMessageBox.confirm('取消后将丢弃本次部分修改的裁定草稿，是否继续？', '取消裁定', { type: 'warning' })
  await client.post('/reviews/cancel-pending', { taskId: taskId.value, dataId: currentDocId.value })
  ElMessage.info('已取消待确认的裁定结果')
  await load()
  if (sidebarItems.value.length) {
    selectedKey.value = sidebarItems.value.find((i) => i.type === 'annotator')?.key || sidebarItems.value[0].key
  }
}

function partialModify() {
  const query = {
    mode: 'arbitration',
    returnTo: `/review/${taskId.value}?docId=${currentDocId.value}&select=final`
  }
  if (activeData.value.type === 'annotator' && activeData.value.userId) {
    query.fromUserId = String(activeData.value.userId)
  } else if (selectedKey.value === 'final') {
    query.fromFinal = '1'
  }
  router.push({
    path: `/annotate/${taskId.value}/${currentDocId.value}`,
    query
  })
}

function openAttachment() {
  if (!guideVersionId.value || !guideAttachmentName.value) return
  const token = getToken()
  previewUrl.value = `/api/configs/versions/${guideVersionId.value}/attachment?token=${token}&t=${Date.now()}`
  previewVisible.value = true
}

function downloadAttachment() {
  if (!previewUrl.value || !guideAttachmentName.value) return
  const a = document.createElement('a')
  a.href = previewUrl.value
  a.download = guideAttachmentName.value
  a.click()
}

onMounted(load)

onUnmounted(() => {
  stopReviewResize()
  stopComparisonResize()
})
</script>

<style scoped>
.review-action-hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.5;
  color: #b88a3e;
}

.review-relation-table :deep(.el-table__body tr) {
  cursor: pointer;
}

.review-relation-table :deep(.el-table__body tr.active-relation-row > td.el-table__cell) {
  background: #fef2f2;
}

.review-compare-toolbar {
  min-height: 54px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 20px;
  background: #fff;
  border-bottom: 1px solid var(--border-light);
}

.review-view-switch {
  flex-shrink: 0;
  margin-right: 8px;
}

.review-category-filter {
  width: 220px;
  flex-shrink: 0;
}

.review-version-picker {
  display: flex;
  align-items: center;
  gap: 8px;
  width: min(230px, 20vw);
}

.review-version-picker .el-select {
  flex: 1;
}

.version-badge {
  width: 24px;
  height: 24px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  border-radius: 4px;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
}

.version-badge--left {
  background: #1769f5;
}

.version-badge--right {
  background: #7c3aed;
}

.review-compare-summary {
  display: flex;
  gap: 8px;
  margin-left: auto;
}

.review-compare-workspace {
  --comparison-same: #10b981;

  display: grid;
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 12px;
}

.compare-column-resize {
  min-height: 0;
  margin: 0;
}

.compare-panel-gap {
  width: 12px;
  min-height: 0;
}

.compare-result-panel,
.compare-source-panel {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--surface);
  border: 1px solid var(--border-light);
  border-radius: 12px;
  box-shadow: var(--shadow-xs);
}

.compare-result-panel--left {
  border-top: 3px solid #1769f5;
}

.compare-result-panel--right {
  border-top: 3px solid #7c3aed;
}

.compare-source-panel {
  border-top: 3px solid var(--ink-500);
}

.compare-panel-header {
  min-height: 48px;
  display: flex;
  align-items: center;
  gap: 9px;
  flex-shrink: 0;
  padding: 9px 13px;
  border-bottom: 1px solid var(--border-light);
  background: #fff;
}

.compare-panel-header strong {
  min-width: 0;
  overflow: hidden;
  color: var(--ink-900);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.compare-panel-header > span:last-child {
  margin-left: auto;
  color: var(--ink-500);
  font-size: 12px;
  white-space: nowrap;
}

.compare-source-header {
  justify-content: space-between;
}

.source-legend {
  display: flex;
  align-items: center;
  gap: 5px;
}

.source-legend i {
  width: 9px;
  height: 9px;
  display: inline-block;
  border-radius: 2px;
}

.legend-same {
  background: var(--comparison-same);
}

.legend-different {
  background: #d97706;
}

.review-panel-select {
  width: 178px;
}

.review-resizable-body {
  gap: 0;
}

.review-resizable-stack,
.review-resizable-main {
  gap: 0;
}

.review-resizable-stack > .review-block,
.review-resizable-main > .review-block {
  min-height: 0;
}

.review-relation-list-block {
  flex: 1 1 0;
}

.review-sidebar-gap {
  width: 14px;
}

.review-resizable-body > .review-sidebar {
  width: 240px;
  max-width: 240px;
}

.compare-scroll-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 10px;
  scrollbar-gutter: stable;
}

.compare-item {
  width: 100%;
  min-height: 104px;
  display: flex;
  flex-direction: column;
  gap: 7px;
  margin: 0 0 8px;
  padding: 11px 12px;
  border: 1px solid var(--border-light);
  border-left: 4px solid var(--comparison-same);
  border-radius: 6px;
  background: #fff;
  color: var(--ink-700);
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.compare-item:hover,
.compare-item:focus-visible {
  border-color: var(--border-strong);
  background: var(--parchment-warm);
  outline: none;
}

.compare-item.is-different,
.compare-item.is-left-only,
.compare-item.is-right-only {
  border-left-color: #d97706;
  background: #fffaf2;
}

.compare-item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.compare-item-head strong {
  color: var(--ink-900);
  font-size: 13px;
}

.compare-item-head .el-tag.is-filter-hit {
  border-color: #f59e0b;
  background: #fff7cc;
  color: #b45309;
  font-size: 13px;
  font-weight: 800;
  box-shadow: 0 0 0 2px rgba(245, 158, 11, 0.16);
}

.compare-item p {
  display: -webkit-box;
  min-height: 38px;
  margin: 0;
  overflow: hidden;
  color: var(--ink-700);
  font-size: 13px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.compare-status {
  margin-top: auto;
  color: var(--ink-500);
  font-size: 11px;
}

.compare-item.is-different .compare-status,
.compare-item.is-left-only .compare-status,
.compare-item.is-right-only .compare-status {
  color: #b45309;
  font-weight: 600;
}

.relation-compare-item {
  box-sizing: border-box;
  height: 112px;
  min-height: 112px;
  flex: 0 0 112px;
}

.relation-formula-slot {
  display: flex;
  align-items: flex-start;
  flex: 0 0 38px;
  min-height: 38px;
  overflow: hidden;
}

.relation-formula-slot .comparison-formula,
.relation-formula-slot .comparison-empty {
  display: -webkit-box;
  max-height: 38px;
  overflow: hidden;
  line-height: 19px;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.relation-formula-slot .comparison-empty {
  color: var(--ink-400);
}

.compare-member {
  overflow: hidden;
  color: var(--ink-500);
  font-family: var(--font-mono);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.compare-original {
  flex: 1;
  min-height: 0;
  max-height: none;
  margin: 10px;
  border-radius: 6px;
}

.compare-original .annotation-mark.comparison-same {
  background: var(--comparison-same);
  color: #fff;
  box-shadow: none;
}

.compare-original .annotation-text.comparison-same {
  background: #e6f4ea;
  border-bottom: 0;
  box-shadow: none;
}

.compare-original .annotation-text.comparison-different,
.compare-original .annotation-text.comparison-left-only,
.compare-original .annotation-text.comparison-right-only {
  background: #ffedd5;
  border-bottom: 0;
  box-shadow: none;
}

.compare-original .annotation-mark.comparison-different,
.compare-original .annotation-mark.comparison-left-only,
.compare-original .annotation-mark.comparison-right-only {
  background: #d97706;
  color: #fff;
}

.compare-result-panel > .graph-canvas {
  flex: 1;
  min-height: 0;
  height: 100%;
  border: 0;
  border-radius: 0;
}

.review-decision-bar {
  min-height: 58px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  padding: 9px 20px;
  background: #fff;
  border-top: 1px solid var(--border-light);
  box-shadow: 0 -2px 10px rgb(28 25 23 / 5%);
}

.decision-label {
  color: var(--ink-500);
  font-size: 12px;
  font-weight: 600;
}

.decision-source-select {
  width: 210px;
  margin-right: auto;
}

.review-decision-bar .review-action-hint {
  margin: 0 auto 0 0;
}

.review-relation-comparison {
  grid-column: 1 / 3;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.review-comparison-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.review-comparison-head h2 {
  margin: 0;
  color: var(--ink-900);
  font-size: 17px;
}

.review-comparison-head p,
.review-sidebar-note {
  margin: 4px 0 0;
  color: var(--ink-500);
  font-size: 12px;
  line-height: 1.5;
}

.review-comparison-count {
  color: var(--ink-500);
  font-size: 12px;
}

.review-comparison-table {
  flex: 1;
  min-height: 0;
}

.comparison-column-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.comparison-column-title strong {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.review-member-key {
  color: var(--ink-700);
  font-size: 12px;
}

.comparison-formula {
  display: inline-block;
  max-width: 100%;
  overflow-wrap: anywhere;
  white-space: normal;
}

.comparison-empty {
  color: var(--ink-400);
  font-size: 12px;
}

.review-comparison-table :deep(.comparison-row-different > td.el-table__cell) {
  background: #fff7ed;
}

.review-comparison-table :deep(.comparison-row-different:hover > td.el-table__cell) {
  background: #ffedd5 !important;
}

@media (max-width: 1100px) {
  .review-compare-toolbar {
    flex-wrap: wrap;
  }

  .review-version-picker {
    width: 220px;
  }

  .review-compare-summary {
    margin-left: 0;
  }

  .review-decision-bar {
    flex-wrap: wrap;
  }
}

@media (max-width: 820px) {
  .review-decision-bar {
    min-height: 92px;
  }

  .decision-source-select {
    width: 180px;
  }
}

</style>
