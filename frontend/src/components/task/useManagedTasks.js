import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../../api/client'
import { stageLabel, taskIsExportable } from '../../utils/taskRows'
import { compareByDeadlineUrgency, resolveTaskDeadlineMeta } from '../../utils/taskDeadline'
import { syncTasksRoute } from '../../utils/navigationReturn'
import { useTaskDetails } from './useTaskDetails'

export function useManagedTasks(router, { prepare, onRemoved } = {}) {
  const { tasks, details, applyOverviews, activeTaskId, expandedKey, drawerVisible,
    bindDrawer, openDrawer, handleDrawerClosed } = useTaskDetails()
  bindDrawer(load, { prepare })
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

  function displayStatus(status) {
    return stageLabel(status)
  }

  function statusClass(status) {
    if (status === '可导出') return 'status-done'
    return 'status-progress'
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
      onRemoved?.(taskId)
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

  return {
    tasks, details, expandedKey, drawerVisible, activeTaskId, quickLock, sortBy, filters,
    deletingTaskId, total, hasMore, loadingPage, enrichedRows, activeCount, attentionCount,
    doneCount, displayRows, displayStatus, statusClass, openDrawer, handleDrawerClosed, load,
    applyFilters, handleSortChange, removeTask
  }
}
