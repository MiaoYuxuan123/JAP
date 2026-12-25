import { modeLabels, relationLabels, tagLabels } from '../../../teaching/shared'

export const TRAINING_MODE_LABELS = {
  ...modeLabels,
  ELEMENT_QUIZ: modeLabels.LABEL,
  RELATION_PUZZLE: modeLabels.RELATION,
  XRAY: '说理透视'
}

export const DIMENSION_META = [
  {
    key: 'element',
    label: '要素辨析',
    fullLabel: '要素与法源辨析',
    basis: '依据要素定性成绩',
    topic: 'label',
    slot: 'top'
  },
  {
    key: 'relation',
    label: '涵摄判断',
    fullLabel: '涵摄与关系判断',
    basis: '依据关系训练成绩',
    topic: 'relation',
    slot: 'right'
  },
  {
    key: 'evaluation',
    label: '抗辩审视',
    fullLabel: '抗辩与反驳审视',
    basis: '依据反驳关系(A)实训证据',
    topic: 'relation',
    slot: 'bottom'
  },
  {
    key: 'structure',
    label: '切割与结构',
    fullLabel: '命题切分与图谱建构',
    basis: '依据切割与结构成绩',
    topic: 'segment',
    slot: 'left'
  }
]

export const ACHIEVEMENT_COLLECTION = [
  { name: '初识法理', rule: '首次完成案例练习', icon: 'BookOpen', badgeIndex: 0 },
  { name: '明辨秋毫', rule: '首次完成要素定性专项', icon: 'Tag', badgeIndex: 1 },
  { name: '初探涵摄', rule: '首次完成关系判断专项', icon: 'Scale', badgeIndex: 2 },
  { name: '独立成图', rule: '首次提交综合解构图谱', icon: 'GitBranch', badgeIndex: 3 },
  { name: '知错善改', rule: '首次二次订正同一练习', icon: 'RefreshCw', badgeIndex: 4 },
  { name: '渐入佳境', rule: '单次订正提升至少 10 分', icon: 'TrendingUp', badgeIndex: 5 },
  { name: '厚积薄发', rule: '单次订正提升至少 20 分', icon: 'Flame', badgeIndex: 6 },
  { name: '学有所成', rule: '首次达到 85 分及以上', icon: 'Award', badgeIndex: 7 },
  { name: '百炼成金', rule: '首次获得 100 分满分', icon: 'Crown', badgeIndex: 8 },
  { name: '积跬步', rule: '累计完成 5 个不同案例', icon: 'Compass', badgeIndex: 9 },
  { name: '博览群案', rule: '累计完成 10 个不同案例', icon: 'Library', badgeIndex: 10 },
  { name: '融会贯通', rule: '三项核心可测能力均达到 85%', icon: 'Sparkles', badgeIndex: 11 }
]

export const ACHIEVEMENT_TRACKS = [
  { name: '精益求精', rule: '完成有效订正', unit: '次', icon: 'RefreshCw' },
  { name: '稳扎稳打', rule: '获得 85 分及以上', unit: '次', icon: 'Award' },
  { name: '博学多闻', rule: '完成不同案例或任务', unit: '个', icon: 'Library' },
  { name: '迎难而上', rule: '单次提分至少 10 分', unit: '次', icon: 'TrendingUp' },
  { name: '勤学不辍', rule: '有实训记录的学习日期', unit: '天', icon: 'CalendarCheck' }
]

export const TRACK_THRESHOLDS = [1, 3, 5, 10, 20]
export const TRACK_METALS = ['未点亮', '青铜', '白银', '黄金', '水晶', '星耀']

const CODE_LABELS = {
  ...tagLabels,
  ...relationLabels,
  S: '支持关系',
  A: '反驳关系',
  J: '组合关系',
  M: '匹配关系',
  I: '同一关系'
}

export function modeLabel(mode) {
  return TRAINING_MODE_LABELS[mode] || mode || '综合实训'
}

export function formatConceptLabel(code) {
  const clean = String(code || '').trim()
  if (!clean) return ''
  return CODE_LABELS[clean] || clean
}

export function formatTagWithCode(code) {
  const clean = String(code || '').trim()
  if (!clean || clean === '未作答') return '未标注'
  return tagLabels[clean] ? `${tagLabels[clean]}（${clean}）` : clean
}

export function formatRelationWithCode(code) {
  const clean = String(code || '').trim()
  if (!clean) return '关系'
  return relationLabels[clean] ? `${relationLabels[clean]}（${clean}）` : clean
}

