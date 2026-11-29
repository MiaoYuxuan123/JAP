/**
 * 任务列表与文书状态工具（统一入口）
 *
 * 三阶段：标注中 → 待裁定 → 可导出
 * - 标注员视角：本人提交后 → 待裁定
 * - 裁定者视角：任意标注员提交后可提前进入裁定界面暂存草稿；全员提交后可确认最终裁定
 * - 任务进入「可导出」后，参与者操作按钮统一为「查看结果/导出」
 * - 任务目录操作按钮由 creatorActions / participantActions 按角色与阶段生成
 */

// ── 工作流阶段（进度条 / 统计） ────────────────────────

export const WORKFLOW_STAGES_V2 = ['要素切分中', '切分待裁定', '标注中', '待裁定', '可导出']
export const WORKFLOW_STAGES_V1 = ['标注中', '待裁定', '可导出']

/** 进度条节点展示文案（与内部阶段值解耦） */
export const STAGE_PROGRESS_LABELS = {
  要素切分中: '文本切割中',
  切分待裁定: '切割裁定中',
  标注中: '标注中',
  待裁定: '裁定中',
  可导出: '可导出'
}

export function getWorkflowStages(workflowVersion) {
  return workflowVersion >= 2 ? WORKFLOW_STAGES_V2 : WORKFLOW_STAGES_V1
}

export function stageProgressLabel(stage) {
  return STAGE_PROGRESS_LABELS[normalizeDocStatus(stage)] || normalizeDocStatus(stage)
}

export function stageProgressIndex(stage, workflowVersion = 2) {
  const stages = getWorkflowStages(workflowVersion)
  const idx = stages.indexOf(normalizeDocStatus(stage))
  return idx >= 0 ? idx : 0
}

/** 统计任务内各阶段文书数量（创建者 / 客观视角） */
export function countDocumentsByStage(taskDetail, review = null) {
  const workflowVersion = taskDetail?.summary?.workflowVersion ?? 2
  const stages = getWorkflowStages(workflowVersion)
  const counts = Object.fromEntries(stages.map((s) => [s, 0]))
  const docs = taskDetail?.documents || []
  const annotatorCount = taskDetail?.annotators?.length || 0
  const reviewDocs = review?.documents || []

  for (const doc of docs) {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    const stage = resolveDocStage(entry, {
      annotatorCount,
      documentStatus: doc.status,
      viewerRole: 'reviewer'
    })
    const normalized = normalizeDocStatus(stage)
    if (Object.prototype.hasOwnProperty.call(counts, normalized)) {
      counts[normalized] += 1
    }
  }

  return { stages, counts }
}

/** 任务列表：各阶段文书数量一行文案 */
export function formatDocumentStageCounts(taskDetail, review = null) {
  const { stages, counts } = countDocumentsByStage(taskDetail, review)
  return stages.map((stage) => `${stageProgressLabel(stage)} ${counts[stage]}`).join(' · ')
}

// ── 状态判定 ──────────────────────────────────────────

export function normalizeDocStatus(status) {
  if (!status || status === '待标注' || status === '已标注') return '标注中'
  if (status === '已裁定') return '可导出'
  if (status === '要素切分中' || status === '切分待裁定') return status
  if (status === '标注中' || status === '待裁定' || status === '可导出') return status
  return '标注中'
}

export function isDocExportable(docEntry) {
  if (!docEntry) return false
  const final = docEntry.finalResult
  return Boolean(
    final &&
      typeof final === 'object' &&
      final.propositions &&
      final.finalResult !== false
  )
}

export function isAnnotatorSubmitted(reviewEntry, userId) {
  if (!reviewEntry || userId == null) return false
  const mine = reviewEntry.annotatorResults?.find((r) => r.userId === userId)
  return Boolean(mine && (mine.propositions?.length || mine.relations?.length) && !mine.draft)
}

export function countSubmittedAnnotators(reviewEntry) {
  return (reviewEntry?.annotatorResults || []).filter(
    (r) => (r.propositions?.length || r.relations?.length) && !r.draft
  ).length
}

