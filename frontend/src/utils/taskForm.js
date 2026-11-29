export function emptyTaskForm() {
  return {
    taskName: '',
    description: '',
    deadline: '',
    segmentationDeadline: '',
    segReminderHours: 24,
    annotReminderHours: 24,
    documentIds: [],
    annotatorIds: [],
    reviewerId: null,
    reviewerIds: [],
    pendingAddReviewerIds: [],
    pendingRemoveReviewerIds: [],
    configId: null
  }
}

export function taskFormFromDetail(
  detail,
  pendingDocuments = [],
  pendingAddAnnotatorIds = [],
  pendingRemoveAnnotatorIds = [],
  pendingRemoveDocumentIds = []
) {
  if (!detail) return emptyTaskForm()
  return {
    taskName: detail.summary?.taskName || '',
    description: detail.summary?.description || '',
    deadline: detail.summary?.deadline || '',
    segmentationDeadline: detail.summary?.segmentationDeadline || '',
    segReminderHours: detail.summary?.segReminderHoursBefore ?? 24,
    annotReminderHours: detail.summary?.annotReminderHoursBefore ?? 24,
    documentIds: (detail.documents || []).map((d) => d.id),
    documents: detail.documents || [],
    pendingDocuments: [...pendingDocuments],
    annotatorIds: (detail.annotators || []).map((u) => u.id),
    pendingAddAnnotatorIds: [...pendingAddAnnotatorIds],
    pendingRemoveAnnotatorIds: [...pendingRemoveAnnotatorIds],
    pendingRemoveDocumentIds: [...pendingRemoveDocumentIds],
    lockedAnnotatorIds: (detail.annotators || []).map((u) => u.id),
    reviewerId: detail.reviewer?.id ?? null,
    reviewerIds: (detail.reviewers || (detail.reviewer ? [detail.reviewer] : [])).map((u) => u.id),
    pendingAddReviewerIds: [],
    pendingRemoveReviewerIds: [],
    configId: detail.configSnapshot?.id ?? null
  }
}
