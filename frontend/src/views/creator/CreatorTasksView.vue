<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <div>
        <h1 class="mf-page-title">协同标注</h1>
        <p class="muted" style="margin: 6px 0 0">创建任务、分配成员，跟进标注进度。</p>
      </div>
      <button type="button" class="mf-cta-btn" @click="openCreate">
        ＋ 发布协同标注任务
      </button>
    </header>

    <section class="mf-quick-bar">
      <div class="mf-lock-pills" role="tablist" aria-label="任务状态快速锁定">
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'all' }"
          @click="setQuickLock('all')"
        >
          全部任务
          <span class="mf-lock-count">{{ enrichedRows.length }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'active' }"
          @click="setQuickLock('active')"
        >
          进行中
          <span class="mf-lock-count">{{ activeCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill is-urgent"
          :class="{ active: quickLock === 'attention' }"
          @click="setQuickLock('attention')"
        >
          临期 / 已截止
          <span class="mf-lock-count">{{ attentionCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'done' }"
          @click="setQuickLock('done')"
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
            <span class="task-status-tag" :class="statusClass(row.status)">
              {{ displayStatus(row.status) }}
            </span>
            <h3 class="mf-task-title" @click="router.push(`/tasks/${row.taskId}/data`)">
              {{ row.taskName }}
            </h3>
          </div>

          <div class="mf-task-sub">
            <span class="mf-task-sub-item">标注员：{{ row.annotatorText }}</span>
            <span v-if="row.reviewerText" class="mf-task-sub-item">· 裁定者：{{ row.reviewerText }}</span>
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
            @click="openConfigDrawer(row.taskId)"
          >
            {{ row.deadlineMeta.isExpired ? '延期 / 配置' : '配置' }}
          </button>
        </div>
      </article>
    </section>

    <div v-else-if="!loadingPage" class="mf-empty-state">
      <strong>当前筛选下暂无任务</strong>
    </div>

    <div v-if="loadingPage || hasMore" class="task-page-status">
      <span v-if="loadingPage">正在加载任务...</span>
      <el-button v-else-if="hasMore" plain size="small" @click="load(false)">
        加载更多任务（已展示 {{ tasks.length }} / {{ total }}）
      </el-button>
    </div>

    <el-drawer
      v-model="drawerVisible"
      :title="expandedKey && isDetailExpired(expandedKey) ? '延长任务截止时间 / 任务配置' : '任务配置与成员管理'"
      direction="rtl"
      size="560px"
      destroy-on-close
      @closed="handleDrawerClosed"
    >
      <template v-if="expandedKey && editForms[expandedKey]">
        <TaskForm
          :form="editForms[expandedKey]"
          :documents="details[expandedKey]?.documents || []"
          :users="users"
          :configs="configs"
          mode="edit"
          :expired="isDetailExpired(expandedKey)"
          :context-task-id="expandedKey"
          @add-documents="goAddDocuments(expandedKey)"
          @add-members="goAddMembers(expandedKey)"
        />
        <div class="task-detail-actions" style="justify-content: space-between">
          <el-button
            type="danger"
            plain
            :loading="deletingTaskId === expandedKey"
            @click="removeTask(expandedKey, details[expandedKey]?.summary?.taskName || '')"
          >
            删除任务
          </el-button>
          <div style="display: flex; gap: 10px">
            <el-button @click="cancelDetail(expandedKey)">重置修改</el-button>
            <el-button
              type="primary"
              :loading="savingTaskId === expandedKey"
              @click="saveDetail(expandedKey)"
            >
              {{ isDetailExpired(expandedKey) ? '延长截止时间' : '保存配置' }}
            </el-button>
          </div>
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
import TaskForm from '../../components/task/TaskForm.vue'
import { taskFormFromDetail } from '../../utils/taskForm'
import { isTaskExpiredFromDetail, stageLabel, taskIsExportable } from '../../utils/taskRows'
import { compareByDeadlineUrgency, resolveTaskDeadlineMeta } from '../../utils/taskDeadline'
import {
  clearTaskUpdateDraft,
  hasConfigChanges,
  hasDeadlineOnlyChanges,
  isFutureDeadline,
  loadTaskUpdateDraft,
  toUpdatePayload
} from '../../utils/taskUpdateDraft'
import { syncTasksRoute } from '../../utils/navigationReturn'

const router = useRouter()
const route = useRoute()
const tasks = ref([])
const details = ref({})
const users = ref([])
const configs = ref([])
const editForms = reactive({})
const expandedKey = ref(null)
const drawerVisible = ref(false)
const activeTaskId = ref(null)
const quickLock = ref('all')
const sortBy = ref('deadlineUrgent')
const filters = reactive({ status: '', keyword: '' })
const savingTaskId = ref(null)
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
    const reviewerText = detail?.reviewers?.map((u) => u.realName).join('、') || detail?.reviewer?.realName || t.reviewerName || ''
    const docCount = detail?.documents?.length ?? t.documentCount ?? 0
    return {
      ...rowBase,
      isExportable,
      deadlineMeta,
      annotatorText,
      reviewerText,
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

function setQuickLock(mode) {
  quickLock.value = mode
}

function displayStatus(status) {
  return stageLabel(status)
}

function statusClass(status) {
  if (status === '可导出') return 'status-done'
  return 'status-progress'
}

function isDetailExpired(taskId) {
  return isTaskExpiredFromDetail(details.value[taskId])
}

async function ensureFormResources() {
  const jobs = []
  if (!users.value.length) jobs.push(client.get('/users').then((d) => { users.value = d || [] }))
  if (!configs.value.length) jobs.push(client.get('/configs/versions').then((d) => { configs.value = d || [] }))
  await Promise.all(jobs)
}

async function buildEditForm(taskId) {
  const draft = loadTaskUpdateDraft(taskId)
  Object.assign(editForms, {
    [taskId]: taskFormFromDetail(
      details.value[taskId],
      draft.addDocuments || [],
      draft.addAnnotatorIds || [],
      draft.removeAnnotatorIds || [],
      draft.removeDocumentIds || []
    )
  })
}

async function restoreFromRoute() {
  const taskId = Number(route.query.taskId)
  if (!taskId) {
    activeTaskId.value = null
    drawerVisible.value = false
    return
  }
  await ensureTaskInList(taskId)
  activeTaskId.value = taskId
  if (!details.value[taskId] || details.value[taskId]._listOverview) await loadDetail(taskId)
  await ensureFormResources()
  await buildEditForm(taskId)
  if (route.query.expand === '1') {
    expandedKey.value = taskId
    drawerVisible.value = true
  }
}

async function openConfigDrawer(taskId) {
  expandedKey.value = taskId
  activeTaskId.value = taskId
  drawerVisible.value = true
  syncTasksRoute(router, taskId)
  if (!details.value[taskId] || details.value[taskId]._listOverview) await loadDetail(taskId)
  await ensureFormResources()
  await buildEditForm(taskId)
}

function handleDrawerClosed() {
  if (expandedKey.value != null) {
    syncTasksRoute(router, activeTaskId.value ?? expandedKey.value, null, false)
  }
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

function openCreate() {
  router.push('/tasks/create')
}

function goAddDocuments(taskId) {
  syncTasksRoute(router, taskId)
  router.push(`/tasks/${taskId}/documents/add`)
}

function goAddMembers(taskId) {
  syncTasksRoute(router, taskId)
  router.push(`/tasks/${taskId}/members/add`)
}

async function saveDetail(taskId) {
  const form = editForms[taskId]
  if (!form) return
  const summary = details.value[taskId]?.summary
  const expired = isDetailExpired(taskId)
  if (!hasConfigChanges(form, summary)) {
    ElMessage.info(expired ? '请设置新的截止时间' : '没有需要保存的修改')
    return
  }
  if (expired) {
    if (!hasDeadlineOnlyChanges(form, summary)) {
      ElMessage.warning('任务已截止，当前仅可延长截止时间')
      return
    }
    if (!isFutureDeadline(form.deadline, form.segmentationDeadline)) {
      ElMessage.warning('新的截止时间必须晚于当前时间')
      return
    }
  } else if (!form.taskName?.trim()) {
    ElMessage.warning('任务名称不能为空')
    return
  }
  if (form.segmentationDeadline && form.deadline && new Date(form.deadline) < new Date(form.segmentationDeadline)) {
    ElMessage.warning('标注截止时间必须晚于文本切割截止时间')
    return
  }
  savingTaskId.value = taskId
  try {
    const payload = toUpdatePayload(form)
    details.value[taskId] = await client.put(`/tasks/${taskId}/config`, payload)
    clearTaskUpdateDraft(taskId)
    await load(true)
    await buildEditForm(taskId)
    activeTaskId.value = taskId
    ElMessage.success(
      expired && isDetailExpired(taskId)
        ? '截止时间已延长（当前阶段截止时间仍需继续调整）'
        : expired
          ? '截止时间已延长，任务已恢复进行'
          : '配置已保存'
    )
  } finally {
    savingTaskId.value = null
  }
}

function cancelDetail(taskId) {
  clearTaskUpdateDraft(taskId)
  Object.assign(editForms, { [taskId]: taskFormFromDetail(details.value[taskId], []) })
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
    delete editForms[taskId]
    clearTaskUpdateDraft(taskId)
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
  await restoreFromRoute()
})

watch(
  () => [route.query.taskId, route.query.expand],
  async () => {
    await restoreFromRoute()
  }
)
</script>

<style scoped>
.mf-task-card {
  grid-template-columns: minmax(0, 1fr) 216px 348px;
}

.mf-task-actions .mf-cta-btn {
  width: 224px;
  justify-content: center;
}

.mf-task-actions .mf-ghost-btn {
  width: 116px;
  padding: 0;
  justify-content: center;
}

@media (max-width: 980px) {
  .mf-task-card {
    grid-template-columns: 1fr;
  }
}
</style>
