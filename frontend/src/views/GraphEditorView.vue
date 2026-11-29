<template>
  <div v-if="loaded" class="graph-editor-page" :class="{ embedded: props.embedded }">
    <header class="ge-topbar">
      <div class="ge-topbar-left">
        <el-button class="annotate-back-btn" @click="goBack">
          ← {{ props.embedded ? '收起编辑器' : '返回标注台' }}
        </el-button>
        <span class="mf-wb-badge">论证图谱编辑器</span>
        <strong class="ge-doc-title">{{ documentTitle || '未命名文书' }}</strong>
        <span v-if="dirty" class="ge-dirty-pill">● 未保存修改</span>
      </div>

      <div class="ge-topbar-right">
        <div class="ge-btn-group">
          <button type="button" class="ge-bar-btn" :disabled="!canUndo" title="撤销" @click="undo">
            ↶ 撤销
          </button>
          <button type="button" class="ge-bar-btn" :disabled="!canRedo" title="重做" @click="redo">
            ↷ 重做
          </button>
        </div>

        <div class="ge-btn-group">
          <button
            type="button"
            class="ge-bar-btn"
            :class="{ 'is-active': snapEnabled }"
            title="拖动时自动中心磁吸并显示蓝色参考线（按住 Alt 可临时自由拖动）"
            @click="snapEnabled = !snapEnabled"
          >
            ⊞ 磁吸对齐{{ snapEnabled ? '：开' : '：关' }}
          </button>
          <button
            type="button"
            class="ge-bar-btn"
            title="保留当前节点位置，一键将所有未锁定连线规整为正交或直线"
            @click="tidyAllEdges"
          >
            ⇼ 规整连线
          </button>
          <button
            type="button"
            class="ge-bar-btn"
            title="根据当前标注要素与关系重新生成标准层次布局"
            @click="importFromAnnotation"
          >
            ↻ 自动重排
          </button>
          <button type="button" class="ge-bar-btn" @click="fitView">
            ⊡ 适应视野
          </button>
        </div>

        <el-button plain @click="exportPng">导出 PNG</el-button>
        <el-button type="primary" :loading="saving" @click="saveLayout">保存图谱</el-button>
      </div>
    </header>

    <div class="ge-stage">
      <!-- 左上角轻量化悬浮工具坞 -->
      <aside class="ge-left-dock" aria-label="绘图工具坞">
        <div class="ge-dock-label">交互模式</div>
        <div class="ge-tool-list">
          <button
            v-for="item in tools"
            :key="item.id"
            type="button"
            class="ge-tool-btn"
            :class="{ active: tool === item.id, danger: item.id === 'delete' }"
            @click="selectTool(item.id)"
          >
            <span class="ge-tool-icon">{{ item.icon }}</span>
            <span>{{ item.label }}</span>
          </button>
        </div>

        <div class="ge-dock-divider" />

        <div class="ge-dock-label">置入元素</div>
        <button type="button" class="ge-add-prop-btn" @click="openPropPicker">
          ＋ 置入标注要素
        </button>

        <div class="ge-hub-grid">
          <button
            v-for="rel in hubRelTypes"
            :key="rel.id"
            type="button"
            class="ge-hub-btn"
            :class="{ active: tool === 'add-hub' && addRelType === rel.id }"
            :title="`点击后在画布放置 ${rel.label} (${rel.id}) 节点`"
            @click="selectAddHub(rel.id)"
          >
            <strong>{{ rel.id }}</strong>
            <span>{{ rel.label }}</span>
          </button>
        </div>

        <button
          type="button"
          class="ge-merge-btn"
          :class="{ ready: selectedPropCount >= 2 }"
          title="先框选或 Ctrl+点击至少 2 个要素节点，再点击合并为同一关系"
          @click="applyIdentityMerge"
        >
          ⧉ 合并同一关系 (I)
        </button>
      </aside>

      <!-- 顶部居中：选中即现的上下文快捷操作胶囊（彻底替代原右侧属性栏） -->
      <transition name="ge-pop">
        <div v-if="hasSelection" class="ge-context-bar">
          <!-- 1. 连线选中态：原地开关箭头、反转箭头、正交/拉直、锁定、删除 -->
          <template v-if="selectedEdge">
            <span class="ge-ctx-tag">连线 {{ selectedEdge.source }} → {{ selectedEdge.target }}</span>
            <span class="ge-ctx-sep" />
            <button
              type="button"
              class="ge-ctx-btn"
              :class="{ active: edgeForm.directed }"
              :disabled="selectedEdge.data?.locked"
              @click="toggleEdgeDirected"
            >
              {{ edgeForm.directed ? '✓ 有向箭头' : '○ 无箭头' }}
            </button>
            <button
              type="button"
              class="ge-ctx-btn is-primary-soft"
              :disabled="selectedEdge.data?.locked"
              @click="reverseSelectedEdge"
            >
              ⇄ 反转箭头方向
            </button>
            <span class="ge-ctx-sep" />
            <button
              type="button"
              class="ge-ctx-btn"
              :disabled="selectedEdge.data?.locked"
              @click="orthoSelectedEdge"
            >
              ⇼ 正交折线
            </button>
            <button
              type="button"
              class="ge-ctx-btn"
              :disabled="selectedEdge.data?.locked"
              @click="clearEdgeBends"
            >
              ╱ 直接拉直
            </button>
            <span class="ge-ctx-sep" />
            <button
              type="button"
              class="ge-ctx-btn"
              @click="selectedEdge.data?.locked ? unlockSelection() : lockSelection()"
            >
              {{ selectedEdge.data?.locked ? '🔓 解锁' : '🔒 锁定' }}
            </button>
            <button
              type="button"
              class="ge-ctx-btn is-danger"
              :disabled="selectedEdge.data?.locked"
              @click="removeCurrentSelection"
            >
              删除
            </button>
          </template>

          <!-- 2. 多节点框选/多选态：一键对齐与等距排布 + 合并同一 -->
          <template v-else-if="selectedNodeCount > 1">
            <span class="ge-ctx-tag">已选 {{ selectedNodeCount }} 个节点</span>
            <span class="ge-ctx-sep" />
            <button type="button" class="ge-ctx-btn" title="左边缘对齐" @click="alignNodes('left')">
              ⫯ 左对齐
            </button>
            <button type="button" class="ge-ctx-btn" title="水平中心对齐（排成竖列）" @click="alignNodes('centerX')">
              ⫰ 排成一列
            </button>
            <button type="button" class="ge-ctx-btn" title="垂直中心对齐（排成横行）" @click="alignNodes('centerY')">
              ☰ 排成一行
            </button>
            <button
              v-if="selectedNodeCount >= 3"
              type="button"
              class="ge-ctx-btn"
              title="按水平方向等间距分布"
              @click="alignNodes('distributeX')"
            >
              ⇔ 水平等距
            </button>
            <button
              v-if="selectedNodeCount >= 3"
              type="button"
              class="ge-ctx-btn"
              title="按垂直方向等间距分布"
              @click="alignNodes('distributeY')"
            >
              ⇕ 垂直等距
            </button>
            <template v-if="selectedPropCount >= 2">
              <span class="ge-ctx-sep" />
              <button type="button" class="ge-ctx-btn is-primary-soft" @click="applyIdentityMerge">
                ⧉ 合并同一 (I)
              </button>
            </template>
            <span class="ge-ctx-sep" />
            <button type="button" class="ge-ctx-btn" @click="lockSelection">🔒 锁定</button>
            <button type="button" class="ge-ctx-btn" @click="unlockSelection">🔓 解锁</button>
            <button type="button" class="ge-ctx-btn is-danger" @click="removeCurrentSelection">
              删除选中
            </button>
          </template>

          <!-- 3. 单节点选中态：原地切换关系类型或编辑标签 -->
          <template v-else-if="selectedNode">
            <span class="ge-ctx-tag">{{ nodeTypeLabel(selectedNode) }}</span>
            <span class="ge-ctx-sep" />

            <template v-if="isHubNode(selectedNode)">
              <div class="ge-inline-pills">
                <button
                  v-for="rel in hubRelTypes"
                  :key="rel.id"
                  type="button"
                  class="ge-mini-pill"
                  :class="{ active: nodeForm.relType === rel.id }"
                  :disabled="selectedNode.data?.locked"
                  @click="quickChangeHubType(rel.id)"
                >
                  {{ rel.id }} {{ rel.label }}
                </button>
              </div>
              <el-input
                v-model="nodeForm.relKey"
                size="small"
                placeholder="编号"
                style="width: 78px"
                :disabled="selectedNode.data?.locked"
                @change="applyNodeForm"
              />
            </template>

            <template v-else-if="isIdentityNode(selectedNode)">
              <span class="ge-ctx-text">成员：{{ identityMembersText(selectedNode) }}</span>
            </template>

            <template v-else>
              <span class="ge-ctx-label">显示名</span>
              <el-input
                v-model="nodeForm.label"
                size="small"
                style="width: 96px"
                :disabled="selectedNode.data?.locked"
                @change="applyNodeForm"
              />
              <span v-if="selectedNode.data?.tag" class="ge-prop-tag-pill">{{ selectedNode.data.tag }}</span>
            </template>

            <span class="ge-ctx-sep" />
            <button
              type="button"
              class="ge-ctx-btn"
              @click="selectedNode.data?.locked ? unlockSelection() : lockSelection()"
            >
              {{ selectedNode.data?.locked ? '🔓 解锁' : '🔒 锁定' }}
            </button>
            <button
              type="button"
              class="ge-ctx-btn is-danger"
              :disabled="selectedNode.data?.locked"
              @click="removeCurrentSelection"
            >
              删除
            </button>
          </template>
        </div>
      </transition>

      <!-- 全幅主画布 -->
      <main class="ge-canvas-wrap">
        <GraphEditorCanvas
          ref="canvasRef"
          v-model:document="graphDocument"
          :snap-enabled="snapEnabled"
          :tool="tool"
          :add-rel-type="addRelType"
          editable
          v-model:selected-node-id="selectedNodeId"
          v-model:selected-edge-id="selectedEdgeId"
          v-model:selected-node-count="selectedNodeCount"
          v-model:selected-prop-count="selectedPropCount"
          :propositions="propositions"
          :relations="relations"
          :active-relation-id="props.activeRelationId"
          :active-relation-key="props.activeRelationKey"
          :focus-relation-request="props.focusRelationRequest"
          @hub-placed="tool = 'select'"
          @edit-start="onEditStart"
          @change="onDocumentChange"
        />
      </main>

      <!-- 右下角轻量统计与按需展开的操作指南气泡 -->
      <div class="ge-bottom-hud">
        <div class="ge-hud-pill">
          <span>要素 <b>{{ stats.props }}</b></span>
          <span>·</span>
          <span>关系 <b>{{ stats.hubs }}</b></span>
          <span>·</span>
          <span>连线 <b>{{ stats.edges }}</b></span>
          <template v-if="lockStats.total > 0">
            <span>·</span>
            <span class="ge-lock-count">已锁定 {{ lockStats.total }}</span>
            <button type="button" class="ge-unlock-link" @click="unlockAll">全部解锁</button>
          </template>
        </div>

        <el-popover placement="top-end" :width="320" trigger="click">
          <template #reference>
            <button type="button" class="ge-help-pill">? 快捷操作提示</button>
          </template>
          <div class="ge-help-popover">
            <strong>画布操作速查</strong>
            <ul>
              <li><b>拖动对齐</b>：拖动节点靠近同行/同列中心会自动吸附并拉直连线；按住 <code>Alt</code> 可临时自由微调。</li>
              <li><b>批量排布</b>：切换「框选多选」或按住 <code>Ctrl</code> 点选多个节点，顶部即现「排成一行 / 一列 / 等距分布」。</li>
              <li><b>修改连线</b>：点击任意连线即可在顶部一键<b>反转箭头方向</b>、正交规整或直接拉直；拖拽线段中点可微调折角。</li>
              <li><b>快捷键</b>：选中节点或连线后按 <code>Delete</code> 即可删除。</li>
            </ul>
          </div>
        </el-popover>
      </div>
    </div>
  </div>
  <div v-else class="graph-editor-loading">正在加载论证图谱…</div>

  <el-dialog
    v-model="propPickerVisible"
    title="置入标注要素节点"
    width="520px"
    :close-on-click-modal="true"
    destroy-on-close
    @closed="resetPropPicker"
  >
    <p class="prop-picker-hint">勾选需要置入画布的要素节点。同一要素支持多次置入，便于在多分支推理中分别连接。</p>
    <div v-if="!propositions.length" class="prop-picker-empty">暂无标注要素，请先返回标注工作台划选要素。</div>
    <template v-else>
      <div class="prop-picker-toolbar">
        <el-checkbox
          :model-value="allAvailableSelected"
          :indeterminate="someAvailableSelected && !allAvailableSelected"
          :disabled="!availablePropOptions.length"
          @change="toggleSelectAllAvailable"
        >
          全选要素（{{ availablePropOptions.length }}）
        </el-checkbox>
        <span class="prop-picker-count">已选 {{ propPickerSelection.length }} 项</span>
      </div>
      <el-checkbox-group v-model="propPickerSelection" class="prop-picker-list">
        <label
          v-for="item in propPickerOptions"
          :key="item.propId"
          class="prop-picker-item"
          :class="{ 'has-instances': item.instanceCount > 0, 'is-checked': propPickerSelection.includes(item.propId) }"
        >
          <el-checkbox :label="item.propId">
            <span class="prop-picker-id">{{ item.propId }}</span>
            <el-tag size="small" effect="plain">{{ item.tag || '未标类型' }}</el-tag>
            <span class="prop-picker-text">{{ item.textPreview }}</span>
            <el-tag v-if="item.instanceCount" size="small" type="info">画布已有 {{ item.instanceCount }}</el-tag>
          </el-checkbox>
        </label>
      </el-checkbox-group>
    </template>
    <template #footer>
      <el-button @click="propPickerVisible = false">取消</el-button>
      <el-button type="primary" :disabled="!propPickerSelection.length" @click="confirmAddPropositions">
        置入画布（{{ propPickerSelection.length }}）
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import GraphEditorCanvas from '../components/GraphEditorCanvas.vue'
import { renderGraphDocumentPngBlob } from '../utils/graphImageExport'
import { saveBlobAs } from '../utils/saveFile'
import { annotatePageRoute, arbitrationDraftQuery, fetchAnnotationItem, isArbitrationMode } from '../utils/annotationRoute'
import {
  cloneDocument,
  documentSummary,
  EMPTY_DOCUMENT,
  getPropMemberIds,
  hubTypeForRelation,
  isIdentityPropNode,
  importFromAnnotation as buildFromAnnotation,
  migrateLayoutToDocument
} from '../utils/graphDocument'

