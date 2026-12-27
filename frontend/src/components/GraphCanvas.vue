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
        :min-zoom="minZoom"
        :max-zoom="2"
        :nodes-draggable="movable"
        @node-drag-stop="savePosition"
        :nodes-connectable="false"
        :elements-selectable="false"
        :pan-on-drag="true"
        :zoom-on-scroll="true"
        class="graph-canvas-flow"
        @node-click="onNodeClick"
        @nodes-initialized="queueFit()"
      >
        <Background :gap="18" pattern-color="#cbd5e1" />
      </VueFlow>
      <div v-else-if="layouting" class="graph-canvas-empty">布局计算中…</div>
      <div v-else class="graph-canvas-empty">暂无图示数据</div>
      <div class="graph-side-toolbar" aria-label="图示工具栏">
        <button type="button" class="graph-tool-btn" title="放大" @click="zoomBy(0.12)">＋</button>
        <button type="button" class="graph-tool-btn" title="缩小" @click="zoomBy(-0.12)">－</button>
        <button type="button" class="graph-tool-btn graph-tool-text" title="适应视图" @click="queueFit(true)">适应</button>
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
import { updateEdgesAfterNodeMove, decorateEdgeEndpointShapes, rebuildEdgePaths, savedGraphDocumentForDisplay } from '../utils/graphDocument'
import { highlightGraphElements } from '../utils/graphHighlight'
import { annotationColor } from '../utils/annotationColors'
import { tagTone } from '../teaching/shared'

const emit = defineEmits(['select-prop', 'select-relation', 'update:layoutOverride'])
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
  legend: Array,
  minZoom: { type: Number, default: 0.25 },
  movable: Boolean,
  legacyPositions: { type: Object, default: null },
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
let fitFrame = null

const hasExplicitGraphDocument = computed(() =>
  props.layoutOverride?.version === 2 && props.layoutOverride.nodes?.length > 0
)
const hasGraphInput = computed(
  () =>
    props.propositions?.length > 0 ||
    hasExplicitGraphDocument.value
)

function applyHighlight(nextNodes, nextEdges) {
  const byId = new Map(props.propositions.map(p=>[p.propId,p]))
  nextNodes = nextNodes.map(node=>{
    if (node.type !== 'prop') return node
    const p = nodeProps(node).map(id=>byId.get(id)).find(Boolean)
    const color = annotationColor(p?.tag, props.legend)
    return { ...node, data:{...node.data,tone:tagTone(p?.tag),color} }
  })
  if (props.movable) {
    nextNodes = nextNodes.map(node => ({ ...node, draggable: !node.data?.locked }))
  }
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

// Legacy material drafts stored SVG centers keyed by proposition/relation id.
function layoutForNodes(autoNodes) {
  if (props.layoutOverride?.version === 1 || hasExplicitGraphDocument.value) return props.layoutOverride
  if (!props.legacyPositions) return EMPTY_LAYOUT()
  const layout = EMPTY_LAYOUT()
  for (const node of autoNodes) {
    const pos = props.legacyPositions[node.data?.stableId || node.data?.relKey]
    if (!Number.isFinite(pos?.x) || !Number.isFinite(pos?.y)) continue
    layout.nodePositions[node.id] = {
      x: pos.x - parseFloat(node.style.width) / 2,
      y: pos.y - parseFloat(node.style.height) / 2
    }
  }
  return layout
}

function savePosition({ node }) {
  if (!props.movable || node.data?.locked) return
  const layout = JSON.parse(JSON.stringify(layoutForNodes(nodes.value)))
  const position = { x: node.position.x, y: node.position.y }
  if (layout.version === 2) {
    const moved = layout.nodes.find(item => item.id === node.id)
    if (!moved) return
    const delta = { dx: position.x - moved.position.x, dy: position.y - moved.position.y }
    moved.position = position
    layout.edges = updateEdgesAfterNodeMove(layout.nodes, layout.edges || [], new Map([[node.id, delta]]))
  } else {
    layout.nodePositions ||= {}
    layout.nodePositions[node.id] = position
  }
  emit('update:layoutOverride', layout)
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
      const displayDoc = savedGraphDocumentForDisplay(props.layoutOverride)
      const docEdges = rebuildEdgePaths(displayDoc.nodes, displayDoc.edges || [], {
        preserveLocked: true,
        preserveGeometry: true
      })
      applyHighlight(displayDoc.nodes, docEdges)
      return
    }
    const auto = await layoutArgumentGraphWithElk(props.propositions, props.relations, props.includeUnlinked)
    if (token !== layoutToken) return
    const merged = applyLayoutOverride(auto, layoutForNodes(auto.nodes))
    applyHighlight(merged.nodes, decorateEdgeEndpointShapes(merged.nodes, merged.edges))
  } catch (err) {
    console.error('[GraphCanvas] layout failed', err)
    nodes.value = []
    edges.value = []
  } finally {
    if (token === layoutToken) layouting.value = false
  }
}

// Initialization, resize and selection may happen in the same frame.
// Always use the current selection, including after a preset remount.
function queueFit(showAll = false) {
  if (fitFrame != null) cancelAnimationFrame(fitFrame)
  fitFrame = requestAnimationFrame(() => {
    fitFrame = null
    if (layouting.value || !nodes.value.length) return
    if (!showAll && props.activePropId) {
      const id = nodes.value.find(node=>nodeProps(node).includes(props.activePropId))?.id
      if (id) {
        fitView({ nodes:[id],padding:0.35,maxZoom:1.15 })
        return
      }
    }
    if (!showAll && props.focusRelationRequest && (props.activeRelationId || props.activeRelationKey)) {
      const { focusNodeIds } = highlightGraphElements(
        nodes.value, edges.value, props.relations, props.propositions,
        props.activeRelationId, props.activeRelationKey
      )
      if (focusNodeIds.length) {
        fitView({ nodes: focusNodeIds, padding: 0.32, maxZoom: 1.15 })
        return
      }
    }
    fitView({ padding: 0.18 })
  })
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
  queueFit()
}

watch(
  () => [props.propositions, props.relations, props.layoutOverride, props.legacyPositions, props.includeUnlinked, props.movable],
  () => runLayout(),
  { deep: true, immediate: true }
)

watch(
  () => [props.legend, props.activeRelationId, props.activeRelationKey, props.activePropId, props.memberIds.join(',')],
  () => {
    if (!nodes.value.length) return
    applyHighlight(nodes.value, edges.value)
  }
)

watch(() => props.focusRelationRequest, () => queueFit())
watch(() => props.activePropId, () => queueFit())

onMounted(() => {
  document.addEventListener('fullscreenchange', onFullscreenChange)
  if (viewportRef.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => queueFit())
    resizeObserver.observe(viewportRef.value)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  resizeObserver?.disconnect()
  if (fitFrame != null) cancelAnimationFrame(fitFrame)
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
  border-radius: var(--g-radius-control);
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