export function hasAnyAnnotatorSubmitted(reviewEntry) {
  return countSubmittedAnnotators(reviewEntry) > 0
}

export function allAnnotatorsSubmitted(reviewEntry, annotatorCount) {
  return annotatorCount > 0 && countSubmittedAnnotators(reviewEntry) >= annotatorCount
}

export function hasReviewerDraft(reviewEntry) {
  const final = reviewEntry?.finalResult
  return Boolean(
    final &&
      typeof final === 'object' &&
      final.propositions &&
      final.finalResult === false
  )
}

/** 裁定者是否可进入该文书的裁定界面（含提前介入） */
export function reviewerCanAccessReview(reviewEntry, options = {}) {
  const { annotatorCount = 0, documentStatus = '' } = options
  if (!reviewEntry || isDocExportable(reviewEntry)) return false
  if (['要素切分中', '切分待裁定'].includes(normalizeDocStatus(documentStatus))) return false
  if (normalizeDocStatus(documentStatus) === '待裁定') return true
  if (hasReviewerDraft(reviewEntry)) return true
  if (allAnnotatorsSubmitted(reviewEntry, annotatorCount)) return true
  return hasAnyAnnotatorSubmitted(reviewEntry)
}

/** 单篇文书阶段（数据列表用） */
export function resolveDocStage(reviewEntry, options = {}) {
  const {
    annotatorCount = 0,
    documentStatus = '',
    viewerRole = 'annotator',
    userId = null,
    segmentationSubmitted = null
  } = options

  const stored = normalizeDocStatus(documentStatus)
  if (stored === '要素切分中' || stored === '切分待裁定') {
    if (viewerRole === 'annotator' && stored === '切分待裁定' && segmentationSubmitted === false) {
      return '要素切分中'
    }
    return stored
  }
  if (stored === '可导出' || isDocExportable(reviewEntry)) return '可导出'

  if (stored === '待裁定') {
    return '待裁定'
  }

  if (viewerRole === 'annotator') {
    return isAnnotatorSubmitted(reviewEntry, userId) ? '待裁定' : '标注中'
  }

  const final = reviewEntry?.finalResult
  if (final && typeof final === 'object' && final.propositions) {
    return '待裁定'
  }

  if (allAnnotatorsSubmitted(reviewEntry, annotatorCount)) return '待裁定'
  if (hasAnyAnnotatorSubmitted(reviewEntry)) return '待裁定'

  return '标注中'
}

/**
 * 数据列表等场景：按参与者实际身份解析文书阶段。
 * 双角色（标注者兼裁定者）始终按本人标注视角：未提交前保持「标注中」，
 * 避免因其他标注者已提交而提前落入裁定者视角的「待裁定」，导致无法标注、任务卡死。
 * 裁定入口由 reviewerCanAccessReview 独立控制，不依赖此处阶段文案。
 */
export function resolveDocStageForParticipant(reviewEntry, options = {}) {
  const {
    annotatorCount = 0,
    documentStatus = '',
    userId = null,
    isAnnotator = false,
    isReviewer = false,
    isCreator = false,
    segmentationSubmitted = null
  } = options
  const base = { annotatorCount, documentStatus, userId, segmentationSubmitted }

  if (isAnnotator && isReviewer) {
    return resolveDocStage(reviewEntry, { ...base, viewerRole: 'annotator' })
  }

  if (isReviewer || isCreator) {
    return resolveDocStage(reviewEntry, { ...base, viewerRole: 'reviewer' })
  }

  return resolveDocStage(reviewEntry, { ...base, viewerRole: 'annotator' })
}

/** 标注员是否仍可编辑该文书（本人未提交） */
export function canParticipantAnnotateDoc(reviewEntry, options = {}) {
  const { isAnnotator = false, annotatorCount = 0, documentStatus = '', userId = null } = options
  if (!isAnnotator || userId == null) return false
  return (
    resolveDocStage(reviewEntry, {
      annotatorCount,
      documentStatus,
      userId,
      viewerRole: 'annotator'
    }) === '标注中'
  )
}

