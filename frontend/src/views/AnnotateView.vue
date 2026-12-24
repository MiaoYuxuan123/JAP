<template>
  <div v-if="data" class="annotate-page">
    <section class="annotate-topbar modern">
      <div class="annotate-workbar">
        <div class="annotate-workbar-left">
          <el-button class="annotate-back-btn" @click="goBack">
            ← {{ route.query.goldMaterial ? '返回案例' : (isArbitration ? '返回裁定台' : '返回文书列表') }}
          </el-button>
          <el-button v-if="route.query.goldMaterial" type="primary" :loading="adopting" @click="adoptGold">写入案例标准答案</el-button>
          <span class="mf-wb-badge">{{ route.query.goldMaterial ? '标准答案编写' : (isArbitration ? '裁定修订' : '协同标注') }}</span>
          <div class="annotate-title-group">
            <strong>{{ data.document.title }}</strong>
          </div>
          <el-button v-if="data.config?.attachmentName" size="small" type="primary" plain class="guide-btn" @click="openGuide">
            标注指南
          </el-button>
        </div>
        <div class="annotate-workbar-actions">
          <div class="mf-mode-switch" role="tablist" aria-label="工作台布局模式">
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'standard' }"
              @click="applyLayoutPreset('standard')"
            >
              标准三栏
            </button>
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'focus' }"
              @click="applyLayoutPreset('focus')"
            >
              专注标注
            </button>
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'graph' }"
              @click="applyLayoutPreset('graph')"
            >
              原文与图谱
            </button>
          </div>
          <el-button class="topbar-btn ghost" @click="submit(true)">暂存草稿</el-button>
          <el-button type="primary" class="submit-btn" @click="submit(false)">
            {{ isArbitration ? '保存修订' : '提交标注' }}
          </el-button>
        </div>
      </div>
    </section>

    <div class="annotation-workbench resizable-workbench" :style="workbenchStyle">
      <aside
        v-if="showListColumn"
        class="annotate-card list-card work-panel"
      >
        <div v-if="showPropositionList" class="section-title">
          <h3>要素列表</h3>
          <span class="tonal-tag tone-neutral">{{ propositions.length }}</span>
        </div>
        <div v-if="showPropositionList" class="list-box proposition-box proposition-table-list" :style="propositionBoxStyle">
          <div v-if="propositions.length" class="proposition-table-head">
            <span>序号</span>
            <span>内容</span>
            <span>类型</span>
          </div>
        <div class="list-rows-scroll">
          <div
              v-for="(p, index) in propositions"
              :key="p.propId"
              class="plain-list-item annot-list-item proposition-table-row draggable-element-row"
              :class="{ 'is-unlabeled': !p.tag }"
              :draggable="!propositionLocked"
              @dragstart="startElementDrag(index)"
              @dragover.prevent
              @drop.prevent="dropElement(index)"
              @dragend="draggedElementIndex = -1"
              @click="focusProposition(p)"
          >
            <span v-if="!propositionLocked" class="relation-drag-handle" title="拖动调整顺序">⋮⋮</span>
            <span class="prop-col prop-seq">{{ p.propId }}</span>
            <el-tooltip
                :content="p.text"
                placement="top"
                effect="dark"
                :show-after="260"
                popper-class="proposition-full-tooltip"
            >
              <span class="prop-col prop-text">{{ p.text }}</span>
            </el-tooltip>
            <span class="prop-col prop-tag">
              <span v-if="p.tag" class="tonal-tag" :class="tagTone(p.tag)">{{ p.tag }}</span>
              <span v-else class="tonal-tag tone-neutral">未标注</span>
            </span>
            <span class="item-actions proposition-row-actions">
              <el-button link type="primary" @click.stop="editProposition(p, $event)">标注</el-button>
              <el-button v-if="!propositionLocked && !isArbitration" link type="danger" @click.stop="deleteProposition(p)">删除</el-button>
            </span>
          </div>
          <div v-if="!propositions.length" class="list-empty">暂无要素</div>
        </div>
        </div>

        <div
          v-if="showPropositionList && showRelationList"
          class="resize-handle resize-handle--row"
          @pointerdown="startStackResize('list', $event)"
        ></div>

        <div v-if="showRelationList" class="section-title">
          <h3>关系列表</h3>
          <span class="tonal-tag tone-neutral">{{ relations.length }}</span>
        </div>
        <div v-if="showRelationList" class="list-box relation-box" :style="relationBoxStyle">
          <div v-if="relationRows.length" class="relation-table-head">
            <span>序号</span>
            <span>内容</span>
            <span>类型</span>
          </div>
          <div class="list-rows-scroll">
          <div
              v-for="(r, index) in relationRows"
              :key="r.relId"
              class="plain-list-item relation-row relation-table-row"
              :class="{ active: activeRelationId === r.relId }"
              @click="focusRelation(r.relId)"
          >
            <span class="relation-cell relation-seq">{{ r.relId }}</span>
            <el-tooltip
                :content="r.formula"
                placement="top"
                effect="dark"
                :show-after="260"
            >
              <code class="relation-cell relation-expression">{{ r.formula }}</code>
            </el-tooltip>
            <span class="relation-cell relation-type"><span class="tonal-tag" :class="relationTone(r.type)">{{ r.typeText }}</span></span>
            <span class="item-actions">
              <el-button link type="primary" @click.stop="editRelation(r.relation || r)">修改</el-button>
              <el-button link type="danger" @click.stop="deleteRelation(r.relation || r)">删除</el-button>
            </span>
          </div>
          <div v-if="!relations.length" class="list-empty">暂无关系</div>
          </div>
        </div>
      </aside>

      <div
        v-if="showListColumn && (showCenterWork || showGraphPanel)"
        class="resize-handle resize-handle--column"
        @pointerdown="startColumnResize('left', $event)"
      ></div>

      <main v-if="showCenterWork" class="center-work" :style="centerWorkStyle">
        <section v-if="showTextPanel" class="annotate-card text-card work-panel">
          <div class="toolbar">
            <h3>原文展示区</h3>
            <div>
              <el-button @click="undo">撤回</el-button>
              <el-button @click="redo">重做</el-button>
            </div>
          </div>
          <div ref="sourceTextEl" class="source-text" @mouseup="handleSelection" v-html="markedHtml"></div>
        </section>

        <div
          v-if="showTextPanel && showRelationBuilder"
          class="resize-handle resize-handle--row"
          @pointerdown="startStackResize('center', $event)"
        ></div>

        <section v-if="showRelationBuilder" class="relation-builder">
          <div class="section-title relation-title">
            <h3>论证关系组装</h3>
          </div>
          <div class="relation-buttons">
            <el-button
                v-for="rel in orderedRelationTypes"
                :key="rel.shortName"
                :class="{ active: relationForm.type === rel.shortName }"
                @click="setRelationType(rel.shortName)"
            >
              {{ rel.name }} ({{ rel.shortName }})
            </el-button>
          </div>
          <div class="relation-input-card modern-builder">
            <div class="relation-builder-head">
              <div class="relation-type-preview" :class="relationTone(relationForm.type)">{{ relationForm.type }}</div>
              <div>
                <strong>{{ relationTypeName }}</strong>
                <span>{{ supportsMultiMember ? '支持多个要素/关系成员' : '请选择两个要素/关系成员' }}</span>
              </div>
            </div>
            <div ref="memberBuilderEl" class="member-builder">
              <div v-for="(member, index) in relationMembers" :key="index" class="member-slot">
                <span class="member-index">{{ index + 1 }}</span>
                <el-select v-model="relationMembers[index]" placeholder="选择要素/关系" class="relation-select">
                  <el-option v-for="item in relationOptions" :key="item.value" :label="item.label" :value="item.value" />
                </el-select>
                <el-button v-if="supportsMultiMember && relationMembers.length > 2" text type="danger" @click="removeMember(index)">删除</el-button>
              </div>
              <el-button class="add-member-btn" :disabled="!supportsMultiMember" @click="addMember">＋</el-button>
            </div>
            <div class="relation-actions">
              <el-button @click="clearRelation">清空</el-button>
              <el-button type="primary" @click="addRelation">确认添加</el-button>
            </div>
          </div>
        </section>
      </main>

      <div
        v-if="showGraphPanel && (showListColumn || showCenterWork)"
        class="resize-handle resize-handle--column"
        @pointerdown="startColumnResize(showCenterWork ? 'graph' : 'left', $event)"
      ></div>

      <section v-if="showGraphPanel" class="annotate-card graph-card work-panel">
        <div class="toolbar">
          <h3>论证逻辑图谱</h3>
          <div class="graph-toolbar-actions">
            <el-button
              v-if="graphDirty || !graphGenerated"
              size="small"
              plain
              @click="generateGraph"
            >
              刷新图谱
            </el-button>
            <el-button
              size="small"
              type="primary"
              plain
              @click="openGraphEditor"
            >
              {{ graphGenerated ? '编辑布局' : '自由绘制' }}
            </el-button>
          </div>
        </div>
        <div v-if="!graphGenerated && !propositions.length" class="graph-placeholder">
          <strong>划选原文要素后自动生成论证图谱</strong>
          <span>在左侧原文中拖选词句标注要素，并在下方串联逻辑关系，此处将实时呈现推演结构。</span>
        </div>
        <GraphCanvas
          v-else
          :propositions="graphPropositions"
          :relations="graphRelations"
          :active-relation-id="activeRelationId"
          :active-relation-key="activeRelationKey"
          :focus-relation-request="focusRelationRequest"
          :layout-override="graphLayout"
        />
      </section>
    </div>

    <div v-if="labelDialog" ref="labelPopoverRoot" class="floating-label-root" :style="labelPopupStyle">
      <div class="tag-popover draggable-tag-popover">
        <div class="tag-popover-head draggable-tag-head" @mousedown="startLabelDrag">
          <strong>选择要素标签</strong>
        </div>
        <div class="tag-group-title">一级标签</div>
        <div class="tag-choice-grid">
          <button
              v-for="tag in primaryTagOrder"
              :key="tag.shortName"
              class="modern-tag-option"
              :class="{ selected: primaryTag === tag.shortName }"
              @click="choosePrimary(tag.shortName)"
          >
            <strong>{{ tag.shortName }}</strong>
            <span>{{ tag.name }}</span>
          </button>
        </div>
        <template v-if="secondaryTagsForCurrent.length > 0">
          <div class="tag-group-title">{{ primaryTag }} 二级标签</div>
          <div class="tag-choice-grid secondary-grid">
            <button
                v-for="tag in secondaryTagsForCurrent"
                :key="tag.shortName"
                class="modern-tag-option compact"
                :class="{ selected: secondaryTag === tag.shortName }"
                @click="secondaryTag = tag.shortName"
            >
              <strong>{{ tag.shortName }}</strong>
              <span>{{ tag.name }}</span>
            </button>
          </div>
        </template>
        <div class="modern-tag-actions">
          <el-button @click="cancelLabel">取消</el-button>
          <el-button type="primary" @click="confirmLabel">确定</el-button>
        </div>
      </div>
      <!--
          {{ tag.shortName }}
        </button>
        <div class="tag-popup-actions">
          <button @click="cancelLabel">取消</button>
          <button @click="confirmLabel">确定</button>
        </div>
      </div>
      <div v-if="primaryTag === 'GM'" class="tag-popup secondary-popup">
        <div class="tag-popup-title">二级标签（GM）</div>
        <button
          v-for="tag in data.config.secondaryTags"
          :key="tag.shortName"
          class="secondary-option"
          :class="{ selected: secondaryTag === tag.shortName }"
          @click="secondaryTag = tag.shortName"
        >
          {{ tag.shortName }}
        </button>
        <div class="tag-popup-actions">
          <button @click="cancelLabel">取消</button>
          <button @click="confirmLabel">确定</button>
        </div>
      </div>
      -->
    </div>

    <el-dialog v-model="previewVisible" title="标注指南附件预览" width="82%" :close-on-click-modal="true">
      <div class="guide-attachment-preview">
        <template v-if="isPreviewable">
          <iframe v-if="previewUrl" :key="previewUrl" :src="previewUrl"></iframe>
        </template>
        <div v-else class="guide-attachment-fallback">
          该文件类型不支持在线预览，请下载后查看。
        </div>
      </div>
      <template #footer>
        <el-button @click="previewVisible = false">关闭</el-button>
        <el-button @click="downloadAttachment">下载附件</el-button>
      </template>
    </el-dialog>

    <ProfileDialog v-model="profileVisible" />
    <el-drawer
      v-model="graphEditorDrawer"
      direction="rtl"
      size="calc(100vw - 340px)"
      :with-header="false"
      :modal="false"
      modal-class="graph-editor-drawer-overlay"
      :destroy-on-close="true"
      class="graph-editor-drawer"
    >
      <GraphEditorView
        embedded
        :initial-document-title="data.document?.title || ''"
        :initial-propositions="editorPropositions"
        :initial-relations="graphRelations"
        :initial-graph-document="graphLayout"
        :active-relation-id="activeRelationId"
        :active-relation-key="activeRelationKey"
        :focus-relation-request="focusRelationRequest"
        @close="graphEditorDrawer = false"
        @saved="handleGraphEditorSaved"
      />
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { libraryContext } from '../teaching/reportNavigation'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { getToken } from '../utils/authStorage'
import { useAuthStore } from '../stores/auth'
import GraphCanvas from '../components/GraphCanvas.vue'
import GraphEditorView from './GraphEditorView.vue'
import MessageCenter from './MessageCenter.vue'
import ProfileDialog from '../components/ProfileDialog.vue'
import { tagTone, relationTone } from '../teaching/shared'
import {
  compareRelationsForDisplay,
  findDuplicateRelation,
  formatRelationExpression,
  RELATION_TYPE_DISPLAY_ORDER,
  relationDisplayRows,
  relationSemanticKey as buildRelationSemanticKey,
  selectionSpanFromSourceElement
} from '../utils/reviewHelpers'
import { cloneLayout, EMPTY_LAYOUT, graphLayoutForSave, unlockGraphLayout } from '../utils/graphLayoutOverride'
import {
  clearGeneratedGraphPreserveLocked,
  EMPTY_DOCUMENT,
  mergeDocumentWithAnnotation,
  propositionsForGraphEditor,
  removeRelationsFromDocument
} from '../utils/graphDocument'
import { fetchAnnotationItem, isArbitrationMode } from '../utils/annotationRoute'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const isArbitration = computed(() => isArbitrationMode(route.query))
const propositionLocked = computed(() => Boolean(data.value?.propositionLocked) && !isArbitration.value)
const workspacePanelOptions = [
  { value: 'propositions', label: '要素列表' },
  { value: 'relations', label: '关系列表' },
  { value: 'text', label: '原文展示区' },
  { value: 'relationBuilder', label: '关系生成区' },
  { value: 'graph', label: '图示区' }
]
const defaultWorkspacePanels = workspacePanelOptions.map((panel) => panel.value)

