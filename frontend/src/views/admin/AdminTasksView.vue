<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <div class="mf-hub-title-wrap">
        <h1 class="mf-hub-title">全校协同标注任务总览</h1>
        <p class="mf-hub-subtitle">查看各教学班与课题组发布的多人协同标注进度、截止状态与定稿成果</p>
      </div>
    </header>

    <section class="mf-quick-bar">
      <div class="mf-lock-pills" role="tablist" aria-label="任务状态快速锁定">
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'all' }"
          @click="quickLock = 'all'"
        >
          全部任务
          <span class="mf-lock-count">{{ enrichedRows.length }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'active' }"
          @click="quickLock = 'active'"
        >
          进行中
          <span class="mf-lock-count">{{ activeCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill is-urgent"
          :class="{ active: quickLock === 'attention' }"
          @click="quickLock = 'attention'"
        >
          临期 / 已截止
          <span class="mf-lock-count">{{ attentionCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'done' }"
          @click="quickLock = 'done'"
        >
          已定稿可导出
          <span class="mf-lock-count">{{ doneCount }}</span>
        </button>
      </div>

      <div class="mf-quick-controls">
        <el-input
          v-model="filters.keyword"
          placeholder="搜索任务名称..."
          clearable
          style="width: 220px"
          @clear="applyFilters"
          @keyup.enter="applyFilters"
        />

        <el-select v-model="sortBy" style="width: 164px" @change="handleSortChange">
          <el-option label="按截止时间优先" value="deadlineUrgent" />
          <el-option label="最近发布优先" value="createdDesc" />
          <el-option label="最早发布优先" value="createdAsc" />
        </el-select>
      </div>
    </section>

    <section v-if="displayRows.length" class="mf-task-list">
      <article
        v-for="row in displayRows"
        :key="row.taskId"
        class="mf-task-card"
        :class="[
          `urgency-${row.deadlineMeta.urgency}`,
          { 'is-highlight': activeTaskId === row.taskId }
        ]"
        :data-task-id="row.taskId"
      >
        <div class="mf-task-main">
          <div class="mf-task-head">
            <span class="task-role-tag role-creator">{{ row.creatorName || '教师发起' }}</span>
            <span class="task-status-tag" :class="statusClass(row.status)">
              {{ displayStatus(row.status) }}
            </span>
            <h3 class="mf-task-title" @click="router.push(`/tasks/${row.taskId}/data`)">
              {{ row.taskName }}
            </h3>
          </div>

          <div class="mf-task-sub">
            <span class="mf-task-sub-item">标注员：{{ row.annotatorText }}</span>
            <span class="mf-task-sub-item">· 共 {{ row.docCount }} 篇文书</span>
          </div>
        </div>

        <div class="mf-deadline-box" :class="`urgency-${row.deadlineMeta.urgency}`">
          <span class="mf-urgency-badge">
            <i class="mf-urgency-dot" />
            {{ row.deadlineMeta.badgeText }}
          </span>
          <span class="mf-deadline-date">{{ row.deadlineMeta.dateLabel }}</span>
        </div>

        <div class="mf-task-actions">
          <button
            type="button"
            class="mf-cta-btn"
            :class="{
              'is-export': row.isExportable,
              'is-subtle': !row.isExportable
            }"
            @click="router.push(`/tasks/${row.taskId}/data`)"
          >
            {{ row.isExportable ? '查看结果 / 导出' : '查看文书进度' }} →
          </button>
          <button
            type="button"
            class="mf-ghost-btn"
            @click="openDetailDrawer(row.taskId)"
          >
            详情
          </button>
        </div>
      </article>
    </section>

    <div v-else-if="!loadingPage" class="mf-empty-state">
      <strong>暂无符合条件的协同任务</strong>
      <span>可调整快速筛选条件或搜索关键词重试。</span>
    </div>

    <div v-if="loadingPage || hasMore" class="task-page-status">
      <span v-if="loadingPage">正在加载任务...</span>
      <el-button v-else-if="hasMore" plain size="small" @click="load(false)">
        加载更多任务（已展示 {{ tasks.length }} / {{ total }}）
      </el-button>
    </div>

    <el-drawer
      v-model="drawerVisible"
      title="任务详情与管理"
      direction="rtl"
      size="480px"
      destroy-on-close
    >
      <template v-if="expandedKey">
        <TaskInlineDetail
          :detail="details[expandedKey]"
          :show-reviewer="true"
          mode="admin"
        />
        <div class="task-detail-actions">
          <el-button
            type="danger"
            plain
            :loading="deletingTaskId === expandedKey"
            @click="removeTask(expandedKey, details[expandedKey]?.summary?.taskName || '')"
          >
            删除该任务
          </el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../../api/client'
import TaskInlineDetail from '../../components/task/TaskInlineDetail.vue'
import { stageLabel, taskIsExportable } from '../../utils/taskRows'
import { compareByDeadlineUrgency, resolveTaskDeadlineMeta } from '../../utils/taskDeadline'
import { syncTasksRoute } from '../../utils/navigationReturn'

const router = useRouter()
const route = useRoute()
const tasks = ref([])
const details = ref({})
const expandedKey = ref(null)
const drawerVisible = ref(false)
const activeTaskId = ref(null)
const quickLock = ref('all')
const sortBy = ref('deadlineUrgent')
const filters = reactive({ keyword: '' })
const deletingTaskId = ref(null)
const page = ref(0)
const total = ref(0)
const hasMore = ref(true)
const loadingPage = ref(false)

const enrichedRows = computed(() => {
  return tasks.value.map((t) => {
    const detail = details.value[t.taskId]
    const summary = detail?.summary || t
    const status = summary?.status || t.status
    const rowBase = { ...t, status, detail }
    const isExportable = taskIsExportable(rowBase)
    const deadlineMeta = resolveTaskDeadlineMeta(summary, { isExportable })
    const annotatorText = detail?.annotators?.map((u) => u.realName).join('、') || `${t.annotatorCount || 0} 人`
    const docCount = detail?.documents?.length ?? t.documentCount ?? 0
    return {
      ...rowBase,
      isExportable,
      deadlineMeta,
      annotatorText,
      docCount
    }
  })
})

const activeCount = computed(() =>
  enrichedRows.value.filter((r) => !r.isExportable && !r.deadlineMeta.isExpired).length
)
const attentionCount = computed(() =>
  enrichedRows.value.filter((r) => r.deadlineMeta.isUrgentOrSoon || r.deadlineMeta.isExpired).length
)
const doneCount = computed(() =>
  enrichedRows.value.filter((r) => r.isExportable).length
)

const displayRows = computed(() => {
  let rows = enrichedRows.value
  if (quickLock.value === 'active') {
    rows = rows.filter((r) => !r.isExportable && !r.deadlineMeta.isExpired)
  } else if (quickLock.value === 'attention') {
    rows = rows.filter((r) => r.deadlineMeta.isUrgentOrSoon || r.deadlineMeta.isExpired)
  } else if (quickLock.value === 'done') {
    rows = rows.filter((r) => r.isExportable)
  }
  const kw = filters.keyword.trim().toLowerCase()
  if (kw) {
    rows = rows.filter((r) => (r.taskName || '').toLowerCase().includes(kw))
  }
  return [...rows].sort((a, b) => {
    if (sortBy.value === 'deadlineUrgent') {
      return compareByDeadlineUrgency(
        a.deadlineMeta,
        b.deadlineMeta,
        a.detail?.summary?.createdAt || a.createdAt,
        b.detail?.summary?.createdAt || b.createdAt
      )
    }
    const ta = new Date(a.detail?.summary?.createdAt || a.createdAt || 0).getTime()
    const tb = new Date(b.detail?.summary?.createdAt || b.createdAt || 0).getTime()
    return sortBy.value === 'createdAsc' ? ta - tb : tb - ta
  })
})

function displayStatus(status) {
  return stageLabel(status)
}

function statusClass(status) {
  if (status === '可导出') return 'status-done'
  return 'status-progress'
}

async function openDetailDrawer(taskId) {
  expandedKey.value = taskId
  activeTaskId.value = taskId
  drawerVisible.value = true
  syncTasksRoute(router, taskId)
  if (!details.value[taskId] || details.value[taskId]._listOverview) await loadDetail(taskId)
}

async function loadDetail(taskId) {
  const [detail, review] = await Promise.all([
    client.get(`/tasks/${taskId}`),
    client.get(`/reviews/${taskId}`)
  ])
  detail._review = review
  details.value[taskId] = detail
  return detail
}

async function ensureTaskInList(taskId) {
  if (!taskId || tasks.value.some((task) => task.taskId === taskId)) return
  const detail = details.value[taskId] || await loadDetail(taskId)
  tasks.value.unshift(detail.summary)
}

function applyOverviews(pageTasks, overviews = {}) {
  for (const task of pageTasks) {
    const overview = overviews[task.taskId]
    if (!overview?.detail) continue
    const detail = overview.detail
    detail._review = overview.review
    detail._segmentationReview = overview.segmentationReview
    detail._segmentationStatus = overview.segmentationStatus || {}
    details.value[task.taskId] = detail
  }
}

async function load(reset = true) {
  if (loadingPage.value || (!reset && !hasMore.value)) return
  loadingPage.value = true
  const targetPage = reset ? 1 : page.value + 1
  const apiSort = sortBy.value === 'createdAsc' ? 'createdAsc' : 'createdDesc'
  try {
    const data = await client.get('/tasks', {
      params: {
        keyword: filters.keyword || undefined,
        sort: apiSort,
        page: targetPage,
        pageSize: 20
      }
    })
    const nextTasks = data.list || []
    if (reset) {
      tasks.value = nextTasks
      details.value = {}
    } else {
      const loaded = new Set(tasks.value.map((task) => task.taskId))
      tasks.value.push(...nextTasks.filter((task) => !loaded.has(task.taskId)))
    }
    applyOverviews(nextTasks, data.overviews)
    page.value = data.page || targetPage
    total.value = data.total || 0
    hasMore.value = data.hasMore ?? tasks.value.length < total.value
  } finally {
    loadingPage.value = false
  }
}

function applyFilters() {
  load(true)
}

function handleSortChange() {
  if (sortBy.value !== 'deadlineUrgent') {
    load(true)
  }
}

async function removeTask(taskId, taskName) {
  await ElMessageBox.confirm(
    `确认删除任务「${taskName}」？删除后将一并移除该任务的文书、成员、标注与裁定记录，且不可恢复。`,
    '删除任务',
    { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
  )
  deletingTaskId.value = taskId
  try {
    await client.delete(`/tasks/${taskId}`)
    ElMessage.success('任务已删除')
    drawerVisible.value = false
    delete details.value[taskId]
    if (activeTaskId.value === taskId) {
      activeTaskId.value = null
      expandedKey.value = null
      syncTasksRoute(router, null, null, false)
    }
    await load(true)
  } finally {
    deletingTaskId.value = null
  }
}

onMounted(async () => {
  await load(true)
  const taskId = Number(route.query.taskId)
  if (taskId) {
    await ensureTaskInList(taskId)
    activeTaskId.value = taskId
    if (route.query.expand === '1') {
      await openDetailDrawer(taskId)
    }
  }
})

watch(
  () => [route.query.taskId, route.query.expand],
  async () => {
    const taskId = Number(route.query.taskId)
    if (taskId) {
      await ensureTaskInList(taskId)
      activeTaskId.value = taskId
      if (route.query.expand === '1') {
        await openDetailDrawer(taskId)
      }
    }
  }
)
</script>