/** 标注员在整个任务下的阶段（任务目录用） */
export function resolveAnnotatorTaskStage(taskDetail, review, userId) {
  if (taskDetail?.summary?.status === '可导出') return '可导出'

  const docs = taskDetail?.documents || []
  if (!docs.length || userId == null) return '标注中'

  const storedStages = docs.map((doc) => {
    const stored = normalizeDocStatus(doc.status)
    if (stored === '切分待裁定'
      && !isAnnotatorSegmentationSubmitted(taskDetail?._segmentationStatus, doc.id)) {
      return '要素切分中'
    }
    return stored
  })
  if (storedStages.some((stage) => stage === '要素切分中')) return '要素切分中'
  if (storedStages.some((stage) => stage === '切分待裁定')) return '切分待裁定'

  const reviewDocs = review?.documents || []
  const allDone = docs.every((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return isAnnotatorSubmitted(entry, userId)
      || normalizeDocStatus(doc.status) === '待裁定'
      || normalizeDocStatus(doc.status) === '可导出'
  })

  return allDone ? '待裁定' : '标注中'
}

function countAnnotatorSubmittedDocs(taskDetail, review, userId) {
  const docs = taskDetail?.documents || []
  if (!docs.length || userId == null) return 0
  const reviewDocs = review?.documents || []
  return docs.filter((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return isAnnotatorSubmitted(entry, userId)
  }).length
}

function countDocsReadyForArbitration(taskDetail, review) {
  const docs = taskDetail?.documents || []
  const annotatorCount = taskDetail?.annotators?.length || 0
  if (!docs.length || !annotatorCount) return 0
  const reviewDocs = review?.documents || []
  return docs.filter((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return reviewerCanAccessReview(entry, {
      annotatorCount,
      documentStatus: doc.status
    })
  }).length
}

function countDocsReadyForSegmentationReview(taskDetail) {
  const docs = taskDetail?.documents || []
  if (!docs.length) return 0
  return docs.filter((doc) => segmentationReviewStage(taskDetail, doc) === '切分待裁定').length
}

function segmentationReviewEntry(taskDetail, docId) {
  return taskDetail?._segmentationReview?.documents?.find((entry) => entry.document.id === docId)
}

function hasSegmentationReviewWork(taskDetail, doc) {
  const entry = segmentationReviewEntry(taskDetail, doc.id)
  const final = entry?.finalSegmentation
  return Boolean(
    (entry?.submittedAnnotatorCount || 0) > 0 ||
      (final && typeof final === 'object' && !entry?.finalConfirmed)
  )
}

function segmentationReviewStage(taskDetail, doc) {
  const stored = normalizeDocStatus(doc?.status)
  if (stored === '要素切分中' && hasSegmentationReviewWork(taskDetail, doc)) {
    return '切分待裁定'
  }
  return stored
}

function countExportableDocs(taskDetail, review) {
  const docs = taskDetail?.documents || []
  const annotatorCount = taskDetail?.annotators?.length || 0
  if (!docs.length) return 0
  const reviewDocs = review?.documents || []
  return docs.filter((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return resolveDocStage(entry, {
      annotatorCount,
      documentStatus: doc.status,
      viewerRole: 'reviewer'
    }) === '可导出'
  }).length
}

/** 裁定者在整个任务下的阶段（按每条文书独立汇总） */
export function resolveReviewerTaskStage(taskDetail, review, userId = null) {
  const docs = taskDetail?.documents || []
  if (!docs.length) return taskDetail?.summary?.status || '标注中'

  const storedStages = docs.map((doc) => segmentationReviewStage(taskDetail, doc))
  if (storedStages.some((stage) => stage === '切分待裁定')) return '切分待裁定'
  if (storedStages.some((stage) => stage === '要素切分中')) return '要素切分中'

  const annotatorCount = taskDetail?.annotators?.length || 0
  const reviewDocs = review?.documents || []
  const stages = docs.map((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return resolveDocStage(entry, {
      annotatorCount,
      documentStatus: doc.status,
      viewerRole: 'reviewer'
    })
  })

  if (stages.every((s) => s === '可导出')) return '可导出'
  if (stages.some((s) => s === '待裁定')) return '待裁定'
  if (stages.some((s) => s === '可导出')) return '待裁定'
  const hasAccessible = docs.some((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return reviewerCanAccessReview(entry, {
      annotatorCount,
      documentStatus: doc.status
    })
  })
  if (hasAccessible) return '待裁定'
  return '标注中'
}

