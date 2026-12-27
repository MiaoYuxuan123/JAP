<script setup>
import PanelActions from './PanelActions.vue'
import { ArrowRightLeft, Check, ChevronDown, Plus, Search, X } from 'lucide-vue-next'
import { relationTone, tagTone } from '../../teaching/shared'
import { annotationStyle } from '../../utils/annotationColors'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { formatRelationExpression, relationMemberIds, relationTypeText } from '../../utils/reviewHelpers'
import { dependents } from '../../utils/annotationEdits'

const props = defineProps({
  propositions: Array,
  relations: Array,
  types: Array,
  legend: { type: Array, default: () => [] },
  expanded: Boolean
})
const emit = defineEmits(['save'])

const type = ref('')
const members = ref(['', ''])
const editing = ref('')
const openIndex = ref(-1)
const searchQuery = ref('')
const triggerRefs = ref([])
const popoverRef = ref(null)
const searchInputRef = ref(null)
const popoverStyle = ref({})

const multi = computed(() => ['I', 'J'].includes(type.value))
const complete = computed(() => type.value && members.value.every(Boolean))
const roles = computed(() => ({
  S: ['支持依据', '支持对象'],
  A: ['反驳依据', '反驳对象'],
  M: ['起点', '终点']
})[type.value] || [])

function setType(code) {
  type.value = code
  if (!multi.value) members.value.splice(2)
  closePicker()
}

const propOptions = computed(() =>
  (props.propositions || []).map(p => ({
    id: p.propId,
    kind: 'prop',
    tag: p.tag || '',
    label: p.text || '',
    tone: tagTone(p.tag),
    style: annotationStyle(p.tag, props.legend)
  }))
)

const relOptions = computed(() => {
  const omitted = dependents(props.relations || [], editing.value)
  return (props.relations || [])
    .filter(r => !omitted.has(r.relId))
    .map(r => ({
      id: r.relId,
      kind: 'rel',
      tag: r.type ? relationTypeText(r.type, props.types) : '',
      label: formatRelationExpression(r, props.relations, props.propositions),
      tone: relationTone(r.type),
      style: undefined
    }))
})

const optionMap = computed(() => {
  const map = new Map()
  for (const item of propOptions.value) map.set(item.id, item)
  for (const item of relOptions.value) map.set(item.id, item)
  return map
})

const filteredPropOptions = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return propOptions.value
  return propOptions.value.filter(o =>
    `${o.id} ${o.tag} ${o.label}`.toLowerCase().includes(q)
  )
})

const filteredRelOptions = computed(() => {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return relOptions.value
  return relOptions.value.filter(o =>
    `${o.id} ${o.tag} ${o.label}`.toLowerCase().includes(q)
  )
})

const hasFilteredOptions = computed(() => filteredPropOptions.value.length > 0 || filteredRelOptions.value.length > 0)

const formula = computed(() =>
  formatRelationExpression(
    { type: type.value, members: members.value.map(id => id || '?') },
    props.relations,
    props.propositions
  )
)

function optionFor(id) {
  return id ? optionMap.value.get(id) || null : null
}

function isUsedElsewhere(id, slotIndex) {
  return members.value.some((m, idx) => idx !== slotIndex && m === id)
}

function setTriggerRef(el, index) {
  if (el) triggerRefs.value[index] = el
}

function updatePopoverPosition() {
  const idx = openIndex.value
  const trigger = triggerRefs.value[idx]
  if (idx < 0 || !trigger) return
  const rect = trigger.getBoundingClientRect()
  const width = Math.max(rect.width, 280)
  const clampedWidth = Math.min(width, window.innerWidth - 16)
  const left = Math.max(8, Math.min(rect.left, window.innerWidth - clampedWidth - 8))
  const spaceBelow = window.innerHeight - rect.bottom - 12
  const spaceAbove = rect.top - 12
  const openUp = spaceBelow < 250 && spaceAbove > spaceBelow
  const maxHeight = Math.max(160, Math.min(300, (openUp ? spaceAbove : spaceBelow) - 6))
  popoverStyle.value = openUp
    ? { left: `${left}px`, bottom: `${window.innerHeight - rect.top + 6}px`, width: `${clampedWidth}px`, '--picker-max-h': `${maxHeight}px` }
    : { left: `${left}px`, top: `${rect.bottom + 6}px`, width: `${clampedWidth}px`, '--picker-max-h': `${maxHeight}px` }
}