const data = ref(null)
const layoutPreset = ref('standard')
const visibleWorkspacePanels = ref([...defaultWorkspacePanels])

function applyLayoutPreset(mode) {
  layoutPreset.value = mode
  if (mode === 'focus') {
    visibleWorkspacePanels.value = ['propositions', 'relations', 'text', 'relationBuilder']
  } else if (mode === 'graph') {
    visibleWorkspacePanels.value = ['text', 'graph']
  } else {
    visibleWorkspacePanels.value = [...defaultWorkspacePanels]
  }
}
const workspaceSizes = reactive({
  left: 300,
  graph: 380,
  proposition: 320,
  text: 360
})
const activeResize = ref(null)
const propositions = ref([])
const relations = ref([])
const graphPropositions = ref([])
const graphRelations = ref([])
const graphGenerated = ref(false)
const graphDirty = ref(false)
const graphLayout = ref(EMPTY_LAYOUT())
const graphEditorDrawer = ref(false)
const editorPropositions = computed(() => propositionsForGraphEditor(
  propositions.value,
  relations.value,
  graphPropositions.value
))
const history = ref([])
const redoStack = ref([])
const labelDialog = ref(false)
const previewVisible = ref(false)
const previewUrl = ref('')
const profileVisible = ref(false)
const isPreviewable = computed(() => {
  const name = data.value?.config?.attachmentName || ''
  return name.toLowerCase().endsWith('.pdf') || name.toLowerCase().endsWith('.txt')
})
const selectedText = ref('')
const selectedStart = ref(0)
const selectedEnd = ref(0)
const editingPropositionId = ref('')
const labelPosition = ref({ left: 720, top: 160 })
const sourceTextEl = ref(null)
const memberBuilderEl = ref(null)
const labelPopoverRoot = ref(null)
const labelDragging = ref(false)
const labelDragOffset = ref({ x: 0, y: 0 })
const primaryTag = ref('')
const secondaryTag = ref('')
const relationForm = reactive({ type: '' })
const relationMembers = ref(['', ''])
const activeRelationId = ref('')
const focusRelationRequest = ref(0)