export function inferMistakeTopic(fromCode, toCode, rawType = '') {
  const pair = `${fromCode}|${toCode}`.toUpperCase()
  if (rawType.includes('切割')) return 'segment'
  if (rawType.includes('关系') || /^(S|A|J|M|I)\||\|(S|A|J|M|I)$/.test(pair)) return 'relation'
  if (pair.includes('GM-')) return 'source'
  return 'label'
}

export function shortenTitle(raw, maxLen = 8) {
  const clean = String(raw || '').replace(/^《|》$/g, '').trim()
  const part = clean.includes(' · ') ? clean.split(' · ').at(-1).trim() : clean
  if (!part) return '未命名案例'
  return part.length > maxLen ? `${part.slice(0, maxLen - 1)}…` : part
}

export function parseSubmittedAtMs(raw, explicitMs) {
  if (typeof explicitMs === 'number' && Number.isFinite(explicitMs) && explicitMs > 0) {
    return explicitMs
  }
  const str = String(raw || '').trim()
  if (!str) return 0
  // If string already has timezone offset (Z or +HH:MM / -HH:MM), Date.parse is unambiguous
  if (/[zZ]|[+-]\d{2}:?\d{2}$/.test(str)) {
    const t = Date.parse(str)
    return Number.isFinite(t) ? t : 0
  }
  // Parse local/Shanghai timestamp explicitly without assuming UTC
  const m = str.match(/^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?/)
  if (m) {
    const isoWithOffset = `${m[1]}-${m[2]}-${m[3]}T${m[4] || '00'}:${m[5] || '00'}:${m[6] || '00'}+08:00`
    const t = Date.parse(isoWithOffset)
    return Number.isFinite(t) ? t : 0
  }
  const fallback = Date.parse(str)
  return Number.isFinite(fallback) ? fallback : 0
}

export function formatShortDate(raw) {
  const str = String(raw || '').trim()
  if (!str) return ''
  const m = str.match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (m) return `${Number(m[2])}/${m[3]}`
  return str.slice(0, 10)
}

export function formatDateTimeDisplay(raw) {
  const str = String(raw || '').trim()
  if (!str) return ''
  const m = str.match(/^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/)
  if (m) return `${m[1]} ${m[2]}`
  return str.slice(0, 16)
}

export function scoreOf(value) {
  if (value == null || value === '' || !Number.isFinite(Number(value))) return null
  return Math.min(100, Math.max(0, Math.round(Number(value))))
}

export function scoreText(value) {
  const score = scoreOf(value)
  return score == null ? '已提交' : `${score} 分`
}

export function normalizeEventId(row, index = 0) {
  if (row?.eventId) return String(row.eventId)
  const src = row?.source === 'TEACHING' ? 'TEACHING' : row?.source === 'PRACTICE' ? 'PRACTICE' : 'TRAINING'
  if (src === 'TEACHING') {
    const id = row?.submissionId ?? row?.attemptId ?? `idx-${index}`
    return `TEACHING:${id}`
  }
  const id = row?.attemptId ?? `idx-${index}`
  return `${src}:${id}`
}

export function resolveRawId(row, index = 0) {
  const id = row?.source === 'TEACHING' ? (row?.submissionId ?? row?.attemptId) : row?.attemptId
  const n = Number(id)
  return Number.isFinite(n) ? n : index
}

/**
 * 严格区分三种 ID：
 * 1) eventId: 单次提交 (TRAINING:{attemptId} / TEACHING:{submissionId} / PRACTICE:{attemptId})
 * 2) practiceGroupId: 同一练习的可比版本组；旧课堂记录 assignmentCaseId 无法确认时独立成组并禁用比较
 * 3) docKey: 文书去重键 (seedCode / materialId / caseCode)，不用于跨任务提分
 */
