<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import client from '../api/client'
import { formatTime, modeLabels } from './shared'
import { practiceModes } from './reviewSources'
import { libraryContext } from './reportNavigation'

defineEmits(['browse'])
const route = useRoute(), router = useRouter()
const result = ref(null), busy = ref(false), error = ref(false)
const list = ref(null)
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
  const basePath = row.origin === 'MATERIAL' ? '/learning/practice-reports/' : '/learn/report/'
  router.push({ path: basePath + row.id, query: {
    ...libraryContext(route.query), from: 'practiceHistory', historyPage: page.value, attempt: key(row)
  } })
}
</script>

<template>
  <section ref="list" class="practice-history" v-loading="busy" aria-label="练习记录">
    <p v-if="error" role="alert" class="teaching-error">练习记录加载失败 <el-button link @click="load">重试</el-button></p>
    <ol v-else-if="result?.total" class="case-list history-list" :start="(result.page - 1) * result.pageSize + 1">
      <li v-for="(row, index) in result.rows" :key="key(row)" class="case-list-row history-row">
        <span class="history-index" aria-hidden="true">{{ String((result.page - 1) * result.pageSize + index + 1).padStart(2, '0') }}</span>
        <time>{{ formatTime(row.submittedAt) }}</time>
        <div class="history-copy">
          <strong :title="row.title">{{ row.title }}</strong>
          <span>{{ row.taskId ? '旧版实训' : '自主练习' }} · {{ practiceModes[row.mode] || modeLabels[row.mode] || row.mode }} · V{{ row.version }}</span>
        </div>
        <b class="history-score">{{ row.totalScore }} 分</b>
        <button type="button" class="case-list-action is-result" :data-attempt="key(row)"
          :aria-label="'查看' + row.title + '第' + row.version + '版报告'" @click="open(row)">查看报告</button>
      </li>
    </ol>
    <div v-else-if="!busy" class="teaching-empty">
      暂无练习记录。
      <el-button type="primary" link @click="$emit('browse')">浏览案例</el-button>
    </div>
  </section>
  <el-pagination v-if="!error && result?.total" background class="teaching-pager page-pagination"
    :current-page="result.page" :page-size="result.pageSize" :total="result.total" :pager-count="5"
    layout="prev, pager, next, jumper" @update:current-page="changePage" />
</template>

<style scoped>
.practice-history { min-height: 130px; scroll-margin-top: 90px; }
.history-list { margin: 0; padding: 0; list-style: none; }
.history-row { grid-template-columns: 3ch minmax(0, 16%) minmax(0, 1fr) 72px auto; }
.history-index { text-align: right; font-variant-numeric: tabular-nums; }
.history-copy { display: flex; align-items: center; gap: 8px; min-width: 0; }
.history-copy > *, time { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.history-copy strong { flex-shrink: 0; max-width: 100%; font-size: 15px; font-weight: 600; color: #202124; }
.history-score { text-align: center; white-space: nowrap; color: #164b97; }
@container (max-width: 760px) {
  .history-row { grid-template-columns: 3ch minmax(0, 1fr) auto auto; gap: 4px 8px; padding: 6px 8px; }
  .history-index, .case-list-action { grid-row: 1 / 3; }
  .history-copy { grid-column: 2 / 4; grid-row: 1; }
  time { grid-column: 2; grid-row: 2; }
  .history-score { grid-column: 3; grid-row: 2; }
  .case-list-action { grid-column: 4; }
}
</style>
