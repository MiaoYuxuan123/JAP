<script setup>
import { computed } from 'vue'
import { Ellipsis } from 'lucide-vue-next'
import { tagTone } from './shared'

const props = defineProps({
  material: { type: Object, required: true },
  index: { type: Number, required: true },
  teacher: Boolean
})
defineEmits(['open', 'practice', 'remove'])

const shortNames = new Map(Object.entries({
  民事案件: '民事', 民事纠纷: '民事', 买卖合同纠纷: '买卖', 劳务合同纠纷: '劳务', 劳动争议: '劳动',
  房屋租赁合同纠纷: '租赁', 租赁合同纠纷: '租赁', 民间借贷纠纷: '借贷',
  新就业形态典型案例: '就业', 担保与金融: '担保', 担保与金融纠纷: '担保',
  最高人民法院再审典型案例: '再审', 技术合作合同纠纷: '技术', 医疗与预付式服务合同纠纷: '医疗',
  矿业权压覆补偿典型案例: '矿业', 预付式消费典型判决: '消费', 最高法指导案例: '指导'
}))
const shortTag = tag => shortNames.get(tag) || Array.from(String(tag)).slice(0, 2).join('')
const tags = computed(() => [...new Set(props.material.tags || [])])
const snippet = computed(() => {
  const text = props.material.snippet?.replace(/\s+/g, ' ').trim() || ''
  const title = props.material.title?.replace(/\s+/g, ' ').trim()
  return title && text.startsWith(title) ? text.slice(title.length).trimStart() : text
})
</script>

<template>
  <article class="case-row" @click="$emit('open', material)">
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
            <span v-for="t in tags.slice(0, 2)" :key="t" class="case-tag tonal-tag" :class="tagTone(t)" :title="t">{{ shortTag(t) }}</span>
            <span v-if="tags.length > 2">+{{ tags.length - 2 }}</span>
          </button>
        </template>
      </el-popover>
    </div>
    <div class="case-actions">
      <span v-if="!material.hasStandard">待标答案</span>
      <button v-if="!teacher && material.hasStandard" type="button" @click.stop="$emit('practice', material)">自选练习</button>
      <button v-if="!teacher" type="button" @click.stop="$emit('open', material)">查看案例</button>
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
  min-height:56px;
  font-size:13px;
  cursor:pointer;
  color:#58616e;
}
.case-row + .case-row { border-top:1px solid #e6e9ee }
.case-row:is(:hover,:focus-within) { background:#f3f7ff }
.case-index { font-variant-numeric:tabular-nums; text-align:right }
button { padding:0; font:inherit; color:inherit; background:transparent; border:0; cursor:pointer; min-height:32px }
.case-copy, .case-tags button, .case-actions { display:flex; align-items:center; min-width:0; gap:6px }
.case-number,.case-copy > *, .case-tag { min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
.case-copy button { text-align:left; font-size:15px; font-weight:600; color:#202124; flex-shrink:0; max-width:100% }
.case-tags button { max-width:100%; gap:4px }
.case-tag { display:inline-flex;box-sizing:border-box;align-items:center;justify-content:center;width:3em;min-width:3em;height:26px;line-height:1;padding:0 4px;text-align:center }
.case-actions { justify-content:flex-end; min-width:150px; white-space:nowrap;gap:8px }
.case-actions button { min-height:34px;padding:0 12px;border:1px solid #c9d7e8;border-radius:var(--g-radius-control);color:#185abc;background:#fff;font-size:12.5px;font-weight:600;transition:background .15s ease,border-color .15s ease }
.case-actions button:hover { background:#eef5ff;border-color:#9bb9e2 }
@container (max-width:760px) {
  .case-row { grid-template-columns:3ch minmax(0,1fr) auto; grid-template-rows:1fr 1fr; gap:0 8px; padding:4px 8px; height:78px }
  .case-index { grid-row:1 / 3 }
  .case-copy { grid-column:2 / 4; grid-row:1 }
  .case-number { grid-column:2; grid-row:2; max-width:42% }
  .case-tags { grid-column:2; grid-row:2; margin-left:45% }
  .case-actions { grid-column:3; grid-row:1 / 3; flex-direction:column;align-items:stretch;gap:3px;min-width:92px }
}
@container (max-width:460px) {
  .case-row { gap:0 4px; font-size:12px; grid-template-columns:2.5ch minmax(0,1fr) auto }
  .case-tags { margin-left:36% }
  .case-number { max-width:34% }
  .case-tag { width:3em;min-width:3em;padding:0 3px }
}
</style>