function focusRelation(relId) {
  activeRelationId.value = relId
  focusRelationRequest.value += 1
}
const editingRelationId = ref('')
const draggedElementIndex = ref(-1)
const manualElementOrder = ref(false)
const savedSnapshot = ref('')
const skipLeaveGuard = ref(false)

function currentSnapshot() {
  return JSON.stringify({ propositions: propositions.value, relations: relations.value })
}

function markSaved() {
  savedSnapshot.value = currentSnapshot()
}

function hasUnsavedChanges() {
  if (labelDialog.value && selectedText.value) return true
  return currentSnapshot() !== savedSnapshot.value
}

async function confirmLeave() {
  if (!hasUnsavedChanges()) return true
  try {
    await ElMessageBox.confirm(
        '当前内容尚未保存，离开后将丢失未保存的修改，是否继续离开？',
        '未保存的内容',
        { type: 'warning', confirmButtonText: '离开', cancelButtonText: '继续编辑' }
    )
    return true
  } catch {
    return false
  }
}

async function goBack() {
  const taskId = route.params.taskId
  const dataId = route.params.dataId
  const target = route.query.goldMaterial
      ? { path: `/teaching/materials/${route.query.goldMaterial}`, query: libraryContext(route.query) }
      : isArbitration.value
      ? (route.query.returnTo || `/review/${taskId}?docId=${dataId}&select=final`)
      : `/tasks/${taskId}/data`
  if (!(await confirmLeave())) return
  skipLeaveGuard.value = true
  router.push(target)
}

const adopting = ref(false)
async function adoptGold() {
  const materialId = route.query.goldMaterial
  if (!materialId || adopting.value) return
  if (!propositions.value.length) return ElMessage.warning('请先标注至少一个要素')
  adopting.value = true
  try {
    await ElMessageBox.confirm('将用当前标注替换案例中的标准答案。已发布任务使用的版本保持不变。', '写入案例标准答案', {
      type: 'warning', confirmButtonText: '确认写入', cancelButtonText: '继续编辑'
    })
    await submit(true)
    await client.post(`/teaching/materials/${materialId}/gold/adopt`, {
      taskId: route.params.taskId, dataId: route.params.dataId, revision: route.query.goldRevision
    })
    skipLeaveGuard.value = true
    ElMessage.success('标准答案已写回案例库')
    router.push({ path: `/teaching/materials/${materialId}`, query: libraryContext(route.query) })
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.response?.data?.message || e.message || '写入失败，请重试')
  } finally { adopting.value = false }
}

onBeforeRouteLeave(async (_to, _from, next) => {
  if (skipLeaveGuard.value) {
    skipLeaveGuard.value = false
    next()
    return
  }
  if (await confirmLeave()) next()
  else next(false)
})

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value))
}

function normalizeVisiblePanels(value) {
  if (value?.length) return
  visibleWorkspacePanels.value = ['text']
  ElMessage.info('至少保留一个工作区域')
}

function startColumnResize(target, event) {
  event.preventDefault()
  stopWorkspaceResize()
  activeResize.value = {
    kind: 'column',
    target,
    startX: event.clientX,
    startSize: workspaceSizes[target]
  }
  window.addEventListener('pointermove', moveWorkspaceResize)
  window.addEventListener('pointerup', stopWorkspaceResize)
  document.body.classList.add('resizing-workspace')
}

function startStackResize(target, event) {
  event.preventDefault()
  stopWorkspaceResize()
  activeResize.value = {
    kind: 'stack',
    target,
    startY: event.clientY,
    startSize: target === 'list' ? workspaceSizes.proposition : workspaceSizes.text
  }
  window.addEventListener('pointermove', moveWorkspaceResize)
  window.addEventListener('pointerup', stopWorkspaceResize)
  document.body.classList.add('resizing-workspace')
}

function moveWorkspaceResize(event) {
  const state = activeResize.value
  if (!state) return
  if (state.kind === 'column') {
    const delta = event.clientX - state.startX
    if (state.target === 'left') {
      workspaceSizes.left = clamp(state.startSize + delta, 220, 560)
    } else if (state.target === 'graph') {
      workspaceSizes.graph = clamp(state.startSize - delta, 280, 760)
    }
    return
  }
  const delta = event.clientY - state.startY
  if (state.target === 'list') {
    workspaceSizes.proposition = clamp(state.startSize + delta, 180, 620)
  } else if (state.target === 'center') {
    workspaceSizes.text = clamp(state.startSize + delta, 220, 680)
  }
}

function stopWorkspaceResize() {
  if (!activeResize.value) return
  activeResize.value = null
  window.removeEventListener('pointermove', moveWorkspaceResize)
  window.removeEventListener('pointerup', stopWorkspaceResize)
  document.body.classList.remove('resizing-workspace')
}

const relationOptions = computed(() => [
  ...propositions.value.map((p) => ({ label: `${p.propId} ${p.text.slice(0, 12)}`, value: p.propId })),
  ...relations.value.map((r) => ({ label: `${r.relId} ${formula(r)}`, value: r.relId }))
])

const relationRows = computed(() =>
  relationDisplayRows(
    relations.value,
    propositions.value,
    data.value?.config?.relationTypes || []
  )
)

const primaryTagOrder = computed(() => {
  const order = ['GM', 'SM', 'SF', 'GF']
  return [...(data.value?.config.primaryTags || [])].sort((a, b) => order.indexOf(a.shortName) - order.indexOf(b.shortName))
})

const orderedRelationTypes = computed(() => {
  const order = RELATION_TYPE_DISPLAY_ORDER
  return [...(data.value?.config.relationTypes || [])].sort((a, b) => order.indexOf(a.shortName) - order.indexOf(b.shortName))
})

const supportsMultiMember = computed(() => ['J', 'I'].includes(relationForm.type))
const relationTypeName = computed(() => orderedRelationTypes.value.find((item) => item.shortName === relationForm.type)?.name || '关系')
const secondaryTagsForCurrent = computed(() =>
  (data.value?.config.secondaryTags || []).filter(t => t.parentTag === primaryTag.value)
)
const selectedTag = computed(() => {
  const validSecondary = secondaryTagsForCurrent.value.some((tag) => tag.shortName === secondaryTag.value)
  return validSecondary ? secondaryTag.value : primaryTag.value
})
const activeRelationKey = computed(() => {
  const rel = relations.value.find((item) => item.relId === activeRelationId.value)
  return buildRelationSemanticKey(rel, relations.value, propositions.value)
})
const roleLabel = computed(() => {
  if (auth.user?.role === 'admin') return '超级管理员'
  if (auth.user?.canCreateTask) return '任务创建者'
  return '任务参与者'
})
const showPropositionList = computed(() => visibleWorkspacePanels.value.includes('propositions'))
const showRelationList = computed(() => visibleWorkspacePanels.value.includes('relations'))
const showTextPanel = computed(() => visibleWorkspacePanels.value.includes('text'))
const showRelationBuilder = computed(() => visibleWorkspacePanels.value.includes('relationBuilder'))
const showGraphPanel = computed(() => visibleWorkspacePanels.value.includes('graph'))
const showListColumn = computed(() => showPropositionList.value || showRelationList.value)
const showCenterWork = computed(() => showTextPanel.value || showRelationBuilder.value)
const workbenchStyle = computed(() => {
  const areaCount = [showListColumn.value, showCenterWork.value, showGraphPanel.value].filter(Boolean).length
  if (areaCount <= 1) {
    return {
      gridTemplateColumns: 'minmax(0, 1fr)',
      columnGap: '0'
    }
  }
  const columns = []
  if (showListColumn.value) columns.push(`${workspaceSizes.left}px`)
  if (showListColumn.value && (showCenterWork.value || showGraphPanel.value)) columns.push('14px')
  if (showCenterWork.value) columns.push('minmax(360px, 1fr)')
  if (showGraphPanel.value && (showListColumn.value || showCenterWork.value)) columns.push('14px')
  if (showGraphPanel.value) columns.push(showCenterWork.value ? `${workspaceSizes.graph}px` : 'minmax(0, 1fr)')
  return {
    gridTemplateColumns: columns.join(' '),
    columnGap: '0'
  }
})
const propositionBoxStyle = computed(() => {
  if (!showPropositionList.value || !showRelationList.value) {
    return {
      flex: '1 1 0',
      minHeight: 0,
      maxHeight: 'none',
      marginBottom: 0
    }
  }
  return {
    flex: `0 0 ${workspaceSizes.proposition}px`,
    maxHeight: 'none',
    marginBottom: 0
  }
})
const relationBoxStyle = computed(() => ({
  flex: '1 1 0',
  minHeight: 0,
  maxHeight: 'none',
  marginBottom: 0
}))
const centerWorkStyle = computed(() => {
  if (showTextPanel.value && showRelationBuilder.value) {
    return {
      gridTemplateRows: `${workspaceSizes.text}px 14px minmax(260px, 1fr)`,
      rowGap: '0'
    }
  }
  return {
    gridTemplateRows: 'minmax(0, 1fr)',
    rowGap: '0'
  }
})