export function resolvePracticeGroup(row, index = 0) {
  const src = row?.source === 'TEACHING' ? 'TEACHING' : row?.source === 'PRACTICE' ? 'PRACTICE' : 'TRAINING'
  if (src === 'TEACHING') {
    const assignmentId = row?.assignmentId
    const effectiveCaseId = row?.effectiveAssignmentCaseId ?? row?.assignmentCaseId
    if (assignmentId == null || effectiveCaseId == null || effectiveCaseId === '') {
      const uid = row?.submissionId ?? row?.attemptId ?? `idx-${index}`
      return {
        groupId: `TEACHING:${assignmentId ?? 'none'}:UNASSIGNED:${uid}`,
        canCompare: false,
        unresolvedCase: true
      }
    }
    return {
      groupId: `TEACHING:${assignmentId}:${effectiveCaseId}`,
      canCompare: true,
      unresolvedCase: false
    }
  }
  if (src === 'PRACTICE') {
    if (row?.materialId == null || row?.materialId === '') {
      const uid = row?.attemptId ?? `idx-${index}`
      return {
        groupId: `PRACTICE:UNBOUND:${uid}`,
        canCompare: false,
        unresolvedCase: true
      }
    }
    return {
      groupId: `PRACTICE:${row.materialId}`,
      canCompare: true,
      unresolvedCase: false
    }
  }
  if (!row?.caseCode) {
    const uid = row?.attemptId ?? `idx-${index}`
    return {
      groupId: `TRAINING:UNBOUND:${uid}`,
      canCompare: false,
      unresolvedCase: true
    }
  }
  return {
    groupId: `TRAINING:${row.caseCode}`,
    canCompare: true,
    unresolvedCase: false
  }
}

export function resolveDocumentKey(row, fallbackGroupId) {
  if (row?.seedCode) return `SEED:${row.seedCode}`
  if (row?.caseCode) return `SEED:${row.caseCode}`
  if (row?.materialId != null) return `MAT:${row.materialId}`
  return fallbackGroupId
}

export function resolveEventDimensions(row) {
  if (Array.isArray(row?.dimensions) && row.dimensions.length) {
    return [...new Set(row.dimensions.filter((d) => ['element', 'relation', 'structure', 'evaluation'].includes(d)))]
  }
  const mode = String(row?.trainingMode || '').trim().toUpperCase()
  const dims = []
  if (mode === 'LABEL' || mode === 'ELEMENT_QUIZ') {
    dims.push('element')
  } else if (mode === 'RELATION' || mode === 'RELATION_PUZZLE') {
    dims.push('relation')
  } else if (mode === 'SEGMENTATION') {
    dims.push('structure')
  } else {
    dims.push('element', 'relation', 'structure')
  }
  if (row?.hasAttackEvidence && !dims.includes('evaluation')) {
    dims.push('evaluation')
  }
  return dims
}

export function resolvePrimaryDimension(row) {
  const mode = String(row?.trainingMode || '').trim().toUpperCase()
  if (mode === 'LABEL' || mode === 'ELEMENT_QUIZ') return 'element'
  if (mode === 'RELATION' || mode === 'RELATION_PUZZLE') return 'relation'
  if (mode === 'SEGMENTATION') return 'structure'
  if (row?.hasAttackEvidence || (Array.isArray(row?.dimensions) && row.dimensions.includes('evaluation'))) {
    return 'evaluation'
  }
  return 'structure'
}

export function buildBlindspotPatterns(mistakes = [], maxItems = 2) {
  if (!Array.isArray(mistakes) || !mistakes.length) return []
  const buckets = new Map()
  for (const mk of mistakes) {
    const fromRaw = String(mk.studentTag || '').trim()
    const toRaw = String(mk.goldTag || '').trim()
    const isPair = Boolean(fromRaw && toRaw && fromRaw !== toRaw && fromRaw !== '未作答' && fromRaw.length <= 16 && toRaw.length <= 16)
    const fromLabel = formatConceptLabel(fromRaw)
    const toLabel = formatConceptLabel(toRaw)
    const key = isPair
      ? `PAIR:${fromRaw}->${toRaw}`
      : `ISSUE:${String(mk.goldPropId || '判断偏差').trim()}`
    if (!buckets.has(key)) {
      buckets.set(key, {
        key,
        isPair,
        fromRaw,
        toRaw,
        label: isPair ? `${fromLabel} → ${toLabel}` : (formatConceptLabel(toRaw) || String(mk.goldPropId || '论证结构偏差')),
        topic: inferMistakeTopic(fromRaw, toRaw, String(mk.goldPropId || '')),
        count: 0,
        hasTeaching: false,
        sample: mk
      })
    }
    const item = buckets.get(key)
    item.count += 1
    if (mk.source === 'TEACHING') item.hasTeaching = true
  }

  return [...buckets.values()]
    .sort((a, b) => b.count - a.count)
    .slice(0, maxItems)
}

export function computeStageTitle(earnedCount, caseCount) {
  if (earnedCount >= 6 && caseCount >= 8) return '明法思辨者'
  if (earnedCount >= 4 && caseCount >= 5) return '思辨研习者'
  if (earnedCount >= 2 && caseCount >= 2) return '论证实践者'
  return earnedCount ? '法理探索者' : '明法学徒'
}

