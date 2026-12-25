/**
 * 多人协同标注任务截止日期与紧迫度计算工具
 * 让用户一眼识别截止日期、剩余时间与优先处理顺序
 */

const MS_PER_MINUTE = 60 * 1000
const MS_PER_HOUR = 60 * MS_PER_MINUTE
const MS_PER_DAY = 24 * MS_PER_HOUR

/**
 * 格式化截止日期为直观短格式（同年省去冗余秒数，跨年保留年份）
 */
export function formatShortDeadline(raw) {
  if (!raw) return '长期开放'
  const date = new Date(raw)
  if (Number.isNaN(date.getTime())) return '长期开放'

  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const month = pad(date.getMonth() + 1)
  const day = pad(date.getDate())
  const hours = pad(date.getHours())
  const mins = pad(date.getMinutes())

  if (date.getFullYear() !== now.getFullYear()) {
    return `${date.getFullYear()}-${month}-${day} ${hours}:${mins}`
  }
  return `${month}-${day} ${hours}:${mins}`
}

/**
 * 解析当前任务所处阶段对应的有效截止时间与紧迫度元数据
 * urgency: 'completed' | 'urgent' | 'soon' | 'normal' | 'expired' | 'none'
 */
export function resolveTaskDeadlineMeta(summary, options = {}) {
  const { isExportable = false, personalStage = '' } = options
  const status = personalStage || summary?.status || '标注中'

  if (isExportable || summary?.status === '可导出' || status === '可导出') {
    const refDeadline = summary?.deadline || summary?.segmentationDeadline
    return {
      urgency: 'completed',
      badgeText: '已定稿可导出',
      dateLabel: refDeadline ? `原截止 ${formatShortDeadline(refDeadline)}` : '全部文书已完成裁定',
      hasDeadline: Boolean(refDeadline),
      isExpired: false,
      isUrgentOrSoon: false,
      remainingMs: Number.POSITIVE_INFINITY,
      timestamp: refDeadline ? new Date(refDeadline).getTime() : Number.POSITIVE_INFINITY
    }
  }

  const inSegStage = status === '要素切分中' || summary?.status === '要素切分中'
  const activeRaw = inSegStage
    ? (summary?.segmentationDeadline || summary?.deadline)
    : (summary?.deadline || summary?.segmentationDeadline)
  const prefix = inSegStage && summary?.segmentationDeadline ? '切割截止' : '截止'

  if (!activeRaw) {
    return {
      urgency: 'none',
      badgeText: '长期开放',
      dateLabel: '未设强制截止时间',
      hasDeadline: false,
      isExpired: false,
      isUrgentOrSoon: false,
      remainingMs: Number.POSITIVE_INFINITY,
      timestamp: Number.POSITIVE_INFINITY
    }
  }

  const target = new Date(activeRaw)
  const ts = target.getTime()
  if (Number.isNaN(ts)) {
    return {
      urgency: 'none',
      badgeText: '长期开放',
      dateLabel: '未设强制截止时间',
      hasDeadline: false,
      isExpired: false,
      isUrgentOrSoon: false,
      remainingMs: Number.POSITIVE_INFINITY,
      timestamp: Number.POSITIVE_INFINITY
    }
  }

  const diff = ts - (options.now ?? Date.now())
  const formatted = formatShortDeadline(activeRaw)

  if (diff <= 0) {
    const overdueDays = Math.floor(Math.abs(diff) / MS_PER_DAY)
    return {
      urgency: 'expired',
      badgeText: overdueDays > 0 ? `已逾期 ${overdueDays} 天` : '已截止',
      dateLabel: `${prefix} ${formatted}`,
      hasDeadline: true,
      isExpired: true,
      isUrgentOrSoon: false,
      remainingMs: diff,
      timestamp: ts
    }
  }

  if (diff <= 48 * MS_PER_HOUR) {
    const hours = Math.max(1, Math.ceil(diff / MS_PER_HOUR))
    const badgeText = diff < MS_PER_HOUR
      ? `剩 ${Math.max(1, Math.ceil(diff / MS_PER_MINUTE))} 分钟`
      : (hours <= 24 ? `紧急 · 剩 ${hours} 小时` : `剩 ${hours} 小时`)
    return {
      urgency: 'urgent',
      badgeText,
      dateLabel: `${prefix} ${formatted}`,
      hasDeadline: true,
      isExpired: false,
      isUrgentOrSoon: true,
      remainingMs: diff,
      timestamp: ts
    }
  }

  const days = Math.ceil(diff / MS_PER_DAY)
  if (diff <= 7 * MS_PER_DAY) {
    return {
      urgency: 'soon',
      badgeText: `即将截止 · 剩 ${days} 天`,
      dateLabel: `${prefix} ${formatted}`,
      hasDeadline: true,
      isExpired: false,
      isUrgentOrSoon: true,
      remainingMs: diff,
      timestamp: ts
    }
  }

  return {
    urgency: 'normal',
    badgeText: `剩余 ${days} 天`,
    dateLabel: `${prefix} ${formatted}`,
    hasDeadline: true,
    isExpired: false,
    isUrgentOrSoon: false,
    remainingMs: diff,
    timestamp: ts
  }
}

/**
 * 按截止紧迫度排序：
 * 1. 未逾期且有截止时间的进行中任务（越近越靠前）
 * 2. 长期开放的进行中任务（最新创建靠前）
 * 3. 已逾期任务（便于教师延期或学生查看）
 * 4. 已定稿可导出任务（最新创建靠前）
 */
export function compareByDeadlineUrgency(metaA, metaB, createdAtA, createdAtB) {
  const bucket = (m) => {
    if (m.urgency === 'urgent' || m.urgency === 'soon' || m.urgency === 'normal') return 0
    if (m.urgency === 'none') return 1
    if (m.urgency === 'expired') return 2
    return 3
  }
  const ba = bucket(metaA)
  const bb = bucket(metaB)
  if (ba !== bb) return ba - bb

  if (ba === 0) {
    return metaA.timestamp - metaB.timestamp
  }
  if (ba === 2) {
    return metaB.timestamp - metaA.timestamp
  }
  const ca = new Date(createdAtA || 0).getTime()
  const cb = new Date(createdAtB || 0).getTime()
  return cb - ca
}
