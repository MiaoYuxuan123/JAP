<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <div>
        <h1 class="mf-page-title">协同标注</h1>
        <p class="muted" style="margin: 6px 0 0">查看并参与分配给你的标注任务。</p>
      </div>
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

    <section v-if="displayRows.length" class="mf-task-list">
      <article
        v-for="row in displayRows"
        :key="row.key"
        class="mf-task-card"
        :class="[
          `urgency-${row.deadlineMeta.urgency}`,
          { 'is-highlight': activeTaskId === row.taskId }
        ]"
        :data-task-id="row.taskId"
      >
        <div class="mf-task-main">
          <div class="mf-task-head">
            <span
              v-for="r in row.roles"
              :key="r.role"
              class="task-role-tag"
              :class="`role-${r.role}`"
            >{{ r.roleLabel }}员</span>
            <span class="task-status-tag" :class="`status-${row.status.type}`">
              {{ row.status.label }}
            </span>
            <h3 class="mf-task-title" @click="goAction(row.primaryAction)">
              {{ row.taskName }}
            </h3>
          </div>

          <div class="mf-task-sub">
            <span
              class="mf-task-sub-item"
              :class="{
                'is-warn': row.infoType === 'warn',
                'is-expired': row.infoType === 'expired'
              }"
            >
              {{ row.info }}
            </span>
            <span v-if="row.docCount" class="mf-task-sub-item">
              · 共 {{ row.docCount }} 篇裁判文书
            </span>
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
            v-if="row.primaryAction"
            type="button"
            class="mf-cta-btn"
            :class="{
              'is-export': row.isExportable,
              'is-subtle': row.isWaitingOnly
            }"
            @click="goAction(row.primaryAction)"
          >
            {{ row.primaryAction.label }}
            <span v-if="!row.isWaitingOnly">→</span>
          </button>
          <button
            type="button"
            class="mf-ghost-btn"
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
    const primaryAction = actions[0] || { label: '查看详情', route: `/tasks/${row.taskId}/data` }
    const isWaitingOnly = primaryAction.label === '查看详情'
    const deadlineMeta = resolveTaskDeadlineMeta(summary, {
      isExportable,
      personalStage: row.personalStage
    })
    const docCount = row.detail?.documents?.length || summary?.documentCount || 0
    return {
      ...row,
      docCount,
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
.mf-task-card {
  grid-template-columns: minmax(0, 1fr) 216px 248px;
}

.mf-task-actions .mf-cta-btn {
  width: 172px;
  justify-content: center;
}

.mf-task-actions .mf-ghost-btn {
  width: 68px;
  padding: 0;
  justify-content: center;
}

@media (max-width: 980px) {
  .mf-task-card {
    grid-template-columns: 1fr;
  }

  .mf-task-actions {
    justify-content: flex-start;
  }
}
</style>
