<script setup>
import { computed } from 'vue'
import { Ellipsis } from 'lucide-vue-next'
import { tagTone } from './shared'

const props = defineProps({
  material: { type: Object, required: true },
  index: { type: Number, required: true },
  teacher: Boolean,
  density: { type: String, default: 'compact' }
})
defineEmits(['open', 'practice', 'remove'])

const shortNames = new Map(Object.entries({
  民事案件: '民事', 民事纠纷: '民事', 买卖合同纠纷: '买卖', 劳务合同纠纷: '劳务',
  房屋租赁合同纠纷: '房屋租赁', 租赁合同纠纷: '租赁', 民间借贷纠纷: '民间借贷'
}))
const tags = computed(() => [...new Set(props.material.tags || [])])
const snippet = computed(() => {
  const text = props.material.snippet?.replace(/\s+/g, ' ').trim() || ''
  const title = props.material.title?.replace(/\s+/g, ' ').trim()
  return title && text.startsWith(title) ? text.slice(title.length).trimStart() : text
})
</script>

<template>
  <article class="case-row" :class="{ standard: density === 'standard' }" @click="$emit('open', material)">
    <span class="case-index">{{ String(index).padStart(2, '0') }}</span>
    <span class="case-number" :title="material.caseNo">{{ material.caseNo || '—' }}</span>
    <div class="case-copy">
      <button type="button" :title="material.title" @click.stop="$emit('open', material)">{{ material.title }}</button>
      <span>{{ snippet }}</span>
    </div>
    <div class="case-tags">
      <el-popover v-if="tags.length" :trigger="['hover', 'focus', 'click']" placement="top" :width="240" :content="tags.join('、')">
        <template #reference>
          <button type="button" :aria-label="tags.join('、')" @click.stop>
            <span v-for="t in tags.slice(0, 2)" :key="t" class="case-tag tonal-tag" :class="tagTone(t)">{{ shortNames.get(t) || t }}</span>
            <span v-if="tags.length > 2">+{{ tags.length - 2 }}</span>
          </button>
        </template>
      </el-popover>
    </div>
    <div class="case-actions">
      <span v-if="!material.hasStandard">待标答案</span>
      <button v-if="!teacher && material.hasStandard" type="button" @click.stop="$emit('practice', material)">自选练习</button>
      <template v-if="teacher && material.canEdit">
        <button type="button" @click.stop="$emit('open', material)">维护</button>
        <el-dropdown trigger="click" @command="$emit('remove', material)">
          <button type="button" aria-label="更多操作" @click.stop><Ellipsis :size="17" /></button>
          <template #dropdown>
            <el-dropdown-menu><el-dropdown-item command="remove" style="color:#b3261e">删除</el-dropdown-item></el-dropdown-menu>
          </template>
        </el-dropdown>
      </template>
      <span v-else-if="teacher && material.hasStandard">查看</span>
    </div>
  </article>
</template>

<style scoped>
.case-row {
  display:grid;
  grid-template-columns: 3ch minmax(90px, 16%) minmax(0,1fr) minmax(120px,19%) auto;
  align-items:center;
  gap:12px;
  padding:0 16px;
  height:52px;
  font-size:13px;
  cursor:pointer;
  color:#58616e;
}
.case-row.standard { height:66px }
.case-row + .case-row { border-top:1px solid #e6e9ee }
.case-row:is(:hover,:focus-within) { background:#f3f7ff }
.case-index { font-variant-numeric:tabular-nums; text-align:right }
button { padding:0; font:inherit; color:inherit; background:transparent; border:0; cursor:pointer; min-height:32px }
.case-copy, .case-tags button, .case-actions { display:flex; align-items:center; min-width:0; gap:6px }
.case-number,.case-copy > *, .case-tag { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
.case-copy button { text-align:left; font-size:15px; font-weight:600; color:#202124; flex-shrink:0; max-width:100% }
.case-tags button { max-width:100%; gap:4px }
.case-tag { display:block; max-width:6em; line-height:22px; padding:0 6px }
.case-actions { justify-content:flex-end; min-width:72px; white-space:nowrap }
.case-actions button { color:#185abc; padding:0 4px }
.case-actions button:hover { text-decoration:underline }
@container (max-width:760px) {
  .case-row { grid-template-columns:3ch minmax(0,1fr) auto; grid-template-rows:1fr 1fr; gap:0 8px; padding:4px 8px; height:78px }
  .case-row.standard { height:94px }
  .case-index { grid-row:1 / 3 }
  .case-copy { grid-column:2 / 4; grid-row:1 }
  .case-number { grid-column:2; grid-row:2; max-width:42% }
  .case-tags { grid-column:2; grid-row:2; margin-left:45% }
  .case-actions { grid-column:3; grid-row:2; gap:2px }
}
@container (max-width:460px) {
  .case-row { gap:0 4px; font-size:12px; grid-template-columns:2.5ch minmax(0,1fr) auto }
  .case-tags { margin-left:36% }
  .case-number { max-width:34% }
  .case-tag { padding:0 3px }
}
</style>