async function togglePicker(index) {
  if (openIndex.value === index) {
    closePicker()
    return
  }
  openIndex.value = index
  searchQuery.value = ''
  await nextTick()
  updatePopoverPosition()
  searchInputRef.value?.focus?.()
}

function closePicker() {
  openIndex.value = -1
  searchQuery.value = ''
}

function pickMember(id) {
  const idx = openIndex.value
  if (idx < 0 || isUsedElsewhere(id, idx)) return
  members.value[idx] = id
  closePicker()
}

function clearMember(index) {
  members.value[index] = ''
  if (openIndex.value === index) closePicker()
}

function handleOutsidePointer(event) {
  if (openIndex.value < 0) return
  const trigger = triggerRefs.value[openIndex.value]
  if (trigger?.contains(event.target) || popoverRef.value?.contains(event.target)) return
  closePicker()
}

function handleKeydown(event) {
  if (event.key === 'Escape' && openIndex.value >= 0) closePicker()
}

function edit(r) {
  editing.value = r?.relId || ''
  type.value = r?.type || props.types?.[0]?.code || ''
  members.value = r ? [...relationMemberIds(r)] : ['', '']
  closePicker()
}

watch(() => props.types, () => edit(), { immediate: true })
onMounted(() => {
  document.addEventListener('pointerdown', handleOutsidePointer)
  document.addEventListener('keydown', handleKeydown)
  window.addEventListener('resize', updatePopoverPosition)
  window.addEventListener('scroll', updatePopoverPosition, true)
})
onUnmounted(() => {
  document.removeEventListener('pointerdown', handleOutsidePointer)
  document.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('resize', updatePopoverPosition)
  window.removeEventListener('scroll', updatePopoverPosition, true)
})

defineExpose({ edit })
</script>