const route = useRoute()
const router = useRouter()
const isArbitration = computed(() => isArbitrationMode(route.query))
const props = defineProps({
  embedded: { type: Boolean, default: false },
  initialDocumentTitle: { type: String, default: '' },
  initialPropositions: { type: Array, default: () => [] },
  initialRelations: { type: Array, default: () => [] },
  initialGraphDocument: { type: Object, default: null },
  activeRelationId: { type: String, default: '' },
  activeRelationKey: { type: String, default: '' },
  focusRelationRequest: { type: Number, default: 0 }
})
const emit = defineEmits(['close', 'saved'])

const loaded = ref(false)
const saving = ref(false)
const dirty = ref(false)
const snapEnabled = ref(true)
const documentTitle = ref('')
const propositions = ref([])
const relations = ref([])
const graphDocument = ref(EMPTY_DOCUMENT())
const savedSnapshot = ref('')
const canvasRef = ref(null)
const tool = ref('select')
const addRelType = ref('S')
const selectedNodeId = ref('')
const selectedEdgeId = ref('')
const selectedNodeCount = ref(0)
const selectedPropCount = ref(0)
const history = ref([])
const redoStack = ref([])
const propPickerVisible = ref(false)
const propPickerSelection = ref([])

const propInstanceCounts = computed(() => {
  const counts = new Map()
  for (const node of graphDocument.value.nodes || []) {
    if (node.type !== 'prop') continue
    getPropMemberIds(node).forEach((id) => {
      counts.set(id, (counts.get(id) || 0) + 1)
    })
  }
  return counts
})

