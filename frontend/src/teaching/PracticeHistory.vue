<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import client from '../api/client'
import { formatTime, modeLabels } from './shared'
import { practiceModes } from './reviewSources'
import { libraryContext } from './reportNavigation'
import PracticeMistakes from './PracticeMistakes.vue'

defineEmits(['browse'])
const route = useRoute(), router = useRouter()
const result = ref(null), busy = ref(false), error = ref(false)
const report = ref(null), list = ref(null)
const page = computed(() => Math.max(1, Math.min(2147483647, parseInt(route.query.historyPage, 10) || 1)))
const key = row => row.origin + '-' + row.id
let sequence = 0
function changePage(n) {
  router.replace({ query: { ...route.query, historyPage: n, attempt: undefined } })
}
async function load() {
  const request = ++sequence
  busy.value = true
  error.value = false
  try {
    const data = await client.get('/teaching/practice/history', { params: { page: page.value } })
    if (request !== sequence || route.query.tab !== 'history') return
    result.value = data
    if (page.value !== data.page) return changePage(data.page)
    await nextTick()
    const target = [...(list.value?.querySelectorAll('[data-attempt]') || [])]
      .find(el => el.dataset.attempt === route.query.attempt)
    if (target) {
      target.focus({ preventScroll: true })
      target.scrollIntoView({ block: 'center' })
    } else if (request > 1) list.value?.scrollIntoView({ block: 'start' })
  } catch {
    if (request === sequence) error.value = true
  } finally {
    if (request === sequence) busy.value = false
  }
}
watch(page, () => {
  if (route.path === '/learning/cases' && route.query.tab === 'history') load()
}, { immediate: true })
function open(row) {
  if (row.origin === 'MATERIAL') return report.value.open(row.id)
  router.push({ path: '/learn/report/' + row.id, query: {
    ...libraryContext(route.query), from: 'practiceHistory', historyPage: page.value, attempt: key(row)
  } })
}
</script>

<template>
  <section ref="list" class="teaching-card practice-history" v-loading="busy" aria-label="练习记录">
    <p v-if="error" role="alert" class="teaching-error">练习记录加载失败 <el-button link @click="load">重试</el-button></p>
    <template v-else-if="result?.total">
      <header>
        <strong aria-live="polite">共 {{ result.total }} 次练习</strong>
        <span>按提交时间从新到旧排列</span>
      </header>
      <ul>
        <li v-for="row in result.rows" :key="key(row)">
          <div>
            <strong>{{ row.title }}</strong>
            <span>{{ row.taskId ? '旧版实训' : '自主练习' }} · {{ practiceModes[row.mode] || modeLabels[row.mode] || row.mode }} · V{{ row.version }}</span>
          </div>
          <time>{{ formatTime(row.submittedAt) }}</time>
          <b>{{ row.totalScore }} 分</b>
          <button type="button" class="mf-ghost-btn" :data-attempt="key(row)"
            :aria-label="'查看' + row.title + '第' + row.version + '版报告'" @click="open(row)">查看报告</button>
        </li>
      </ul>
      <el-pagination v-if="result.total > result.pageSize" background class="teaching-pager"
        :current-page="result.page" :page-size="result.pageSize" :total="result.total" :pager-count="5"
        layout="prev, pager, next" @current-change="changePage" />
    </template>
    <div v-else-if="!busy" class="teaching-empty">
      暂无练习记录。提交自主练习后，可以在这里查看每次的批改报告。
      <el-button type="primary" link @click="$emit('browse')">浏览案例</el-button>
    </div>
    <RouterLink v-if="result && !error" class="legacy-link" to="/learn/history">查看旧版实训汇总 →</RouterLink>
  </section>
  <PracticeMistakes ref="report" />
</template>

<style scoped>
.practice-history { container-type: inline-size; min-height: 130px; scroll-margin-top: 90px; }
.legacy-link { display: inline-block; margin-top: 12px; color: #1558bd; font-size: 14px; }
header { display: flex; align-items: baseline; flex-wrap: wrap; gap: 6px 16px; }
span, time { color: #526378; font-size: 14px; }
ul { padding: 0; margin: 16px 0; list-style: none; }
li { display: grid; grid-template-columns: minmax(0, 1fr) auto 80px auto; align-items: center; gap: 20px; padding: 18px 0; border-top: 1px solid #e1e6eb; }
li strong { display: block; margin-bottom: 6px; overflow-wrap: anywhere; }
b { color: #164b97; text-align: center; }
button:focus-visible { outline: 2px solid #1558bd; outline-offset: 3px; }
@container (max-width: 680px) {
  li { grid-template-columns: 1fr auto; gap: 10px; }
  li div { grid-column: 1 / -1; }
  b { grid-column: 2; grid-row: 2; }
  button { grid-column: 1 / -1; }
  .teaching-pager { overflow-x: auto; justify-content: flex-start; }
}
</style>