<template>
  <form
    class="builder"
    :class="{ expanded }"
    @submit.prevent="complete && $emit('save', { kind: 'relation', id: editing, type, members })"
  >
    <header class="builder-heading">
      <strong>{{ editing ? '修改关系 · ' + editing : '添加关系' }}</strong>
      <PanelActions panel="builder" />
    </header>

    <div class="builder-main">
      <div class="type-row" role="group" aria-label="关系类型">
        <button
          v-for="t in types"
          :key="t.code"
          type="button"
          class="type-choice"
          :class="relationTone(t.code)"
          :aria-pressed="type === t.code"
          :aria-label="t.name"
          :title="t.name + ' (' + t.code + ')'"
          @click="setType(t.code)"
        >
          <b>{{ t.code }}</b>{{ t.name?.replace(/关系$/, '') || t.code }}
        </button>
      </div>

      <div class="member-grid">
        <div v-for="(id, i) in members" :key="i" class="member-field">
          <div class="member-field-head">
            <span class="member-title"><b>{{ i + 1 }}</b>{{ roles[i] || '成员 ' + (i + 1) }}</span>
            <button
              v-if="multi && members.length > 2"
              type="button"
              class="remove-member"
              :aria-label="'移除成员' + (i + 1)"
              @click="members.splice(i, 1); closePicker()"
            >
              移除
            </button>
          </div>

          <div
            :ref="el => setTriggerRef(el, i)"
            class="member-trigger-wrap"
            :class="{ open: openIndex === i, filled: Boolean(id) }"
          >
            <button
              type="button"
              class="member-trigger"
              :aria-expanded="openIndex === i"
              aria-haspopup="listbox"
              :aria-label="'成员' + (i + 1)"
              :title="optionFor(id)?.label || '选择要素或关系'"
              @click="togglePicker(i)"
            >
              <template v-if="optionFor(id)">
                <span
                  class="mp-id-pill"
                  :class="optionFor(id).tone"
                  :style="optionFor(id).style"
                >{{ optionFor(id).id }}</span>
                <span class="mp-text">{{ optionFor(id).label }}</span>
              </template>
              <span v-else class="mp-placeholder">选择要素或关系</span>
              <ChevronDown :size="15" class="mp-caret" />
            </button>
            <button
              v-if="id"
              type="button"
              class="mp-clear-btn"
              :aria-label="'清空成员' + (i + 1)"
              @click.stop="clearMember(i)"
            >
              <X :size="13" />
            </button>
          </div>
        </div>
      </div>

      <footer>
        <code aria-live="polite" :title="formula">{{ formula }}</code>
        <button v-if="multi" type="button" aria-label="增加成员" @click="members.push('')">
          <Plus :size="15" />增加成员
        </button>
        <button v-else type="button" aria-label="交换方向" @click="members.reverse(); closePicker()">
          <ArrowRightLeft :size="14" />交换方向
        </button>
        <button type="button" @click="edit()">{{ editing ? '取消' : '清空' }}</button>
        <button class="confirm" :disabled="!complete">{{ editing ? '保存修改' : '确认添加' }}</button>
      </footer>
    </div>

    <Teleport to="body">
      <transition name="mp-pop">
        <div
          v-if="openIndex >= 0"
          ref="popoverRef"
          class="mp-popover"
          role="listbox"
          :aria-label="'选择成员' + (openIndex + 1)"
          :style="popoverStyle"
        >
          <div class="mp-search-head">
            <Search :size="14" class="mp-search-icon" />
            <input
              ref="searchInputRef"
              v-model="searchQuery"
              type="text"
              class="mp-search-input"
              placeholder="搜索编号、标签或内容…"
              aria-label="筛选要素或关系"
            />
            <button
              v-if="searchQuery"
              type="button"
              class="mp-search-clear"
              aria-label="清空搜索"
              @click="searchQuery = ''; searchInputRef?.focus()"
            >
              <X :size="12" />
            </button>
          </div>

          <div class="mp-scroll">
            <template v-if="filteredPropOptions.length">
              <div class="mp-group-label">要素 · {{ filteredPropOptions.length }}</div>
              <button
                v-for="o in filteredPropOptions"
                :key="o.id"
                type="button"
                role="option"
                class="mp-option"
                :class="{
                  selected: members[openIndex] === o.id,
                  disabled: isUsedElsewhere(o.id, openIndex)
                }"
                :disabled="isUsedElsewhere(o.id, openIndex)"
                :aria-selected="members[openIndex] === o.id"
                :title="o.id + ' ' + o.label"
                @click="pickMember(o.id)"
              >
                <span class="mp-id-pill" :class="o.tone" :style="o.style">{{ o.id }}</span>
                <span class="mp-opt-text">{{ o.label }}</span>
                <span v-if="o.tag" class="mp-opt-tag" :class="o.tone" :style="o.style">{{ o.tag }}</span>
                <span v-if="isUsedElsewhere(o.id, openIndex)" class="mp-used-badge">已选</span>
                <Check v-else-if="members[openIndex] === o.id" :size="14" class="mp-check-icon" />
              </button>
            </template>

            <template v-if="filteredRelOptions.length">
              <div class="mp-group-label" :class="{ spaced: filteredPropOptions.length > 0 }">
                已有关系 · {{ filteredRelOptions.length }}
              </div>
              <button
                v-for="o in filteredRelOptions"
                :key="o.id"
                type="button"
                role="option"
                class="mp-option"
                :class="{
                  selected: members[openIndex] === o.id,
                  disabled: isUsedElsewhere(o.id, openIndex)
                }"
                :disabled="isUsedElsewhere(o.id, openIndex)"
                :aria-selected="members[openIndex] === o.id"
                :title="o.id + ' ' + o.label"
                @click="pickMember(o.id)"
              >
                <span class="mp-id-pill" :class="o.tone">{{ o.id }}</span>
                <code class="mp-opt-code">{{ o.label }}</code>
                <span v-if="o.tag" class="mp-opt-tag" :class="o.tone">{{ o.tag }}</span>
                <span v-if="isUsedElsewhere(o.id, openIndex)" class="mp-used-badge">已选</span>
                <Check v-else-if="members[openIndex] === o.id" :size="14" class="mp-check-icon" />
              </button>
            </template>

            <div v-if="!hasFilteredOptions" class="mp-empty">
              {{ propOptions.length || relOptions.length ? '未找到匹配的要素或关系' : '请先在原文中标注要素' }}
            </div>
          </div>
        </div>
      </transition>
    </Teleport>
  </form>