const propPickerOptions = computed(() =>
  propositions.value.map((p) => ({
    propId: p.propId,
    tag: p.tag,
    textPreview: (p.text || '').slice(0, 36) + ((p.text || '').length > 36 ? '…' : ''),
    instanceCount: propInstanceCounts.value.get(p.propId) || 0
  }))
)

const availablePropOptions = computed(() => propPickerOptions.value)

const allAvailableSelected = computed(() => {
  const available = availablePropOptions.value.map((p) => p.propId)
  return available.length > 0 && available.every((id) => propPickerSelection.value.includes(id))
})

const someAvailableSelected = computed(() => {
  const available = new Set(availablePropOptions.value.map((p) => p.propId))
  return propPickerSelection.value.some((id) => available.has(id))
})

const tools = [
  { id: 'select', label: '选择 / 移动', icon: '✥' },
  { id: 'pan', label: '框选多选', icon: '⬚' },
  { id: 'connect', label: '绘制连线', icon: '↗' },
  { id: 'delete', label: '点击删除', icon: '⌫' }
]

const relTypes = [
  { id: 'S', label: '支持' },
  { id: 'A', label: '反对' },
  { id: 'M', label: '涵摄' },
  { id: 'J', label: '组合' },
  { id: 'I', label: '同一' }
]