// ── 展示文案 ──────────────────────────────────────────

function combineParticipantStage(...stages) {
  const order = { 标注中: 0, 待裁定: 1, 可导出: 2 }
  return stages.reduce((earliest, stage) =>
    (order[stage] ?? 0) < (order[earliest] ?? 0) ? stage : earliest
  )
}

/** 当前访问者在任务中的身份列表（可含标注 + 裁定） */
export function resolveTaskViewerRoles(detail, user) {
  const userId = user?.id
  const roles = []

  if (detail?.annotators?.some((u) => u.id === userId)) {
    roles.push({ role: 'annotate', roleLabel: '标注', roleClass: 'role-annotate' })
  }
  if (detail?.reviewers?.some((u) => u.id === userId) || detail?.reviewer?.id === userId) {
    roles.push({ role: 'arbitrate', roleLabel: '裁定', roleClass: 'role-arbitrate' })
  }
  if (!roles.length && user?.canCreateTask) {
    roles.push({ role: 'creator', roleLabel: '创建者', roleClass: 'role-creator' })
  }
  if (!roles.length && user?.role === 'admin') {
    roles.push({ role: 'admin', roleLabel: '管理员', roleClass: 'role-creator' })
  }
  if (!roles.length) {
    roles.push({ role: 'annotate', roleLabel: '标注', roleClass: 'role-annotate' })
  }
  return roles
}

/** 当前访问者在任务中的主身份（兼容旧用法） */
export function resolveTaskViewerRole(detail, user) {
  return resolveTaskViewerRoles(detail, user)[0]
}

/** 三阶段对应的标签样式 */
export function stageDisplay(stage) {
  if (stage === '可导出') return { label: '可导出', type: 'done' }
  if (stage === '切分待裁定') return { label: '切割裁定中', type: 'progress' }
  if (stage === '要素切分中') return { label: '文本切割中', type: 'wait' }
  if (stage === '待裁定') return { label: '待裁定', type: 'progress' }
  return { label: '标注中', type: 'wait' }
}

export function stageLabel(stage) {
  return stageDisplay(stage).label
}

export function annotateInfo(detail, review, userId) {
  const total = detail?.documents?.length || detail?.summary?.documentCount || 0
  if (!total) return '暂无数据'
  if (detail?.summary?.workflowVersion >= 2) {
    const segmenting = (detail?.documents || []).filter((d) => normalizeDocStatus(d.status) === '要素切分中').length
    const waiting = (detail?.documents || []).filter((d) => normalizeDocStatus(d.status) === '切分待裁定').length
    if (segmenting) return `待切割 ${segmenting} / 共 ${total}`
    if (waiting) return `等待切割裁定 ${waiting} 篇`
  }
  const completed = countAnnotatorSubmittedDocs(detail, review, userId)
  return `已完成 ${completed} / 共 ${total}`
}

export function arbitrateInfo(detail, review, userId = null) {
  const stage = resolveReviewerTaskStage(detail, review, userId)
  if (stage === '可导出') return '争议已全部裁定'
  if (stage === '要素切分中') return '等待文本切割提交...'
  if (stage === '切分待裁定') return '有文书待切割裁定'

  const total = detail?.documents?.length || detail?.summary?.documentCount || 0
  const pending = countDocsReadyForArbitration(detail, review)
  const exportable = countExportableDocs(detail, review)

  if (pending > 0) return `待裁决 ${pending} 条`
  if (exportable > 0 && exportable < total) return `已裁定 ${exportable} / 共 ${total}`
  return '等待标注完成...'
}

// ── 参与者任务列表 ────────────────────────────────────

