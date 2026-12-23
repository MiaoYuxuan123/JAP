<script setup>
import PracticeHistory from './PracticeHistory.vue'
import SimilarCaseGraph from './SimilarCaseGraph.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { isTeacher, tagTone, useRequest } from './shared'

const route = useRoute(), teacher = isTeacher(), { busy, error, run } = useRequest()
const router = useRouter()
const activeTab = computed(() => {
  if (!teacher && route.query.tab === 'history') return 'history'
  if (route.query.view === 'graph') return 'graph'
  return 'list'
})
const query = ref(String(route.query.q || '')), tag = ref(''), results = ref([]), graph = ref({ nodes: [], edges: [] }), materials = ref([]), focusCaseId = ref(route.query.focus || null), page = ref(1)
const pageSize = 12
const paged = computed(() => results.value.slice((page.value - 1) * pageSize, page.value * pageSize))
const searchBusy = ref(false)
const graphBusy = ref(false)
let searchSeq = 0
let graphSeq = 0

const tags = computed(() => [...new Set(materials.value.flatMap(m => m.tags))])
const libraryBasePath = computed(() => (teacher ? '/teaching/materials' : '/learning/cases'))

function path(id) { return `${libraryBasePath.value}/${id}` }
function practiceRoute(m, mode = 'ELEMENT_QUIZ') {
  if (m.seedCode) return { path: `/learn/workbench/${m.seedCode}`, query: { mode } }
  return { path: `/learn/material/${m.id}`, query: { mode } }
}

function switchTab(next) {
  if (next === activeTab.value) return
  if (next === 'history') {
    router.push({ path: libraryBasePath.value, query: { tab: 'history' } })
  } else if (next === 'graph') {
    const nextFocus = (tag.value && results.value.length) ? results.value[0].id : focusCaseId.value
    const q = { view: 'graph' }
    if (nextFocus != null && nextFocus !== '') q.focus = String(nextFocus)
    router.push({ path: libraryBasePath.value, query: q })
  } else {
    router.push({ path: libraryBasePath.value })
  }
}

async function search() {
  page.value = 1
  const seq = ++searchSeq
  searchBusy.value = true
  error.value = ''
  try {
    const res = await client.get('/teaching/search', { params: { query: query.value, tag: tag.value } })
    if (seq === searchSeq) results.value = res
  } catch (e) {
    if (seq === searchSeq) error.value = e.response?.data?.message || e.message || '搜索失败，请重试'
  } finally {
    if (seq === searchSeq) searchBusy.value = false
  }
}

async function loadGraph(preferredFocusId = null) {
  if (preferredFocusId != null && preferredFocusId !== '') {
    focusCaseId.value = preferredFocusId
  }
  const seq = ++graphSeq
  graphBusy.value = true
  error.value = ''
  try {
    const res = await client.get('/teaching/graph')
    if (seq !== graphSeq) return
    graph.value = res
    if (!res.nodes?.some(n => String(n.id) === String(focusCaseId.value))) {
      focusCaseId.value = res.nodes?.[0]?.id ?? null
    }
  } catch (e) {
    if (seq === graphSeq) error.value = e.response?.data?.message || e.message || '图谱加载失败，请重试'
  } finally {
    if (seq === graphSeq) graphBusy.value = false
  }
}

async function loadList() {
  await run(async () => { materials.value = await client.get('/teaching/materials') })
  await search()
}

async function removeMaterial(m) {
  try { await ElMessageBox.confirm(`删除「${m.title}」后不可恢复。已被班级任务使用的案例不能删除。`, '删除案例', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }) } catch { return }
  await run(async () => { await client.delete(`/teaching/materials/${m.id}`); ElMessage.success('案例已删除') })
  await loadList()
}

watch(
  () => [activeTab.value, route.query.focus],
  ([tab, nextFocus]) => {
    if (tab === 'graph') {
      loadGraph(nextFocus || null)
    } else if (tab === 'list' && !materials.value.length) {
      loadList()
    }
  }
)

onMounted(async () => {
  if (activeTab.value === 'graph') {
    await loadGraph(route.query.focus || null)
  } else if (activeTab.value === 'list') {
    await loadList()
  }
})
</script>