const hubRelTypes = computed(() => relTypes.filter((rel) => rel.id !== 'I'))

const nodeForm = reactive({ label: '', relType: 'S', relKey: '' })
const edgeForm = reactive({ directed: false })

const stats = computed(() => documentSummary(graphDocument.value))
const canUndo = computed(() => history.value.length > 0)
const canRedo = computed(() => redoStack.value.length > 0)
const hasSelection = computed(() => selectedNodeCount.value > 0 || !!selectedEdgeId.value)
const lockStats = computed(() => {
  const nodes = (graphDocument.value.nodes || []).filter((node) => node.data?.locked).length
  const edges = (graphDocument.value.edges || []).filter((edge) => edge.data?.locked).length
  return { nodes, edges, total: nodes + edges }
})

const selectedNode = computed(() => graphDocument.value.nodes?.find((n) => n.id === selectedNodeId.value) || null)
const selectedEdge = computed(() => graphDocument.value.edges?.find((e) => e.id === selectedEdgeId.value) || null)

function isHubNode(node) {
  return String(node?.type || '').startsWith('hub-')
}

function isIdentityNode(node) {
  return isIdentityPropNode(node)
}

function identityMembersText(node) {
  return getPropMemberIds(node).join('、')
}

function nodeTypeLabel(node) {
  if (node.type === 'prop') {
    return isIdentityNode(node) ? '同一关系节点' : `要素 ${node.id}`
  }
  return `关系枢纽 (${node.data?.relType || '?'})`
}

watch(selectedNode, (node) => {
  if (!node) return
  nodeForm.label = node.data?.label || node.id
  nodeForm.relType = node.data?.relType || 'S'
  nodeForm.relKey = node.data?.relKey || ''
})

watch(selectedEdge, (edge) => {
  if (!edge) return
  edgeForm.directed = edge.data?.directed ?? false
})

function selectTool(id) {
  tool.value = id
}

function syncDocumentFromCanvas() {
  const snap = canvasRef.value?.getDocumentSnapshot()
  if (snap) graphDocument.value = snap
}

function openPropPicker() {
  if (!propositions.value.length) {
    ElMessage.warning('暂无标注要素，请先在标注工作台添加')
    return
  }
  syncDocumentFromCanvas()
  const missing = availablePropOptions.value.filter((p) => p.instanceCount === 0).map((p) => p.propId)
  propPickerSelection.value = missing.length ? missing : availablePropOptions.value.map((p) => p.propId)
  propPickerVisible.value = true
}

function resetPropPicker() {
  propPickerSelection.value = []
}

function toggleSelectAllAvailable(checked) {
  if (checked) {
    propPickerSelection.value = availablePropOptions.value.map((p) => p.propId)
  } else {
    propPickerSelection.value = []
  }
}

function confirmAddPropositions() {
  const selected = propositions.value.filter((p) => propPickerSelection.value.includes(p.propId))
  if (!selected.length) {
    ElMessage.warning('请选择要置入的要素')
    return
  }
  snapshot('添加要素节点')
  const added = canvasRef.value?.addPropositionNodes(selected) || 0
  if (!added) {
    ElMessage.info('未添加要素节点')
    return
  }
  propPickerVisible.value = false
  tool.value = 'select'
  dirty.value = true
  ElMessage.success(`已置入 ${added} 个要素节点`)
  fitView()
}

function applyIdentityMerge() {
  syncDocumentFromCanvas()
  const selected = (canvasRef.value?.getSelectedNodes?.() || []).filter((node) => node.type === 'prop')
  if (selected.length < 2) {
    ElMessage.warning('请先使用「框选多选」或按住 Ctrl 点击选中至少 2 个要素节点')
    return
  }
  snapshot('同一关系')
  const mergedId = canvasRef.value?.mergeIdentityNodes(selected.map((node) => node.id))
  if (!mergedId) {
    ElMessage.error('合并失败，请确认所选均为要素节点')
    return
  }
  dirty.value = true
  ElMessage.success('已合并为同一关系节点')
}

