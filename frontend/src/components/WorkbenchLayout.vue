<script setup>
import { computed, onUnmounted, reactive, ref, provide, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { useAuthStore } from '../stores/auth'
import { useWorkbenchLayout } from '../composables/useWorkbenchLayout'
import { annotationStyle } from '../utils/annotationColors'
import { tagTone } from '../teaching/shared'

const props = defineProps({
  userId: [Number,String], readonly: Boolean, canUndo: Boolean, canRedo: Boolean,
  exerciseTitle: String, segmentation: Boolean, selectedId: String, legend: Array, layoutPreset: String
})
defineEmits(['select','undo','redo'])
const auth = props.userId == null && getActivePinia() ? useAuthStore() : null
const { settings: workspaceSizes, reset } = useWorkbenchLayout(() => props.userId || auth?.user?.id)
const workbenchEl = ref(null)
const listCard = ref(null)
const centerCard = ref(null)
const activeResize = ref(null)
const labels = { list:'要素列表', relations:'关系列表', source:'原文', get builder(){ return props.exerciseTitle || '关系编辑' }, showGraph:'论证图谱' }
const panels = computed(() => Object.keys(labels).filter(key =>
  props.segmentation ? ['list','source'].includes(key) : key !== 'builder' || !props.readonly || props.exerciseTitle
))
const focused = ref('')
const preset = ref(null)
watch(() => props.layoutPreset, mode => {
  focused.value = ''
  preset.value = mode ? { list:mode !== 'graph', relations:mode !== 'graph',
    source:true, builder:true, showGraph:mode !== 'focus' } : null
}, { immediate:true })

const visible = computed(() => {
  const settings = preset.value || workspaceSizes
  const flags = {}
  for (const key of panels.value) flags[key] = focused.value ? focused.value === key : settings[key]
  if (!Object.values(flags).some(Boolean)) flags.source = true
  return flags
})
const count = computed(() => Object.values(visible.value).filter(Boolean).length)
const hidden = computed(() => panels.value.filter(key => !visible.value[key]))
const showListColumn = computed(() => Boolean(visible.value.list || visible.value.relations))
const showCenter = computed(() => Boolean(visible.value.source || visible.value.builder))
const showGraphPanel = computed(() => Boolean(visible.value.showGraph))

function togglePanel(key, show) {
  if (!show && count.value <= 1) return
  const flags = { ...visible.value, [key]:show }
  focused.value = ''
  if (preset.value) preset.value = flags
  else Object.assign(workspaceSizes, flags)
}
function showAll() {
  focused.value = ''
  const flags = Object.fromEntries(panels.value.map(key => [key,true]))
  if (preset.value) preset.value = flags
  else Object.assign(workspaceSizes, flags)
}
function revealBuilder() {
  if (focused.value) focused.value = ''
  if (!visible.value.builder) togglePanel('builder', true)
}
defineExpose({ revealBuilder })
provide('workbenchPanels', {
  labels, count, focused, toggle:togglePanel,
  focus(key) { focused.value = focused.value ? '' : key }
})
onUnmounted(() => stopWorkspaceResize())
// ResizeObserver reports content boxes, excluding the page gutters and card padding.
const available = reactive({ width: 1200, stack: 500, centerHeight: 600 })
watch([workbenchEl, listCard, centerCard], ([grid, list, center], _, onCleanup) => {
  if (!grid || typeof ResizeObserver === 'undefined') return
  const observer = new ResizeObserver(entries => {
    for (const { target, contentRect } of entries) {
      if (target === grid) {
        available.width = contentRect.width
        if (!grid.querySelector('.resize-handle')?.offsetWidth) stopWorkspaceResize()
      }
      if (target === list) {
        const fixed = [...list.querySelectorAll('.section-title, .resize-handle')]
        available.stack = contentRect.height - fixed.reduce((total, el) => total + el.offsetHeight, 0)
      }
      if (target === center) available.centerHeight = contentRect.height
    }
  })
  observer.observe(grid)
  if (list) observer.observe(list)
  if (center) observer.observe(center)
  onCleanup(() => observer.disconnect())
}, { flush: 'post' })

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value))
}

const limits = computed(() => {
  const list = showListColumn.value
  const graph = showGraphPanel.value
  const budget = available.width - (showCenter.value ? 360 : 0) - (Number(list) + Number(Boolean(graph && showCenter.value))) * 14
  const left = list ? clamp(workspaceSizes.left, 240, Math.min(560, budget - (graph ? 300 : 0))) : 0
  const right = graph ? clamp(workspaceSizes.graph, 300, Math.min(780, budget - left)) : 0
  const minBox = clamp(Math.floor(available.stack / 2), 0, 140)
  const maxBox = Math.max(minBox, Math.min(620, available.stack - minBox))
  return {
    left: { value: left, min: 240, max: Math.max(240, Math.min(560, budget - right)) },
    graph: { value: right, min: 300, max: Math.max(300, Math.min(780, budget - left)) },
    proposition: { value: clamp(workspaceSizes.proposition, minBox, maxBox), min: minBox, max: maxBox },
    centerSplit: { value: clamp(workspaceSizes.centerSplit, 30, 78), min: 30, max: 78 }
  }
})