/**
 * 独立隔离的课堂演示夹具（仅在 ?literacyDemo=1 时启用）
 * 包含 8 案、13 次真实时间顺序提交，以及可供订正回放的两稿真实结构化文本/标签/关系数据。
 */
export function classroomData() {
  const events = [
    {
      eventId: 'TRAINING:9001',
      source: 'TRAINING',
      attemptId: 9001,
      caseCode: 'DEMO-01',
      caseTitle: '邻里噪声侵权纠纷案',
      trainingMode: 'SEGMENTATION',
      attemptNo: 1,
      submittedAt: '2026-09-07T10:15:00+08:00',
      totalScore: 68,
      elementScore: 0,
      relationScore: 0,
      structureScore: 68,
      hasAttackEvidence: false,
      dimensions: ['structure']
    },
    {
      eventId: 'TEACHING:9101',
      source: 'TEACHING',
      submissionId: 9101,
      assignmentId: 801,
      assignmentCaseId: 8101,
      effectiveAssignmentCaseId: 8101,
      caseTitle: '网络购物七日无理由退货案',
      atlasTitle: '网购七日退货案',
      trainingMode: 'LABEL',
      attemptNo: 1,
      submittedAt: '2026-09-12T14:20:00+08:00',
      totalScore: 72,
      elementScore: 72,
      relationScore: 0,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['element'],
      allowRetry: true,
      archived: false,
      overdue: false
    },
    {
      eventId: 'TEACHING:9102',
      source: 'TEACHING',
      submissionId: 9102,
      assignmentId: 801,
      assignmentCaseId: 8101,
      effectiveAssignmentCaseId: 8101,
      caseTitle: '网络购物七日无理由退货案',
      atlasTitle: '网购七日退货案',
      trainingMode: 'LABEL',
      attemptNo: 2,
      submittedAt: '2026-09-14T19:05:00+08:00',
      totalScore: 88,
      elementScore: 88,
      relationScore: 0,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['element'],
      allowRetry: true,
      archived: false,
      overdue: false
    },
    {
      eventId: 'TRAINING:9002',
      source: 'TRAINING',
      attemptId: 9002,
      caseCode: 'DEMO-03',
      caseTitle: '宠物致人损害责任案',
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 1,
      submittedAt: '2026-09-19T11:30:00+08:00',
      totalScore: 78,
      elementScore: 82,
      relationScore: 74,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['relation']
    },
    {
      eventId: 'TRAINING:9003',
      source: 'TRAINING',
      attemptId: 9003,
      caseCode: 'DEMO-03',
      caseTitle: '宠物致人损害责任案',
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 2,
      submittedAt: '2026-09-21T16:40:00+08:00',
      totalScore: 92,
      elementScore: 90,
      relationScore: 92,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['relation']
    },
    {
      eventId: 'TEACHING:9103',
      source: 'TEACHING',
      submissionId: 9103,
      assignmentId: 802,
      assignmentCaseId: 8201,
      effectiveAssignmentCaseId: 8201,
      caseTitle: '二手车买卖合同欺诈案',
      atlasTitle: '二手车合同欺诈案',
      trainingMode: 'FULL_GRAPH',
      attemptNo: 1,
      submittedAt: '2026-09-26T09:50:00+08:00',
      totalScore: 85,
      elementScore: 86,
      relationScore: 82,
      structureScore: 86,
      hasAttackEvidence: false,
      dimensions: ['element', 'relation', 'structure'],
      allowRetry: true,
      archived: false,
      overdue: false
    },
    {
      eventId: 'TRAINING:9004',
      source: 'TRAINING',
      attemptId: 9004,
      caseCode: 'DEMO-05',
      caseTitle: '劳动合同解除纠纷案',
      trainingMode: 'ELEMENT_QUIZ',
      attemptNo: 1,
      submittedAt: '2026-10-02T15:10:00+08:00',
      totalScore: 62,
      elementScore: 62,
      relationScore: 0,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['element']
    },
    {
      eventId: 'TRAINING:9005',
      source: 'TRAINING',
      attemptId: 9005,
      caseCode: 'DEMO-05',
      caseTitle: '劳动合同解除纠纷案',
      trainingMode: 'ELEMENT_QUIZ',
      attemptNo: 2,
      submittedAt: '2026-10-04T20:15:00+08:00',
      totalScore: 90,
      elementScore: 90,
      relationScore: 0,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['element']
    },
    {
      eventId: 'TEACHING:9104',
      source: 'TEACHING',
      submissionId: 9104,
      assignmentId: 803,
      assignmentCaseId: 8301,
      effectiveAssignmentCaseId: 8301,
      caseTitle: '著作权合理使用抗辩案',
      atlasTitle: '合理使用抗辩案',
      trainingMode: 'FULL_GRAPH',
      attemptNo: 1,
      submittedAt: '2026-10-10T13:25:00+08:00',
      totalScore: 89,
      elementScore: 91,
      relationScore: 86,
      structureScore: 90,
      hasAttackEvidence: true,
      dimensions: ['element', 'relation', 'structure', 'evaluation'],
      allowRetry: true,
      archived: false,
      overdue: false
    },
    {
      eventId: 'TRAINING:9006',
      source: 'TRAINING',
      attemptId: 9006,
      caseCode: 'DEMO-07',
      caseTitle: '房屋租赁押金返还案',
      atlasTitle: '租赁押金返还案',
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 1,
      submittedAt: '2026-10-15T18:00:00+08:00',
      totalScore: 68,
      elementScore: 76,
      relationScore: 64,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['relation']
    },
    {
      eventId: 'TRAINING:9007',
      source: 'TRAINING',
      attemptId: 9007,
      caseCode: 'DEMO-07',
      caseTitle: '房屋租赁押金返还案',
      atlasTitle: '租赁押金返还案',
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 2,
      submittedAt: '2026-10-17T21:10:00+08:00',
      totalScore: 82,
      elementScore: 84,
      relationScore: 82,
      structureScore: 0,
      hasAttackEvidence: false,
      dimensions: ['relation']
    },
    {
      eventId: 'TEACHING:9105',
      source: 'TEACHING',
      submissionId: 9105,
      assignmentId: 804,
      assignmentCaseId: 8401,
      effectiveAssignmentCaseId: 8401,
      caseTitle: '校园体育活动自甘风险案',
      atlasTitle: '校园自甘风险案',
      trainingMode: 'FULL_GRAPH',
      attemptNo: 1,
      submittedAt: '2026-10-22T10:05:00+08:00',
      totalScore: 84,
      elementScore: 88,
      relationScore: 78,
      structureScore: 86,
      hasAttackEvidence: true,
      dimensions: ['element', 'relation', 'structure', 'evaluation'],
      allowRetry: true,
      archived: false,
      overdue: false
    },
    {
      eventId: 'TEACHING:9106',
      source: 'TEACHING',
      submissionId: 9106,
      assignmentId: 804,
      assignmentCaseId: 8401,
      effectiveAssignmentCaseId: 8401,
      caseTitle: '校园体育活动自甘风险案',
      atlasTitle: '校园自甘风险案',
      trainingMode: 'FULL_GRAPH',
      attemptNo: 2,
      submittedAt: '2026-10-25T16:30:00+08:00',
      totalScore: 96,
      elementScore: 96,
      relationScore: 95,
      structureScore: 96,
      hasAttackEvidence: true,
      dimensions: ['element', 'relation', 'structure', 'evaluation'],
      allowRetry: true,
      archived: false,
      overdue: false
    }
  ]

  return {
    events,
    teachingMistakes: [
      {
        id: 901,
        assignmentId: 801,
        assignmentCaseId: 8101,
        caseTitle: '网络购物七日无理由退货案',
        questionKey: 'LABEL-P1',
        mastered: true,
        updatedAt: '2026-09-14 19:05',
        detail: { type: 'LABEL', studentAnswer: 'GM-L', expectedAnswer: 'GM-I' }
      },
      {
        id: 902,
        assignmentId: 802,
        assignmentCaseId: 8201,
        caseTitle: '房屋租赁押金返还案',
        questionKey: 'LABEL-P2',
        mastered: true,
        updatedAt: '2026-10-12 10:15',
        detail: { type: 'LABEL', studentAnswer: 'SF', expectedAnswer: 'SM' }
      },
      {
        id: 903,
        assignmentId: 802,
        assignmentCaseId: 8201,
        caseTitle: '房屋租赁押金返还案',
        questionKey: 'LABEL-P3',
        mastered: true,
        updatedAt: '2026-10-12 10:15',
        detail: { type: 'LABEL', studentAnswer: 'SF', expectedAnswer: 'SM' }
      },
      {
        id: 904,
        assignmentId: 804,
        assignmentCaseId: 8401,
        caseTitle: '校园体育活动自甘风险案',
        questionKey: 'REL-R2',
        mastered: false,
        updatedAt: '2026-10-25 16:30',
        detail: { type: 'RELATION', studentAnswer: 'S', expectedAnswer: 'A' }
      }
    ],
    capabilityProfile: {
      completedCases: 8,
      totalCases: 8,
      attemptCount: events.length,
      elementCapability: 88,
      relationCapability: 83,
      structureCapability: 85,
      evaluationCapability: 0,
      mistakes: [
        { source: 'TRAINING', attemptId: 9004, studentTag: 'SF', goldTag: 'SM', caseTitle: '劳动合同解除纠纷案' },
        { source: 'TEACHING', studentTag: 'S', goldTag: 'A', caseTitle: '校园体育活动自甘风险案' }
      ]
    }
  }
}

