<script setup>
import PracticeHistory from './PracticeHistory.vue'
import CaseListRow from './CaseListRow.vue'
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { isTeacher, useRequest } from './shared'

const route = useRoute(), router = useRouter(), teacher = isTeacher()
const { busy, error, run } = useRequest()
const base = teacher ? '/teaching/materials' : '/learning/cases'
const historyTab = computed(() => !teacher && route.query.tab === 'history')
const query = ref(''), tag = ref(''), results = ref([]), materials = ref([])
const standard = ref(false), loading = ref(false)
const pageSize = 12
const page = computed(() => Math.max(1, parseInt(route.query.page, 10) || 1))
const start = computed(() => (page.value - 1) * pageSize)
const paged = computed(() => results.value.slice(start.value, start.value + pageSize))
const tags = computed(() => [...new Set(materials.value.flatMap(m => m.tags || []))])

function listQuery() {
  const { q, tag, page, density, y } = route.query
  return { q, tag, page, density, y }
}
function detail(id) {
  return { path: base + '/' + id, query: { ...listQuery(), y: window.scrollY || undefined } }
}
function practice(m) {
  router.push({ path: m.seedCode ? '/learn/workbench/' + m.seedCode : '/learn/material/' + m.id, query: { mode: 'ELEMENT_QUIZ' } })
}
function switchTab(history) {
  router.push({ path: base, query: { ...listQuery(), tab: history ? 'history' : undefined } })
}
function search() {
  const params = { q: query.value || undefined, tag: tag.value || undefined, density: route.query.density }
  if (router.resolve({ path: base, query: params }).fullPath === route.fullPath) load()
  else router.push({ path: base, query: params })
}
function changePage(n) {
  router.replace({ path: base, query: { ...listQuery(), page: n, y: undefined } })
}

let sequence = 0
async function load() {
  const seq = ++sequence
  if (historyTab.value || route.path !== base) return
  query.value = String(route.query.q || '')
  tag.value = String(route.query.tag || '')
  standard.value = route.query.density === 'standard'
  loading.value = true
  error.value = ''
  try {
    const legacy = route.query.view === 'graph'
    const params = { query: query.value, tag: tag.value }
    const [all, matches] = await Promise.all([
      client.get('/teaching/materials'),
      legacy ? [] : client.get('/teaching/search', { params })
    ])
    if (seq !== sequence) return
    if (legacy) {
      const focus = all.find(m => !m.archived && String(m.id) === route.query.focus)
      return router.replace({ path: focus ? base + '/' + focus.id : base, query: listQuery() })
    }
    materials.value = all
    results.value = matches
    const last = Math.max(1, Math.ceil(matches.length / pageSize))
    if (page.value > last) return changePage(last)
    await nextTick()
    if (seq === sequence && document.scrollingElement) document.scrollingElement.scrollTop = Number(route.query.y) || window.history.state?.scroll?.top || 0
  } catch (e) {
    if (seq === sequence) error.value = e.response?.data?.message || e.message || '搜索失败，请重试'
  } finally {
    if (seq === sequence) loading.value = false
  }
}

async function removeMaterial(m) {
  if (!teacher || !m.canEdit) return
  try { await ElMessageBox.confirm('删除「' + m.title + '」后不可恢复。已被班级任务使用的案例不能删除。', '删除案例', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }) } catch { return }
  await run(async () => {
    await client.delete('/teaching/materials/' + m.id)
    ElMessage.success('案例已删除')
    await load()
  })
}

watch(() => route.fullPath, (_, __, cleanup) => {
  cleanup(() => { sequence++ })
  load()
}, { immediate: true })
</script>

<template>
  <div class="teaching-page" v-loading="busy || loading">
    <header class="teaching-heading">
      <h1>案例库</h1>
      <div class="teaching-actions">
        <div class="mf-lock-pills" role="tablist" aria-label="案例库功能视图">
          <button type="button" role="tab" class="mf-lock-pill" :class="{ active: !historyTab }" :aria-selected="!historyTab" @click="switchTab(false)">
            案例列表 <span v-if="!historyTab && results.length" class="mf-lock-count">{{ results.length }}</span>
          </button>
          <button v-if="!teacher" type="button" role="tab" class="mf-lock-pill" :class="{ active: historyTab }" :aria-selected="historyTab" @click="switchTab(true)">练习记录</button>
        </div>
        <RouterLink v-if="teacher" :to="detail('new')"><el-button type="primary">新建案例</el-button></RouterLink>
      </div>
    </header>
    <PracticeHistory v-if="historyTab" @browse="switchTab(false)" />
    <template v-else>
      <form class="teaching-actions" @submit.prevent="search">
        <el-input v-model="query" clearable placeholder="案号、标题、正文关键词" aria-label="搜索案例" style="flex:1 1 220px;max-width:420px" />
        <el-select v-model="tag" clearable placeholder="文书标签" style="width:160px">
          <el-option v-for="t in tags" :key="t" :label="t" :value="t" />
        </el-select>
        <el-button type="primary" native-type="submit">搜索</el-button>
        <el-button :aria-pressed="standard" @click="router.replace({ query: { ...listQuery(), density: standard ? undefined : 'standard', y: window.scrollY || undefined } })">{{ standard ? '紧凑行距' : '标准行距' }}</el-button>
      </form>
      <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
      <section v-if="paged.length" class="case-list" aria-label="案例列表">
        <CaseListRow v-for="(m, i) in paged" :key="m.id" :material="m" :index="start + i + 1" :teacher="teacher"
          :density="standard ? 'standard' : 'compact'" @open="router.push(detail($event.id))" @practice="practice" @remove="removeMaterial" />
      </section>
      <p v-else-if="!loading && !error" class="teaching-card teaching-empty">未找到匹配案例，请调整关键词或标签。</p>
      <el-pagination v-if="results.length" :current-page="page" @update:current-page="changePage" :page-size="pageSize" :total="results.length" :pager-count="5" layout="prev, pager, next, jumper" background class="teaching-pager" />
      <section v-if="teacher && materials.some(m => m.archived)" class="teaching-card">
        <h2>已归档素材</h2>
        <div v-for="m in materials.filter(m => m.archived)" :key="m.id" class="teaching-row">
          <span>{{ m.title }}</span>
          <RouterLink v-if="m.canEdit" :to="detail(m.id)">查看 / 恢复</RouterLink>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.teaching-page h1 { margin:0 }
.case-list { container-type:inline-size; border:1px solid #dde3ea; border-radius:12px; background:white; overflow:hidden }
.teaching-pager { flex-wrap:wrap; row-gap:8px }
</style>
