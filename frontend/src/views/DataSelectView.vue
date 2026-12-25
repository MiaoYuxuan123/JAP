<template>
  <div v-if="detail" class="mf-task-hub data-select-hub">
    <section class="mf-task-banner">
      <div class="mf-task-banner-left">
        <button type="button" class="mf-ghost-btn back-pill" @click="$router.push('/tasks')">
          ← 返回科研标注列表
        </button>
        <div class="mf-task-head">
          <h1 class="mf-hub-title" style="padding-left: 0; font-size: 22px">
            {{ detail.summary.taskName }}
          </h1>
          <TaskGuideDialog kind="research" :id="route.params.id" />
        </div>
        <p v-if="detail.summary.description" class="banner-desc">
          {{ detail.summary.description }}
        </p>
      </div>

      <div class="mf-deadline-box" :class="`urgency-${taskDeadlineMeta.urgency}`">
        <span class="mf-urgency-badge">
          <i class="mf-urgency-dot" />
          {{ taskDeadlineMeta.badgeText }}
        </span>
        <span class="mf-deadline-date">{{ taskDeadlineMeta.dateLabel }}</span>
      </div>
    </section>

    <section class="mf-quick-bar">
      <div class="mf-lock-pills" role="tablist" aria-label="文书进度筛选">
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickFilter === 'all' }"
          @click="quickFilter = 'all'"
        >
          全部文书
          <span class="mf-lock-count">{{ allDocs.length }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickFilter === 'todo' }"
          @click="quickFilter = 'todo'"
        >
          待处理 / 进行中
          <span class="mf-lock-count">{{ pendingDocCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickFilter === 'exportable' }"
          @click="quickFilter = 'exportable'"
        >
          已定稿可导出
          <span class="mf-lock-count">{{ exportableTotalCount }}</span>
        </button>
      </div>

      <div class="mf-quick-controls">
        <el-input
          v-model="keyword"
          placeholder="搜索文书标题..."
          clearable
          style="width: 210px"
        />

        <template v-if="showBatchExportControls">
          <el-checkbox
            :model-value="allExportableSelected"
            :indeterminate="someExportableSelected"
            @change="toggleSelectAllExportable"
          >
            全选定稿
          </el-checkbox>
          <button
            type="button"
            class="mf-cta-btn is-export"
            :disabled="!selectedExportCount || exporting"
            @click="batchExport"
          >
            {{ exporting ? '正在打包...' : `批量导出 ZIP${selectedExportCount ? ` (${selectedExportCount})` : ''}` }}
          </button>
        </template>
      </div>
    </section>

    <section v-if="displayRows.length" class="mf-task-list">
      <article
        v-for="row in displayRows"
        :key="row.id"
        class="mf-doc-card"
        :class="{ 'no-check': !showBatchExportControls }"
      >
        <div v-if="showBatchExportControls" class="doc-check-slot">
          <el-checkbox
            :model-value="selectedIds.has(row.id)"
            :disabled="!isRowExportable(row)"
            @change="(checked) => toggleSelect(row.id, checked)"
          />
        </div>

        <div class="mf-doc-info">
          <div class="mf-doc-meta">
            <span class="task-status-tag" :class="statusClass(row)">
              {{ stageLabel(docStage(row)) }}
            </span>
            <span v-if="hasMyAnnotation(row) && canAnnotateDoc(row)" class="draft-pill">
              已存草稿
            </span>
          </div>
          <h3 class="mf-doc-title">
            {{ row.title }}
          </h3>
        </div>

        <div class="doc-progress-slot">
          <DocStageProgress
            :stage="docStage(row)"
            :workflow-version="detail.summary.workflowVersion ?? 2"
            :stage-label-overrides="reviewerProgressLabelOverrides(row)"
            compact
          />
        </div>

        <div class="mf-task-actions">
          <button
            v-if="canSegmentDoc(row)"
            type="button"
            class="mf-cta-btn"
            @click="$router.push(`/segment/${id}/${row.id}`)"
          >
            {{ segmentDocActionLabel(row) }} →
          </button>
          <button
            v-if="canReviewSegmentation(row)"
            type="button"
            class="mf-cta-btn"
            @click="$router.push(`/segment-review/${id}?docId=${row.id}`)"
          >
            切割裁定 →
          </button>
          <button
            v-if="canAnnotateDoc(row)"
            type="button"
            class="mf-cta-btn"
            @click="$router.push(`/annotate/${id}/${row.id}`)"
          >
            {{ hasMyAnnotation(row) ? '继续标注' : '开始标注' }} →
          </button>
          <button
            v-if="canReview && canReviewerAccessDoc(row) && docStage(row) !== '可导出'"
            type="button"
            class="mf-cta-btn"
            @click="$router.push(`/review/${id}?docId=${row.id}`)"
          >
            {{ reviewerDocHasDraft(row) ? '继续裁定' : '开始裁定' }} →
          </button>
          <button
            v-if="canViewResult(row)"
            type="button"
            class="mf-cta-btn is-export"
            @click="$router.push(`/results/${id}?dataId=${row.id}`)"
          >
            查看结果 / 导出
          </button>
          <span
            v-if="!hasAnyRowButton(row)"
            class="waiting-hint"
          >
            等待协同推进
          </span>
          <button
            v-if="canRevokeSegmentation(row)"
            type="button"
            class="mf-ghost-btn is-danger"
            :disabled="revokingDocId === row.id"
            @click="revokeSegmentation(row)"
          >
            {{ revokingDocId === row.id ? '撤销中...' : '撤销切割裁定' }}
          </button>
        </div>
      </article>
    </section>

    <div v-else class="mf-empty-state">
      <strong>暂无符合筛选条件的文书</strong>
      <span>可切换上方筛选标签查看任务内其他文书。</span>
    </div>
  </div>
</template>

<script setup>
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElLoading, ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { useAuthStore } from '../stores/auth'
import DocStageProgress from '../components/task/DocStageProgress.vue'
import { exportTaskZipBatch, resolveExportAnnotatorId } from '../utils/taskZipExport'
import {
  annotatorSegmentationDocActionLabel,
  canParticipantAnnotateDoc,
  fetchSegmentationStatus,
  hasReviewerDraft,
  isAnnotatorSegmentationSubmitted,
  resolveDocStageForParticipant,
  reviewerCanAccessReview,
  stageLabel
} from '../utils/taskRows'
import { resolveTaskDeadlineMeta } from '../utils/taskDeadline'

const route = useRoute()
const auth = useAuthStore()
const id = route.params.id
const detail = ref(null)
const review = ref(null)
const segmentationReview = ref(null)
const segmentationStatus = ref({})
const keyword = ref('')
const quickFilter = ref('all')
const selectedIds = ref(new Set())
const exporting = ref(false)
const revokingDocId = ref(null)

const canAnnotate = computed(() => detail.value?.annotators.some((u) => u.id === auth.user?.id))
const canReview = computed(() => {
  const userId = auth.user?.id
  if (userId == null) return false
  return Boolean(
    detail.value?.reviewers?.some((reviewer) => reviewer.id === userId) ||
      detail.value?.reviewer?.id === userId
  )
})
const canBatchExport = computed(() => {
  return (
    auth.user?.role === 'admin' ||
    auth.user?.canCreateTask ||
    canAnnotate.value ||
    canReview.value
  )
})
const exportAnnotatorId = computed(() => resolveExportAnnotatorId(detail.value, auth.user))

const participantFlags = computed(() => ({
  isAnnotator: canAnnotate.value,
  isReviewer: canReview.value,
  isCreator: Boolean(auth.user?.canCreateTask),
  userId: auth.user?.id
}))

const allDocs = computed(() => detail.value?.documents || [])

const exportableTotalCount = computed(() =>
  allDocs.value.filter((row) => isRowExportable(row)).length
)
const pendingDocCount = computed(() =>
  allDocs.value.length - exportableTotalCount.value
)
const showBatchExportControls = computed(() =>
  canBatchExport.value && exportableTotalCount.value > 0
)

const taskDeadlineMeta = computed(() =>
  resolveTaskDeadlineMeta(detail.value?.summary, {
    isExportable: allDocs.value.length > 0 && exportableTotalCount.value === allDocs.value.length
  })
)

function getReviewEntry(row) {
  return review.value?.documents?.find((d) => d.document.id === row.id)
}

function getSegmentationReviewEntry(row) {
  return segmentationReview.value?.documents?.find((d) => d.document.id === row.id)
}

function hasSegmentationReviewWork(row) {
  const entry = getSegmentationReviewEntry(row)
  const final = entry?.finalSegmentation
  return Boolean(
    (entry?.submittedAnnotatorCount || 0) > 0 ||
      (final && typeof final === 'object' && !entry?.finalConfirmed)
  )
}

function rawDocStage(row) {
  return row.status || ''
}

function inSegmentationPhase(row) {
  return rawDocStage(row) === '要素切分中' || rawDocStage(row) === '切分待裁定'
}

function docStage(row) {
  if (
    detail.value?.summary?.workflowVersion >= 2 &&
    canReview.value &&
    rawDocStage(row) === '要素切分中' &&
    hasSegmentationReviewWork(row)
  ) {
    return '切分待裁定'
  }
  const annotatorCount = detail.value?.annotators?.length || 0
  return resolveDocStageForParticipant(getReviewEntry(row), {
    annotatorCount,
    documentStatus: row.status,
    segmentationSubmitted: isAnnotatorSegmentationSubmitted(segmentationStatus.value, row.id),
    ...participantFlags.value
  })
}

function canAnnotateDoc(row) {
  if (docStage(row) !== '标注中') return false
  const annotatorCount = detail.value?.annotators?.length || 0
  return canParticipantAnnotateDoc(getReviewEntry(row), {
    annotatorCount,
    documentStatus: row.status,
    ...participantFlags.value
  })
}

function canSegmentDoc(row) {
  if (detail.value?.summary?.workflowVersion < 2 || !canAnnotate.value) return false
  const stage = docStage(row)
  return stage === '要素切分中' ||
    (stage === '切分待裁定' && !isAnnotatorSegmentationSubmitted(segmentationStatus.value, row.id))
}

function segmentDocActionLabel(row) {
  return annotatorSegmentationDocActionLabel(segmentationStatus.value, row.id)
}

function canReviewSegmentation(row) {
  return detail.value?.summary?.workflowVersion >= 2 &&
    canReview.value &&
    inSegmentationPhase(row) &&
    (docStage(row) === '切分待裁定' || hasSegmentationReviewWork(row))
}

function canRevokeSegmentation(row) {
  if (detail.value?.summary?.workflowVersion < 2 || !canReview.value) return false
  const entry = getSegmentationReviewEntry(row)
  return Boolean(entry?.finalConfirmed) && rawDocStage(row) !== '可导出'
}

function canReviewerAccessDoc(row) {
  const annotatorCount = detail.value?.annotators?.length || 0
  return reviewerCanAccessReview(getReviewEntry(row), {
    annotatorCount,
    documentStatus: row.status
  })
}

function reviewerDocHasDraft(row) {
  return hasReviewerDraft(getReviewEntry(row))
}

function reviewerProgressLabelOverrides(row) {
  if (!canReview.value || docStage(row) !== '待裁定') return {}
  const entry = getReviewEntry(row)
  const submitted = entry?.submittedAnnotatorCount ?? 0
  const total = entry?.annotatorCount ?? detail.value?.annotators?.length ?? 0
  return { 待裁定: `裁定中(${submitted}/${total})` }
}

function statusClass(row) {
  const stage = docStage(row)
  if (stage === '可导出') return 'status-done'
  if (stage === '待裁定' || stage === '切分待裁定') return 'status-progress'
  return 'status-wait'
}

function canViewResult(row) {
  if (docStage(row) !== '可导出') return false
  return canAnnotate.value || canReview.value || auth.user?.canCreateTask || auth.user?.role === 'admin'
}

function hasAnyRowButton(row) {
  return Boolean(
    canSegmentDoc(row) ||
    canReviewSegmentation(row) ||
    canAnnotateDoc(row) ||
    (canReview.value && canReviewerAccessDoc(row) && docStage(row) !== '可导出') ||
    canViewResult(row)
  )
}

function hasMyAnnotation(row) {
  const entry = getReviewEntry(row)
  if (!entry || auth.user?.id == null) return false
  const mine = entry.annotatorResults?.find((r) => r.userId === auth.user.id)
  return Boolean(mine?.propositions?.length || mine?.relations?.length)
}

function isRowExportable(row) {
  return docStage(row) === '可导出'
}

const displayRows = computed(() => {
  let rows = [...allDocs.value]
  if (quickFilter.value === 'todo') {
    rows = rows.filter((r) => !isRowExportable(r))
  } else if (quickFilter.value === 'exportable') {
    rows = rows.filter((r) => isRowExportable(r))
  }
  const kw = keyword.value.trim().toLowerCase()
  if (kw) {
    rows = rows.filter((r) => (r.title || '').toLowerCase().includes(kw))
  }
  return rows
})

const exportableRowsInView = computed(() => displayRows.value.filter((row) => isRowExportable(row)))

const allExportableSelected = computed(() => {
  const exportable = exportableRowsInView.value
  return exportable.length > 0 && exportable.every((row) => selectedIds.value.has(row.id))
})

const someExportableSelected = computed(() => {
  const exportable = exportableRowsInView.value
  const selectedInView = exportable.filter((row) => selectedIds.value.has(row.id))
  return selectedInView.length > 0 && selectedInView.length < exportable.length
})

const selectedExportCount = computed(() => {
  let count = 0
  for (const docId of selectedIds.value) {
    const row = allDocs.value.find((d) => d.id === docId)
    if (row && isRowExportable(row)) count += 1
  }
  return count
})

function toggleSelect(docId, checked) {
  const next = new Set(selectedIds.value)
  if (checked) next.add(docId)
  else next.delete(docId)
  selectedIds.value = next
}

function toggleSelectAllExportable(checked) {
  const next = new Set(selectedIds.value)
  for (const row of exportableRowsInView.value) {
    if (checked) next.add(row.id)
    else next.delete(row.id)
  }
  selectedIds.value = next
}

async function runExport(docIds, loadingText = '正在准备导出…') {
  if (!canBatchExport.value || exporting.value || !docIds.length) return

  exporting.value = true
  const loading = ElLoading.service({
    lock: true,
    text: loadingText,
    background: 'rgba(255,255,255,0.75)'
  })

  try {
    const { savedName, exportedCount, skippedCount } = await exportTaskZipBatch({
      review: review.value,
      taskDetail: detail.value,
      docIds,
      annotatorId: exportAnnotatorId.value,
      onProgress: (text) => {
        if (text) loading.setText(text)
      }
    })
    const suffix = skippedCount ? `（已跳过 ${skippedCount} 篇非「可导出」文书）` : ''
    ElMessage.success(`已导出 ${exportedCount} 篇：${savedName}${suffix}`)
  } catch (err) {
    if (err?.name === 'AbortError') return
    ElMessage.error(err?.message || '导出失败')
  } finally {
    loading.close()
    exporting.value = false
  }
}

async function batchExport() {
  if (!selectedExportCount.value) {
    ElMessage.warning('请先勾选已定稿的文书')
    return
  }
  const docIds = [...selectedIds.value].filter((docId) => {
    const row = allDocs.value.find((d) => d.id === docId)
    return row && isRowExportable(row)
  })
  await runExport(docIds, '正在准备批量导出…')
}

async function revokeSegmentation(row) {
  if (!canRevokeSegmentation(row) || revokingDocId.value != null) return
  try {
    await ElMessageBox.confirm(
      '撤销后该文书将回到切割裁定阶段，已有标注会保留为草稿，标注员需在新切割确认后复核并重新提交。',
      '撤销文本切割裁定',
      {
        confirmButtonText: '确认撤销',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    revokingDocId.value = row.id
    await client.post('/segmentation-reviews/revoke', {
      taskId: Number(id),
      dataId: row.id
    })
    ElMessage.success('文本切割裁定已撤销，可重新选择或修改统一切割结果')
    await load()
  } catch (error) {
    if (error === 'cancel' || error === 'close' || error?.message === 'cancel') return
    throw error
  } finally {
    revokingDocId.value = null
  }
}

async function load() {
  const [detailData, reviewData] = await Promise.all([
    client.get(`/tasks/${id}`),
    client.get(`/reviews/${id}`)
  ])
  detail.value = detailData
  notices.viewTask('research', id)
  review.value = reviewData
  segmentationReview.value = null
  if (detailData?.summary?.workflowVersion >= 2 && detailData?.reviewers?.some((reviewer) => reviewer.id === auth.user?.id)) {
    segmentationReview.value = await client.get(`/segmentation-reviews/${id}`)
  }
  segmentationStatus.value = await fetchSegmentationStatus(client, id, detailData, auth.user?.id)
}

onMounted(load)
</script>

<style scoped>
.banner-desc {
  margin: 0;
  font-size: 13.5px;
  color: #5b6b86;
  max-width: 760px;
}

.back-pill {
  align-self: flex-start;
}

.mf-hub-title::before {
  display: none;
}

.doc-check-slot {
  display: flex;
  align-items: center;
  justify-content: center;
}

.draft-pill {
  font-size: 11.5px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
  font-weight: 600;
}

/* 固定动作列宽度，所有按钮等宽等高，保证各行的阶段进度条左端对齐 */
.data-select-hub .mf-task-actions {
  width: 176px;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
}

.data-select-hub .mf-task-actions > .mf-cta-btn,
.data-select-hub .mf-task-actions > .mf-ghost-btn {
  width: 100%;
  padding: 0 12px;
}

.waiting-hint {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #5f6368;
  font-size: 14px;
  font-weight: 500;
}

@media (min-width: 981px) {
  .data-select-hub .mf-doc-card {
    grid-template-columns: auto minmax(0, 1.2fr) minmax(240px, 1fr) 176px;
  }

  .data-select-hub .mf-doc-card.no-check {
    grid-template-columns: minmax(0, 1.2fr) minmax(240px, 1fr) 176px;
  }
}
</style>
