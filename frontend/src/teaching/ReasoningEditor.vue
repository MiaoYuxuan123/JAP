<script setup>
import { computed, nextTick, onUnmounted, reactive, ref, watch } from 'vue'
import { tagLabels, relationLabels, tagTone, relationTone } from './shared'
import GraphCanvas from '../components/GraphCanvas.vue'
import { ElMessage } from 'element-plus'
import {
  relationDisplayRows,
  relationMemberIds,
  relationSemanticKey as buildRelationSemanticKey
} from '../utils/reviewHelpers'

const props = defineProps({
  modelValue: { type: Object, required: true },
  body: { type: String, default: '' },
  mode: { type: String, default: 'FULL_GRAPH' },
  readonly: Boolean,
  columns: Boolean,
  layoutPreset: { type: String, default: 'standard' }
})
const emit = defineEmits(['update:modelValue'])

const root = ref(null)
const sourceTextEl = ref(null)
const selection = ref(null)
const selectionError = ref('')
const workbenchEl = ref(null)
const listCard = ref(null)

// 三栏工作台联动与缩放状态（与 AnnotateView 对齐）
const activePropId = ref('')
const locatingPropId = ref('')
const activeRelationId = ref('')
const focusRelationRequest = ref(0)
let locatingTimer = null

const workspaceSizes = reactive({
  left: 320,
  graph: 440,
  proposition: 320
})
const activeResize = ref(null)

const propositions = computed(() => props.modelValue?.propositions || [])
const relations = computed(() => props.modelValue?.relations || [])
const full = computed(() => props.mode === 'FULL_GRAPH')
const segment = computed(() => full.value || props.mode === 'SEGMENTATION')

const relationRows = computed(() =>
  relationDisplayRows(relations.value, propositions.value)
)

const activeRelationKey = computed(() => {
  const rel = relations.value.find((item) => item.relId === activeRelationId.value)
  return buildRelationSemanticKey(rel, relations.value, propositions.value)
})

function collectLeafPropIds(relId, visited = new Set()) {
  if (!relId || visited.has(relId)) return []
  visited.add(relId)
  const rel = relations.value.find((item) => item.relId === relId)
  if (!rel) return []
  const result = []
  for (const member of relationMemberIds(rel)) {
    const id = String(member || '')
    if (!id) continue
    if (propositions.value.some((p) => p.propId === id)) {
      result.push(id)
    } else {
      result.push(...collectLeafPropIds(id, visited))
    }
  }
  return result
}

const activeRelationMemberPropIds = computed(() => {
  if (!activeRelationId.value) return new Set()
  return new Set(collectLeafPropIds(activeRelationId.value))
})

const activeProp = computed(() =>
  propositions.value.find((p) => p.propId === activePropId.value) || null
)

const activeRelationRow = computed(() =>
  relationRows.value.find((r) => r.relId === activeRelationId.value) || null
)

const showListColumn = computed(() => props.layoutPreset !== 'graph')
const showGraphPanel = computed(() => props.layoutPreset !== 'focus')

// ResizeObserver reports content boxes, excluding the page gutters and card padding.
const available = reactive({ width: 1200, stack: 500 })
watch([workbenchEl, listCard], ([grid, list], _, onCleanup) => {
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
    }
  })
  observer.observe(grid)
  if (list) observer.observe(list)
  onCleanup(() => observer.disconnect())
}, { flush: 'post' })

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value))
}

const limits = computed(() => {
  const list = showListColumn.value
  const graph = showGraphPanel.value
  const budget = available.width - 360 - (Number(list) + Number(graph)) * 14
  const left = list ? clamp(workspaceSizes.left, 240, Math.min(560, budget - (graph ? 300 : 0))) : 0
  const right = graph ? clamp(workspaceSizes.graph, 300, Math.min(780, budget - left)) : 0
  const minBox = clamp(Math.floor(available.stack / 2), 0, 140)
  const maxBox = Math.max(minBox, Math.min(620, available.stack - minBox))
  return {
    left: { value: left, min: 240, max: Math.max(240, Math.min(560, budget - right)) },
    graph: { value: right, min: 300, max: Math.max(300, Math.min(780, budget - left)) },
    proposition: { value: clamp(workspaceSizes.proposition, minBox, maxBox), min: minBox, max: maxBox }
  }
})