function selectAddHub(relType) {
  if (tool.value === 'add-hub' && addRelType.value === relType) {
    tool.value = 'select'
    return
  }
  addRelType.value = relType
  tool.value = 'add-hub'
}

function snapshot(reason = '编辑') {
  history.value.push(JSON.stringify({ doc: graphDocument.value, reason }))
  redoStack.value = []
}

function onEditStart(reason) {
  snapshot(reason)
}

function onDocumentChange() {
  dirty.value = JSON.stringify(graphDocument.value) !== savedSnapshot.value
}

function undo() {
  if (!history.value.length) return
  redoStack.value.push(JSON.stringify(graphDocument.value))
  graphDocument.value = JSON.parse(history.value.pop()).doc
  dirty.value = JSON.stringify(graphDocument.value) !== savedSnapshot.value
  canvasRef.value?.importDocument(graphDocument.value)
}

function redo() {
  if (!redoStack.value.length) return
  history.value.push(JSON.stringify(graphDocument.value))
  graphDocument.value = JSON.parse(redoStack.value.pop())
  dirty.value = JSON.stringify(graphDocument.value) !== savedSnapshot.value
  canvasRef.value?.importDocument(graphDocument.value)
}

function tidyAllEdges() {
  syncDocumentFromCanvas()
  if (!graphDocument.value.edges?.length) {
    ElMessage.info('当前画布暂无连线')
    return
  }
  snapshot('规整全部连线')
  canvasRef.value?.tidyAllEdges()
  dirty.value = true
  ElMessage.success('已将所有未锁定连线规整为正交/直线路径')
}

function alignNodes(mode) {
  syncDocumentFromCanvas()
  snapshot('对齐节点')
  const count = canvasRef.value?.alignSelected(mode) || 0
  if (!count) {
    history.value.pop()
    return
  }
  dirty.value = true
}

function removeCurrentSelection() {
  syncDocumentFromCanvas()
  snapshot('删除选中元素')
  const removed = canvasRef.value?.deleteSelected() || 0
  if (!removed) {
    history.value.pop()
    ElMessage.info('已锁定的元素需解锁后方可删除')
    return
  }
  dirty.value = true
}

async function importFromAnnotation() {
  if (!propositions.value.length) {
    ElMessage.warning('暂无标注数据可排布')
    return
  }
  try {
    await ElMessageBox.confirm('自动重排将根据标注要素与关系重新生成布局，是否继续？', '自动重排确认', { type: 'warning' })
  } catch {
    return
  }
  snapshot('从标注导入')
  graphDocument.value = await buildFromAnnotation(propositions.value, relations.value)
  canvasRef.value?.importDocument(graphDocument.value)
  dirty.value = true
  ElMessage.success('已重新生成标准论证图布局')
}

function fitView() {
  canvasRef.value?.fitViewNow()
}

async function exportPng() {
  try {
    syncDocumentFromCanvas()
    const blob = await renderGraphDocumentPngBlob(graphDocument.value)
    if (!blob) {
      ElMessage.warning('当前画布暂无可导出的图示')
      return
    }
    const savedName = await saveBlobAs(blob, defaultPngName(), {
      extension: '.png',
      description: 'PNG 图片',
      mimeType: 'image/png'
    })
    ElMessage.success(`PNG 已导出：${savedName}`)
  } catch (err) {
    if (err?.name === 'AbortError') return
    console.error('[GraphEditor] export PNG failed', err)
    ElMessage.error('PNG 导出失败，请稍后重试')
  }
}