const workbenchStyle = computed(() => {
  const cols = ['minmax(0, 1fr)']
  if (showListColumn.value && (showCenter.value || showGraphPanel.value)) cols.unshift(`${limits.value.left.value}px`, '14px')
  if (showGraphPanel.value && showCenter.value) cols.push('14px', `${limits.value.graph.value}px`)
  return { gridTemplateColumns: cols.join(' '), columnGap: '0' }
})

function resize(target, value) {
  const { min, max } = limits.value[target]
  workspaceSizes[target] = clamp(value, min, max)
}

function resizeByKey(target, event) {
  const arrows = ['proposition', 'centerSplit'].includes(target) ? ['ArrowUp', 'ArrowDown'] : ['ArrowLeft', 'ArrowRight']
  if (!arrows.includes(event.key)) return
  event.preventDefault()
  const delta = event.key === arrows[0] ? -16 : 16
  const scaled = target === 'centerSplit' ? delta / available.centerHeight * 100 : delta
  resize(target, limits.value[target].value + (target === 'graph' ? -scaled : scaled))
}

function startResize(target, event) {
  if (event.button !== 0 || event.isPrimary === false) return
  event.preventDefault()
  stopWorkspaceResize()
  const axis = ['proposition', 'centerSplit'].includes(target) ? 'clientY' : 'clientX'
  activeResize.value = {
    target, axis, pointerId: event.pointerId,
    start: event[axis], size: limits.value[target].value,
    scale: target === 'centerSplit' ? 100 / available.centerHeight : 1
  }
  window.addEventListener('pointermove', moveWorkspaceResize)
  window.addEventListener('pointerup', stopWorkspaceResize)
  window.addEventListener('pointercancel', stopWorkspaceResize)
  window.addEventListener('blur', stopWorkspaceResize)
  document.body.classList.add('resizing-workspace')
}

function moveWorkspaceResize(event) {
  const drag = activeResize.value
  if (!drag || event.pointerId !== drag.pointerId) return
  const delta = event[drag.axis] - drag.start
  const scaledDelta = delta * drag.scale
  resize(drag.target, drag.size + (drag.target === 'graph' ? -scaledDelta : scaledDelta))
}

function stopWorkspaceResize(event) {
  if (!activeResize.value || (event?.pointerId != null && event.pointerId !== activeResize.value.pointerId)) return
  activeResize.value = null
  window.removeEventListener('pointermove', moveWorkspaceResize)
  window.removeEventListener('pointerup', stopWorkspaceResize)
  window.removeEventListener('pointercancel', stopWorkspaceResize)
  window.removeEventListener('blur', stopWorkspaceResize)
  document.body.classList.remove('resizing-workspace')
}

watch([showListColumn, showGraphPanel, showCenter], () => stopWorkspaceResize())


