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
      <article
        v-for="row in pagedRows"
        :key="row.key"
        class="task-row"
        :class="{ 'is-active': activeTaskId === row.taskId, 'is-done': row.isExportable }"
        :data-task-id="row.taskId"
      >
        <span v-if="row.isExportable" class="task-row-stage is-final"><Check :size="12" />已定稿</span>
        <span v-else class="task-row-stage">{{ stageLabel(row) }}</span>

        <h3 class="task-row-title" :title="row.taskName" @click="goAction(row.primaryAction)">
          {{ row.taskName }}
        </h3>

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
            :class="{ 'is-tonal': row.isWaitingOnly, 'is-final': row.isExportable }"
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

    <div v-if="loadingPage" class="task-page-status">
      <span>正在加载任务...</span>
    </div>

    <el-pagination
      v-if="displayRows.length"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="displayRows.length"
      layout="prev, pager, next, jumper"
      background
      class="teaching-pager"
    />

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
const page = ref(1)
const pageSize = 10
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

const stageLabels = {
  标注中: '待标注',
  要素切分中: '待切割',
  切分待裁定: '待切割裁定',
  待裁定: '待裁定'
}

function stageLabel(row) {
  return stageLabels[row.personalStage] || '待标注'
}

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

const pagedRows = computed(() => displayRows.value.slice((page.value - 1) * pageSize, page.value * pageSize))

watch(
  () => [quickLock.value, filters.participation, filters.keyword, sortBy.value],
  () => {
    page.value = 1
  }
)

watch(
  () => displayRows.value.length,
  (len) => {
    const maxPage = Math.max(1, Math.ceil(len / pageSize))
    if (page.value > maxPage) page.value = maxPage
  }
)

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

async function load() {
  if (loadingPage.value) return
  loadingPage.value = true
  const apiSort = sortBy.value === 'createdAsc' ? 'createdAsc' : 'createdDesc'
  try {
    const loaded = []
    const loadedIds = new Set()
    details.value = {}
    let targetPage = 1
    let more = true
    while (more) {
      const data = await client.get('/tasks/my', {
        params: {
          keyword: filters.keyword || undefined,
          sort: apiSort,
          page: targetPage,
          pageSize: 50
        }
      })
      const nextTasks = data.list || []
      applyOverviews(nextTasks, data.overviews)
      for (const task of nextTasks) {
        if (loadedIds.has(task.taskId)) continue
        loadedIds.add(task.taskId)
        loaded.push(task)
      }
      more = Boolean(data.hasMore) && nextTasks.length > 0
      targetPage += 1
    }
    tasks.value = loaded
  } finally {
    loadingPage.value = false
  }
}

function applyFilters() {
  load()
}

function handleSortChange() {
  if (sortBy.value !== 'deadlineUrgent') {
    load()
  }
}

onMounted(async () => {
  await load()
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
  border-color: #e2e8f0;
  border-radius: 12px;
}

.mf-lock-pill.active {
  color: #1a73e8;
}

.mf-lock-count {
  background: #f1f3f4;
  color: #5f6368;
}

.mf-lock-pill.active .mf-lock-count {
  background: #e8f0fe;
  color: #1967d2;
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

.task-row {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr) 200px auto;
  align-items: center;
  gap: 20px;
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

.task-row-stage {
  display: inline-flex;
  align-items: center;
  justify-self: start;
  gap: 4px;
  height: 22px;
  padding: 0 10px;
  border-radius: 6px;
  background: #f1f3f4;
  color: #3c4043;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
}

.task-row-stage.is-final {
  padding: 0 10px 0 8px;
  background: #e6f4ea;
  color: #137333;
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
  color: #1a73e8;
}

.task-row.is-done .task-row-title {
  color: #4b5563;
}

.task-row.is-done .task-row-title:hover {
  color: #374151;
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
  background: #1a73e8;
  flex: none;
}

.task-row-countdown.is-urgent .task-row-dot {
  background: #d93025;
}

.task-row-countdown.is-soon .task-row-dot {
  background: #f9ab00;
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
  width: 160px;
  height: 36px;
  padding: 0 20px;
  border: 1px solid transparent;
  border-radius: 9999px;
  background: #1a73e8;
  color: #fff;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.task-row-primary:hover {
  background: #1557b0;
}

.task-row-primary.is-tonal {
  background: #e8f0fe;
  color: #1967d2;
}

.task-row-primary.is-tonal:hover {
  background: #d2e3fc;
}

.task-row-primary.is-final {
  background: #1e8e3e;
  color: #fff;
}

.task-row-primary.is-final:hover {
  background: #188038;
}

.task-row-secondary {
  width: 72px;
  height: 36px;
  padding: 0;
  border: 1px solid #dadce0;
  border-radius: 9999px;
  background: #fff;
  color: #3c4043;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.task-row-secondary:hover {
  background: #f1f3f4;
}

@media (max-width: 980px) {
  .task-row {
    grid-template-columns: 96px minmax(0, 1fr);
    gap: 10px 16px;
  }

  .task-row-deadline,
  .task-row-actions {
    grid-column: 1 / -1;
  }

  .task-row-actions {
    justify-content: flex-start;
  }
}
</style>