function defaultPngName() {
  const safeTitle = String(documentTitle.value || '论证图')
    .replace(/[\\/:*?"<>|]/g, '_')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80) || '论证图'
  return `${safeTitle}.png`
}

async function saveLayout() {
  saving.value = true
  try {
    syncDocumentFromCanvas()
    const taskId = Number(route.params.taskId)
    const dataId = Number(route.params.dataId)
    if (isArbitration.value) {
      await client.post('/reviews/manual', {
        taskId,
        dataId,
        propositions: propositions.value,
        relations: relations.value,
        graphLayout: graphDocument.value
      })
      await router.replace({
        path: route.path,
        query: arbitrationDraftQuery(route.query)
      })
    } else {
      await client.post('/annotations/layout', {
        taskId,
        dataId,
        graphLayout: graphDocument.value
      })
    }
    savedSnapshot.value = JSON.stringify(graphDocument.value)
    dirty.value = false
    ElMessage.success('论证图谱已保存')
    emit('saved', cloneDocument(graphDocument.value))
  } catch {
    ElMessage.error(isArbitration.value
      ? '保存失败，请确认仍有权访问该裁定任务'
      : '保存失败，请先在标注工作台点击「暂存草稿」')
  } finally {
    saving.value = false
  }
}

function quickChangeHubType(nextType) {
  if (!selectedNodeId.value || nodeForm.relType === nextType) return
  nodeForm.relType = nextType
  applyNodeForm()
}

function applyNodeForm() {
  if (!selectedNodeId.value) return
  syncDocumentFromCanvas()
  snapshot('修改节点')
  graphDocument.value = cloneDocument(graphDocument.value)
  const node = graphDocument.value.nodes.find((n) => n.id === selectedNodeId.value)
  if (!node) return
  if (node.type === 'prop') {
    node.data.label = nodeForm.label
  } else if (isHubNode(node)) {
    node.data.relType = nodeForm.relType
    node.data.relKey = nodeForm.relKey
    node.type = hubTypeForRelation(nodeForm.relType)
    node.data.hubKind = node.type
    node.data.label = ['J', 'M'].includes(nodeForm.relType) ? '+' : ''
  }
  canvasRef.value?.importDocument(graphDocument.value)
  dirty.value = true
}

function toggleEdgeDirected() {
  if (!selectedEdgeId.value) return
  edgeForm.directed = !edgeForm.directed
  snapshot('切换连线箭头')
  canvasRef.value?.patchSelectedEdge({
    directed: edgeForm.directed
  })
  dirty.value = true
}

function clearEdgeBends() {
  if (!selectedEdgeId.value) return
  snapshot('拉直连线')
  canvasRef.value?.patchSelectedEdge({
    directed: edgeForm.directed,
    waypoints: []
  })
  dirty.value = true
}

function orthoSelectedEdge() {
  if (!selectedEdgeId.value) return
  snapshot('正交规整连线')
  canvasRef.value?.patchSelectedEdge({
    directed: edgeForm.directed,
    autoOrtho: true
  })
  dirty.value = true
}

function reverseSelectedEdge() {
  if (!selectedEdgeId.value) return
  snapshot('反转箭头方向')
  if (!edgeForm.directed) {
    edgeForm.directed = true
    canvasRef.value?.patchSelectedEdge({ directed: true })
  }
  const reversed = canvasRef.value?.reverseSelectedEdge(selectedEdgeId.value)
  if (!reversed) return
  dirty.value = true
}

function lockSelection() {
  syncDocumentFromCanvas()
  snapshot('锁定图示')
  const changed = canvasRef.value?.setSelectedLock?.(true) || 0
  if (!changed) {
    history.value.pop()
    ElMessage.info('所选元素已处于锁定状态')
    return
  }
  dirty.value = true
  ElMessage.success(`已锁定 ${changed} 个图示元素`)
}

function unlockSelection() {
  syncDocumentFromCanvas()
  snapshot('解锁图示')
  const changed = canvasRef.value?.setSelectedLock?.(false) || 0
  if (!changed) {
    history.value.pop()
    ElMessage.info('所选元素未锁定')
    return
  }
  dirty.value = true
  ElMessage.success(`已解锁 ${changed} 个图示元素`)
}

function unlockAll() {
  syncDocumentFromCanvas()
  snapshot('全部解锁')
  const changed = canvasRef.value?.clearAllLocks?.() || 0
  if (!changed) {
    history.value.pop()
    return
  }
  dirty.value = true
  ElMessage.success(`已解锁全部 ${changed} 个元素`)
}

async function goBack() {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('当前图谱修改尚未保存，确定离开？', '未保存的修改', {
        type: 'warning', confirmButtonText: '放弃修改离开', cancelButtonText: '继续编辑'
      })
    } catch { return }
  }
  if (props.embedded) {
    emit('close')
    return
  }
  router.push(annotatePageRoute(route.params.taskId, route.params.dataId, route.query))
}

onBeforeRouteLeave(async (_to, _from, next) => {
  if (props.embedded) { next(); return }
  if (!dirty.value) { next(); return }
  try {
    await ElMessageBox.confirm('当前图谱修改尚未保存，确定离开？', '未保存的修改', {
      type: 'warning', confirmButtonText: '放弃修改离开', cancelButtonText: '继续编辑'
    })
    next()
  } catch { next(false) }
})

async function load() {
  if (props.embedded && hasEmbeddedInitialData()) {
    documentTitle.value = props.initialDocumentTitle || ''
    propositions.value = cloneAnnotationItems(props.initialPropositions)
    relations.value = cloneAnnotationItems(props.initialRelations)
    graphDocument.value = await documentFromInitialData(
      props.initialGraphDocument,
      propositions.value,
      relations.value
    )
    savedSnapshot.value = JSON.stringify(graphDocument.value)
    dirty.value = false
    loaded.value = true
    return
  }

  const { taskId, dataId } = route.params
  const data = await fetchAnnotationItem(client, taskId, dataId, route.query)
  documentTitle.value = data.document?.title || ''
  propositions.value = [...(data.annotation?.propositions || [])]
  relations.value = [...(data.annotation?.relations || [])]

  const saved = data.annotation?.graphLayout
  if (Number(saved?.version || 0) >= 2) {
    graphDocument.value = cloneDocument(saved)
  } else if (propositions.value.length) {
    graphDocument.value = await migrateLayoutToDocument(saved, propositions.value, relations.value)
  } else {
    graphDocument.value = EMPTY_DOCUMENT()
  }

  savedSnapshot.value = JSON.stringify(graphDocument.value)
  dirty.value = false
  loaded.value = true
}

function hasEmbeddedInitialData() {
  return Boolean(
    props.initialPropositions?.length ||
    props.initialRelations?.length ||
    Number(props.initialGraphDocument?.version || 0) >= 2 ||
    props.initialGraphDocument?.nodes?.length ||
    props.initialGraphDocument?.edges?.length
  )
}

function cloneAnnotationItems(items = []) {
  return JSON.parse(JSON.stringify(items || []))
}

async function documentFromInitialData(saved, currentPropositions, currentRelations) {
  if (Number(saved?.version || 0) >= 2) {
    return cloneDocument(saved)
  }
  if (currentPropositions.length || currentRelations.length) {
    return migrateLayoutToDocument(saved, currentPropositions, currentRelations)
  }
  return EMPTY_DOCUMENT()
}