const workbenchStyle = computed(() => {
  const cols = ['minmax(0, 1fr)']
  if (showListColumn.value) cols.unshift(`${limits.value.left.value}px`, '14px')
  if (showGraphPanel.value) cols.push('14px', `${limits.value.graph.value}px`)
  return { gridTemplateColumns: cols.join(' '), columnGap: '0' }
})

function resize(target, value) {
  const { min, max } = limits.value[target]
  workspaceSizes[target] = clamp(value, min, max)
}

function resizeByKey(target, event) {
  const arrows = target === 'proposition' ? ['ArrowUp', 'ArrowDown'] : ['ArrowLeft', 'ArrowRight']
  if (!arrows.includes(event.key)) return
  event.preventDefault()
  const delta = event.key === arrows[0] ? -16 : 16
  resize(target, limits.value[target].value + (target === 'graph' ? -delta : delta))
}

function startResize(target, event) {
  if (event.button !== 0 || event.isPrimary === false) return
  event.preventDefault()
  stopWorkspaceResize()
  const axis = target === 'proposition' ? 'clientY' : 'clientX'
  activeResize.value = {
    target, axis, pointerId: event.pointerId,
    start: event[axis], size: limits.value[target].value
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
  resize(drag.target, drag.size + (drag.target === 'graph' ? -delta : delta))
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

watch(() => props.layoutPreset, () => stopWorkspaceResize())

function propText(prop) {
  return prop?.text || props.body.slice(prop.startPos, prop.endPos)
}

function propTooltip(prop) {
  if (!prop) return ''
  const tagText = prop.tag ? `${prop.tag} · ${tagLabels[prop.tag] || prop.tag}` : '未标注'
  return `${prop.propId}（${tagText}）`
}

function clearLocation() {
  window.clearTimeout(locatingTimer)
  locatingPropId.value = ''
}

function isPropHighlighted(propId) {
  return activePropId.value === propId || activeRelationMemberPropIds.value.has(propId)
}

function scrollSourceToProp(propId) {
  const container = sourceTextEl.value
  if (!container || !propId || !isPropHighlighted(propId)) return
  const target = [...container.querySelectorAll('mark[data-prop-id]')].find(mark => mark.dataset.propId === propId)
  if (!target) return
  locatingPropId.value = propId
  target.scrollIntoView?.({ behavior: 'smooth', block: 'center', inline: 'nearest' })
  locatingTimer = window.setTimeout(() => {
    if (locatingPropId.value === propId) locatingPropId.value = ''
  }, 1500)
}

function focusProposition(prop) {
  if (!prop?.propId) return
  clearLocation()
  activePropId.value = prop.propId
  activeRelationId.value = ''
  nextTick(() => scrollSourceToProp(prop.propId))
}

function revealRow(attr, id) {
  const list = listCard.value
  if (!list) return
  const row = [...list.querySelectorAll(`[${attr}]`)].find(el => el.getAttribute(attr) === id)
  row?.scrollIntoView?.({ behavior: 'smooth', block: 'nearest' })
}

function selectPropositionFromText(prop) {
  if (!prop?.propId) return
  clearLocation()
  activePropId.value = prop.propId
  activeRelationId.value = ''
  revealRow('data-list-prop-id', prop.propId)
}

function selectGraphProp(prop) {
  revealRow('data-list-prop-id', prop.propId)
  focusProposition(prop)
}

function focusRelation(relId) {
  clearLocation()
  activeRelationId.value = relId
  activePropId.value = ''
  focusRelationRequest.value += 1
  const members = [...activeRelationMemberPropIds.value]
  if (members.length) {
    nextTick(() => scrollSourceToProp(members[0]))
  }
}

function selectGraphRelation(key) {
  const row = relationRows.value.find(r => r.relId === key) ||
    relationRows.value.find(r => buildRelationSemanticKey(r, relations.value, propositions.value) === key)
  if (!row) return
  revealRow('data-list-rel-id', row.relId)
  focusRelation(row.relId)
}

function clearFocus() {
  activePropId.value = ''
  activeRelationId.value = ''
  clearLocation()
}

watch(() => [props.modelValue, props.body], () => {
  clearFocus()
  selection.value = null
  selectionError.value = ''
})

onUnmounted(() => {
  stopWorkspaceResize()
  clearLocation()
})

function update(fn, resetLayout = true) {
  const copy = JSON.parse(JSON.stringify(props.modelValue))
  // Structural changes invalidate the node IDs in the stored graph.
  if (resetLayout) {
    delete copy.graphLayout
    delete copy.graphPositions
  }
  fn(copy)
  emit('update:modelValue', copy)
}

function saveLayout(layout) {
  if (props.readonly) return
  update(answer => {
    answer.graphLayout = layout
    delete answer.graphPositions
  }, false)
}

function capture() {
  if (props.readonly || !segment.value) return
  const s = window.getSelection()
  if (!s?.rangeCount || !root.value?.contains(s.anchorNode) || !root.value?.contains(s.focusNode)) return
  const r = s.getRangeAt(0)
  const prefix = document.createRange()
  prefix.selectNodeContents(root.value)
  prefix.setEnd(r.startContainer, r.startOffset)
  const raw = r.toString()
  const text = raw.trim()
  if (!text) {
    selection.value = null
    return
  }
  const start = prefix.toString().length + raw.indexOf(text)
  selection.value = { startPos: start, endPos: start + text.length, text }
  selectionError.value = ''
}

function nextId(prefix) {
  const ids = new Set([...propositions.value.map(p => p.propId), ...relations.value.map(r => r.relId)])
  let i = 1
  while (ids.has(`${prefix}${i}`)) i++
  return `${prefix}${i}`
}

function addSegment() {
  if (!selection.value) return
  if (propositions.value.some((p) => p.startPos === selection.value.startPos && p.endPos === selection.value.endPos)) {
    selectionError.value = '该片段已经添加'
    return
  }
  update((a) => {
    a.propositions ||= []
    a.propositions.push({ ...selection.value, propId: nextId('P'), tag: '' })
    a.propositions.sort((x, y) => x.startPos - y.startPos)
  })
  selection.value = null
  window.getSelection()?.removeAllRanges()
}

function removeProp(id) {
  update((a) => {
    a.propositions = a.propositions.filter((p) => p.propId !== id)
    removeDependents(a, id)
  })
}

function changeProp(id, tag) {
  update((a) => {
    a.propositions.find((p) => p.propId === id).tag = tag
  }, false)
}

function addRelation() {
  update((a) => {
    a.relations ||= []
    a.relations.push({ relId: nextId('R'), type: 'S', members: [] })
  })
}

function changeRel(id, key, value) {
  const relation = relations.value.find((r) => r.relId === id)
  const type = key === 'type' ? value : relation.type
  const members = key === 'members' ? value : relation.members
  if (['S', 'A', 'M'].includes(type) && members?.length > 2) {
    ElMessage.warning('支持、反驳、匹配关系只能选择两个成员；请先移除多余成员')
    return
  }
  update((a) => {
    a.relations.find((r) => r.relId === id)[key] = value
  })
}

function removeDependents(answer, id) {
  const deleted = new Set([id])
  const rows = answer.relations || []
  for (const member of deleted) {
    for (const row of rows) {
      if (relationMemberIds(row).includes(member)) deleted.add(row.relId)
    }
  }
  answer.relations = rows.filter(row => !deleted.has(row.relId))
}

function removeRel(id) {
  update(answer => removeDependents(answer, id))
}

// Split at every boundary so overlapping annotations share the same original text.
const paperSegments = computed(() => {
  const boundaries = new Map()
  function boundary(pos) {
    if (!boundaries.has(pos)) boundaries.set(pos, { starts: [], ends: [] })
    return boundaries.get(pos)
  }
  boundary(0)
  boundary(props.body.length)
  for (const p of propositions.value) {
    const { startPos, endPos } = p
    if (!Number.isInteger(startPos) || !Number.isInteger(endPos) ||
        startPos < 0 || endPos <= startPos || endPos > props.body.length) continue
    boundary(startPos).starts.push(p)
    boundary(endPos).ends.push(p)
  }
  const active = new Set()
  const points = [...boundaries.keys()].sort((a, b) => a - b)
  return points.slice(0, -1).map((pos, i) => {
    const { starts, ends } = boundaries.get(pos)
    ends.forEach(p => active.delete(p))
    starts.forEach(p => active.add(p))
    const members = [...active]
    return { text: props.body.slice(pos, points[i + 1]), starts, members, prop: members.at(-1) }
  })
})

const nodes = computed(() => [
  ...propositions.value.map(p => ({ id: p.propId, label: `${p.propId} ${propText(p)}` })),
  ...relations.value.map(r => ({ id: r.relId, label: `${r.relId} ${relationLabels[r.type] || '待选择'}` }))
])
</script>

<template>
  <!-- 只读工作台 -->
  <div v-if="columns" ref="workbenchEl" class="annotation-workbench resizable-workbench material-workbench" :style="workbenchStyle">
    <aside v-if="showListColumn" ref="listCard" class="annotate-card list-card work-panel">
      <div class="section-title">
        <h3>要素列表</h3>
        <el-tag size="small">{{ propositions.length }}</el-tag>
      </div>
      <div class="list-box proposition-box proposition-table-list" :style="{ flexBasis: limits.proposition.value + 'px' }">
        <div v-if="propositions.length" class="proposition-table-head">
          <span>序号</span>
          <span>内容</span>
          <span>类型</span>
        </div>
        <div class="list-rows-scroll">
        <div
          v-for="p in propositions"
          :key="p.propId"
          :data-list-prop-id="p.propId"
          class="plain-list-item annot-list-item proposition-table-row readonly-prop-row"
          :class="{
            active: activePropId === p.propId,
            'is-related': activeRelationMemberPropIds.has(p.propId),
            'is-unlabeled': !p.tag
          }"
          role="button"
          tabindex="0"
          @keydown.enter.prevent="focusProposition(p)"
          @keydown.space.prevent="focusProposition(p)"
          @click="focusProposition(p)"
        >
          <span class="prop-col prop-seq" :title="p.propId">{{ p.propId }}</span>
          <el-tooltip :content="propText(p)" placement="top" effect="dark" :show-after="260" popper-class="proposition-full-tooltip">
            <span class="prop-col prop-text">{{ propText(p) }}</span>
          </el-tooltip>
          <span class="prop-col prop-tag">
            <el-tooltip
              :content="p.tag ? `${p.tag} · ${tagLabels[p.tag] || p.tag}` : '未标注'"
              placement="top"
              effect="dark"
              :show-after="220"
            >
              <el-tag v-if="p.tag" size="small" effect="plain" :class="tagTone(p.tag)">{{ p.tag }}</el-tag>
              <el-tag v-else size="small" type="info" effect="plain">未标注</el-tag>
            </el-tooltip>
          </span>
        </div>
        <div v-if="!propositions.length" class="list-empty">暂无要素</div>
        </div>
      </div>

      <div
        class="resize-handle resize-handle--row"
        role="separator"
        tabindex="0"
        aria-label="要素列表高度"
        aria-orientation="horizontal"
        :aria-valuemin="limits.proposition.min"
        :aria-valuemax="limits.proposition.max"
        :aria-valuenow="limits.proposition.value"
        @keydown="resizeByKey('proposition', $event)"
        @pointerdown="startResize('proposition', $event)"
      ></div>

      <div class="section-title">
        <h3>关系列表</h3>
        <el-tag size="small">{{ relationRows.length }}</el-tag>
      </div>
      <div class="list-box relation-box">
        <div v-if="relationRows.length" class="relation-table-head">
          <span>序号</span>
          <span>内容</span>
          <span>类型</span>
        </div>
        <div class="list-rows-scroll">
        <div
          v-for="r in relationRows"
          :key="r.relId"
          :data-list-rel-id="r.relId"
          class="plain-list-item relation-row relation-table-row"
          :class="{ active: activeRelationId === r.relId }"
          role="button"
          tabindex="0"
          @keydown.enter.prevent="focusRelation(r.relId)"
          @keydown.space.prevent="focusRelation(r.relId)"
          @click="focusRelation(r.relId)"
        >
          <span class="relation-cell relation-seq" :title="r.relId">{{ r.relId }}</span>
          <el-tooltip :content="r.formula" placement="top" effect="dark" :show-after="260">
            <code class="relation-cell relation-expression">{{ r.formula }}</code>
          </el-tooltip>
          <span class="relation-cell relation-type" :class="relationTone(r.type)">{{ r.typeText }}</span>
        </div>
        <div v-if="!relationRows.length" class="list-empty">暂无关系</div>
        </div>
      </div>
    </aside>

    <div
      v-if="showListColumn"
      class="resize-handle resize-handle--column"
      role="separator"
      tabindex="0"
      aria-label="左栏宽度"
      aria-orientation="vertical"
      :aria-valuemin="limits.left.min"
      :aria-valuemax="limits.left.max"
      :aria-valuenow="limits.left.value"
      @keydown="resizeByKey('left', $event)"
      @pointerdown="startResize('left', $event)"
    ></div>

    <main class="center-work material-center-work">
      <section class="annotate-card text-card work-panel material-text-card">
        <div class="toolbar">
          <h3>原文展示区</h3>
          <div class="material-text-toolbar-right">
            <span v-if="activeProp" class="material-focus-pill">
              {{ activeProp.propId }} · {{ activeProp.tag ? `${activeProp.tag} ${tagLabels[activeProp.tag] || ''}` : '未标注' }}
            </span>
            <span v-else-if="activeRelationRow" class="material-focus-pill">
              {{ activeRelationRow.relId }} · {{ activeRelationRow.formula }}
            </span>
            <el-button
              v-if="activeProp || activeRelationRow"
              size="small"
              plain
              @click="clearFocus"
            >
              清除高亮
            </el-button>
          </div>
        </div>
        <div ref="sourceTextEl" class="source-text material-source-text" @click.self="clearFocus">
          <template v-for="(seg, i) in paperSegments" :key="i">
            <template v-if="seg.prop">
              <mark
                v-for="p in seg.starts"
                :key="p.propId"
                class="annotation-mark"
                :class="{
                  pending: !p.tag,
                  [tagTone(p.tag)]: true,
                  active: isPropHighlighted(p.propId),
                  locating: locatingPropId === p.propId
                }"
                :data-prop-id="p.propId"
                role="button"
                tabindex="0"
                @keydown.enter.prevent="selectPropositionFromText(p)"
                @keydown.space.prevent="selectPropositionFromText(p)"
                @click.stop="selectPropositionFromText(p)"
              >{{ p.propId }}</mark><span
                class="annotation-text"
                :class="{
                  pending: !seg.prop.tag,
                  [tagTone(seg.prop.tag)]: true,
                  active: seg.members.some(p => isPropHighlighted(p.propId)),
                  locating: seg.members.some(p => locatingPropId === p.propId)
                }"
                :data-prop-id="seg.prop.propId"
                :title="propTooltip(seg.prop)"
                role="button"
                tabindex="0"
                @keydown.enter.prevent="selectPropositionFromText(seg.prop)"
                @keydown.space.prevent="selectPropositionFromText(seg.prop)"
                @click.stop="selectPropositionFromText(seg.prop)"
              >{{ seg.text }}</span>
            </template>
            <template v-else>{{ seg.text }}</template>
          </template>
        </div>
      </section>
    </main>

    <div
      v-if="showGraphPanel"
      class="resize-handle resize-handle--column"
      role="separator"
      tabindex="0"
      aria-label="图谱宽度"
      aria-orientation="vertical"
      :aria-valuemin="limits.graph.min"
      :aria-valuemax="limits.graph.max"
      :aria-valuenow="limits.graph.value"
      @keydown="resizeByKey('graph', $event)"
      @pointerdown="startResize('graph', $event)"
    ></div>

    <section v-if="showGraphPanel" class="annotate-card graph-card work-panel material-graph-card">
      <div class="toolbar">
        <h3>论证逻辑图谱</h3>
        <div class="graph-toolbar-actions">
          <el-button v-if="activeRelationId" size="small" plain @click="clearFocus">
            取消聚焦 {{ activeRelationId }}
          </el-button>
        </div>
      </div>
      <div v-if="!propositions.length && !relations.length" class="graph-placeholder">
        <strong>暂无示范标注图谱</strong>
        <span>该案例尚未配置标准命题与论证关系。</span>
      </div>
      <GraphCanvas
        v-else
        :propositions="propositions"
        :relations="relations"
        :active-relation-id="activeRelationId"
        :active-relation-key="activeRelationKey"
        :focus-relation-request="activeRelationId ? focusRelationRequest : 0"
        include-unlinked
        :min-zoom="0.01"
        :legacy-positions="modelValue.graphPositions"
        :active-prop-id="activePropId"
        @select-prop="selectGraphProp"
        @select-relation="selectGraphRelation"
        :layout-override="modelValue.graphLayout || null"
      />
    </section>
  </div>

  <!-- 教师表单编辑态 -->
  <div v-else class="teaching-list">
    <section class="teaching-card">
      <h2>裁判文书原文</h2>
      <div ref="root" class="teaching-body" tabindex="0" aria-label="裁判文书原文" @mouseup="capture" @touchend="capture" @keyup="capture">{{ body }}</div>
      <div v-if="selection" class="teaching-question">
        <p>已选：{{ selection.text }}</p>
        <el-button type="primary" @click="addSegment">添加要素</el-button>
      </div>
      <p v-if="selectionError" class="teaching-error">{{ selectionError }}</p>
    </section>
    <section class="teaching-card">
      <h2>{{ mode === 'LABEL' ? '标签选择' : '文书要素' }}</h2>
      <div v-for="p in propositions" :key="p.propId" class="teaching-question">
        <p><strong>{{ p.propId }}</strong> {{ p.text || body.slice(p.startPos, p.endPos) }}</p>
        <div class="teaching-actions">
          <el-select
            v-if="mode !== 'SEGMENTATION'"
            :model-value="p.tag"
            :disabled="readonly || mode === 'RELATION'"
            placeholder="选择命题性质"
            :aria-label="`${p.propId} 的标签`"
            style="width: 220px"
            @update:model-value="changeProp(p.propId, $event)"
          >
            <el-option v-for="(label, value) in tagLabels" :key="value" :label="`${value} · ${label}`" :value="value" />
          </el-select>
          <span class="muted">原文 {{ p.startPos }}—{{ p.endPos }}</span>
          <el-button v-if="segment && !readonly" text type="danger" @click="removeProp(p.propId)">移除</el-button>
        </div>
      </div>
    </section>
    <section v-if="full || mode === 'RELATION'" class="teaching-card">
      <div class="teaching-heading">
        <h2>论证关系与图示</h2>
        <el-button v-if="full && !readonly" @click="addRelation">添加关系</el-button>
      </div>
      <div v-for="r in relations" :key="r.relId" class="teaching-question">
        <h3>{{ r.relId }}</h3>
        <div class="teaching-actions">
          <el-select
            :model-value="r.type"
            :disabled="readonly"
            placeholder="选择关系"
            :aria-label="`${r.relId} 的关系类型`"
            style="width: 160px"
            @update:model-value="changeRel(r.relId, 'type', $event)"
          >
            <el-option
              v-for="(label, value) in relationLabels"
              :key="value"
              :label="`${value} · ${label}`"
              :value="value"
              :disabled="['S', 'A', 'M'].includes(value) && r.members?.length > 2"
            />
          </el-select>
          <el-select
            v-if="full"
            :model-value="r.members"
            multiple
            :multiple-limit="['J', 'I'].includes(r.type) ? 0 : 2"
            :disabled="readonly"
            :aria-label="`${r.relId} 的成员和方向`"
            placeholder="按顺序选择节点"
            style="min-width: 240px; flex: 1"
            @update:model-value="changeRel(r.relId, 'members', $event)"
          >
            <el-option v-for="n in nodes.filter((n) => n.id !== r.relId)" :key="n.id" :label="n.label.slice(0, 35)" :value="n.id" />
          </el-select>
          <span v-else>{{ r.members?.join(' → ') }}</span>
          <el-button v-if="mode === 'RELATION' && !readonly" @click="changeRel(r.relId, 'members', [...r.members].reverse())">反转方向</el-button>
          <el-button v-if="full && !readonly" text type="danger" @click="removeRel(r.relId)">移除</el-button>
        </div>
        <p class="muted">{{ r.type || '?' }}（{{ r.members?.join('，') }}）</p>
      </div>
      <div v-if="propositions.length" class="material-edit-graph">
        <GraphCanvas
          include-unlinked
          :movable="!readonly"
          :min-zoom="0.01"
          :legacy-positions="modelValue.graphPositions"
          @update:layout-override="saveLayout"
          :propositions="propositions"
          :relations="relations"
          :layout-override="modelValue.graphLayout || null"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.material-workbench {
  flex: 1 1 0;
  height: auto;
  min-height: 0;
  grid-template-rows: minmax(0, 1fr);
}