export function buildParticipantRows(tasks, details, userId) {
  const rows = []
  const currentUser = typeof userId === 'object' ? userId : { id: userId }
  const currentUserId = currentUser?.id
  const sameUser = (value) => String(value ?? '') === String(currentUserId ?? '')
  for (const task of tasks) {
    const detail = details[task.taskId]
    const review = detail?._review
    const matchedAnnotator = detail?.annotators?.some((u) => sameUser(u.id))
    const matchedReviewer = detail?.reviewers?.some((u) => sameUser(u.id)) || sameUser(detail?.reviewer?.id)
    const inferredReviewer = !matchedReviewer && currentUser?.realName && task?.reviewerName === currentUser.realName
    const shouldFallbackAsAnnotator = detail && !matchedAnnotator && !matchedReviewer && !inferredReviewer
    const isAnnotator = matchedAnnotator || shouldFallbackAsAnnotator
    const isReviewer = matchedReviewer || inferredReviewer
    if (!isAnnotator && !isReviewer) continue

    const roles = []
    const stages = []
    const infoParts = []
    let infoType = 'normal'

    if (isAnnotator) {
      roles.push({ role: 'annotate', roleLabel: '标注' })
      const personalStage = resolveAnnotatorTaskStage(detail, review, currentUserId)
      stages.push(personalStage)
      infoParts.push(`标注 ${annotateInfo(detail, review, currentUserId)}`)
    }
    if (isReviewer) {
      roles.push({ role: 'arbitrate', roleLabel: '裁定' })
      const reviewerStage = resolveReviewerTaskStage(detail, review, currentUserId)
      stages.push(reviewerStage)
      const info = arbitrateInfo(detail, review, currentUserId)
      infoParts.push(`裁定 ${info}`)
      if (reviewerStage === '待裁定' && info.includes('待裁决')) {
        infoType = 'warn'
      } else if (reviewerStage === '标注中' && infoType !== 'warn') {
        infoType = 'muted'
      }
    }

    const row = {
      key: String(task.taskId),
      taskId: task.taskId,
      taskName: task.taskName,
      roles,
      status: stageDisplay(combineParticipantStage(...stages)),
      personalStage: combineParticipantStage(...stages),
      info: infoParts.join('；'),
      infoType,
      detail
    }
    if (isParticipantFullyDeadlineBlocked(row, currentUserId)) {
      row.infoType = 'expired'
      row.info = '任务已截止'
    }
    rows.push(row)
  }
  return rows
}

export function participantRowStage(row) {
  return row.personalStage || row.detail?.summary?.status || '标注中'
}

function hasAnnotatorDraft(entry, userId) {
  if (!entry || userId == null) return false
  const mine = entry.annotatorResults?.find((r) => r.userId === userId)
  return Boolean(mine?.propositions?.length || mine?.relations?.length)
}

/** 标注员是否已提交指定文书的文本切割（需 detail._segmentationStatus） */
export function isAnnotatorSegmentationSubmitted(segmentationStatus, docId) {
  if (!segmentationStatus || docId == null) return false
  return Boolean(segmentationStatus[docId])
}

/** 标注员在文本切割阶段是否仍有待提交文书 */
export function annotatorHasPendingSegmentation(detail, segmentationStatus, userId) {
  if (!detail || userId == null) return true
  const segmentingDocs = (detail.documents || []).filter((doc) => {
    const stage = normalizeDocStatus(doc.status)
    return stage === '要素切分中' || stage === '切分待裁定'
  })
  if (!segmentingDocs.length) return false
  return segmentingDocs.some((doc) => !isAnnotatorSegmentationSubmitted(segmentationStatus, doc.id))
}

/** 标注员文本切割操作按钮文案 */
export function annotatorSegmentationActionLabel(detail, segmentationStatus, userId, stage) {
  if (stage === '切分待裁定') return '查看我的切割'
  if (stage === '要素切分中') {
    return annotatorHasPendingSegmentation(detail, segmentationStatus, userId)
      ? '开始/继续切割'
      : '查看我的切割'
  }
  return '开始/继续切割'
}