watch(primaryTagOrder, (tags) => {
  if (tags.length > 0 && !primaryTag.value) primaryTag.value = tags[0].shortName
}, { immediate: true })

watch(secondaryTagsForCurrent, (tags) => {
  if (!tags.length) {
    secondaryTag.value = ''
    return
  }
  if (!tags.some((tag) => tag.shortName === secondaryTag.value)) {
    secondaryTag.value = tags[0].shortName
  }
}, { immediate: true })

watch(orderedRelationTypes, (types) => {
  if (types.length > 0 && !types.find(t => t.shortName === relationForm.type)) relationForm.type = types[0].shortName
}, { immediate: true })

const LABEL_POPOVER_MAX_WIDTH = 320
const LABEL_POPOVER_MARGIN = 12
const LABEL_POPOVER_MAX_HEIGHT = 480

function labelPopoverWidth() {
  if (typeof window === 'undefined') return LABEL_POPOVER_MAX_WIDTH
  return Math.max(260, Math.min(LABEL_POPOVER_MAX_WIDTH, window.innerWidth - LABEL_POPOVER_MARGIN * 2))
}

function labelGridColumns(isSecondary = false) {
  if (typeof window === 'undefined') return isSecondary ? 3 : 2
  if (window.innerWidth <= 760) return 1
  if (isSecondary && window.innerWidth <= 1180) return 2
  return isSecondary ? 3 : 2
}

function estimatedLabelPopoverHeight() {
  const primaryRows = Math.max(1, Math.ceil(primaryTagOrder.value.length / labelGridColumns(false)))
  const secondaryRows = Math.ceil(secondaryTagsForCurrent.value.length / labelGridColumns(true))
  const headHeight = 34
  const titleHeight = 24
  const optionHeight = window.innerWidth <= 1180 ? 42 : 46
  const secondaryTitleHeight = secondaryRows ? 24 : 0
  const actionHeight = 56
  const paddingAndGaps = 36
  return Math.min(
    LABEL_POPOVER_MAX_HEIGHT,
    headHeight + titleHeight + primaryRows * optionHeight + secondaryTitleHeight + secondaryRows * optionHeight + actionHeight + paddingAndGaps
  )
}

function clampLabelPosition(position) {
  if (typeof window === 'undefined') return position
  const width = labelPopoverWidth()
  const height = Math.min(estimatedLabelPopoverHeight(), window.innerHeight - LABEL_POPOVER_MARGIN * 2)
  return {
    left: Math.min(
      window.innerWidth - width - LABEL_POPOVER_MARGIN,
      Math.max(LABEL_POPOVER_MARGIN, position.left)
    ),
    top: Math.min(
      window.innerHeight - height - LABEL_POPOVER_MARGIN,
      Math.max(LABEL_POPOVER_MARGIN, position.top)
    )
  }
}

function centeredLabelTop() {
  if (typeof window === 'undefined') return 112
  const height = Math.min(estimatedLabelPopoverHeight(), window.innerHeight - LABEL_POPOVER_MARGIN * 2)
  return Math.round((window.innerHeight - height) / 2)
}

function labelPositionBesideElementList() {
  if (typeof window === 'undefined') return { left: 720, top: 112 }
  const anchor =
    document.querySelector('.list-card')
  const rect = anchor?.getBoundingClientRect?.()
  if (!rect) {
    return { left: Math.round(window.innerWidth / 2 - labelPopoverWidth() / 2), top: centeredLabelTop() }
  }
  return {
    left: rect.right + 12,
    top: centeredLabelTop()
  }
}

const labelPopupStyle = computed(() => {
  const position = clampLabelPosition(labelPosition.value)
  const availableHeight = Math.max(180, window.innerHeight - position.top - LABEL_POPOVER_MARGIN)
  return {
    left: `${position.left}px`,
    top: `${position.top}px`,
    width: `${labelPopoverWidth()}px`,
    maxHeight: `${Math.min(LABEL_POPOVER_MAX_HEIGHT, availableHeight)}px`
  }
})

const markedHtml = computed(() => {
  const text = data.value?.document.content || ''
  const ranges = [...propositions.value
      .filter((p) => p.propId !== editingPropositionId.value)
      .map((p) => ({ ...p, kind: 'confirmed' }))]
  if (labelDialog.value && selectedText.value) {
    ranges.push({ startPos: selectedStart.value, endPos: selectedEnd.value, propId: '待确认', kind: 'pending' })
  }
  let html = ''
  let cursor = 0
  ranges
      .sort((a, b) => a.startPos - b.startPos)
      .forEach((p) => {
        if (p.startPos < cursor) return
        html += escapeHtml(text.slice(cursor, p.startPos))
        const tone = p.kind === 'pending' ? 'tone-neutral' : tagTone(p.tag)
        const markClass = p.kind === 'pending' ? `annotation-mark ${tone} pending` : `annotation-mark ${tone}`
        const textClass = p.kind === 'pending' ? `annotation-text ${tone} pending` : `annotation-text ${tone}`
        const propId = escapeHtml(p.propId)
        html += `<mark class="${markClass}" data-prop-id="${propId}">${propId}</mark><span class="${textClass}" data-prop-id="${propId}">${escapeHtml(text.slice(p.startPos, p.endPos))}</span>`
        cursor = p.endPos
      })
  html += escapeHtml(text.slice(cursor))
  return html
})

function snapshot() {
  history.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  redoStack.value = []
}

function restore(raw) {
  const state = JSON.parse(raw)
  propositions.value = state.propositions
  relations.value = state.relations
}

function undo() {
  if (!history.value.length) return
  redoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  restore(history.value.pop())
  graphDirty.value = true
}

function redo() {
  if (!redoStack.value.length) return
  history.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  restore(redoStack.value.pop())
  graphDirty.value = true
}

function handleSelection(event) {
  if (isArbitration.value) return
  if (propositionLocked.value) return
  const sourceEl = event?.currentTarget
  const content = data.value?.document.content || ''
  const span = selectionSpanFromSourceElement(sourceEl, content)
  if (!span) return

  const selection = window.getSelection()
  const range = selection?.rangeCount ? selection.getRangeAt(0) : null
  const rect = range?.getBoundingClientRect?.() || { right: 0, top: 0 }

  selectedText.value = span.text
  selectedStart.value = span.start
  selectedEnd.value = span.end
  if (overlapsExisting(selectedStart.value, selectedEnd.value, editingPropositionId.value)) {
    ElMessage.warning('该文本已被框定或与已有要素重叠，请选择其他文本')
    window.getSelection()?.removeAllRanges()
    return
  }
  void rect
  addElementFromSelection()
}