onMounted(load)
</script>

<style scoped>
.graph-editor-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f5f8fd;
  color: #101d43;
}

.graph-editor-page.embedded {
  height: 100%;
  min-height: 0;
}

/* ── 1. CLEAN ACADEMIC TOPBAR ── */
.ge-topbar {
  min-height: 58px;
  padding: 8px 20px;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid #dde6f3;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  z-index: 25;
  box-shadow: 0 1px 3px rgba(16, 29, 67, 0.04);
}

.ge-topbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.ge-doc-title {
  font-family: var(--font-display);
  font-size: 15.5px;
  color: #101d43;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: min(32vw, 420px);
}

.ge-dirty-pill {
  font-size: 12px;
  font-weight: 700;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid #fde68a;
  padding: 2px 9px;
  border-radius: 999px;
  white-space: nowrap;
}

.ge-topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ge-btn-group {
  display: inline-flex;
  align-items: center;
  background: #f3f7fe;
  border: 1px solid #dce6f7;
  border-radius: 9px;
  padding: 2px;
  gap: 2px;
}

.ge-bar-btn {
  border: 0;
  background: transparent;
  color: #3d5278;
  font-size: 12.5px;
  font-weight: 600;
  padding: 5px 10px;
  border-radius: 7px;
  cursor: pointer;
  transition: all 0.14s ease;
  white-space: nowrap;
}

.ge-bar-btn:hover:not(:disabled) {
  background: #ffffff;
  color: #1769f5;
}

.ge-bar-btn.is-active {
  background: #ffffff;
  color: #175cd3;
  font-weight: 700;
  box-shadow: 0 1px 3px rgba(16, 29, 67, 0.08);
}

.ge-bar-btn:disabled {
  opacity: 0.42;
  cursor: not-allowed;
}

/* ── 2. FULL-BLEED CANVAS STAGE ── */
.ge-stage {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  overflow: hidden;
}

.ge-canvas-wrap {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
}

/* ── 3. FLOATING LEFT TOOL DOCK ── */
.ge-left-dock {
  position: absolute;
  top: 14px;
  left: 14px;
  z-index: 20;
  width: 148px;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(10px);
  border: 1px solid #dde6f3;
  border-radius: 14px;
  padding: 12px 10px;
  box-shadow: 0 10px 28px rgba(16, 29, 67, 0.08);
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.ge-dock-label {
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #7c8da8;
  padding: 0 4px;
}

.ge-dock-divider {
  height: 1px;
  background: #e8eff9;
  margin: 2px 0;
}

.ge-tool-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.ge-tool-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 10px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  color: #2c3e5d;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  text-align: left;
  transition: all 0.14s ease;
}

.ge-tool-btn:hover {
  background: #f2f7ff;
  color: #1769f5;
}

.ge-tool-btn.active {
  background: #eaf2ff;
  border-color: #bfd6fb;
  color: #0f4ec2;
  font-weight: 700;
}

.ge-tool-btn.danger.active {
  background: #fef2f2;
  border-color: #fecaca;
  color: #dc2626;
}

.ge-tool-icon {
  width: 16px;
  text-align: center;
  font-size: 14px;
}

.ge-add-prop-btn {
  width: 100%;
  padding: 7px 10px;
  border: 1px solid #bfd6fb;
  border-radius: 9px;
  background: #f0f6ff;
  color: #175cd3;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
  transition: all 0.14s ease;
}

.ge-add-prop-btn:hover {
  background: #1769f5;
  border-color: #1769f5;
  color: #ffffff;
}

.ge-hub-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 5px;
}

.ge-hub-btn {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 1px;
  padding: 6px 4px;
  border: 1px solid #e2eaf6;
  border-radius: 9px;
  background: #ffffff;
  color: #2c3e5d;
  cursor: pointer;
  transition: all 0.14s ease;
}

.ge-hub-btn strong {
  font-size: 13px;
  color: #101d43;
}

.ge-hub-btn span {
  font-size: 11px;
  color: #64748b;
}

.ge-hub-btn:hover {
  border-color: #9ec0f8;
  background: #f5f9ff;
}

.ge-hub-btn.active {
  border-color: #1769f5;
  background: #eaf2ff;
}

.ge-hub-btn.active strong,
.ge-hub-btn.active span {
  color: #0f4ec2;
}

.ge-merge-btn {
  width: 100%;
  padding: 6px 8px;
  border: 1px dashed #cbd5e1;
  border-radius: 9px;
  background: #f8fafc;
  color: #64748b;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.14s ease;
}

.ge-merge-btn.ready,
.ge-merge-btn:hover {
  border-style: solid;
  border-color: #9ec0f8;
  background: #f0f6ff;
  color: #175cd3;
}

/* ── 4. FLOATING CONTEXTUAL SELECTION BAR ── */
.ge-context-bar {
  position: absolute;
  top: 14px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 22;
  max-width: calc(100% - 340px);
  background: rgba(255, 255, 255, 0.98);
  backdrop-filter: blur(12px);
  border: 1px solid #c9dbf8;
  border-radius: 12px;
  padding: 6px 12px;
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  box-shadow: 0 10px 30px rgba(23, 105, 245, 0.12), 0 2px 6px rgba(16, 29, 67, 0.05);
}

.ge-ctx-tag {
  font-size: 12px;
  font-weight: 700;
  color: #175cd3;
  background: #eef4ff;
  padding: 3px 9px;
  border-radius: 7px;
  white-space: nowrap;
}