</script>
<template>
  <div class="editor-layout material-workbench" :style="{
    '--reading-size': workspaceSizes.size + 'px',
    '--reading-font': workspaceSizes.font === '宋体' ? 'SimSun, serif' : 'Microsoft YaHei, sans-serif'
  }">
    <div class="reading-toolbar">
      <span v-for="item in legend" :key="item.code" class="legend-key" :style="annotationStyle(item.code,legend)" :class="tagTone(item.code)" :title="item.code+' · '+item.name">
        <i /><b>{{ item.code }}</b>{{ item.name }}
      </span>
      <span class="spacer"></span>
      <slot name="actions" />
      <button v-if="focused" type="button" @click="focused=''">退出专注</button>
      <template v-else-if="hidden.length">
        <button v-for="key in hidden" :key="key" type="button" :aria-label="'显示'+labels[key]"
          @click="togglePanel(key,true)">＋ {{ labels[key] }}</button>
      </template>
      <button type="button" aria-label="显示全部" v-if="hidden.length" @click="showAll">显示全部</button>
      <details>
        <summary>显示设置</summary>
        <div class="layout-options">
          <label v-for="key in panels" :key="key">
            <input type="checkbox" :checked="visible[key]" :disabled="visible[key] && count === 1"
              @change="togglePanel(key,$event.target.checked)"> {{ labels[key] }}
          </label>
          <label>字体 <select v-model="workspaceSizes.font"><option>黑体</option><option>宋体</option></select></label>
          <label>字号 {{ workspaceSizes.size }} <input type="range" min="14" max="26" v-model.number="workspaceSizes.size"></label>
          <button type="button" @click="focused='';preset=null;reset()">恢复默认布局</button>
        </div>
      </details>
    </div>
    <div ref="workbenchEl" class="editor-grid" :class="{ single: count === 1 }" :style="workbenchStyle">
      <aside v-if="showListColumn" ref="listCard" class="editor-pane list-card">
        <slot name="elements" :show-props="visible.list" :show-relations="Boolean(visible.relations)" :height="limits.proposition.value" :start-resize="startResize" :resize-by-key="resizeByKey"
          :select="id => $emit('select',id)" :selected-id="selectedId" />
      </aside>
      <div v-if="showListColumn && (showCenter || showGraphPanel)" class="resize-handle resize-handle--column" role="separator" tabindex="0" aria-label="列表宽度"
        aria-orientation="vertical" :aria-valuenow="limits.left.value" @keydown="resizeByKey('left',$event)" @pointerdown="startResize('left',$event)"></div>
      <section v-show="showCenter" ref="centerCard" class="editor-pane material-text-card"><slot name="document" :visible="visible" :select="id => $emit('select',id)" :selected-id="selectedId" :can-undo="canUndo" :can-redo="canRedo" :center-split="limits.centerSplit.value" :start-resize="startResize" :resize-by-key="resizeByKey" /></section>
      <div v-if="showGraphPanel && showCenter" class="resize-handle resize-handle--column" role="separator" tabindex="0" aria-label="图谱宽度"
        aria-orientation="vertical" :aria-valuenow="limits.graph.value" @keydown="resizeByKey('graph',$event)" @pointerdown="startResize('graph',$event)"></div>
      <section v-if="showGraphPanel" class="editor-pane material-graph-card"><slot name="graph" :select="id => $emit('select',id)" :selected-id="selectedId" /></section>
    </div>
  </div>
</template>
<style scoped>
.editor-layout{display:flex;flex-direction:column;flex:1 1 0;min-width:0;min-height:0;container-type:inline-size}
.reading-toolbar{display:flex;align-items:center;gap:8px;flex-wrap:wrap;padding:8px 12px;background:white;color:#34435b;font-size:13px;border-bottom:1px solid #dce2e9}
.spacer{flex:1}
.legend-key{display:inline-flex;align-items:center;gap:5px}
.legend-key b{color:var(--tone-fg)}
.legend-key i{display:block;width:12px;height:12px;border-radius:2px;background:var(--tone-fg)}
.reading-toolbar :deep(button),.reading-toolbar summary,.reading-toolbar select{box-sizing:border-box;min-height:36px;display:inline-flex;align-items:center;justify-content:center;cursor:pointer;border:1px solid #ced8e5;border-radius:var(--g-radius-control);background:white;color:#184b89;padding:0 14px;font:500 13.5px/1.2 var(--g-font,inherit);white-space:nowrap}
.reading-toolbar button:disabled{opacity:.45;cursor:default}
details{position:relative}
@container (max-width: 640px) { details { margin-left:auto; } }
.layout-options{position:absolute;z-index:35;max-height:65dvh;overflow:auto;right:0;top:100%;background:white;padding:15px;display:grid;gap:12px;box-shadow:0 4px 18px #24375430;border:1px solid #dce2e9;border-radius:8px;white-space:nowrap}
.layout-options label{display:flex;align-items:center;gap:6px}
.editor-grid{display:grid;flex:1;min-height:0;padding:10px;grid-template-rows:minmax(0,1fr);background:#f3f6fa}
.editor-pane{display:flex;flex-direction:column;min-width:0;min-height:0;background:white;border:1px solid #dae1eb;border-radius:8px;overflow:hidden}
.editor-pane .resize-handle--row{height:10px;flex:none;cursor:row-resize;touch-action:none;background:linear-gradient(#cfdae6,#cfdae6) center/52px 3px no-repeat}
.editor-pane .resize-handle--row:hover{background:linear-gradient(#7d9fc9,#7d9fc9) center/52px 3px no-repeat}
.editor-grid .resize-handle{cursor:col-resize;touch-action:none;display:grid;place-items:center}
.editor-grid .resize-handle:before{content:'';width:3px;height:48px;border-radius:3px;background:#bac8d9}
.editor-grid .resize-handle:hover:before{background:#195fc2}
@container (max-width: 960px) {
  .editor-grid{display:flex;flex-direction:column;overflow:auto;gap:10px}
  .editor-grid .resize-handle{display:none}
  .editor-grid.single .editor-pane{height:100%}
  .editor-pane{flex:none;height:clamp(360px,64dvh,650px)}
  .material-text-card{order:-1;height:clamp(460px,75dvh,800px)}
}
</style>