function startLabelDrag(event) {
  if (event.button !== 0) return
  labelDragging.value = true
  labelDragOffset.value = {
    x: event.clientX - labelPosition.value.left,
    y: event.clientY - labelPosition.value.top
  }
  event.preventDefault()
}

function moveLabelDrag(event) {
  if (!labelDragging.value) return
  labelPosition.value = clampLabelPosition({
    left: event.clientX - labelDragOffset.value.x,
    top: event.clientY - labelDragOffset.value.y
  })
}

function stopLabelDrag() {
  labelDragging.value = false
}

function closeLabelOnOutsidePointer(event) {
  if (!labelDialog.value) return
  const target = event.target
  if (labelPopoverRoot.value?.contains(target)) return
  if (target?.closest?.('.el-popper, .el-message-box, .el-overlay, .el-select-dropdown')) return
  cancelLabel()
}

function choosePrimary(tag) {
  primaryTag.value = tag
  const nextSecondaryTags = (data.value?.config.secondaryTags || []).filter((item) => item.parentTag === tag)
  secondaryTag.value = nextSecondaryTags[0]?.shortName || ''
}

function cancelLabel() {
  selectedText.value = ''
  selectedStart.value = 0
  selectedEnd.value = 0
  editingPropositionId.value = ''
  labelDialog.value = false
  window.getSelection()?.removeAllRanges()
}

function confirmLabel() {
  if (!selectedText.value) return
  if (selectedStart.value < 0 || selectedEnd.value <= selectedStart.value) {
    ElMessage.warning('当前选区无效，请重新选择原文')
    cancelLabel()
    return
  }
  if (overlapsExisting(selectedStart.value, selectedEnd.value, editingPropositionId.value)) {
    ElMessage.warning('该文本与已有要素重叠，请重新选择')
    return
  }
  snapshot()
  const existingElement = propositions.value.find((item) => item.propId === editingPropositionId.value)
  const prop = {
    elementId: existingElement?.elementId || nextElementId(),
    propId: editingPropositionId.value || nextPropositionId(),
    sequenceNo: propositions.value.length + 1,
    startPos: selectedStart.value,
    endPos: selectedEnd.value,
    text: selectedText.value,
    tag: selectedTag.value || ''
  }
  const existingIndex = propositions.value.findIndex((item) => item.propId === editingPropositionId.value)
  if (existingIndex >= 0) propositions.value[existingIndex] = prop
  else propositions.value.push(prop)
  renumberElements({ sortByText: !manualElementOrder.value })
  graphDirty.value = true
  cancelLabel()
}

function reorder() {
  renumberElements({ sortByText: !manualElementOrder.value })
}

function addElementFromSelection() {
  if (!selectedText.value) return
  snapshot()
  propositions.value.push({
    elementId: nextElementId(),
    propId: nextPropositionId(),
    sequenceNo: propositions.value.length + 1,
    startPos: selectedStart.value,
    endPos: selectedEnd.value,
    text: selectedText.value,
    tag: ''
  })
  renumberElements({ sortByText: !manualElementOrder.value })
  graphDirty.value = true
  selectedText.value = ''
  selectedStart.value = 0
  selectedEnd.value = 0
  window.getSelection()?.removeAllRanges()
}

function renumberElements({ sortByText = false } = {}) {
  const oldToNew = new Map()
  if (sortByText) propositions.value.sort((a, b) => a.startPos - b.startPos)
  propositions.value = propositions.value.map((p, i) => {
    const nextId = `P${i + 1}`
    oldToNew.set(p.propId, nextId)
    return {
      ...p,
      elementId: p.elementId || `E${i + 1}`,
      propId: nextId,
      sequenceNo: i + 1,
      sortOrder: i + 1
    }
  })
  remapRelationMembers(oldToNew)
  sortRelationsByMaxProp()
  renumberRelations()
}

function nextElementId() {
  const nums = propositions.value
    .map((p) => Number(String(p.elementId || '').replace(/^E/, '')) || 0)
  return `E${(nums.length ? Math.max(...nums) : 0) + 1}`
}

function nextPropositionId() {
  return `P${propositions.value.length + 1}`
}

function resetRelationMembers(type = relationForm.type) {
  relationMembers.value = ['J', 'I'].includes(type) ? ['', ''] : ['', '']
}

function scrollMemberBuilder(position = 'top') {
  nextTick(() => {
    const el = memberBuilderEl.value
    if (!el) return
    el.scrollTop = position === 'bottom' ? el.scrollHeight : 0
  })
}

function clearRelation(keepType = true) {
  editingRelationId.value = ''
  resetRelationMembers(keepType ? relationForm.type : 'S')
  if (!keepType) relationForm.type = 'S'
  scrollMemberBuilder('top')
}

function addRelation() {
  const members = relationMembers.value.filter(Boolean)
  if (members.length < 2 || new Set(members).size !== members.length) {
    ElMessage.warning('请选择至少两个不同的要素或关系')
    return
  }
  if (!supportsMultiMember.value && members.length !== 2) {
    ElMessage.warning('当前关系类型只支持两个成员')
    return
  }
  const existingIndex = relations.value.findIndex((item) => item.relId === editingRelationId.value)
  const rel = {
    relId: editingRelationId.value || `R${relations.value.length + 1}`,
    type: relationForm.type,
    source: members[0],
    target: members[1],
    members
  }
  const duplicate = findDuplicateRelation(
    rel,
    relations.value,
    propositions.value,
    editingRelationId.value
  )
  if (duplicate) {
    const expression = formatRelationExpression(duplicate, relations.value, propositions.value)
    ElMessage.warning(`相同关系已存在（${duplicate.relId}：${expression}），请勿重复标注`)
    return
  }
  snapshot()
  if (existingIndex >= 0) relations.value[existingIndex] = rel
  else relations.value.push(rel)
  activeRelationId.value = rel.relId
  sortRelationsByMaxProp()
  renumberRelations()
  graphDirty.value = true
  clearRelation()
}

function editProposition(prop, event) {
  const tag = prop.tag || primaryTagOrder.value[0]?.shortName || ''
  const secondary = (data.value?.config?.secondaryTags || []).find((item) => item.shortName === tag)
  primaryTag.value = secondary?.parentTag || tag
  secondaryTag.value = secondary ? tag : ''
  selectedText.value = prop.text
  selectedStart.value = prop.startPos
  selectedEnd.value = prop.endPos
  editingPropositionId.value = prop.propId
  labelPosition.value = clampLabelPosition(labelPositionBesideElementList(event))
  labelDialog.value = true
}

function deleteProposition(prop) {
  if (isArbitration.value) return
  if (propositionLocked.value) return
  snapshot()
  propositions.value = propositions.value.filter((item) => item.propId !== prop.propId)
  relations.value = relations.value.filter((rel) => !relationMemberIds(rel).includes(prop.propId))
  removeInvalidRelations()
  if (editingPropositionId.value === prop.propId) cancelLabel()
  renumberElements()
  graphDirty.value = true
}