/**
 * 合成演示详单（严格与 classroomData 事件一一对应，支持标签、方向、类型、反驳关系四类订正回放）
 */
export function getDemoSubmissionDetail(eventId) {
  const laborBody = '原告自2025年3月起按被告排班出勤并按月领取固定报酬。本院认为，双方之间存在事实劳动关系。被告在未举证证明原告严重违纪的情况下单方解除合同，依法构成违法解除。'
  const laborP2 = laborBody.indexOf('本院认为')
  const laborP3 = laborBody.indexOf('被告在未')
  const petBody = '监控录像证实被告饲养的大型犬在小区通道未束犬链并将原告扑倒致伤。依据《民法典》第一千二百四十六条规定，违反管理规定未对动物采取安全措施造成他人损害的，动物饲养人应当承担侵权责任。据此，被告应当向原告承担全部赔偿责任。'
  const petP2 = petBody.indexOf('依据《')
  const petP3 = petBody.indexOf('据此')
  const shopBody = '最高人民法院关于审理网络消费纠纷案件适用法律若干问题的规定（一）第三条指出，消费者因检查商品必要进行拆封查验且不影响商品完好，电子商务经营者不得以商品已拆封为由主张不适用七日无理由退货制度。原告仅拆开外包装通电试机，故被告拒绝退货的抗辩不能成立。'
  const shopP2 = shopBody.indexOf('原告仅')
  const rentBody = '双方在《房屋租赁合同》第六条约定，租赁期满无设施损坏的，出租人应于七日内全额退还押金。原告已按期腾退房屋并完成物业交割，被告扣除全部押金的行为构成违约。'
  const rentP2 = rentBody.indexOf('原告已')
  const rentP3 = rentBody.indexOf('被告扣除')
  const sportBody = '原告自愿参加学院组织的对抗性篮球赛，在正常争抢篮板过程中与被告发生身体碰撞倒地。依照《民法典》第一千一百七十六条自甘风险规则，其他参加者无故意或重大过失的，不承担侵权责任。被告主张原告自甘风险且己方无重大过失，原告请求被告承担侵权赔偿责任的主张不能成立。'
  const sportP2 = sportBody.indexOf('依照《')
  const sportP3 = sportBody.indexOf('被告主张')
  const sportP4 = sportBody.indexOf('原告请求')

  const map = {
    'TRAINING:9004': {
      attemptId: 9004,
      trainingMode: 'ELEMENT_QUIZ',
      attemptNo: 1,
      totalScore: 62,
      submittedAt: '2026-10-02 15:10',
      cleanText: laborBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: laborP2, text: laborBody.slice(0, laborP2), tag: 'SF' },
        { propId: 'P2', startPos: laborP2, endPos: laborP3, text: laborBody.slice(laborP2, laborP3), tag: 'SF' },
        { propId: 'P3', startPos: laborP3, endPos: laborBody.length, text: laborBody.slice(laborP3), tag: 'SM' }
      ],
      studentRelations: [],
      diffReport: {
        propositionDiffs: [
          { goldPropId: 'P1', studentPropId: 'P1', status: 'correct', studentTag: 'SF', goldTag: 'SF', text: laborBody.slice(0, laborP2) },
          { goldPropId: 'P2', studentPropId: 'P2', status: 'wrong', studentTag: 'SF', goldTag: 'SM', text: laborBody.slice(laborP2, laborP3), reason: '“本院认为双方之间存在事实劳动关系”是法院结合证据作出的法律关系定性结论，应标为裁判结论(SM)。' },
          { goldPropId: 'P3', studentPropId: 'P3', status: 'correct', studentTag: 'SM', goldTag: 'SM', text: laborBody.slice(laborP3) }
        ],
        relationDiffs: []
      }
    },
    'TRAINING:9005': {
      attemptId: 9005,
      trainingMode: 'ELEMENT_QUIZ',
      attemptNo: 2,
      totalScore: 90,
      submittedAt: '2026-10-04 20:15',
      cleanText: laborBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: laborP2, text: laborBody.slice(0, laborP2), tag: 'SF' },
        { propId: 'P2', startPos: laborP2, endPos: laborP3, text: laborBody.slice(laborP2, laborP3), tag: 'SM' },
        { propId: 'P3', startPos: laborP3, endPos: laborBody.length, text: laborBody.slice(laborP3), tag: 'SM' }
      ],
      studentRelations: [],
      diffReport: {
        propositionDiffs: [
          { goldPropId: 'P1', studentPropId: 'P1', status: 'correct', studentTag: 'SF', goldTag: 'SF', text: laborBody.slice(0, laborP2) },
          { goldPropId: 'P2', studentPropId: 'P2', status: 'correct', studentTag: 'SM', goldTag: 'SM', text: laborBody.slice(laborP2, laborP3) },
          { goldPropId: 'P3', studentPropId: 'P3', status: 'correct', studentTag: 'SM', goldTag: 'SM', text: laborBody.slice(laborP3) }
        ],
        relationDiffs: []
      }
    },
    'TRAINING:9002': {
      attemptId: 9002,
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 1,
      totalScore: 78,
      submittedAt: '2026-09-19 11:30',
      cleanText: petBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: petP2, text: petBody.slice(0, petP2), tag: 'SF' },
        { propId: 'P2', startPos: petP2, endPos: petP3, text: petBody.slice(petP2, petP3), tag: 'GM-L' },
        { propId: 'P3', startPos: petP3, endPos: petBody.length, text: petBody.slice(petP3), tag: 'SM' }
      ],
      studentRelations: [
        { relId: 'R1', type: 'S', members: ['P3', 'P1'] }
      ],
      diffReport: {
        propositionDiffs: [],
        relationDiffs: [
          { studentRelId: 'R1', goldRelId: 'R1', status: 'wrong', studentFormula: 'S[P3, P1]', goldFormula: 'S[P1, P3]', reason: '证据事实(P1)应支持赔偿结论(P3)，原连线将前提与结论方向颠倒。' }
        ]
      }
    },
    'TRAINING:9003': {
      attemptId: 9003,
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 2,
      totalScore: 92,
      submittedAt: '2026-09-21 16:40',
      cleanText: petBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: petP2, text: petBody.slice(0, petP2), tag: 'SF' },
        { propId: 'P2', startPos: petP2, endPos: petP3, text: petBody.slice(petP2, petP3), tag: 'GM-L' },
        { propId: 'P3', startPos: petP3, endPos: petBody.length, text: petBody.slice(petP3), tag: 'SM' }
      ],
      studentRelations: [
        { relId: 'R1', type: 'S', members: ['P1', 'P3'] }
      ],
      diffReport: {
        propositionDiffs: [],
        relationDiffs: [
          { studentRelId: 'R1', goldRelId: 'R1', status: 'correct', studentFormula: 'S[P1, P3]', goldFormula: 'S[P1, P3]' }
        ]
      }
    },
    'TEACHING:9101': {
      id: 9101,
      mode: 'LABEL',
      version: 1,
      totalScore: 72,
      submittedAt: '2026-09-12 14:20',
      body: shopBody,
      answer: {
        propositions: [
          { propId: 'P1', startPos: 0, endPos: shopP2, text: shopBody.slice(0, shopP2), tag: 'GM-L' },
          { propId: 'P2', startPos: shopP2, endPos: shopBody.length, text: shopBody.slice(shopP2), tag: 'SM' }
        ],
        relations: []
      },
      report: {
        issues: [
          { key: 'LABEL-P1', type: '标签', studentAnswer: 'GM-L', expectedAnswer: 'GM-I', reason: '最高人民法院发布的司法解释性规定属于法律解释(GM-I)，而非制定法条文(GM-L)。' }
        ]
      }
    },
    'TEACHING:9102': {
      id: 9102,
      mode: 'LABEL',
      version: 2,
      totalScore: 88,
      submittedAt: '2026-09-14 19:05',
      body: shopBody,
      answer: {
        propositions: [
          { propId: 'P1', startPos: 0, endPos: shopP2, text: shopBody.slice(0, shopP2), tag: 'GM-I' },
          { propId: 'P2', startPos: shopP2, endPos: shopBody.length, text: shopBody.slice(shopP2), tag: 'SM' }
        ],
        relations: []
      },
      report: { issues: [] }
    },
    'TRAINING:9006': {
      attemptId: 9006,
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 1,
      totalScore: 68,
      submittedAt: '2026-10-15 18:00',
      cleanText: rentBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: rentP2, text: rentBody.slice(0, rentP2), tag: 'GM-C' },
        { propId: 'P2', startPos: rentP2, endPos: rentP3, text: rentBody.slice(rentP2, rentP3), tag: 'SF' },
        { propId: 'P3', startPos: rentP3, endPos: rentBody.length, text: rentBody.slice(rentP3), tag: 'SM' }
      ],
      studentRelations: [
        { relId: 'R1', type: 'S', members: ['P2', 'P1'] }
      ],
      diffReport: {
        propositionDiffs: [],
        relationDiffs: [
          { studentRelId: 'R1', goldRelId: 'R1', status: 'wrong', studentFormula: 'S[P2, P1]', goldFormula: 'M[P2, P1]', reason: '履约事实(P2)与合同约定大前提(P1)之间构成三段论涵摄匹配(M)，而非一般支持(S)。' }
        ]
      }
    },
    'TRAINING:9007': {
      attemptId: 9007,
      trainingMode: 'RELATION_PUZZLE',
      attemptNo: 2,
      totalScore: 82,
      submittedAt: '2026-10-17 21:10',
      cleanText: rentBody,
      studentPropositions: [
        { propId: 'P1', startPos: 0, endPos: rentP2, text: rentBody.slice(0, rentP2), tag: 'GM-C' },
        { propId: 'P2', startPos: rentP2, endPos: rentP3, text: rentBody.slice(rentP2, rentP3), tag: 'SF' },
        { propId: 'P3', startPos: rentP3, endPos: rentBody.length, text: rentBody.slice(rentP3), tag: 'SM' }
      ],
      studentRelations: [
        { relId: 'R1', type: 'M', members: ['P2', 'P1'] }
      ],
      diffReport: {
        propositionDiffs: [],
        relationDiffs: [
          { studentRelId: 'R1', goldRelId: 'R1', status: 'correct', studentFormula: 'M[P2, P1]', goldFormula: 'M[P2, P1]' }
        ]
      }
    },
    'TEACHING:9105': {
      id: 9105,
      mode: 'FULL_GRAPH',
      version: 1,
      totalScore: 84,
      submittedAt: '2026-10-22 10:05',
      body: sportBody,
      answer: {
        propositions: [
          { propId: 'P1', startPos: 0, endPos: sportP2, text: sportBody.slice(0, sportP2), tag: 'SF' },
          { propId: 'P2', startPos: sportP2, endPos: sportP3, text: sportBody.slice(sportP2, sportP3), tag: 'GM-L' },
          { propId: 'P3', startPos: sportP3, endPos: sportP4, text: sportBody.slice(sportP3, sportP4), tag: 'SF' },
          { propId: 'P4', startPos: sportP4, endPos: sportBody.length, text: sportBody.slice(sportP4), tag: 'SM' }
        ],
        relations: [
          { relId: 'R1', type: 'S', members: ['P3', 'P4'] }
        ]
      },
      report: {
        issues: [
          { key: 'REL-R1', type: '关系', studentAnswer: 'S[P3, P4]', expectedAnswer: 'A[P3, P4]', reason: '自甘风险抗辩理由对原告赔偿主张构成否定反驳，应使用反驳关系(A)而非支持(S)。' }
        ]
      }
    },
    'TEACHING:9106': {
      id: 9106,
      mode: 'FULL_GRAPH',
      version: 2,
      totalScore: 96,
      submittedAt: '2026-10-25 16:30',
      body: sportBody,
      answer: {
        propositions: [
          { propId: 'P1', startPos: 0, endPos: sportP2, text: sportBody.slice(0, sportP2), tag: 'SF' },
          { propId: 'P2', startPos: sportP2, endPos: sportP3, text: sportBody.slice(sportP2, sportP3), tag: 'GM-L' },
          { propId: 'P3', startPos: sportP3, endPos: sportP4, text: sportBody.slice(sportP3, sportP4), tag: 'SF' },
          { propId: 'P4', startPos: sportP4, endPos: sportBody.length, text: sportBody.slice(sportP4), tag: 'SM' }
        ],
        relations: [
          { relId: 'R1', type: 'A', members: ['P3', 'P4'] }
        ]
      },
      report: { issues: [] }
    }
  }
  return map[eventId] || null
}
