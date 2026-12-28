<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, provide, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, ChevronDown, RotateCcw, SlidersHorizontal } from 'lucide-vue-next'
import { useAuthStore } from '../stores/auth'
import { useWorkbenchLayout } from '../composables/useWorkbenchLayout'
import { annotationStyle } from '../utils/annotationColors'
import { tagTone } from '../teaching/shared'

const props = defineProps({
  userId: [Number,String], readonly: Boolean, canUndo: Boolean, canRedo: Boolean,
  exerciseTitle: String, segmentation: Boolean, selectedId: String, legend: Array, layoutPreset: String, settingsTarget: Object
})
defineEmits(['select','undo','redo'])
const auth = props.userId == null && getActivePinia() ? useAuthStore() : null
const { settings: workspaceSizes, reset } = useWorkbenchLayout(() => props.userId || auth?.user?.id)
const workbenchEl = ref(null)
const listCard = ref(null)
const centerCard = ref(null)
const activeResize = ref(null)
const settingsMenuRef = ref(null)
const settingsOpen = ref(false)
const FONT_OPTIONS = [
  { value: '黑体', label: '黑体', family: "'Microsoft YaHei', sans-serif" },
  { value: '宋体', label: '宋体', family: "SimSun, 'Songti SC', serif" }
]
const readingFont = computed(() =>
  workspaceSizes.font === '宋体' ? FONT_OPTIONS[1].family : FONT_OPTIONS[0].family
)
const sizePercent = computed(() => Math.round(((workspaceSizes.size - 14) / (26 - 14)) * 100))
function stepSize(delta) {
  workspaceSizes.size = Math.max(14, Math.min(26, Number(workspaceSizes.size || 17) + delta))
}
function resetLayout() {
  focused.value = ''
  preset.value = null
  reset()
}
function handleOutsidePointer(event) {
  if (!settingsOpen.value) return
  if (settingsMenuRef.value?.contains(event.target)) return
  settingsOpen.value = false
}
function handleSettingsKeydown(event) {
  if (event.key === 'Escape' && settingsOpen.value) settingsOpen.value = false
}
onMounted(() => {
  document.addEventListener('pointerdown', handleOutsidePointer)
  document.addEventListener('keydown', handleSettingsKeydown)
})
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
onUnmounted(() => {
  stopWorkspaceResize()
  document.removeEventListener('pointerdown', handleOutsidePointer)
  document.removeEventListener('keydown', handleSettingsKeydown)
})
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
    '--reading-font': readingFont
  }">
    <div v-show="!settingsTarget || legend?.length || $slots.actions || focused || hidden.length" class="reading-toolbar">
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
      <Teleport :to="settingsTarget || undefined" :disabled="!settingsTarget">
      <div ref="settingsMenuRef" class="settings-popover-wrap">
        <button
          type="button"
          class="settings-trigger"
          :class="{ open: settingsOpen }"
          :aria-expanded="settingsOpen"
          aria-haspopup="dialog"
          @click="settingsOpen = !settingsOpen"
        >
          <SlidersHorizontal :size="14" class="settings-trigger-icon" />
          <span>显示设置</span>
          <ChevronDown :size="14" class="settings-trigger-caret" />
        </button>

        <transition name="settings-pop">
          <div v-if="settingsOpen" class="layout-options" role="dialog" aria-label="工作台显示设置">
            <div class="lo-head">
              <strong>显示设置</strong>
              <button type="button" class="lo-reset-btn" @click="resetLayout">
                <RotateCcw :size="12" />
                <span>恢复默认</span>
              </button>
            </div>

            <div class="lo-section">
              <div class="lo-section-label">显示板块</div>
              <div class="lo-panel-grid">
                <label
                  v-for="key in panels"
                  :key="key"
                  class="lo-panel-tile"
                  :class="{
                    active: visible[key],
                    disabled: visible[key] && count === 1
                  }"
                  :title="visible[key] && count === 1 ? '至少保留一个显示板块' : ''"
                >
                  <input
                    type="checkbox"
                    class="sr-only-check"
                    :checked="visible[key]"
                    :disabled="visible[key] && count === 1"
                    @change="togglePanel(key, $event.target.checked)"
                  >
                  <span class="lo-tile-check" aria-hidden="true">
                    <Check v-if="visible[key]" :size="11" :stroke-width="3" />
                  </span>
                  <span class="lo-tile-name">{{ labels[key] }}</span>
                </label>
              </div>
            </div>

            <div class="lo-divider" />

            <div class="lo-section">
              <div class="lo-section-label">阅读排版</div>

              <div class="lo-row">
                <span class="lo-field-label">正文字体</span>
                <div class="lo-segmented" role="group" aria-label="正文字体">
                  <button
                    v-for="opt in FONT_OPTIONS"
                    :key="opt.value"
                    type="button"
                    class="lo-seg-btn"
                    :class="{ active: workspaceSizes.font === opt.value }"
                    :style="{ '--opt-font': opt.family }"
                    :aria-pressed="workspaceSizes.font === opt.value"
                    @click="workspaceSizes.font = opt.value"
                  >
                    {{ opt.label }}
                  </button>
                </div>
              </div>

              <div class="lo-size-block">
                <div class="lo-row">
                  <span class="lo-field-label">正文字号</span>
                  <span class="lo-size-badge">{{ workspaceSizes.size }} px</span>
                </div>
                <div class="lo-slider-row">
                  <button
                    type="button"
                    class="lo-step-btn"
                    aria-label="减小字号"
                    :disabled="workspaceSizes.size <= 14"
                    @click="stepSize(-1)"
                  >
                    A-
                  </button>
                  <input
                    v-model.number="workspaceSizes.size"
                    type="range"
                    min="14"
                    max="26"
                    step="1"
                    aria-label="调整正文字号"
                    class="lo-range"
                    :style="{ '--pct': `${sizePercent}%` }"
                  >
                  <button
                    type="button"
                    class="lo-step-btn"
                    aria-label="增大字号"
                    :disabled="workspaceSizes.size >= 26"
                    @click="stepSize(1)"
                  >
                    A+
                  </button>
                </div>
              </div>
            </div>
          </div>
        </transition>
      </div>
      </Teleport>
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
.reading-toolbar :deep(button:not(.lo-reset-btn):not(.lo-seg-btn):not(.lo-step-btn)),.reading-toolbar select,.settings-trigger{box-sizing:border-box;min-height:36px;display:inline-flex;align-items:center;justify-content:center;cursor:pointer;border:1px solid #ced8e5;border-radius:var(--g-radius-control,6px);background:white;color:#184b89;padding:0 14px;font:500 13.5px/1.2 var(--g-font,inherit);white-space:nowrap;transition:background .15s ease,border-color .15s ease,color .15s ease}
.reading-toolbar :deep(button:not(.lo-reset-btn):not(.lo-seg-btn):not(.lo-step-btn)):hover:not(:disabled),.settings-trigger:hover{background:#f2f6fc;border-color:#b2c4dc}
.reading-toolbar button:disabled{opacity:.45;cursor:default}

.settings-popover-wrap{position:relative}
@container (max-width: 640px) { .settings-popover-wrap { margin-left:auto; } }
.settings-trigger{gap:6px;padding:0 12px !important}
.settings-trigger.open{background:#eef4fd !important;border-color:#93b7ea !important;color:#1555aa !important}
.settings-trigger-icon{flex:none;opacity:.85}
.settings-trigger-caret{flex:none;opacity:.75;transition:transform .16s ease}
.settings-trigger.open .settings-trigger-caret{transform:rotate(180deg)}

.settings-pop-enter-active,.settings-pop-leave-active{transition:opacity .14s ease,transform .14s ease}
.settings-pop-enter-from,.settings-pop-leave-to{opacity:0;transform:translateY(-4px)}

.layout-options{position:absolute;z-index:40;right:0;top:calc(100% + 6px);width:292px;max-width:calc(100vw - 24px);max-height:72dvh;overflow:auto;background:#ffffff;border:1px solid #d5dee8;border-radius:6px;box-shadow:0 12px 30px rgba(15,23,42,.12),0 2px 6px rgba(15,23,42,.06);padding:0;color:#1f2d3d}
.lo-head{display:flex;align-items:center;justify-content:space-between;padding:11px 14px 10px;border-bottom:1px solid #edf1f6;background:#f8fafd}
.lo-head strong{font-size:13.5px;font-weight:600;color:#1b2a3d;letter-spacing:.01em}
.lo-reset-btn{display:inline-flex;align-items:center;gap:4px;padding:4px 8px;border:1px solid transparent;border-radius:4px;background:transparent;color:#4f647e;font:500 12px/1 var(--g-font,inherit);cursor:pointer;transition:background .14s ease,color .14s ease,border-color .14s ease}
.lo-reset-btn:hover{background:#eaf1fb;color:#1555aa;border-color:#cfe0f7}

.lo-section{padding:12px 14px;display:flex;flex-direction:column;gap:10px}
.lo-section-label{font-size:11.5px;font-weight:600;color:#66788e;letter-spacing:.04em}
.lo-divider{height:1px;background:#edf1f6;margin:0}

.lo-panel-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}
.lo-panel-tile{position:relative;display:flex;align-items:center;gap:8px;min-height:36px;padding:6px 10px;border:1px solid #dce3ec;border-radius:5px;background:#ffffff;color:#47586e;font-size:13px;font-weight:500;cursor:pointer;user-select:none;transition:background .14s ease,border-color .14s ease,color .14s ease}
.lo-panel-tile:hover:not(.disabled){background:#f7fafe;border-color:#b7cbe4;color:#1f2d3d}
.lo-panel-tile.active{background:#eef4fd;border-color:#9fc0ee;color:#1450a3;font-weight:600}
.lo-panel-tile.disabled{opacity:.58;cursor:not-allowed}
.sr-only-check{position:absolute;opacity:0;width:1px;height:1px;pointer-events:none}
.lo-tile-check{flex:none;width:16px;height:16px;border-radius:4px;border:1.5px solid #becada;background:#ffffff;display:inline-flex;align-items:center;justify-content:center;color:#ffffff;transition:background .14s ease,border-color .14s ease}
.lo-panel-tile.active .lo-tile-check{background:#1a73e8;border-color:#1a73e8}
.lo-tile-name{min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}

.lo-row{display:flex;align-items:center;justify-content:space-between;gap:10px}
.lo-field-label{font-size:13px;font-weight:500;color:#2f4056}
.lo-segmented{display:inline-grid;grid-template-columns:repeat(2,1fr);padding:2px;border:1px solid #d6dfeb;border-radius:5px;background:#f3f6fa;gap:2px}
.lo-seg-btn{min-width:58px;height:28px;padding:0 10px;border:1px solid transparent;border-radius:4px;background:transparent;color:#4b5e77;font-family:var(--opt-font,var(--g-font,inherit)) !important;font-size:13px;font-weight:500;cursor:pointer;transition:background .14s ease,color .14s ease,box-shadow .14s ease,border-color .14s ease}
.lo-seg-btn:hover:not(.active){color:#1b2a3d}
.lo-seg-btn.active{background:#ffffff;color:#1555aa;font-weight:600;border-color:#cfe0f7;box-shadow:0 1px 2px rgba(15,23,42,.06)}

.lo-size-block{display:flex;flex-direction:column;gap:8px}
.lo-size-badge{padding:2px 7px;border-radius:4px;background:#eef4fd;color:#1555aa;font-size:12px;font-weight:600;font-variant-numeric:tabular-nums}
.lo-slider-row{display:flex;align-items:center;gap:8px}
.lo-step-btn{flex:none;width:30px;height:28px;padding:0;border:1px solid #d6dfeb;border-radius:4px;background:#f8fafd;color:#2f4056;font:600 12px/1 var(--g-font,inherit);cursor:pointer;display:inline-flex;align-items:center;justify-content:center;transition:background .14s ease,border-color .14s ease,color .14s ease}
.lo-step-btn:hover:not(:disabled){background:#eef4fd;border-color:#9fc0ee;color:#1555aa}
.lo-step-btn:disabled{opacity:.4;cursor:not-allowed}
.lo-range{flex:1;min-width:0;height:5px;-webkit-appearance:none;appearance:none;border-radius:999px;background:linear-gradient(to right,#1a73e8 0%,#1a73e8 var(--pct),#dce3ec var(--pct),#dce3ec 100%);outline:none;cursor:pointer}
.lo-range::-webkit-slider-thumb{-webkit-appearance:none;appearance:none;width:15px;height:15px;border-radius:50%;background:#ffffff;border:2px solid #1a73e8;box-shadow:0 1px 3px rgba(15,23,42,.22);cursor:pointer;transition:transform .12s ease,box-shadow .12s ease}
.lo-range::-webkit-slider-thumb:hover{transform:scale(1.1);box-shadow:0 0 0 4px rgba(26,115,232,.14)}
.lo-range::-moz-range-thumb{width:15px;height:15px;border-radius:50%;background:#ffffff;border:2px solid #1a73e8;box-shadow:0 1px 3px rgba(15,23,42,.22);cursor:pointer}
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
