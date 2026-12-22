<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <h1 class="mf-page-title">协同标注</h1>
    </header>

    <section class="mf-quick-bar">
      <div class="mf-lock-pills" role="tablist" aria-label="任务快速锁定">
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
          :class="{ active: quickLock === 'todo' }"
          @click="quickLock = 'todo'"
        >
          待我处理
          <span class="mf-lock-count">{{ todoCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill is-urgent"
          :class="{ active: quickLock === 'urgent' }"
          @click="quickLock = 'urgent'"
        >
          即将截止
          <span class="mf-lock-count">{{ urgentCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'done' }"
          @click="quickLock = 'done'"
        >
          已定稿
          <span class="mf-lock-count">{{ doneCount }}</span>
        </button>
      </div>

      <div class="mf-quick-controls">
        <el-select
          v-model="filters.participation"
          placeholder="全部身份"
          clearable
          style="width: 126px"
        >
          <el-option label="全部身份" value="" />
          <el-option label="我担任标注" value="annotate" />
          <el-option label="我担任裁定" value="arbitrate" />
        </el-select>

        <el-input
          v-model="filters.keyword"
          placeholder="搜索任务名称..."
          clearable
          style="width: 210px"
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

    <section v-if="displayRows.length" class="task-rows">
      <div class="task-rows-head" aria-hidden="true">
        <span>任务与进度</span>
        <span>阶段与截止时间</span>
        <span>操作</span>
      </div>

      <article
        v-for="row in displayRows"
        :key="row.key"
        class="task-row"
        :class="{ 'is-active': activeTaskId === row.taskId, 'is-done': row.isExportable }"
        :data-task-id="row.taskId"
      >
        <div class="task-row-main">
          <h3 class="task-row-title" :title="row.taskName" @click="goAction(row.primaryAction)">
            {{ row.taskName }}
          </h3>
          <span v-if="row.isExportable" class="task-row-done"><Check :size="12" />已定稿</span>
        </div>

        <div class="task-row-deadline">
          <span
            v-if="!row.isExportable"
            class="task-row-countdown"
            :class="`is-${row.deadlineMeta.urgency}`"
          >
            <i class="task-row-dot" aria-hidden="true" />
            {{ row.deadlineMeta.badgeText }}
          </span>
          <span class="task-row-date">{{ row.deadlineMeta.dateLabel }}</span>
        </div>

        <div class="task-row-actions">
          <button
            v-if="row.primaryAction"
            type="button"
            class="task-row-primary"
            :class="{ 'is-tonal': row.isWaitingOnly, 'is-outline': row.isExportable }"
            @click="goAction(row.primaryAction)"
          >
            {{ row.primaryAction.label }}<span aria-hidden="true">→</span>
          </button>
          <button
            type="button"
            class="task-row-secondary"
            @click="openDetailDrawer(row.key, row.taskId)"
          >
            详情
          </button>
        </div>
      </article>
    </section>

    <div v-else-if="!loadingPage" class="mf-empty-state">
      <strong>当前筛选下暂无协同标注任务</strong>
      <span>可切换上方快速锁定标签，或清空搜索关键词查看全部任务。</span>
    </div>

    <div v-if="loadingPage || hasMore" class="task-page-status">
      <span v-if="loadingPage">正在加载任务...</span>
      <el-button v-else-if="hasMore" plain size="small" @click="load(false)">
        加载更多任务（已展示 {{ tasks.length }} / {{ total }}）
      </el-button>
    </div>

    <el-drawer
      v-model="drawerVisible"
      title="任务详情与标注规范"
      direction="rtl"
      size="460px"
      destroy-on-close
      @closed="handleDrawerClosed"
    >
      <TaskInlineDetail
        v-if="activeDrawerTaskId"
        :detail="details[activeDrawerTaskId]"
        :show-reviewer="false"
        mode="participant"
        :return-row-key="expandedKey"
      />
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Check } from 'lucide-vue-next'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import TaskInlineDetail from '../../components/task/TaskInlineDetail.vue'
import {
  buildParticipantRows,
  fetchSegmentationStatus,
  participantActions,
  taskIsExportable
} from '../../utils/taskRows'
import { compareByDeadlineUrgency, resolveTaskDeadlineMeta } from '../../utils/taskDeadline'
import { syncTasksRoute } from '../../utils/navigationReturn'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const tasks = ref([])
const details = ref({})
const expandedKey = ref(null)
const activeDrawerTaskId = ref(null)
const drawerVisible = ref(false)
const activeTaskId = ref(null)
const quickLock = ref('all')
const sortBy = ref('deadlineUrgent')
const filters = reactive({ participation: '', keyword: '' })
const page = ref(0)
const total = ref(0)
const hasMore = ref(true)
const loadingPage = ref(false)

const enrichedRows = computed(() => {
  const baseRows = buildParticipantRows(tasks.value, details.value, auth.user)
  return baseRows.map((row) => {
    const summary = row.detail?.summary
    const isExportable = taskIsExportable(row, auth.user?.id)
    const actions = participantActions(row, auth.user?.id)
    const primaryAction = actions[0] || { label: '查看进度', route: `/tasks/${row.taskId}/data` }
    const isWaitingOnly = primaryAction.label === '查看进度'
    const deadlineMeta = resolveTaskDeadlineMeta(summary, {
      isExportable,
      personalStage: row.personalStage
    })
    return {
      ...row,
      isExportable,
      isWaitingOnly,
      isActionable: !isExportable && !isWaitingOnly && !deadlineMeta.isExpired,
      primaryAction,
      deadlineMeta
    }
  })
})

const todoCount = computed(() => enrichedRows.value.filter((r) => r.isActionable).length)
const urgentCount = computed(() => enrichedRows.value.filter((r) => r.deadlineMeta.isUrgentOrSoon).length)
const doneCount = computed(() => enrichedRows.value.filter((r) => r.isExportable).length)

const displayRows = computed(() => {
  let rows = enrichedRows.value

  if (quickLock.value === 'todo') {
    rows = rows.filter((r) => r.isActionable)
  } else if (quickLock.value === 'urgent') {
    rows = rows.filter((r) => r.deadlineMeta.isUrgentOrSoon)
  } else if (quickLock.value === 'done') {
    rows = rows.filter((r) => r.isExportable)
  }

  if (filters.participation === 'annotate') {
    rows = rows.filter((r) => r.roles.some((role) => role.role === 'annotate'))
  } else if (filters.participation === 'arbitrate') {
    rows = rows.filter((r) => r.roles.some((role) => role.role === 'arbitrate'))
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
        a.detail?.summary?.createdAt,
        b.detail?.summary?.createdAt
      )
    }
    const ta = new Date(a.detail?.summary?.createdAt || 0).getTime()
    const tb = new Date(b.detail?.summary?.createdAt || 0).getTime()
    return sortBy.value === 'createdAsc' ? ta - tb : tb - ta
  })
})