/** 单篇文书文本切割操作按钮文案（数据列表用） */
export function annotatorSegmentationDocActionLabel(segmentationStatus, docId) {
  return isAnnotatorSegmentationSubmitted(segmentationStatus, docId)
    ? '查看我的切割'
    : '开始/继续切割'
}

/** 拉取标注员在各文书上的文本切割提交状态 */
export async function fetchSegmentationStatus(client, taskId, detail, userId) {
  if (!detail || detail.summary?.workflowVersion < 2 || userId == null) return {}
  const isAnnotator = detail.annotators?.some((u) => u.id === userId)
  if (!isAnnotator) return {}

  const status = {}
  for (const doc of detail.documents || []) {
    const docStage = normalizeDocStatus(doc.status)
    if (docStage === '要素切分中' || docStage === '切分待裁定') {
      try {
        const data = await client.get(`/segmentations/tasks/${taskId}/items/${doc.id}`)
        const seg = data?.segmentation
        status[doc.id] = Boolean(seg?.propositions?.length && !seg?.draft)
      } catch {
        status[doc.id] = false
      }
    }
  }
  return status
}

/** 标注员下一份待标注文书（优先有草稿的） */
export function findAnnotatorWorkDoc(detail, review, userId) {
  const docs = detail?.documents || []
  if (!docs.length || userId == null) return null

  const reviewDocs = review?.documents || []
  const annotatorCount = detail?.annotators?.length || 0
  let fallback = null

  for (const doc of docs) {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    const stage = resolveDocStage(entry, {
      annotatorCount,
      documentStatus: doc.status,
      viewerRole: 'annotator',
      userId
    })
    if (stage !== '标注中') continue

    const hasWork = hasAnnotatorDraft(entry, userId)
    if (hasWork) return { docId: doc.id, hasWork: true }
    if (!fallback) fallback = { docId: doc.id, hasWork: false }
  }
  return fallback
}

/** 裁定者下一份待裁定文书（优先有进行中裁定的） */
export function findReviewerWorkDoc(detail, review) {
  const docs = detail?.documents || []
  if (!docs.length) return null

  const reviewDocs = review?.documents || []
  const annotatorCount = detail?.annotators?.length || 0
  let fallback = null

  for (const doc of docs) {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    if (!reviewerCanAccessReview(entry, { annotatorCount, documentStatus: doc.status })) continue

    const inProgress = hasReviewerDraft(entry)
    if (inProgress) return { docId: doc.id, inProgress: true }
    if (!fallback) fallback = { docId: doc.id, inProgress: false }
  }
  return fallback
}

/**
 * 任务是否处于可导出阶段（用于任务目录操作按钮）
 * - 创建者行：status 为字符串
 * - 参与者行：status 为 stageDisplay 对象，需看 summary / 各角色阶段
 */
export function taskIsExportable(taskOrRow, userId = null) {
  const detail = taskOrRow?.detail
  const review = detail?._review

  if (detail?.summary?.status === '可导出') return true

  if (typeof taskOrRow?.status === 'string' && taskOrRow.status === '可导出') return true

  if (taskOrRow?.personalStage === '可导出') return true

  const displayStatus = taskOrRow?.status?.label
  if (displayStatus === '可导出') return true

  if (userId != null && detail) {
    const roles = taskOrRow.roles || []
    if (
      roles.some((r) => r.role === 'annotate') &&
      resolveAnnotatorTaskStage(detail, review, userId) === '可导出'
    ) {
      return true
    }
    if (
      roles.some((r) => r.role === 'arbitrate') &&
      resolveReviewerTaskStage(detail, review) === '可导出'
    ) {
      return true
    }
  }

  return false
}

/** 任务内是否存在进行中的标注草稿 */
export function annotatorHasInProgressWork(detail, review, userId) {
  const docs = detail?.documents || []
  if (!docs.length || userId == null) return false
  const reviewDocs = review?.documents || []
  const annotatorCount = detail?.annotators?.length || 0
  return docs.some((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    const stage = resolveDocStage(entry, {
      annotatorCount,
      documentStatus: doc.status,
      viewerRole: 'annotator',
      userId
    })
    return stage === '标注中' && hasAnnotatorDraft(entry, userId)
  })
}