<template>
  <div class="teaching-page" v-loading="busy || (activeTab === 'list' ? searchBusy : activeTab === 'graph' ? graphBusy : false)">
    <header class="teaching-heading lib-header">
      <h1>案例库</h1>
      <div class="lib-header-controls">
        <div class="mf-lock-pills" role="tablist" aria-label="案例库功能视图">
          <button
            type="button"
            role="tab"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'list' }"
            :aria-selected="activeTab === 'list'"
            @click="switchTab('list')"
          >
            案例列表
            <span v-if="activeTab === 'list' && results.length" class="mf-lock-count">{{ results.length }}</span>
          </button>
          <button
            type="button"
            role="tab"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'graph' }"
            :aria-selected="activeTab === 'graph'"
            @click="switchTab('graph')"
          >
            相似文书图谱
          </button>
          <button
            v-if="!teacher"
            type="button"
            role="tab"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'history' }"
            :aria-selected="activeTab === 'history'"
            @click="switchTab('history')"
          >
            练习记录
          </button>
        </div>
        <RouterLink v-if="teacher" to="/teaching/materials/new">
          <el-button type="primary">新建案例</el-button>
        </RouterLink>
      </div>
    </header>

    <PracticeHistory v-if="activeTab === 'history'" @browse="switchTab('list')" />

    <template v-else-if="activeTab === 'graph'">
      <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
      <SimilarCaseGraph
        :graph="graph"
        :initial-focus-id="focusCaseId"
        :teacher="teacher"
        :case-path="path"
        :practice-route="practiceRoute"
      />
    </template>

    <template v-else>
      <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>

      <section class="teaching-card">
        <form class="teaching-actions" @submit.prevent="search">
          <el-input v-model="query" clearable placeholder="案号、标题、正文关键词" aria-label="搜索案例" style="max-width:420px" />
          <el-select v-model="tag" clearable placeholder="文书标签" style="width:180px">
            <el-option v-for="t in tags" :key="t" :label="t" :value="t" />
          </el-select>
          <el-button type="primary" native-type="submit">搜索</el-button>
        </form>
      </section>

      <div class="teaching-grid">
        <article v-for="m in paged" :key="m.id" class="teaching-card lib-card">
          <div>
            <div v-if="m.tags?.length || !m.hasStandard" class="lib-card-top">
              <div v-if="m.tags?.length" class="lib-tag-row">
                <el-tag v-for="t in m.tags" :key="t" :class="['case-tag', tagTone(t)]" disable-transitions>{{ t }}</el-tag>
              </div>
              <span v-if="!m.hasStandard" class="lib-pending">待标答案</span>
            </div>
            <h2 class="lib-title">{{ m.title }}</h2>
            <p v-if="m.caseNo" class="muted lib-caseno">{{ m.caseNo }}</p>
            <p class="teaching-snippet">{{ m.snippet }}</p>
          </div>
          <div class="teaching-actions lib-actions">
            <RouterLink :to="path(m.id)">
              <el-button type="primary" plain size="small">{{ teacher ? '查看 / 维护' : '查看示范标注' }}</el-button>
            </RouterLink>
            <RouterLink v-if="!teacher && m.hasStandard" :to="practiceRoute(m, 'ELEMENT_QUIZ')">
              <el-button size="small" type="primary">自选练习</el-button>
            </RouterLink>
            <el-button v-if="teacher && m.canEdit" size="small" type="danger" plain @click="removeMaterial(m)">删除</el-button>
          </div>
        </article>
      </div>
      <p v-if="!busy && !searchBusy && !results.length" class="teaching-card teaching-empty">未找到匹配案例，请调整关键词或标签。</p>
      <el-pagination v-if="results.length" v-model:current-page="page" :page-size="pageSize" :total="results.length" layout="prev, pager, next, jumper" background class="teaching-pager" />
      <section v-if="teacher && materials.some(m => m.archived)" class="teaching-card">
        <h2>已归档素材</h2>
        <div v-for="m in materials.filter(m => m.archived)" :key="m.id" class="teaching-row">
          <span>{{ m.title }}</span>
          <RouterLink v-if="m.canEdit" :to="path(m.id)">查看 / 恢复</RouterLink>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.teaching-page {
  gap: 16px;
}
.teaching-page h1 {
  margin-bottom: 0;
}
.lib-header {
  gap: 12px;
}
.lib-header-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.lib-header-controls a {
  text-decoration: none;
}
.lib-actions {
  justify-content: center;
}
.lib-actions :deep(.el-button) {
  border-radius: 999px;
}
.lib-card {
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.lib-card:hover {
  border-color: #c2d7fa;
  box-shadow: 0 4px 16px rgba(26, 115, 232, 0.08);
}
.lib-card-top {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  min-width: 0;
}
.lib-tag-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}
.lib-card-top .lib-tag-row {
  flex: 1;
}
.lib-pending {
  flex: none;
  font-size: 12px;
  color: #5f6368;
}
.lib-title {
  margin: 0 0 4px !important;
  font-size: 16.5px !important;
  line-height: 1.45;
  color: #1f1f1f;
}
.lib-caseno {
  margin: 0 0 8px !important;
  font-size: 12px !important;
}
.lib-actions a {
  text-decoration: none;
}
</style>