function goAction(action) {
  if (action?.route) router.push(action.route)
}

async function openDetailDrawer(key, taskId) {
  expandedKey.value = key
  activeDrawerTaskId.value = taskId
  activeTaskId.value = taskId
  drawerVisible.value = true
  syncTasksRoute(router, taskId, key)
  if (!details.value[taskId] || details.value[taskId]._listOverview) {
    await loadDetail(taskId)
  }
}

function handleDrawerClosed() {
  expandedKey.value = null
  activeDrawerTaskId.value = null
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
  if (route.query.rowKey || route.query.expand === '1') {
    expandedKey.value = route.query.rowKey || String(taskId)
    activeDrawerTaskId.value = taskId
    drawerVisible.value = true
  }
}

async function loadDetail(taskId) {
  const [detail, review] = await Promise.all([
    client.get(`/tasks/${taskId}`),
    client.get(`/reviews/${taskId}`)
  ])
  detail._review = review
  if (detail?.summary?.workflowVersion >= 2 && detail?.reviewer?.id === auth.user?.id) {
    detail._segmentationReview = await client.get(`/segmentation-reviews/${taskId}`)
  }
  detail._segmentationStatus = await fetchSegmentationStatus(client, taskId, detail, auth.user?.id)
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
    const data = await client.get('/tasks/my', {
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

onMounted(async () => {
  await load(true)
  await restoreFromRoute()
})

watch(
  () => [route.query.taskId, route.query.rowKey, route.query.expand],
  async () => {
    await restoreFromRoute()
  }
)
</script>

<style scoped>
.mf-quick-bar {
  border-color: #e5e7eb;
  border-radius: 12px;
}

.mf-lock-pill.active {
  color: #1c4ed8;
}

.mf-lock-count {
  background: #eef0f2;
  color: #4b5563;
}

.mf-lock-pill.active .mf-lock-count {
  background: #e8edfb;
  color: #1c4ed8;
}

.mf-lock-pill.is-urgent .mf-lock-count,
.mf-lock-pill.is-urgent.active .mf-lock-count {
  background: #fce8e6;
  color: #b42318;
}

.task-rows {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  overflow: hidden;
}

.task-rows-head {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 200px auto;
  align-items: center;
  gap: 24px;
  padding: 9px 20px;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
  color: #64748b;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.5;
}

.task-rows-head span:last-child {
  text-align: right;
}

.task-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 200px auto;
  align-items: center;
  gap: 24px;
  padding: 14px 20px;
  background: #fff;
  transition: background-color 0.15s ease;
}

.task-row + .task-row {
  border-top: 1px solid #eef1f5;
}

.task-row:hover {
  background: #f7f8fa;
}

.task-row.is-done {
  background: #fafbfd;
}

.task-row.is-done:hover {
  background: #f3f5f8;
}

.task-row.is-active {
  background: #f4f7fd;
}

.task-row-main {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.task-row-title {
  margin: 0;
  min-width: 0;
  color: #111827;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  cursor: pointer;
}

.task-row-title:hover {
  color: #1c4ed8;
}

.task-row.is-done .task-row-title {
  color: #4b5563;
}

.task-row.is-done .task-row-title:hover {
  color: #374151;
}

.task-row-done {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex: none;
  height: 20px;
  padding: 0 8px 0 6px;
  border-radius: 6px;
  background: #e7f4ec;
  color: #1d6b42;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
}

.task-row-deadline {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.task-row-countdown {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #374151;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.5;
}

.task-row-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1c4ed8;
  flex: none;
}

.task-row-countdown.is-urgent .task-row-dot {
  background: #d92d20;
}

.task-row-countdown.is-soon .task-row-dot {
  background: #d97706;
}

.task-row-countdown.is-expired {
  color: #6b7280;
}

.task-row-countdown.is-expired .task-row-dot {
  background: #9ca3af;
}

.task-row-date {
  color: #9ca3af;
  font-size: 12px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}

.task-row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.task-row-primary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 34px;
  min-width: 136px;
  padding: 0 16px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: #1c4ed8;
  color: #fff;
  font-family: inherit;
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.task-row-primary:hover {
  background: #183fae;
}

.task-row-primary.is-tonal {
  background: #e8edfb;
  color: #1c4ed8;
}

.task-row-primary.is-tonal:hover {
  background: #dbe3f8;
}

.task-row-primary.is-outline {
  background: #fff;
  border-color: #cbd5e1;
  color: #111827;
}

.task-row-primary.is-outline:hover {
  background: #f7f8fa;
  border-color: #b9c0c9;
}

.task-row-secondary {
  height: 34px;
  min-width: 64px;
  padding: 0 14px;
  border: 1px solid #d5d9df;
  border-radius: 8px;
  background: #fff;
  color: #4b5563;
  font-family: inherit;
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.task-row-secondary:hover {
  background: #f7f8fa;
  border-color: #b9c0c9;
}

@media (max-width: 980px) {
  .task-rows-head {
    display: none;
  }

  .task-row {
    grid-template-columns: 1fr;
    gap: 10px;
  }

  .task-row-actions {
    justify-content: flex-start;
  }
}
</style>
