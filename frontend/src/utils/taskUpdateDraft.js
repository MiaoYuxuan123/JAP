function draftKey(taskId) {
  return `jap_task_update_${taskId}`
}

const emptyDraft = () => ({
  addDocuments: [],
  addAnnotatorIds: [],
  removeAnnotatorIds: [],
  addReviewerIds: [],
  removeReviewerIds: [],
  removeDocumentIds: []
})

export function loadTaskUpdateDraft(taskId) {
  try {
    const raw = sessionStorage.getItem(draftKey(taskId))
    if (!raw) return emptyDraft()
    const parsed = JSON.parse(raw)
    return {
      addDocuments: parsed.addDocuments || [],
      addAnnotatorIds: parsed.addAnnotatorIds || [],
      removeAnnotatorIds: parsed.removeAnnotatorIds || [],
      addReviewerIds: parsed.addReviewerIds || [],
      removeReviewerIds: parsed.removeReviewerIds || [],
      removeDocumentIds: parsed.removeDocumentIds || []
    }
  } catch {
    return emptyDraft()
  }
}

export function saveTaskUpdateDraft(taskId, draft) {
  sessionStorage.setItem(draftKey(taskId), JSON.stringify(draft))
}

export function clearTaskUpdateDraft(taskId) {
  sessionStorage.removeItem(draftKey(taskId))
}

export function draftFromForm(form) {
  return {
    addDocuments: form.pendingDocuments || [],
    addAnnotatorIds: form.pendingAddAnnotatorIds || [],
    removeAnnotatorIds: form.pendingRemoveAnnotatorIds || [],
    addReviewerIds: form.pendingAddReviewerIds || [],
    removeReviewerIds: form.pendingRemoveReviewerIds || [],
    removeDocumentIds: form.pendingRemoveDocumentIds || []
  }
}

function normalizeDeadline(value) {
  return value || ''
}

export function toUpdatePayload(form) {
  return {
    taskName: form.taskName || '',
    description: form.description || '',
    deadline: form.deadline || '',
    segmentationDeadline: form.segmentationDeadline || '',
    segReminderHours: form.segReminderHours ?? 24,
    annotReminderHours: form.annotReminderHours ?? 24,
    addAnnotatorIds: form.pendingAddAnnotatorIds || [],
    removeAnnotatorIds: form.pendingRemoveAnnotatorIds || [],
    addReviewerIds: form.pendingAddReviewerIds || [],
    removeReviewerIds: form.pendingRemoveReviewerIds || [],
    removeDocumentIds: form.pendingRemoveDocumentIds || [],
    documents: (form.pendingDocuments || []).map((doc) => {
      if (doc.sourceType === 'GLOBAL') {
        return { sourceType: 'GLOBAL', globalDocId: doc.globalDocId }
      }
      if (doc.sourceType === 'RECREATE') {
        return {
          sourceType: 'RECREATE',
          globalDocId: doc.globalDocId,
          fileName: doc.fileName,
          extractedText: doc.extractedText
        }
      }
      return {
        sourceType: 'UPLOAD',
        fileName: doc.fileName,
        extractedText: doc.extractedText
      }
    })
  }
}

export function hasConfigChanges(form, summary) {
  if (!form || !summary) return false
  const payload = toUpdatePayload(form)
  return (form.taskName || '') !== (summary.taskName || '')
    || (form.description || '') !== (summary.description || '')
    || normalizeDeadline(form.deadline) !== normalizeDeadline(summary.deadline)
    || normalizeDeadline(form.segmentationDeadline) !== normalizeDeadline(summary.segmentationDeadline)
    || (form.segReminderHours ?? 24) !== (summary.segReminderHoursBefore ?? 24)
    || (form.annotReminderHours ?? 24) !== (summary.annotReminderHoursBefore ?? 24)
    || payload.addAnnotatorIds.length > 0
    || payload.removeAnnotatorIds.length > 0
    || payload.addReviewerIds.length > 0
    || payload.removeReviewerIds.length > 0
    || payload.removeDocumentIds.length > 0
    || payload.documents.length > 0
}

export function hasDeadlineOnlyChanges(form, summary) {
  if (!form || !summary) return false
  const payload = toUpdatePayload(form)
  const hasDeadlineChange = normalizeDeadline(form.segmentationDeadline) !== normalizeDeadline(summary.segmentationDeadline)
    || normalizeDeadline(form.deadline) !== normalizeDeadline(summary.deadline)
  const hasNoOtherChanges = (form.taskName || '') === (summary.taskName || '')
    && (form.description || '') === (summary.description || '')
    && (form.segReminderHours ?? 24) === (summary.segReminderHoursBefore ?? 24)
    && (form.annotReminderHours ?? 24) === (summary.annotReminderHoursBefore ?? 24)
    && payload.addAnnotatorIds.length === 0
    && payload.removeAnnotatorIds.length === 0
    && payload.addReviewerIds.length === 0
    && payload.removeReviewerIds.length === 0
    && payload.removeDocumentIds.length === 0
    && payload.documents.length === 0
  return hasDeadlineChange && hasNoOtherChanges
}

export function isFutureDeadline(deadline, segmentationDeadline) {
  const dl = deadline && new Date(deadline) > new Date()
  const segDl = segmentationDeadline && new Date(segmentationDeadline) > new Date()
  if (!deadline && !segmentationDeadline) return false
  if (deadline && segmentationDeadline) return dl || segDl
  return deadline ? dl : segDl
}