function focusProposition(prop) {
  const container = sourceTextEl.value
  if (!container || !prop?.propId) return
  const selector = `[data-prop-id="${CSS.escape(prop.propId)}"]`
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

function updatePropositionTag(prop, tag) {
  snapshot()
  const item = propositions.value.find((p) => p.elementId === prop.elementId || p.propId === prop.propId)
  if (!item) return
  item.tag = tag
  renumberElements()
  graphDirty.value = true
}

function editRelation(rel) {
  relationForm.type = rel.type
  relationMembers.value = [...(rel.members || [rel.source, rel.target]).filter(Boolean)]
  normalizeRelationMembers()
  editingRelationId.value = rel.relId
  activeRelationId.value = rel.relId
  scrollMemberBuilder('top')
}

function deleteRelation(rel) {
  snapshot()
  const beforeRelIds = new Set(relations.value.map((item) => item.relId))
  relations.value = relations.value.filter((item) => item.relId !== rel.relId)
  removeInvalidRelations()
  const afterRelIds = new Set(relations.value.map((item) => item.relId))
  const removedRelIds = [...beforeRelIds].filter((id) => !afterRelIds.has(id))
  if (graphLayout.value?.version === 2) {
    graphLayout.value = removeRelationsFromDocument(graphLayout.value, removedRelIds)
  }
  sortRelationsByMaxProp()
  renumberRelations()
  activeRelationId.value = ''
  graphDirty.value = true
}

function renumberRelations() {
  const oldToNew = new Map()
  relations.value = relations.value.map((rel, index) => {
    const nextId = `R${index + 1}`
    oldToNew.set(rel.relId, nextId)
    return { ...rel, relId: nextId }
  })
  remapRelationMembers(oldToNew)
  activeRelationId.value = oldToNew.get(activeRelationId.value) || activeRelationId.value
  editingRelationId.value = oldToNew.get(editingRelationId.value) || editingRelationId.value
}

function sortRelationsByMaxProp() {
  const originalIndex = new Map(relations.value.map((rel, index) => [rel.relId, index]))
  relations.value = [...relations.value].sort((a, b) =>
    compareRelationsForDisplay(a, b, relations.value, propositions.value, originalIndex)
  )
}

function startElementDrag(index) {
  if (propositionLocked.value) return
  draggedElementIndex.value = index
}

function dropElement(targetIndex) {
  if (propositionLocked.value) return
  const sourceIndex = draggedElementIndex.value
  draggedElementIndex.value = -1
  if (sourceIndex < 0 || sourceIndex === targetIndex) return
  snapshot()
  const next = [...propositions.value]
  const [moving] = next.splice(sourceIndex, 1)
  next.splice(targetIndex, 0, moving)
  propositions.value = next
  manualElementOrder.value = true
  renumberElements()
  graphDirty.value = true
}

function addMember() {
  if (!supportsMultiMember.value) return
  relationMembers.value.push('')
  scrollMemberBuilder('bottom')
}

function removeMember(index) {
  if (relationMembers.value.length <= 2) return
  relationMembers.value.splice(index, 1)
}

function setRelationType(type) {
  relationForm.type = type
  editingRelationId.value = ''
  resetRelationMembers(type)
  scrollMemberBuilder('top')
}

function normalizeRelationMembers() {
  const kept = relationMembers.value.filter(Boolean)
  if (supportsMultiMember.value) {
    relationMembers.value = kept.length >= 2 ? kept : [...kept, ...Array(2 - kept.length).fill('')]
    return
  }
  relationMembers.value = [kept[0] || '', kept[1] || '']
}

async function generateGraph() {
  const nextPropositions = propositions.value.map((item) => ({ ...item }))
  const nextRelations = relations.value.map((item) => ({ ...item }))
  const relKeyMap = relationIdRemapBySignature(graphRelations.value || [], nextRelations)
  const lockedConflict = lockedRelationConflict(graphLayout.value, nextRelations, relKeyMap)
  if (lockedConflict) {
    ElMessage.warning(`关系 ${lockedConflict} 已被锁定，请先在图示编辑器中解除锁定后再生成`)
    return
  }
  graphPropositions.value = nextPropositions
  graphRelations.value = nextRelations
  if (graphLayout.value?.version === 2) {
    graphLayout.value = await mergeDocumentWithAnnotation(
      graphLayout.value,
      graphPropositions.value,
      graphRelations.value,
      { relKeyMap }
    )
  }
  graphGenerated.value = true
  graphDirty.value = false
  ElMessage.success('图示已生成/刷新')
}

function clearGeneratedGraph() {
  if (!graphGenerated.value && !graphLayout.value?.nodes?.length) {
    ElMessage.info('当前没有可清除的图示')
    return
  }
  const nextLayout = clearGeneratedGraphPreserveLocked(graphLayout.value)
  const hasLockedGraph = Boolean(nextLayout.nodes?.length || nextLayout.edges?.length)
  graphLayout.value = hasLockedGraph ? nextLayout : EMPTY_DOCUMENT()
  if (hasLockedGraph) {
    graphPropositions.value = propositions.value.map((item) => ({ ...item }))
    graphRelations.value = relations.value.map((item) => ({ ...item }))
    graphGenerated.value = true
  } else {
    graphPropositions.value = []
    graphRelations.value = []
    graphGenerated.value = false
  }
  graphDirty.value = Boolean(propositions.value.length || relations.value.length)
  ElMessage.success(hasLockedGraph ? '已清除未锁定图示，锁定部分已保留' : '已清除生成图示')
}

function lockedRelationKeys(layout) {
  const keys = new Set()
  if (layout?.version !== 2) return keys
  ;(layout.nodes || []).forEach((node) => {
    if (node.data?.locked && node.data?.relKey) {
      keys.add(String(node.data.relKey))
    }
  })
  ;(layout.edges || []).forEach((edge) => {
    if (edge.data?.locked && edge.data?.relKey) {
      keys.add(String(edge.data.relKey))
    }
  })
  return keys
}

function relationSignature(rel, relationList = relations.value) {
  if (!rel) return ''
  return buildRelationSemanticKey(rel, relationList, propositions.value)
}

function relationIdRemapBySignature(previousRelations, nextRelations) {
  const previousBySignature = new Map()
  ;(previousRelations || []).forEach((rel) => {
    const signature = relationSignature(rel, previousRelations)
    if (signature && !previousBySignature.has(signature)) previousBySignature.set(signature, rel.relId)
  })
  const idMap = new Map()
  ;(nextRelations || []).forEach((rel) => {
    const signature = relationSignature(rel, nextRelations)
    const previousId = previousBySignature.get(signature)
    if (previousId && previousId !== rel.relId) idMap.set(String(previousId), String(rel.relId))
  })
  return idMap
}

function lockedRelationConflict(layout, nextRelations, relKeyMap = new Map()) {
  const rawLockedKeys = lockedRelationKeys(layout)
  const lockedKeys = new Set([...rawLockedKeys].map((key) => relKeyMap.get(key) || key))
  if (!lockedKeys.size) return ''

  const previousRelations = graphRelations.value || []
  const previousById = new Map(previousRelations.map((rel) => [rel.relId, rel]))
  const lockedSignatures = new Map()
  rawLockedKeys.forEach((relId) => {
    const rel = previousById.get(relId)
    const nextRelId = relKeyMap.get(relId) || relId
    if (rel) lockedSignatures.set(nextRelId, relationSignature(rel, previousRelations))
  })
  const nextSignatures = new Set((nextRelations || []).map((rel) => relationSignature(rel, nextRelations)))
  for (const [relId, signature] of lockedSignatures.entries()) {
    if (signature && !nextSignatures.has(signature)) return relId
  }

  const lockedSignatureSet = new Set(lockedSignatures.values())
  const previousSignatures = new Set(previousRelations.map((rel) => relationSignature(rel, previousRelations)))
  const nextById = new Map((nextRelations || []).map((rel) => [rel.relId, rel]))
  for (const rel of nextRelations || []) {
    const signature = relationSignature(rel, nextRelations)
    const changed = previousSignatures.has(signature)
      ? false
      : relationSignature(previousById.get(rel.relId), previousRelations) !== signature
    if (!changed) continue
    const lockedMember = relationMemberIds(rel)
      .map(String)
      .filter((id) => id.startsWith('R'))
      .find((id) => {
        if (lockedKeys.has(id)) return true
        const member = nextById.get(id)
        return member && lockedSignatureSet.has(relationSignature(member, nextRelations))
      })
    if (lockedMember) return lockedMember
  }
  return ''
}

function openGraphEditor() {
  if (hasUnsavedChanges()) {
    ElMessage.warning('当前标注内容尚未暂存，请先点击“暂存”后再编辑图示')
    return
  }
  graphEditorDrawer.value = true
}

function handleGraphEditorSaved(nextLayout) {
  graphLayout.value = nextLayout ? cloneLayout(nextLayout) : EMPTY_LAYOUT()
  graphPropositions.value = propositions.value.map((item) => ({ ...item }))
  graphRelations.value = relations.value.map((item) => ({ ...item }))
  graphGenerated.value = true
  graphDirty.value = false
}

function hydrateGraphPreview() {
  if (!propositions.value.length) return
  const hasExplicitGraphDocument = graphLayout.value?.version === 2
  const hasGraphDocumentContent = hasExplicitGraphDocument && Boolean(graphLayout.value.nodes?.length || graphLayout.value.edges?.length)
  if (hasExplicitGraphDocument) {
    graphPropositions.value = hasGraphDocumentContent ? propositions.value.map((item) => ({ ...item })) : []
    graphRelations.value = hasGraphDocumentContent ? relations.value.map((item) => ({ ...item })) : []
    graphGenerated.value = hasGraphDocumentContent
    graphDirty.value = false
    return
  }
  graphPropositions.value = propositions.value.map((item) => ({ ...item }))
  graphRelations.value = relations.value.map((item) => ({ ...item }))
  graphGenerated.value = true
  graphDirty.value = false
}

watch(
  () => [propositions.value, relations.value],
  async () => {
    if (!data.value) return
    if (!propositions.value.length && !relations.value.length) {
      if (!lockedRelationKeys(graphLayout.value).size) {
        graphPropositions.value = []
        graphRelations.value = []
        graphGenerated.value = false
        graphDirty.value = false
      }
      return
    }
    const nextPropositions = propositions.value.map((item) => ({ ...item }))
    const nextRelations = relations.value.map((item) => ({ ...item }))
    const relKeyMap = relationIdRemapBySignature(graphRelations.value || [], nextRelations)
    if (lockedRelationConflict(graphLayout.value, nextRelations, relKeyMap)) {
      graphDirty.value = true
      return
    }
    graphPropositions.value = nextPropositions
    graphRelations.value = nextRelations
    if (graphLayout.value?.version === 2 && (graphLayout.value.nodes?.length || graphLayout.value.edges?.length)) {
      graphLayout.value = await mergeDocumentWithAnnotation(
        graphLayout.value,
        graphPropositions.value,
        graphRelations.value,
        { relKeyMap }
      )
    }
    graphGenerated.value = true
    graphDirty.value = false
  },
  { deep: true }
)

async function submit(isDraft) {
  const taskId = Number(route.params.taskId)
  const dataId = Number(route.params.dataId)
  const layoutToSave = isDraft ? graphLayout.value : unlockGraphLayout(graphLayout.value)

  if (isArbitration.value) {
    await client.post('/reviews/manual', {
      taskId,
      dataId,
      propositions: propositions.value,
      relations: relations.value,
      graphLayout: graphLayoutForSave(layoutToSave),
      basedOnAnnotatorId: route.query.fromUserId ? Number(route.query.fromUserId) : null
    })
    if (!isDraft) graphLayout.value = cloneLayout(layoutToSave)
    markSaved()
    ElMessage.success(isDraft ? '裁定草稿已暂存' : '已保存裁定草稿，请在裁定界面确认')
    if (!isDraft) {
      const returnTo = route.query.returnTo || `/review/${taskId}?docId=${dataId}&select=final`
      router.push(returnTo)
    }
    return
  }

  if (!isDraft && !propositions.value.length && !relations.value.length) {
    ElMessage.warning('请标注后再提交')
    return
  }

  await client.post('/annotations/submit', {
    taskId,
    dataId,
    propositions: propositions.value,
    relations: relations.value,
    graphLayout: graphLayoutForSave(layoutToSave),
    isDraft
  })
  if (!isDraft) graphLayout.value = cloneLayout(layoutToSave)
  markSaved()
  ElMessage.success(isDraft ? '草稿已暂存' : '标注已提交')
  if (!isDraft) router.push(`/tasks/${route.params.taskId}/data`)
}

async function load() {
  const taskId = route.params.taskId
  const dataId = route.params.dataId
  data.value = await fetchAnnotationItem(client, taskId, dataId, route.query)
  propositions.value = normalizeElements(data.value.annotation.propositions || [])
  relations.value = [...(data.value.annotation.relations || [])]
  graphLayout.value = data.value.annotation.graphLayout
    ? cloneLayout(data.value.annotation.graphLayout)
    : EMPTY_LAYOUT()
  manualElementOrder.value = false
  sortRelationsByMaxProp()
  renumberElements({ sortByText: true })
  graphPropositions.value = []
  graphRelations.value = []
  graphGenerated.value = false
  graphDirty.value = propositions.value.length > 0 || relations.value.length > 0
  hydrateGraphPreview()
  markSaved()
}

function normalizeElements(items) {
  return [...items].map((item, index) => ({
    ...item,
    elementId: item.elementId || `E${index + 1}`,
    tag: item.tag || '',
    sequenceNo: item.sequenceNo || index + 1,
    sortOrder: item.sortOrder || item.sequenceNo || index + 1
  }))
}

function escapeHtml(value) {
  return value.replace(/[&<>"']/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]))
}

function formula(relation) {
  return formatRelationExpression(relation, relations.value, propositions.value)
}

function displayRelationMember(id) {
  if (propositions.value.some((item) => item.propId === id)) return id
  const rel = relations.value.find((item) => item.relId === id)
  return rel ? formula(rel) : id
}

function relationMemberIds(relation) {
  return relation.members || [relation.source, relation.target].filter(Boolean)
}

function remapRelationMembers(idMap) {
  if (!idMap.size) return
  relations.value = relations.value.map((rel) => {
    const members = relationMemberIds(rel).map((id) => idMap.get(id) || id)
    return { ...rel, source: members[0], target: members[1], members }
  })
  relationMembers.value = relationMembers.value.map((id) => idMap.get(id) || id)
}

function removeInvalidRelations() {
  let changed = true
  while (changed) {
    changed = false
    const validIds = new Set([
      ...propositions.value.map((item) => item.propId),
      ...relations.value.map((item) => item.relId)
    ])
    const next = relations.value.filter((rel) => relationMemberIds(rel).every((id) => validIds.has(id)))
    changed = next.length !== relations.value.length
    relations.value = next
  }
}

function overlapsExisting(start, end, ignoredPropId = '') {
  return propositions.value.some((p) => p.propId !== ignoredPropId && Math.max(start, p.startPos) < Math.min(end, p.endPos))
}

async function logout() {
  await auth.logout()
  skipLeaveGuard.value = true
  router.push('/login')
}

function attachmentUrl() {
  const config = data.value?.config
  if (!config?.id || !config?.attachmentName) return ''
  const token = getToken()
  return `/api/configs/versions/${config.id}/attachment?token=${token}&t=${Date.now()}`
}

function openGuide() {
  const url = attachmentUrl()
  if (!url) {
    ElMessage.warning('该版本未上传附件')
    return
  }
  previewUrl.value = url
  previewVisible.value = true
}

function downloadAttachment() {
  const config = data.value?.config
  const url = attachmentUrl()
  if (!url || !config?.attachmentName) {
    ElMessage.warning('该版本未上传附件')
    return
  }
  const a = document.createElement('a')
  a.href = url
  a.download = config.attachmentName
  a.click()
}

onMounted(() => {
  load()
  document.addEventListener('pointerdown', closeLabelOnOutsidePointer, true)
  window.addEventListener('mousemove', moveLabelDrag)
  window.addEventListener('mouseup', stopLabelDrag)
})

onUnmounted(() => {
  document.removeEventListener('pointerdown', closeLabelOnOutsidePointer, true)
  window.removeEventListener('mousemove', moveLabelDrag)
  window.removeEventListener('mouseup', stopLabelDrag)
  stopWorkspaceResize()
})
</script>

<style scoped>
/* 工作台视觉对齐系统 M3 规范 */

/* 顶栏 */
.annotate-page .annotate-topbar {
  background: #fff;
  border-bottom: 1px solid #dadce0;
  box-shadow: none;
}

.annotate-page .annotate-workbar {
  padding: 0 20px;
}

.annotate-page .annotate-title-group strong {
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  letter-spacing: 0;
}

.annotate-page :deep(.el-button) {
  border-radius: 999px;
}

.annotate-page :deep(.annotate-back-btn) {
  min-width: 0 !important;
  height: 36px !important;
  padding: 0 16px !important;
  color: #1a73e8 !important;
  background: #fff !important;
  border-color: #dadce0 !important;
  font-weight: 500 !important;
  box-shadow: none !important;
}

.annotate-page :deep(.annotate-back-btn:hover),
.annotate-page :deep(.annotate-back-btn:focus) {
  color: #174ea6 !important;
  background: #f8f9fa !important;
  border-color: #dadce0 !important;
}

.annotate-page :deep(.guide-btn) {
  height: 32px;
  padding: 0 14px;
  color: #0b57d0;
  background: #e8f0fe;
  border-color: transparent;
  font-weight: 500;
}

.annotate-page :deep(.guide-btn:hover) {
  color: #0b57d0;
  background: #d3e3fd;
  border-color: transparent;
}

.annotate-page :deep(.topbar-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 18px;
  color: #1a73e8;
  border-color: #dadce0;
  background: #fff;
}

.annotate-page :deep(.topbar-btn.ghost:hover) {
  color: #174ea6;
  background: #f8f9fa;
  border-color: #dadce0;
}

.annotate-page :deep(.submit-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 22px;
  color: #fff;
  background: #1a73e8;
  border-color: #1a73e8;
  font-weight: 500;
}

.annotate-page :deep(.submit-btn:hover) {
  background: #1765cc;
  border-color: #1765cc;
}

.annotate-page .toolbar :deep(.el-button),
.annotate-page .graph-toolbar-actions :deep(.el-button) {
  height: 32px;
}

.annotate-page :deep(.el-tag) {
  border-radius: 999px;
}

/* 卡片与标题 */
.annotate-page .annotate-card {
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  box-shadow: none;
}

.annotate-page .section-title h3,
.annotate-page .list-card h3,
.annotate-page .text-card h3,
.annotate-page .graph-card h3,
.annotate-page .relation-builder h3 {
  font-family: var(--font-body);
  font-size: 15px;
  font-weight: 600;
  color: #202124;
  letter-spacing: 0;
}

.annotate-page .section-title :deep(.el-tag) {
  height: 20px;
  padding: 0 8px;
  border: 0;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-weight: 600;
}

/* 列表 */
.annotate-page .list-box {
  display: flex;
  flex-direction: column;
  padding: 0;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
}

.annotate-page .list-rows-scroll {
  min-height: 0;
  flex: 1 1 auto;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.annotate-page .proposition-table-list,
.annotate-page .relation-box {
  background: #fff;
}

.annotate-page .list-empty {
  padding: 48px 12px;
  text-align: center;
  color: #80868b;
  font-size: 13px;
}

.annotate-page .proposition-table-head,
.annotate-page .relation-table-head {
  flex: 0 0 40px;
  min-height: 40px;
  padding: 0 14px;
  box-sizing: border-box;
  background: #f8f9fa;
  color: #5f6368;
  font-weight: 600;
  border-bottom: 1px solid #e8eaed;
  box-shadow: 0 6px 10px rgba(255, 255, 255, 0.96);
}

.annotate-page .relation-table-head,
.annotate-page .relation-table-row {
  grid-template-columns: 38px minmax(0, 1fr) minmax(64px, max-content) auto;
}

.annotate-page .proposition-table-row,
.annotate-page .relation-table-row {
  border-bottom: 1px solid #f1f3f4;
  background: transparent;
}

.annotate-page .proposition-table-row:nth-child(odd) {
  background: transparent;
}

.annotate-page .proposition-table-row:hover,
.annotate-page .relation-table-row:hover {
  background: #f8f9fa;
}

.annotate-page .relation-table-row.active,
.annotate-page .relation-table-row.active:hover {
  background: #e8f0fe;
  color: #0b57d0;
}

.annotate-page .proposition-table-row .proposition-row-actions {
  background: linear-gradient(90deg, rgba(248, 249, 250, 0), #f8f9fa 28%);
}

.annotate-page .relation-box .relation-table-row .item-actions {
  background: linear-gradient(90deg, rgba(248, 249, 250, 0), #f8f9fa 26%);
}

.annotate-page .relation-box .relation-table-row.active .item-actions {
  background: linear-gradient(90deg, rgba(232, 240, 254, 0), #e8f0fe 26%);
}

/* 原文 */
.annotate-page .source-text {
  background: #fafbfc;
  border: 1px solid #e8eaed;
  border-radius: 12px;
}

.annotate-page .source-text :deep(.annotation-mark) {
  background: var(--tone-fg, #1967d2);
  box-shadow: none;
}

.annotate-page .source-text :deep(.annotation-mark.tone-neutral),
.annotate-page .source-text :deep(.annotation-mark.pending) {
  background: #64748b;
  color: #fff;
}

.annotate-page .source-text :deep(.annotation-text) {
  background: var(--tone-bg, #e8f0fe);
  border-bottom: 0;
  box-shadow: none;
}

.annotate-page .source-text :deep(.annotation-text.tone-neutral),
.annotate-page .source-text :deep(.annotation-text.pending) {
  background: #e2e8f0;
}

/* 关系组装 */
.annotate-page .relation-builder {
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  box-shadow: none;
}

.annotate-page .relation-buttons :deep(.el-button) {
  height: 38px;
  color: #3c4043;
  border-color: #dadce0;
  background: #fff;
  font-weight: 500;
}

.annotate-page .relation-buttons :deep(.el-button:hover) {
  color: #0b57d0;
  border-color: #dadce0;
  background: #f8f9fa;
}

.annotate-page .relation-buttons :deep(.el-button.active) {
  color: #0b57d0;
  border-color: transparent;
  background: #e8f0fe;
  font-weight: 600;
}

.annotate-page .relation-input-card.modern-builder {
  background: #fff;
  border: 1px solid #e8eaed;
  border-radius: 14px;
}

.annotate-page .relation-builder-head {
  background: #f8f9fa;
  border: 1px solid #e8eaed;
  border-radius: 12px;
}

.annotate-page .relation-type-preview {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 9999px;
  background: var(--tone-bg, #e8f0fe);
  color: var(--tone-fg, #1967d2);
  font-family: var(--font-body);
  font-weight: 700;
}

.annotate-page .relation-builder-head strong {
  font-weight: 600;
  color: #202124;
}

.annotate-page .relation-builder-head span {
  color: #5f6368;
}

.annotate-page .member-slot {
  border: 1px solid #e8eaed;
  border-radius: 12px;
}

.annotate-page .member-index {
  background: #e8f0fe;
  color: #0b57d0;
  font-weight: 600;
}

.annotate-page .add-member-btn {
  border-color: #dadce0;
  border-radius: 12px;
  color: #1a73e8;
}

.annotate-page .add-member-btn:hover {
  border-color: #dadce0;
  background: #f8f9fa;
}

/* 图谱占位 */
.annotate-page .graph-placeholder {
  border: 1px dashed #dadce0;
  border-radius: 12px;
  background: #f8f9fa;
  color: #5f6368;
}

.annotate-page .graph-placeholder strong {
  font-family: var(--font-body);
  font-weight: 600;
  color: #3c4043;
}

/* 标签弹层 */
.annotate-page .tag-popover {
  border: 1px solid #dadce0;
  border-radius: 16px;
  box-shadow: 0 10px 30px rgba(60, 64, 67, 0.18);
}

.annotate-page .tag-popover-head strong {
  font-family: var(--font-body);
  font-size: 14px;
  font-weight: 600;
  color: #202124;
}

.annotate-page .modern-tag-actions {
  border-top: 1px solid #e8eaed;
}

.annotate-page .tag-group-title {
  color: #5f6368;
  letter-spacing: 0.04em;
}

.annotate-page .modern-tag-option {
  border-color: #dadce0;
  border-radius: 12px;
}

.annotate-page .modern-tag-option strong {
  font-family: var(--font-body);
  font-weight: 600;
}

.annotate-page .modern-tag-option span {
  color: #5f6368;
}

.annotate-page .modern-tag-option:hover {
  border-color: #1a73e8;
  background: #f8f9fa;
}

.annotate-page .modern-tag-option.selected,
.annotate-page .modern-tag-option.selected:hover {
  border-color: transparent;
  background: #e8f0fe;
  box-shadow: none;
}

.annotate-page .modern-tag-option.selected strong,
.annotate-page .modern-tag-option.selected span {
  color: #0b57d0;
}

/* 拖拽分隔条 */
.annotate-page .resize-handle::before {
  background: #dadce0;
}

.annotate-page .resize-handle:hover::before {
  background: #1a73e8;
}
</style>