.ge-ctx-label {
  font-size: 12px;
  color: #64748b;
  font-weight: 600;
}

.ge-ctx-text {
  font-size: 12.5px;
  color: #1e293b;
  font-weight: 600;
}

.ge-prop-tag-pill {
  font-size: 11.5px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 6px;
  background: #ecfdf5;
  color: #047857;
}

.ge-ctx-sep {
  width: 1px;
  height: 18px;
  background: #e2e8f0;
  flex-shrink: 0;
}

.ge-ctx-btn {
  border: 1px solid transparent;
  background: transparent;
  color: #2c3e5d;
  font-size: 12.5px;
  font-weight: 600;
  padding: 5px 10px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.14s ease;
  white-space: nowrap;
}

.ge-ctx-btn:hover:not(:disabled) {
  background: #f1f6ff;
  color: #1769f5;
}

.ge-ctx-btn.active {
  background: #eaf2ff;
  border-color: #bfd6fb;
  color: #0f4ec2;
  font-weight: 700;
}

.ge-ctx-btn.is-primary-soft {
  background: #eef4ff;
  border-color: #cfe0fa;
  color: #175cd3;
  font-weight: 700;
}

.ge-ctx-btn.is-primary-soft:hover:not(:disabled) {
  background: #1769f5;
  border-color: #1769f5;
  color: #ffffff;
}

.ge-ctx-btn.is-danger {
  color: #dc2626;
}

.ge-ctx-btn.is-danger:hover:not(:disabled) {
  background: #fef2f2;
}

.ge-ctx-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.ge-inline-pills {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  background: #f3f7fe;
  padding: 2px;
  border-radius: 8px;
}

.ge-mini-pill {
  border: 0;
  background: transparent;
  color: #475569;
  font-size: 12px;
  font-weight: 600;
  padding: 4px 8px;
  border-radius: 6px;
  cursor: pointer;
}

.ge-mini-pill.active {
  background: #ffffff;
  color: #175cd3;
  font-weight: 700;
  box-shadow: 0 1px 3px rgba(16, 29, 67, 0.08);
}

/* ── 5. BOTTOM RIGHT STATUS & HELP POPOVER ── */
.ge-bottom-hud {
  position: absolute;
  right: 16px;
  bottom: 14px;
  z-index: 20;
  display: flex;
  align-items: center;
  gap: 8px;
}

.ge-hud-pill {
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(8px);
  border: 1px solid #dde6f3;
  border-radius: 999px;
  padding: 5px 14px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #5b6b86;
  box-shadow: 0 4px 12px rgba(16, 29, 67, 0.06);
}

.ge-hud-pill b {
  color: #101d43;
}

.ge-lock-count {
  color: #4f46e5;
  font-weight: 600;
}

.ge-unlock-link {
  border: 0;
  background: transparent;
  color: #1769f5;
  font-size: 12px;
  font-weight: 700;
  cursor: pointer;
  padding: 0 2px;
}

.ge-help-pill {
  background: rgba(255, 255, 255, 0.95);
  border: 1px solid #dde6f3;
  border-radius: 999px;
  padding: 5px 12px;
  font-size: 12px;
  font-weight: 700;
  color: #175cd3;
  cursor: pointer;
  box-shadow: 0 4px 12px rgba(16, 29, 67, 0.06);
}

.ge-help-pill:hover {
  background: #eaf2ff;
  border-color: #9ec0f8;
}

.ge-help-popover {
  font-size: 12.5px;
  color: #334155;
  line-height: 1.65;
}

.ge-help-popover strong {
  display: block;
  font-size: 13.5px;
  color: #101d43;
  margin-bottom: 6px;
}

.ge-help-popover ul {
  margin: 0;
  padding-left: 16px;
}

.ge-help-popover li + li {
  margin-top: 6px;
}

.ge-pop-enter-active,
.ge-pop-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}

.ge-pop-enter-from,
.ge-pop-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}

.graph-editor-loading {
  height: 100vh;
  display: grid;
  place-items: center;
  background: #f5f8fd;
  color: #5b6b86;
}

/* ── 6. PROPOSITION PICKER DIALOG (BLUE & WHITE) ── */
.prop-picker-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: #5b6b86;
  line-height: 1.6;
}

.prop-picker-empty {
  padding: 24px;
  text-align: center;
  color: #94a3b8;
  font-size: 13px;
}

.prop-picker-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  padding-bottom: 10px;
  border-bottom: 1px solid #e8eff9;
}

.prop-picker-count {
  font-size: 12px;
  color: #5b6b86;
}

.prop-picker-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 360px;
  overflow: auto;
}

.prop-picker-item {
  display: block;
  border: 1px solid #e2eaf6;
  border-radius: 10px;
  padding: 8px 12px;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s;
}

.prop-picker-item:hover {
  border-color: #9ec0f8;
  background: #f5f9ff;
}

.prop-picker-item.is-checked {
  border-color: #1769f5;
  background: #eef5ff;
}

.prop-picker-item.has-instances {
  background: #f8fbff;
}

.prop-picker-item :deep(.el-checkbox) {
  width: 100%;
  height: auto;
  align-items: flex-start;
}

.prop-picker-item :deep(.el-checkbox__label) {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  white-space: normal;
  line-height: 1.5;
}

.prop-picker-id {
  font-weight: 700;
  min-width: 28px;
  color: #175cd3;
}

.prop-picker-text {
  flex: 1;
  color: #1e293b;
  font-size: 13px;
}
</style>
