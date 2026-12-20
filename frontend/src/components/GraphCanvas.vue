<template>
  <div class="graph-canvas" ref="rootRef">
    <div class="graph-canvas-viewport-wrap" ref="viewportRef">
      <VueFlow
        v-if="hasGraphInput && !layouting"
        :id="flowId"
        v-model:nodes="nodes"
        v-model:edges="edges"
        :node-types="nodeTypes"
        :edge-types="edgeTypes"
        :min-zoom="0.25"
        :max-zoom="2"
        :nodes-draggable="false"
        :nodes-connectable="false"
        :elements-selectable="false"
        :pan-on-drag="true"
        :zoom-on-scroll="true"
        fit-view-on-init
        class="graph-canvas-flow"
        @node-click="onNodeClick"
        @nodes-initialized="onNodesInitialized"
      >
        <Background :gap="18" pattern-color="#cbd5e1" />
      </VueFlow>
      <div v-else-if="layouting" class="graph-canvas-empty">布局计算中…</div>
      <div v-else class="graph-canvas-empty">暂无图示数据</div>
      <div class="graph-side-toolbar" aria-label="图示工具栏">
        <button type="button" class="graph-tool-btn" title="放大" @click="zoomBy(0.12)">＋</button>
        <button type="button" class="graph-tool-btn" title="缩小" @click="zoomBy(-0.12)">－</button>
        <button type="button" class="graph-tool-btn graph-tool-text" title="适应视图" @click="fitViewNow">适应</button>
        <button type="button" class="graph-tool-btn graph-tool-text" :title="isFullscreen ? '退出全屏' : '全屏'" @click="toggleFullscreen">
          {{ isFullscreen ? '退出' : '全屏' }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, markRaw, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { VueFlow, useVueFlow } from '@vue-flow/core'
import { Background } from '@vue-flow/background'
import '@vue-flow/core/dist/style.css'
import '@vue-flow/core/dist/theme-default.css'

import PropNode from './graph/PropNode.vue'
import HubNode from './graph/HubNode.vue'
import ElkOrthogonalEdge from './graph/ElkOrthogonalEdge.vue'
import { layoutArgumentGraphWithElk } from '../utils/argumentGraphElkLayout'
import { applyLayoutOverride, EMPTY_LAYOUT } from '../utils/graphLayoutOverride'
import { decorateEdgeEndpointShapes, rebuildEdgePaths, savedGraphDocumentForDisplay } from '../utils/graphDocument'
import { highlightGraphElements } from '../utils/graphHighlight'

const emit = defineEmits(['select-prop', 'select-relation'])
function nodeProps(node) {
  if (node.type !== 'prop') return []
  return [node.data?.stableId, ...(node.data?.identityMembers || []), ...String(node.data?.label || '').split('/').map(x => x.trim())]
}

function onNodeClick({ node }) {
  if (node.data?.relKey) {
    emit('select-relation', node.data.relKey)
    return
  }
  const ids = nodeProps(node)
  const matches = props.propositions.filter(p => ids.includes(p.propId))
  if (matches.length) {
    const index = matches.findIndex(p => p.propId === props.activePropId)
    emit('select-prop', matches[(index + 1) % matches.length])
  }
}

const props = defineProps({
  includeUnlinked: Boolean,
  memberIds: { type: Array, default: () => [] },
  activePropId: { type: String, default: '' },
  propositions: { type: Array, default: () => [] },
  relations: { type: Array, default: () => [] },
  activeRelationId: { type: String, default: '' },
  activeRelationKey: { type: String, default: '' },
  focusRelationRequest: { type: Number, default: 0 },
  layoutOverride: { type: Object, default: null }
})

const rootRef = ref(null)
const viewportRef = ref(null)
const isFullscreen = ref(false)
const layouting = ref(false)
const nodes = ref([])
const edges = ref([])
const flowId = `argument-graph-${Math.random().toString(36).slice(2)}`

const nodeTypes = {
  prop: markRaw(PropNode),
  'hub-s': markRaw(HubNode),
  'hub-a': markRaw(HubNode),
  'hub-m': markRaw(HubNode),
  'hub-j': markRaw(HubNode)
}

const edgeTypes = {
  'elk-orthogonal': markRaw(ElkOrthogonalEdge),
  polyline: markRaw(ElkOrthogonalEdge)
}

const { fitView, zoomIn, zoomOut } = useVueFlow({ id: flowId })

let layoutToken = 0
let resizeObserver = null
let pendingFocusRequest = 0
let lastFocusedRequest = 0

const hasExplicitGraphDocument = computed(() => props.layoutOverride?.version === 2)
const hasGraphInput = computed(
  () =>
    props.propositions?.length > 0 ||
    hasExplicitGraphDocument.value
)

function applyHighlight(nextNodes, nextEdges) {
  const highlighted = highlightGraphElements(
    nextNodes,
    nextEdges,
    props.relations || [],
    props.propositions || [],
    props.activeRelationId,
    props.activeRelationKey
  )
  nodes.value = props.activePropId || props.memberIds.length ? highlighted.nodes.map(node =>
    props.memberIds.includes(node.data?.relKey) ||
    nodeProps(node).some(id => props.memberIds.length ? props.memberIds.includes(id) : id === props.activePropId)
      ? { ...node, data: { ...node.data, highlighted: true } }
      : node
  ) : highlighted.nodes
  edges.value = highlighted.edges
}

function sanitizeDisplayDocument(doc) {
  return savedGraphDocumentForDisplay(doc)
}

async function runLayout() {
  const token = ++layoutToken
  if (!props.propositions?.length && !hasExplicitGraphDocument.value) {
    nodes.value = []
    edges.value = []
    layouting.value = false
    return
  }

  layouting.value = true
  try {
    if (hasExplicitGraphDocument.value) {
      if (token !== layoutToken) return
      const displayDoc = sanitizeDisplayDocument(props.layoutOverride)
      const docEdges = rebuildEdgePaths(displayDoc.nodes, displayDoc.edges || [], {
        preserveLocked: true,
        preserveGeometry: true
      })
      applyHighlight(displayDoc.nodes, docEdges)
      return
    }
    const auto = await layoutArgumentGraphWithElk(props.propositions, props.relations, props.includeUnlinked)
    if (token !== layoutToken) return
    const merged = applyLayoutOverride(auto, props.layoutOverride || EMPTY_LAYOUT())
    applyHighlight(merged.nodes, decorateEdgeEndpointShapes(merged.nodes, merged.edges))
  } catch (err) {
    console.error('[GraphCanvas] layout failed', err)
    nodes.value = []
    edges.value = []
  } finally {
    if (token === layoutToken) layouting.value = false
  }
}

function fitViewNow() {
  requestAnimationFrame(() => {
    fitView({ padding: 0.18, duration: 280 })
  })
}

function onNodesInitialized() {
  requestAnimationFrame(() => {
    if (!focusPendingRelation()) fitViewNow()
  })
}

function focusPendingRelation() {
  if (pendingFocusRequest <= lastFocusedRequest || !nodes.value.length || layouting.value) return false
  const { focusNodeIds } = highlightGraphElements(
    nodes.value, edges.value, props.relations || [], props.propositions || [],
    props.activeRelationId, props.activeRelationKey
  )
  if (!focusNodeIds.length) return false
  lastFocusedRequest = pendingFocusRequest
  fitView({ nodes: focusNodeIds, padding: 0.32, maxZoom: 1.15, duration: 320 })
  return true
}

function zoomBy(delta) {
  if (delta > 0) zoomIn({ duration: 150 })
  else zoomOut({ duration: 150 })
}

async function toggleFullscreen() {
  const el = rootRef.value
  if (!el) return
  if (!document.fullscreenElement) await el.requestFullscreen?.()
  else await document.exitFullscreen?.()
}

function onFullscreenChange() {
  isFullscreen.value = document.fullscreenElement === rootRef.value
  if (isFullscreen.value) setTimeout(fitViewNow, 80)
}

watch(
  () => [props.propositions, props.relations, props.layoutOverride, props.includeUnlinked],
  () => runLayout(),
  { deep: true, immediate: true }
)

watch(
  () => [props.activeRelationId, props.activeRelationKey, props.activePropId, props.memberIds.join(',')],
  () => {
    if (!nodes.value.length) return
    applyHighlight(nodes.value, edges.value)
  }
)

watch(() => props.focusRelationRequest, (request) => {
  if (!request || request <= lastFocusedRequest) return
  pendingFocusRequest = request
  requestAnimationFrame(() => focusPendingRelation())
}, { immediate: true })

onMounted(() => {
  document.addEventListener('fullscreenchange', onFullscreenChange)
  if (viewportRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => fitViewNow())
    resizeObserver.observe(viewportRef.value)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  resizeObserver?.disconnect()
  layoutToken += 1
})
</script>

<style scoped>
.graph-canvas {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #ede8df;
  border-radius: 8px;
  background: #fff;
  overflow: hidden;
}

.graph-canvas:fullscreen {
  padding: 16px;
  background: #faf7f2;
}

.graph-canvas-viewport-wrap {
  flex: 1;
  min-height: 260px;
  position: relative;
  overflow: hidden;
}

.graph-canvas:fullscreen .graph-canvas-viewport-wrap {
  min-height: calc(100vh - 32px);
}

.graph-canvas-flow {
  width: 100%;
  height: 100%;
  min-height: 260px;
  background: #fff;
}

.graph-canvas-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  color: #a8a29e;
  font-size: 13px;
  background: #fff;
  z-index: 2;
}

.graph-side-toolbar {
  position: absolute;
  top: 12px;
  right: 12px;
  z-index: 5;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 6px;
  border: 1px solid #d0c9bc;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.94);
  box-shadow: 0 8px 20px rgba(15, 23, 42, 0.08);
  backdrop-filter: blur(8px);
}

.graph-tool-btn {
  width: 42px;
  height: 34px;
  display: grid;
  place-items: center;
  padding: 0;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: #44403c;
  font: inherit;
  font-size: 18px;
  font-weight: 700;
  line-height: 1;
  cursor: pointer;
  transition: background .15s ease, border-color .15s ease, color .15s ease;
}

.graph-tool-btn:hover {
  border-color: #f0b0b5;
  background: #fef2f2;
  color: #991b1b;
}

.graph-tool-text {
  font-size: 12px;
  font-weight: 700;
}

:deep(.vue-flow__node) {
  padding: 0;
  border: none;
  background: transparent;
  box-shadow: none;
}

:deep(.vue-flow__handle) {
  width: 1px;
  height: 1px;
  min-width: 0;
  min-height: 0;
  opacity: 0;
  border: none;
  background: transparent;
}

:deep(.vue-flow__edge-path) {
  stroke: #1a1817;
}

</style>
