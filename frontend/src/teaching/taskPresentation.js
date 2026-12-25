import { formatShortDeadline, resolveTaskDeadlineMeta } from '../utils/taskDeadline'
import { modeLabels, tagLabels, relationLabels } from './shared'

export const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

export function modeName(mode) {
  const key = Object.keys(trainModeMap).find(key => trainModeMap[key] === mode)
  return modeLabels[key || mode] || mode
}

export function labelFor(code, guide) {
  const labels = [...(guide?.primaryTags || []), ...(guide?.secondaryTags || []), ...(guide?.relationTypes || [])]
  return labels.find(t => (t.shortName || t.code) === code)?.name || tagLabels[code] || relationLabels[code] || code
}

export function taskState(t, role, now = Date.now()) {
  const teacher = role === 'teacher' || role === 'admin'
  if (!teacher && t.status === '已完成') {
    return {
      urgency: 'completed',
      badgeText: '已完成',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '全部文书已完成',
      hasDeadline: Boolean(t.deadline),
      isExpired: false,
      isUrgentOrSoon: false,
      remainingMs: Number.POSITIVE_INFINITY,
      timestamp: t.deadline ? new Date(t.deadline).getTime() : Number.POSITIVE_INFINITY
    }
  }
  if (t.archived) {
    return {
      urgency: 'expired',
      badgeText: '班级已归档',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '历史记录已保留',
      hasDeadline: Boolean(t.deadline),
      isExpired: true,
      isUrgentOrSoon: false,
      remainingMs: Number.NEGATIVE_INFINITY,
      timestamp: t.deadline ? new Date(t.deadline).getTime() : 0
    }
  }
  const meta = resolveTaskDeadlineMeta({ deadline: t.deadline, status: '进行中' }, { now })
  if (t.overdue && !meta.isExpired) {
    return {
      ...meta,
      urgency: 'expired',
      badgeText: '已截止',
      isExpired: true,
      isUrgentOrSoon: false
    }
  }
  return meta
}