.material-edit-graph {
  display: flex;
  height: clamp(300px, 50vh, 500px);
}

.material-workbench .section-title {
  flex: 0 0 34px;
  margin: 0;
}

.material-workbench .list-box {
  padding: 0;
  margin: 0;
  min-height: 0;
  max-height: none;
  overflow: auto;
  flex: 1 1 0;
}

.material-workbench .proposition-table-head,
.material-workbench .relation-table-head {
  position: sticky;
  top: 0;
  z-index: 5;
  min-height: 40px;
  padding: 0 14px;
  box-sizing: border-box;
  box-shadow: 0 6px 10px rgba(255, 255, 255, 0.96);
  background: #f8f9fa;
}

.material-workbench .relation-table-head,
.material-workbench .relation-table-row {
  grid-template-columns: 38px minmax(0, 1fr) minmax(64px, max-content);
}

.material-workbench .proposition-box {
  flex: 0 0 auto;
}

.material-workbench .annotate-card {
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  box-shadow: none;
  min-width: 0;
  min-height: 0;
}

.material-workbench .list-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.material-center-work {
  grid-template-rows: minmax(0, 1fr);
  row-gap: 0;
  min-width: 0;
  min-height: 0;
}

.material-text-card {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.material-graph-card {
  grid-column: auto;
  overflow: hidden;
}

.material-workbench .section-title h3,
.material-workbench .list-card h3,
.material-workbench .text-card h3,
.material-workbench .graph-card h3 {
  font-family: var(--font-body);
  font-size: 15px;
  font-weight: 600;
  color: #202124;
  letter-spacing: 0;
}

.material-workbench .section-title :deep(.el-tag) {
  height: 20px;
  padding: 0 8px;
  border: 0;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-weight: 600;
}

.material-workbench .toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
  min-height: 30px;
  flex-shrink: 0;
}