/** 任务内是否存在进行中的裁定草稿 */
export function reviewerHasInProgressWork(detail, review) {
  const docs = detail?.documents || []
  if (!docs.length) return false
  const reviewDocs = review?.documents || []
  const annotatorCount = detail?.annotators?.length || 0
  return docs.some((doc) => {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)
    return reviewerCanAccessReview(entry, {
      annotatorCount,
      documentStatus: doc.status
    }) && hasReviewerDraft(entry)
  })
}

const SEGMENTATION_STAGES = ['要素切分中']

function resolveActiveDeadline(summary) {
  if (!summary) return null
  if (summary.status === '可导出') return null
  if (SEGMENTATION_STAGES.includes(summary.status)) {
    return summary.segmentationDeadline || summary.deadline
  }
  return summary.deadline
}

function isPastDeadline(deadline) {
  if (!deadline) return false
  return new Date(deadline) < new Date()
}

/** 标注 / 切割裁定 / 标注裁定：受标注截止时间约束 */
export function isAnnotationDeadlineExpired(summary) {
  if (!summary || summary.status === '可导出') return false
  return isPastDeadline(summary.deadline)
}

/** 提交文本切割：受切割截止时间约束 */
export function isSegmentationDeadlineExpired(summary) {
  if (!summary || summary.status === '可导出') return false
  return isPastDeadline(summary.segmentationDeadline || summary.deadline)
}

function isActionDeadlineExpired(actionType, summary) {
  if (actionType === 'segment') return isSegmentationDeadlineExpired(summary)
  if (actionType === 'segment-review' || actionType === 'annotate' || actionType === 'arbitrate') {
    return isAnnotationDeadlineExpired(summary)
  }
  return false
}

/** 按任务当前状态对应的阶段截止时间（创建者「已截止」判定） */
export function isTaskExpired(row) {
  return isPastDeadline(resolveActiveDeadline(row?.detail?.summary))
}

export function isTaskExpiredFromDetail(detail) {
  return isPastDeadline(resolveActiveDeadline(detail?.summary))
}

/** 参与者当前可做操作是否全部被对应阶段截止时间挡住 */
export function isParticipantFullyDeadlineBlocked(row, userId) {
  const summary = row?.detail?.summary
  const docActions = collectParticipantDocActions(row?.detail, row?.detail?._review, row?.roles || [], userId)
  if (docActions.length) {
    return docActions.every((action) => isActionDeadlineExpired(action.type, summary))
  }
  return isTaskExpired(row)
}

const PARTICIPANT_ACTION_LABEL_PRIORITY = {
  segment: ['开始/继续切割', '查看我的切割'],
  'segment-review': ['开始切割裁定'],
  annotate: ['继续标注', '开始标注'],
  arbitrate: ['继续裁定', '开始裁定'],
  export: ['查看结果/导出']
}

/** 从同类型文书操作中选取任务列表展示文案 */
export function pickPreferredActionLabel(type, labels) {
  for (const candidate of PARTICIPANT_ACTION_LABEL_PRIORITY[type] || []) {
    if (labels.includes(candidate)) return candidate
  }
  return labels[0]
}

function resolveAnnotatorDocAction(detail, reviewEntry, doc, userId, annotatorCount) {
  const stage = resolveDocStage(reviewEntry, {
    annotatorCount,
    documentStatus: doc.status,
    viewerRole: 'annotator',
    userId,
    segmentationSubmitted: isAnnotatorSegmentationSubmitted(detail?._segmentationStatus, doc.id)
  })

  if (stage === '要素切分中' || stage === '切分待裁定') {
    const label = stage === '切分待裁定'
      ? '查看我的切割'
      : annotatorSegmentationDocActionLabel(detail?._segmentationStatus, doc.id)
    return { type: 'segment', label }
  }

  if (stage === '标注中' && canParticipantAnnotateDoc(reviewEntry, {
    isAnnotator: true,
    annotatorCount,
    documentStatus: doc.status,
    userId
  })) {
    return {
      type: 'annotate',
      label: hasAnnotatorDraft(reviewEntry, userId) ? '继续标注' : '开始标注'
    }
  }

  return null
}

