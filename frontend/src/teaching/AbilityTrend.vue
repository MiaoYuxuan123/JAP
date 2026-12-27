<script setup>
import { computed, ref } from 'vue'
import { modeLabels, formatTime } from './shared'
import { practiceModes } from './reviewSources'
defineEmits(['open'])
const props = defineProps({ rows: { type: Array, required: true }, initialAttempt: String })
const group = ref('')
const metric = ref('totalScore')
const initial = computed(() => props.rows.find(row => row.origin + '-' + row.id === props.initialAttempt))
const selected = ref(0)
const groups = computed(() => {
  const list = new Map()
  for (const row of props.rows) {
    const key = row.origin + ':' + row.mode
    if (!list.has(key)) list.set(key, {
      key, label: ({ TEACHING: '教学任务', MATERIAL: '自建案例', TRAINING: '内置案例' })[row.origin]
        + ' · ' + (modeLabels[row.mode] || practiceModes[row.mode] || row.mode), rows: []
    })
    list.get(key).rows.push(row)
  }
  return [...list.values()]
})
const current = computed(() => groups.value.find(g => g.key === group.value) ||
  groups.value.find(g => g.rows.slice(0, 10).includes(initial.value)) ||
  groups.value.find(g => g.rows.length > 1) || groups.value[0])
const points = computed(() => current.value?.rows.slice(0, 10).reverse() || [])
const focus = computed(() => points.value.find(r => r.id === selected.value) ||
  points.value.find(r => !group.value && r === initial.value) || points.value.at(-1))
const change = computed(() => points.value.at(-1)[metric.value] - points.value.at(-2)[metric.value])
</script>

<template>
  <section class="mf-card trend">
    <div class="mf-section-header">
      <h3>能力变化趋势</h3>
      <select v-if="current" aria-label="对比练习来源和模式" :value="current.key"
        @change="group = $event.target.value; selected = 0; metric = 'totalScore'">
        <option v-for="g in groups" :key="g.key" :value="g.key">{{ g.label }}</option>
      </select>
    </div>
    <p v-if="!focus">首次提交作答后可查看成绩变化。</p>
    <template v-else>
      <div v-if="focus.mode === 'FULL_GRAPH'" class="metrics">
        <button v-for="(label, key) in {totalScore:'综合', labelScore:'要素辨析', relationScore:'关系判断'}"
          :key="key" type="button" :aria-pressed="metric === key" @click="metric = key">{{ label }}</button>
      </div>
      <p>最近 {{ points.length }} 次同来源、同模式作答 · 最新 {{ points.at(-1)[metric] }} 分
        <strong v-if="points.length > 1">{{ change === 0 ? '与上次持平' : '较上次' + (change > 0 ? '提高' : '降低') + Math.abs(change) + ' 分' }}</strong>
        <span v-else>再完成一次同类练习即可对比</span>
      </p>
      <div class="plot" aria-label="按提交时间从早到晚排列，选择分数查看对应记录">
        <button v-for="(row, i) in points" :key="row.id" type="button" :aria-pressed="focus === row"
          :aria-label="row.title + '，' + row[metric] + ' 分，' + formatTime(row.submittedAt)" @click="selected = row.id">
          <b>{{ row[metric] }}</b>
          <span :style="{ height: Math.max(2, row[metric]) + 'px' }"></span>
          <small>{{ i + 1 }}</small>
        </button>
      </div>
      <div class="selected-attempt">
        <p aria-live="polite">{{ formatTime(focus.submittedAt) }} · {{ focus.title }} · V{{ focus.version }} · {{ focus[metric] }} 分</p>
        <button type="button" class="mf-ghost-btn" @click="$emit('open', focus)">查看这次报告</button>
      </div>
    </template>
  </section>
</template>
<style scoped>
.trend { margin-top: 22px; color: #334761; }
h3 { margin: 0; }
select,.metrics button { padding: 8px 12px; border: 1px solid #cad5e5; background: white; color: #264566; border-radius: var(--g-radius-control); cursor: pointer; }
.metrics { display:flex; flex-wrap:wrap; gap:6px; margin-top: 12px; }
.metrics [aria-pressed=true] { background: #eaf1ff; color: #1149a5; }
strong { color: #1558bd; margin-left: 8px; }
.plot { display:flex; gap:6px; border-bottom:1px solid #dbe4f0; background: repeating-linear-gradient(to top, #eef3fa 0 1px, transparent 1px 50px); }
.plot button { display:flex; flex:1; flex-direction:column; align-items:center; justify-content:flex-end; gap:4px; border:none; cursor:pointer; background:transparent; min-width:0; padding:0; height:155px; color:#315481; }
.plot span { width:min(76%,52px); background:#99bced; border-radius:5px 5px 0 0; }
.plot button:is(:hover,[aria-pressed=true]) span { background:#1558bd; }
.trend p { font-size:14px; line-height:1.6; }
.selected-attempt { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 16px; margin-top: 14px; }
.selected-attempt p { flex: 1 1 260px; min-width: 0; overflow-wrap: anywhere; margin: 0; }
.trend select { max-width: 100%; }
.plot { overflow-x: auto; }
.plot button { min-width: 30px; }
.plot button:focus-visible { outline-offset: -2px; }
</style>