.material-workbench .toolbar h3 {
  flex: none;
}

.material-workbench .graph-toolbar-actions {
  min-width: 0;
  overflow: hidden;
}

.material-text-toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.material-text-hint {
  font-size: 12px;
  color: #80868b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.material-focus-pill {
  display: inline-flex;
  align-items: center;
  max-width: 280px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 2px 10px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-size: 12px;
  font-weight: 600;
}

.material-workbench .toolbar :deep(.el-button),
.material-workbench .graph-toolbar-actions :deep(.el-button) {
  height: 30px;
  border-radius: 999px;
}

/* 左侧列表 */
.material-workbench .list-box {
  display: flex;
  flex-direction: column;
  padding: 0;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  background: #fff;
  overflow: hidden;
}

.material-workbench .list-rows-scroll {
  min-height: 0;
  flex: 1 1 auto;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.material-workbench .proposition-table-list,
.material-workbench .relation-box {
  background: #fff;
}

.material-workbench .list-empty {
  padding: 40px 12px;
  text-align: center;
  color: #80868b;
  font-size: 13px;
}

.material-workbench .proposition-table-head,
.material-workbench .relation-table-head {
  flex: 0 0 40px;
  background: #f8f9fa;
  color: #5f6368;
  font-weight: 600;
  border-bottom: 1px solid #e8eaed;
  box-shadow: none;
}

.material-workbench .proposition-table-row,
.material-workbench .relation-table-row {
  scroll-margin-top: 40px;
  border-bottom: 1px solid #f1f3f4;
  cursor: pointer;
}

.material-workbench .proposition-table-row:nth-child(odd) {
  background: transparent;
}

.material-workbench .proposition-table-row:hover,
.material-workbench .relation-table-row:hover {
  background: #f8f9fa;
}

.material-workbench .readonly-prop-row.active,
.material-workbench .readonly-prop-row.active:hover,
.material-workbench .relation-table-row.active,
.material-workbench .relation-table-row.active:hover {
  background: #e8f0fe;
  color: #0b57d0;
}

.material-workbench .readonly-prop-row.is-related:not(.active) {
  background: #f3f8ff;
}

.material-workbench .prop-seq,
.material-workbench .relation-seq {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.material-workbench .relation-type {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: max-content;
  min-width: max-content;
  min-height: 24px;
  padding: 0 10px;
  border-radius: 9999px;
  white-space: nowrap;
  word-break: keep-all;
  color: var(--tone-fg);
  background: var(--tone-bg);
}

/* 中间原文 */
.material-source-text {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  cursor: default;
}

.material-source-text .annotation-mark {
  background: var(--tone-fg, #1967d2);
  box-shadow: none;
  cursor: pointer;
  transition: transform 0.14s ease, box-shadow 0.14s ease;
}

.material-source-text .annotation-mark.tone-neutral,
.material-source-text .annotation-mark.pending {
  background: #64748b;
  color: #fff;
}

.material-source-text .annotation-text {
  background: var(--tone-bg, #e8f0fe);
  border-bottom: 0;
  box-shadow: none;
  cursor: pointer;
  transition: background 0.14s ease, box-shadow 0.14s ease;
}

.material-source-text .annotation-text.tone-neutral,
.material-source-text .annotation-text.pending {
  background: #e2e8f0;
  border-bottom: 0;
  box-shadow: none;
}

.material-source-text .annotation-text.active {
  background: #d2e3fc;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.24);
}

.material-source-text .annotation-mark.active {
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.28);
}

.material-source-text .annotation-mark.active,
.material-source-text .annotation-mark.locating {
  color: white;
  background: #0b57d0;
}

.material-source-text .annotation-text.locating {
  color: #202124;
  background: #fef3c7;
  box-shadow: 0 0 0 2px rgba(240, 180, 41, 0.36);
}

.material-workbench [tabindex]:focus-visible {
  outline: 2px solid #0b57d0;
  outline-offset: -2px;
}

/* 右侧图谱占位 */
.material-workbench .graph-placeholder {
  border: 1px dashed #dadce0;
  border-radius: 12px;
  background: #f8f9fa;
  color: #5f6368;
}

.material-workbench .graph-placeholder strong {
  font-family: var(--font-body);
  font-weight: 600;
  color: #3c4043;
}

/* 拖拽分隔条 */
.material-workbench .resize-handle::before {
  background: #dadce0;
}

.material-workbench .resize-handle:hover::before {
  background: #1a73e8;
}

@media (max-width: 1000px), (max-height: 570px) {
  .material-workbench {
    flex: none;
    grid-template-columns: minmax(0, 1fr) !important;
    grid-template-rows: auto;
    height: auto;
    overflow: visible;
    gap: 14px !important;
  }

  .material-workbench .resize-handle {
    display: none;
  }

  .material-workbench .list-card {
    height: 480px;
  }

  .material-workbench .list-box {
    flex: 1 1 0 !important;
  }

  .material-workbench .material-text-card,
  .material-workbench .material-graph-card {
    height: clamp(360px, 65dvh, 640px);
  }
}
</style>