</template>

<style scoped>
.builder {
  container-type: inline-size;
  flex: 0 1 auto;
  min-height: 0;
  max-height: 55%;
  overflow: auto;
  border-top: 1px solid #ccd7e6;
  color: #22344c;
  font-size: 14px;
  background: #ffffff;
}
.builder.expanded { flex: 1; max-height: none; border-top: 0; }
.builder-heading {
  display: flex;
  align-items: center;
  min-height: 42px;
  padding: 5px 12px;
  position: sticky;
  top: 0;
  z-index: 2;
  background: #ffffff;
  border-bottom: 1px solid #edf1f6;
  font-size: 14px;
}
.builder-main {
  max-width: 1050px;
  margin: auto;
  padding: 12px 14px 14px;
  display: grid;
  gap: 12px;
}
.type-row, footer { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.builder-main > .type-row button,
.builder-main > footer button {
  display: inline-flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  min-height: 36px;
  padding: 0 12px;
  border: 1px solid #d5dee8;
  border-radius: 5px;
  font: 500 13.5px/1.2 var(--g-font, inherit);
  color: #304765;
  background: #ffffff;
  cursor: pointer;
  transition: background .14s ease, border-color .14s ease, color .14s ease;
}
.builder-main > .type-row button:hover:enabled,
.builder-main > footer button:hover:enabled {
  border-color: #9fc0ee;
  background: #f4f8ff;
  color: #1555aa;
}
.builder-main .type-choice { flex: 1 0 auto; padding: 0 10px; }
.type-choice b { font-size: 13px; color: var(--tone-fg, #235eab); }
.builder-main .type-choice[aria-pressed=true] {
  color: var(--tone-fg, #175ab3);
  border-color: currentColor;
  background: var(--tone-bg, #e9f2ff);
  font-weight: 600;
  box-shadow: inset 0 0 0 1px currentColor;
}

.member-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px 14px; }
.member-field { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
.member-field-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.member-title { display: flex; gap: 6px; align-items: center; font-size: 13px; font-weight: 600; color: #364962; }
.member-title b {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 19px;
  height: 19px;
  padding: 0 5px;
  color: #1555aa;
  background: #eef4fd;
  border-radius: 4px;
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}
.remove-member {
  padding: 2px 6px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #b3261e;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}
.remove-member:hover { background: #fce8e6; }

.member-trigger-wrap {
  position: relative;
  display: flex;
  align-items: center;
  min-height: 40px;
  border: 1px solid #d5dee8;
  border-radius: 5px;
  background: #ffffff;
  transition: border-color .15s ease, box-shadow .15s ease, background .15s ease;
}
.member-trigger-wrap:hover { border-color: #aac3e6; background: #fbfdff; }
.member-trigger-wrap.open {
  border-color: #1a73e8;
  background: #ffffff;
  box-shadow: 0 0 0 3px rgba(26, 115, 232, .12);
}
.member-trigger {
  flex: 1;
  min-width: 0;
  min-height: 38px;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 10px;
  border: 0;
  background: transparent;
  color: #1f2d3d;
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.member-trigger-wrap.filled .member-trigger { padding-right: 2px; }
.mp-placeholder { flex: 1; color: #7a8b9f; font-size: 13.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.mp-text { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13.5px; color: #1f2d3d; }
.mp-caret { flex: none; color: #66788e; transition: transform .16s ease; }
.member-trigger-wrap.open .mp-caret { transform: rotate(180deg); color: #1555aa; }
.mp-clear-btn {
  flex: none;
  width: 24px;
  height: 24px;
  margin-right: 6px;
  padding: 0;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #7a8b9f;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.mp-clear-btn:hover { background: #edf2f8; color: #24364e; }

.mp-id-pill {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 28px;
  height: 22px;
  padding: 0 6px;
  border-radius: 4px;
  background: var(--tone-bg, #eef4fd);
  color: var(--tone-fg, #1555aa);
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

code {
  margin-right: auto;
  padding: 4px 10px;
  border-radius: 5px;
  background: #f3f6fa;
  border: 1px solid #e3eaf2;
  overflow-wrap: anywhere;
  font-size: 13.5px;
  font-weight: 600;
  color: #1555aa;
}
.builder-main > footer .confirm {
  border-color: #1a73e8;
  color: #ffffff;
  background: #1a73e8;
  font-weight: 600;
}
.builder-main > footer .confirm:hover:enabled {
  background: #1555aa;
  border-color: #1555aa;
  color: #ffffff;
}
.builder-main > footer button:disabled { opacity: .48; cursor: not-allowed; }

@container (max-width: 480px) {
  .builder-main { gap: 10px; padding: 8px 10px 10px; }
  .member-grid { gap: 8px; }
  code { width: 100%; }
}
@container (max-width: 360px) { .member-grid { grid-template-columns: minmax(0, 1fr); } }
</style>

<style>
.mp-pop-enter-active, .mp-pop-leave-active { transition: opacity .13s ease, transform .13s ease; }
.mp-pop-enter-from, .mp-pop-leave-to { opacity: 0; transform: translateY(-4px); }

.mp-popover {
  position: fixed;
  z-index: 2200;
  display: flex;
  flex-direction: column;
  background: #ffffff;
  border: 1px solid #d5dee8;
  border-radius: 6px;
  box-shadow: 0 12px 30px rgba(15, 23, 42, .14), 0 2px 6px rgba(15, 23, 42, .06);
  overflow: hidden;
  color: #1f2d3d;
  font-family: var(--g-font, inherit);
}
.mp-search-head {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 8px 10px;
  border-bottom: 1px solid #edf1f6;
  background: #f8fafd;
}
.mp-search-icon { flex: none; color: #7a8b9f; }
.mp-search-input {
  flex: 1;
  min-width: 0;
  height: 26px;
  border: 0;
  outline: none;
  background: transparent;
  font-size: 13px;
  color: #1f2d3d;
}
.mp-search-input::placeholder { color: #8c9bae; }
.mp-search-clear {
  flex: none;
  width: 20px;
  height: 20px;
  padding: 0;
  border: 0;
  border-radius: 4px;
  background: #e9eef5;
  color: #53657b;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.mp-search-clear:hover { background: #dce4ef; color: #1f2d3d; }

.mp-scroll {
  max-height: var(--picker-max-h, 260px);
  overflow-y: auto;
  padding: 6px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.mp-group-label {
  padding: 4px 8px 3px;
  font-size: 11.5px;
  font-weight: 600;
  color: #66788e;
  letter-spacing: .03em;
}
.mp-group-label.spaced {
  margin-top: 6px;
  padding-top: 8px;
  border-top: 1px solid #edf1f6;
}
.mp-option {
  width: 100%;
  min-height: 36px;
  padding: 6px 8px;
  border: 1px solid transparent;
  border-radius: 5px;
  background: transparent;
  color: #1f2d3d;
  font: inherit;
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
  cursor: pointer;
  transition: background .12s ease, border-color .12s ease;
}
.mp-option:hover:not(:disabled) { background: #f3f7fe; border-color: #dce8fb; }
.mp-option.selected { background: #eef4fd; border-color: #b7d2f8; font-weight: 600; }
.mp-option.disabled { opacity: .48; cursor: not-allowed; }
.mp-opt-text {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #24364e;
}
.mp-opt-code {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, 'Cascadia Mono', Consolas, monospace;
  font-size: 12.5px;
  color: #1555aa;
}
.mp-opt-tag {
  flex: none;
  padding: 2px 6px;
  border-radius: 4px;
  background: var(--tone-bg, #f1f5fa);
  color: var(--tone-fg, #52657c);
  font-size: 11.5px;
  font-weight: 600;
}
.mp-used-badge {
  flex: none;
  padding: 1px 6px;
  border-radius: 4px;
  background: #edf1f6;
  color: #6b7d93;
  font-size: 11px;
  font-weight: 500;
}
.mp-check-icon { flex: none; color: #1a73e8; }
.mp-empty { padding: 20px 10px; text-align: center; color: #7a8b9f; font-size: 13px; }
</style>