function resolveReviewerDocAction(detail, reviewEntry, doc, annotatorCount, userId = null) {
  const stored = segmentationReviewStage(detail, doc)

  if (stored === '切分待裁定') {
    return { type: 'segment-review', label: '开始切割裁定' }
  }

  if (!reviewerCanAccessReview(reviewEntry, { annotatorCount, documentStatus: doc.status })) {
    return null
  }

  const stage = resolveDocStage(reviewEntry, {
    annotatorCount,
    documentStatus: doc.status,
    viewerRole: 'reviewer'
  })

  if (stage === '可导出' || stored === '要素切分中' || stored === '切分待裁定') {
    return null
  }

  return {
    type: 'arbitrate',
    label: hasReviewerDraft(reviewEntry) ? '继续裁定' : '开始裁定'
  }
}

/** 汇总任务内各文书上当前参与者可执行的操作 */
export function collectParticipantDocActions(detail, review, roles, userId) {
  const docs = detail?.documents || []
  const reviewDocs = review?.documents || []
  const annotatorCount = detail?.annotators?.length || 0
  const actions = []

  for (const doc of docs) {
    const entry = reviewDocs.find((d) => d.document.id === doc.id)

    if (roles.some((r) => r.role === 'annotate')) {
      const action = resolveAnnotatorDocAction(detail, entry, doc, userId, annotatorCount)
      if (action) actions.push(action)
    }

    if (roles.some((r) => r.role === 'arbitrate')) {
      const action = resolveReviewerDocAction(detail, entry, doc, annotatorCount, userId)
      if (action) actions.push(action)
    }
  }

  return actions
}

function consolidateParticipantActions(docActions, dataRoute) {
  const detailAction = { label: '查看详情', color: 'green', route: dataRoute }
  const dataListAction = { label: '进入数据列表', color: 'green', route: dataRoute }

  if (!docActions.length) return [detailAction]

  const types = new Set(docActions.map((action) => action.type))
  if (types.size > 1) return [dataListAction]

  const type = docActions[0].type
  const label = pickPreferredActionLabel(type, docActions.map((action) => action.label))
  return [{
    label,
    color: type === 'export' ? 'green' : 'orange',
    route: dataRoute
  }]
}

/** 参与者任务目录操作（标注员 / 裁定者） */
export function participantActions(row, userId) {
  const taskId = row.taskId
  const detail = row.detail
  const review = detail?._review
  const roles = row.roles || []
  const dataRoute = `/tasks/${taskId}/data`
  const detailAction = { label: '查看详情', color: 'green', route: dataRoute }
  const summary = detail?.summary

  if (taskIsExportable(row, userId)) {
    return [
      {
        label: '查看结果/导出',
        color: 'green',
        route: dataRoute
      }
    ]
  }

  const docActions = collectParticipantDocActions(detail, review, roles, userId)
    .filter((action) => !isActionDeadlineExpired(action.type, summary))
  return consolidateParticipantActions(docActions, dataRoute)
}

/** @deprecated 使用 participantActions */
export function participantAction(row, userId) {
  return participantActions(row, userId)[0] || null
}

/** 创建者任务目录操作 */
export function creatorActions(task) {
  const base = []
  if (taskIsExportable(task)) {
    base.push({
      label: '查看结果/导出',
      color: 'green',
      route: `/tasks/${task.taskId}/data`
    })
  } else {
    base.push({ label: '查看详情', color: 'green', route: `/tasks/${task.taskId}/data` })
  }
  base.push({ label: '删除任务', color: 'red', action: 'delete', taskId: task.taskId, taskName: task.taskName })
  return base
}

/** @deprecated 使用 creatorActions */
export function creatorAction(task) {
  return creatorActions(task)[0]
}
