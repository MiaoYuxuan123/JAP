import { labelFor } from './taskPresentation'
import { tagLabels, relationLabels } from './shared'
import { isFullScore } from './reportNavigation'

export const DIRECTED_RELATION_TYPES = new Set(['S', 'A', 'M'])

export function isDirectedRelationType(type) {
  return DIRECTED_RELATION_TYPES.has(String(type || '').trim())
}

const TAG_DESCRIPTIONS = {
  'GM-L': '制定法明确条文',
  'GM-I': '司法解释与裁判指导规则',
  'GM-C': '当事人合同或协议条款',
  'GM-U': '交易习惯与行业惯例',
  'GM-M': '社会公德与公序良俗基准',
  'GM-O': '其他一般性规范依据',
  GM: '通用一般规范大前提',
  SF: '本案查明的具体事件与证据',
  GF: '生活常理与普遍经验法则',
  SM: '法院对本案权利义务的定性/结论'
}

export const ALL_TAG_OPTIONS = Object.entries(tagLabels).map(([code, label]) => ({
  code,
  label,
  short: TAG_DESCRIPTIONS[code] || label,
  group: code.startsWith('GM') ? 'GM' : code
}))

const RELATION_DESCRIPTIONS = {
  S: '前提推导出或印证结论（有向）',
  A: '抗辩、反驳或削弱对方主张（有向）',
  J: '多个前提共同结合构成完整理由（无向）',
  M: '事实要件与规范要件涵摄对应（有向）',
  I: '不同表述指向同一事实或规范含义（无向）'
}

export const ALL_RELATION_OPTIONS = Object.entries(relationLabels).map(([code, label]) => ({
  code,
  label,
  desc: RELATION_DESCRIPTIONS[code] || label,
  directed: isDirectedRelationType(code)
}))

export const REVIEW_TOPICS = [
  {
    key: 'label',
    title: '要素定性',
    subtitle: '区分案件事实（SF/GF）、一般规范（GM）与裁判结论（SM）',
    practiceLabel: '单题重选标签',
    interactive: true
  },
  {
    key: 'source',
    title: '法源辨析',
    subtitle: '精准辨别法律条文、司法解释、合同约定、习惯与法律原则',
    practiceLabel: '法源辨析单题',
    interactive: true
  },
  {
    key: 'relation',
    title: '逻辑关系',
    subtitle: '判断前提与结论之间的支持、反驳、组合、匹配与同一关系',
    practiceLabel: '关系与方向判断',
    interactive: true
  },
  {
    key: 'segment',
    title: '命题切分',
    subtitle: '校准独立命题起止边界，避免漏划主语或误划背景叙述',
    practiceLabel: '逐字比对',
    interactive: true
  }
]

function pairHintFor(key, guide) {
  const tag = code => formatTagName(code, guide)
  const hints = {
    'SF->SM': `客观发生的行为或证据内容属于「${tag('SF')}」，而法院结合法律作出的权利义务定性或裁判结论属于「${tag('SM')}」。`,
    'SM->SF': `该句仅在陈述当事人的客观行为或查明事实，尚未作出法律效力评价，应归为「${tag('SF')}」。`,
    'GM-L->GM-I': `成文法典及单行法原文归入「${tag('GM-L')}」，最高法司法解释、会议纪要或解释性规则归入「${tag('GM-I')}」。`,
    'GM-I->GM-L': `该句直接援引制定法明确条文，属于「${tag('GM-L')}」，而非司法解释 (GM-I)。`,
    'GM-C->SM': `合同条款本身对双方具有一般性约束，是大前提「${tag('GM-C')}」；具体到违约责任归属的判定才是「${tag('SM')}」。`,
    'SM->GM-C': `此处是在援引双方合同中的约定条款作为裁判依据，属于「${tag('GM-C')}」，而非最终结论 (SM)。`,
    'SF->GF': `具体个案中发生的特定事件为「${tag('SF')}」，不特定于个案的社会常理或普遍经验法则才属于「${tag('GF')}」。`,
    'GF->SF': `该句描述的是本案特定当事人的具体经过，属于「${tag('SF')}」，而非普遍生活经验 (GF)。`,
    'GM-L->GM-C': `该依据来源于当事人签订的协议约定，属于「${tag('GM-C')}」，而非国家制定法条文 (GM-L)。`,
    'GM-C->GM-L': `该依据来源于国家制定法条文，属于「${tag('GM-L')}」，而非双方合同约定 (GM-C)。`
  }
  return hints[key]
}

export function formatTagName(code, guide) {
  const c = String(code || '').trim()
  if (!c || c === '未作答') return '未选择标签'
  const name = labelFor(c, guide)
  return name === c ? c : `${name}（${c}）`
}

export function formatTagShort(code, guide) {
  const c = String(code || '').trim()
  if (!c || c === '未作答') return '未作答'
  return labelFor(c, guide)
}

export function formatRelExpr(raw, guide) {
  const s = String(raw || '').trim()
  if (!s || s === '遗漏' || s === '未作答') return s || '未作答'
  const m = s.match(/^([A-Z]+)\s*\[(.+)\]$/)
  if (!m) return s
  const type = m[1]
  const name = labelFor(type, guide)
  return `${name}（${type}）[ ${m[2]} ]`
}


export function spanIoU(a, b) {
  if (!a || !b) return 0
  const inter = Math.max(0, Math.min(a.endPos, b.endPos) - Math.max(a.startPos, b.startPos))
  if (inter <= 0) return 0
  const union = (a.endPos - a.startPos) + (b.endPos - b.startPos) - inter
  return union > 0 ? inter / union : 0
}

export function buildCharDiff(body, stu, std) {
  const minS = Math.max(0, Math.min(stu.startPos, std.startPos))
  const maxE = Math.min(body.length, Math.max(stu.endPos, std.endPos))
  const runs = []
  let extraChars = 0
  let missedChars = 0
  for (let i = minS; i < maxE; i++) {
    const inStu = i >= stu.startPos && i < stu.endPos
    const inStd = i >= std.startPos && i < std.endPos
    const kind = inStu && inStd ? 'same' : inStu ? 'extra' : 'missed'
    if (kind === 'extra') extraChars++
    if (kind === 'missed') missedChars++
    const ch = body[i]
    if (runs.length && runs[runs.length - 1].kind === kind) {
      runs[runs.length - 1].text += ch
    } else {
      runs.push({ kind, text: ch })
    }
  }
  const parts = []
  if (missedChars > 0) parts.push(`漏划 ${missedChars} 字`)
  if (extraChars > 0) parts.push(`多划 ${extraChars} 字`)
  let positionHint = ''
  if (stu.startPos > std.startPos && stu.endPos < std.endPos) {
    positionHint = '首尾均不完整'
  } else if (stu.startPos > std.startPos) {
    positionHint = '句首主体或限定语未划全'
  } else if (stu.endPos < std.endPos) {
    positionHint = '句尾表述未划全'
  } else if (stu.startPos < std.startPos) {
    positionHint = '句首多带入了上下文文字'
  } else if (stu.endPos > std.endPos) {
    positionHint = '句尾多带入了后续内容'
  }
  return {
    runs,
    extraChars,
    missedChars,
    minS,
    maxE,
    deltaSummary: parts.join('，') || '起止位置偏移',
    conciseSummary: [parts.join('，'), positionHint].filter(Boolean).join('，')
  }
}

export function buildExcerpt(body, start, end, radius = 110) {
  if (!body || start < 0 || end <= start || end > body.length) return null
  const sliceStart = Math.max(0, start - radius)
  const sliceEnd = Math.min(body.length, end + radius)
  const paragraphNo = body.slice(0, start).split(/\n+/).length
  const percent = Math.max(1, Math.min(100, Math.round(((start + 1) / Math.max(1, body.length)) * 100)))
  return {
    paragraphNo,
    percent,
    leadingEllipsis: sliceStart > 0,
    trailingEllipsis: sliceEnd < body.length,
    beforeText: body.slice(sliceStart, start),
    targetText: body.slice(start, end),
    afterText: body.slice(end, sliceEnd)
  }
}

export function buildTagExplanation(stuCode, stdCode, text = '', stdProp = null, guide) {
  if (stdProp?.rationale) return String(stdProp.rationale)
  if (stdProp?.explanation) return String(stdProp.explanation)

  const t = String(text || '')
  const cues = []

  if (stdCode === 'SM') {
    const m = t.match(/(据此|本院认为|本院认定|依法认定|应当|有权|无权|不予支持|予以支持|构成|成立|无效|承担.*责任|存在.*关系)/)
    if (m) cues.push(`句中出现「${m[1]}」，体现了法院结合规范对本案作出的具体法律定性或裁判结论，属于「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'SF') {
    const m = t.match(/(签订|约定|支付|提交|发生|收到|提供|工作|系.*公司|于\d{4}年)/)
    if (m) cues.push(`句中「${m[1]}」描述的是本案查明的客观经过或证据事实，不直接作法律效力评价，属于「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-L') {
    const m = t.match(/(第[一二三四五六七八九十百千\d]+条|民法典|劳动法|合同法|公司法|法规|法律规定)/)
    if (m) cues.push(`句中明确援引了制定法条文「${m[1]}」，属于大前提中的「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-I') {
    const m = t.match(/(司法解释|最高人民法院|规定|解释|批复|意见|指导案例)/)
    if (m) cues.push(`句中引用的「${m[1]}」属于司法解释或规范性适用规则，应归入「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-C') {
    const m = t.match(/(协议约定|合同约定|条款约定|双方约定|章程规定|约定)/)
    if (m) cues.push(`句中「${m[1]}」体现的是当事人合意确立的普遍约束条款，属于「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-U') {
    cues.push(`该句援引交易习惯或行业通行惯例作为裁判基准，应归入「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-M') {
    cues.push(`该句体现诚实信用、社会公德或公序良俗等价值准则，应归入「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GM-O') {
    cues.push(`该句属于制定法条文、司法解释、合同与习惯之外的其他一般规范依据，应归入「${formatTagName(stdCode, guide)}」。`)
  } else if (stdCode === 'GF') {
    cues.push(`该句陈述的是不特定于本案的普遍生活经验或社会常理，属于「${formatTagName(stdCode, guide)}」。`)
  }

  const explanation = [cues[0], pairHintFor(`${stuCode}->${stdCode}`, guide)].filter(Boolean).join('')
  if (explanation) return explanation
  return `该命题在裁判说理中承担「${formatTagName(stdCode, guide)}」的论证功能，请结合其是“一般依据 / 客观事实 / 法律定性结论”进行区分。`
}

export function classifyTagTopic(stuCode, stdCode) {
  const s1 = String(stuCode || '').trim()
  const s2 = String(stdCode || '').trim()
  if (s2.startsWith('GM-') && (s1.startsWith('GM') || !s1 || s1 === '未作答')) {
    return 'source'
  }
  if (s1.startsWith('GM') && s2.startsWith('GM')) {
    return 'source'
  }
  return 'label'
}

function buildTagOptionList(topic, expectedCode, guide) {
  const configured = [...(guide?.primaryTags || []), ...(guide?.secondaryTags || [])]
  if (configured.some(t => (t.shortName || t.code) === expectedCode)) {
    return configured.map(t => {
      const code = t.shortName || t.code
      return { code, label: t.name || labelFor(code), short: t.description || TAG_DESCRIPTIONS[code] }
    })
  }
  if (topic === 'source') {
    const list = ALL_TAG_OPTIONS.filter((o) => o.group === 'GM')
    if (expectedCode && !list.some((o) => o.code === expectedCode)) {
      const extra = ALL_TAG_OPTIONS.find((o) => o.code === expectedCode)
      if (extra) list.push(extra)
    }
    return list
  }
  const coreCodes = ['GM-L', 'GM-I', 'GM-C', 'SF', 'GF', 'SM']
  const list = ALL_TAG_OPTIONS.filter((o) => coreCodes.includes(o.code))
  if (expectedCode && !list.some((o) => o.code === expectedCode)) {
    const extra = ALL_TAG_OPTIONS.find((o) => o.code === expectedCode)
    if (extra) list.push(extra)
  }
  return list
}

function resolveMemberPropsFromPools(relObj, relPool, propPool) {
  if (!relObj) return []
  const out = []
  const visited = new Set()
  const collect = (id) => {
    if (visited.has(id)) return
    visited.add(id)
    const p = propPool.find((x) => x.propId === id)
    if (p) {
      out.push(p)
      return
    }
    const childRel = relPool.find((x) => x.relId === id)
    if (childRel) (childRel.members || []).forEach(collect)
  }
  ;(relObj.members || []).forEach(collect)
  return out
}

export function buildPropIdMap(standardProps, studentProps, fixed) {
  const stuToStd = new Map()
  if (fixed) {
    for (const p of studentProps) stuToStd.set(p.propId, p.propId)
    return stuToStd
  }
  const candidates = []
  for (const std of standardProps) {
    for (const stu of studentProps) {
      const iou = spanIoU(stu, std)
      if (iou >= 0.8) candidates.push({ stdId: std.propId, stuId: stu.propId, iou })
    }
  }
  candidates.sort((a, b) => b.iou - a.iou)
  const usedStd = new Set()
  for (const c of candidates) {
    if (usedStd.has(c.stdId) || stuToStd.has(c.stuId)) continue
    usedStd.add(c.stdId)
    stuToStd.set(c.stuId, c.stdId)
  }
  return stuToStd
}

function findMatchingStudentRel(stdRel, studentRels, stuToStd, fixed) {
  if (!stdRel) return null
  if (fixed) {
    const byId = studentRels.find((r) => r.relId === stdRel.relId)
    if (byId) return byId
  }
  const stdSet = new Set(stdRel.members || [])
  if (!stdSet.size) return null
  return studentRels.find((r) => {
    const mapped = (r.members || []).map((id) => stuToStd.get(id) || id)
    if (mapped.length !== stdSet.size) return false
    return mapped.every((id) => stdSet.has(id))
  }) || null
}

function describePropRoleInGraph(propId, standardRels, guide) {
  if (!propId || !Array.isArray(standardRels) || !standardRels.length) return ''
  const notes = []
  for (const r of standardRels) {
    const members = r.members || []
    const idx = members.indexOf(propId)
    if (idx < 0) continue
    const others = members.filter((id) => id !== propId)
    const otherText = others.join('、')
    if (r.type === 'S') {
      if (idx === 0 && others.length) notes.push(`作为前提${labelFor('S', guide)}（S）${otherText}`)
      else if (others.length) notes.push(`作为结论由 ${otherText} ${labelFor('S', guide)}（S）得出`)
    } else if (r.type === 'A') {
      if (idx === 0 && others.length) notes.push(`用于${labelFor('A', guide)}（A）${otherText}`)
      else if (others.length) notes.push(`被 ${otherText} ${labelFor('A', guide)}（A）`)
    } else if (r.type === 'M') {
      if (idx === 0 && others.length) notes.push(`作为事实要件与 ${otherText} 构成${labelFor('M', guide)}（M）`)
      else if (others.length) notes.push(`作为规范要件被 ${otherText} ${labelFor('M', guide)}（M）`)
    } else if (r.type === 'J' && others.length) {
      notes.push(`与 ${otherText} ${labelFor('J', guide)}（J）构成完整前提`)
    } else if (r.type === 'I' && others.length) {
      notes.push(`与 ${otherText} 构成${labelFor('I', guide)}（I）`)
    }
    if (notes.length >= 2) break
  }
  return notes.length ? `在标准论证链中，该句${notes.join('，并')}，漏划会导致推理依据不完整。` : ''
}

function buildMissedExplanation(stdProp, text, standardRels, guide) {
  if (stdProp?.rationale) return String(stdProp.rationale)
  if (stdProp?.explanation) return String(stdProp.explanation)
  const parts = []
  if (stdProp?.tag) {
    const desc = TAG_DESCRIPTIONS[stdProp.tag]
    parts.push(`该句属于「${formatTagName(stdProp.tag, guide)}」${desc ? `（${desc}）` : ''}。`)
  }
  const graphNote = describePropRoleInGraph(stdProp?.propId, standardRels, guide)
  if (graphNote) {
    parts.push(graphNote)
  } else if (!parts.length) {
    parts.push('该句承担本案裁判说理中的独立论证环节，参考标准将其作为单独命题。')
  }
  return parts.join('')
}

function buildExtraExplanation(stuProp, text, standardProps) {
  const overlapStd = stuProp
    ? standardProps.find((std) => spanIoU(stuProp, std) > 0)
    : null
  if (overlapStd) {
    return `该片段与标准命题 ${overlapStd.propId} 部分重叠，可能将同一完整命题拆成了多段，或与相邻句子产生了跨句切分。`
  }
  const procedural = String(text || '').match(/(原告诉称|被告辩称|经审理查明|本院经审理认定事实如下|本院认为|综上所述|据此|依照.*判决如下)/)
  if (procedural) {
    return `「${procedural[1]}」属于裁判文书的程序性引导或过渡表述，本身不构成独立的实质论证命题。`
  }
  return '该段文字属于案情背景或过程性叙述，未参与本案核心论证推理，参考标准未将其切分为独立命题。'
}

function buildRelationAdvice(subkind, stdRel, stuRel, stuText, stdText, guide) {
  const stdType = stdRel?.type || ''
  const stuType = stuRel?.type || ''
  const stdName = stdType ? `${labelFor(stdType, guide)}（${stdType}）` : (stdText || '')
  const stuName = stuType ? `${labelFor(stuType, guide)}（${stuType}）` : (stuText || '')
  const stdDesc = RELATION_DESCRIPTIONS[stdType] || ''
  const stuDesc = RELATION_DESCRIPTIONS[stuType] || ''
  const stdMembers = stdRel?.members || []

  if (subkind === 'missed') {
    if (isDirectedRelationType(stdType) && stdMembers.length === 2) {
      return `标准论证中 ${stdMembers[0]} 指向 ${stdMembers[1]}，构成「${stdName}」${stdDesc ? `（${stdDesc}）` : ''}。`
    }
    return `标准论证中 ${stdMembers.join('、') || '这些命题'} 之间构成「${stdName}」${stdDesc ? `（${stdDesc}）` : ''}。`
  }
  if (subkind === 'wrong-direction') {
    if (stdMembers.length === 2) {
      if (stdType === 'M') {
        return `关系类型「${stdName}」判断正确，但方向写反：应由事实要件 ${stdMembers[0]} 指向规范要件 ${stdMembers[1]}。`
      }
      if (stdType === 'A') {
        return `关系类型「${stdName}」判断正确，但方向写反：应由反驳方 ${stdMembers[0]} 指向被反驳主张 ${stdMembers[1]}。`
      }
      return `关系类型「${stdName}」判断正确，但方向写反：应由前提 ${stdMembers[0]} 指向结论 ${stdMembers[1]}。`
    }
    return `关系类型「${stdName}」判断正确，但前提与结论的先后方向颠倒。`
  }
  if (subkind === 'wrong-type') {
    if (stuDesc && stdDesc) {
      return `「${stuName}」用于${stuDesc}；而此处应为「${stdName}」，用于${stdDesc}。`
    }
    return `你将该组命题标记为「${stuName}」，但此处在论证逻辑上应为「${stdName}」${stdDesc ? `（${stdDesc}）` : ''}。`
  }
  return `标准论证中该组命题之间不存在直接的「${stuName}」关系，属于多余连线。`
}

/**
 * 统一诊断归并引擎：批改报告与错题复习共用此规则，保证错题口径与数量 100% 一致。
 */
export function buildSmartDiagnostics({ issues = [], body = '', standard = {}, answer = {}, mode = 'FULL_GRAPH', guideConfig: guide } = {}) {
  const raw = Array.isArray(issues) ? issues : []
  if (!raw.length) return []

  const standardProps = standard?.propositions || []
  const standardRels = (standard?.relations || []).filter((r) => Boolean(r.type))
  const studentProps = answer?.propositions || []
  const studentRels = (answer?.relations || []).filter((r) => Boolean(r.type))
  const fixed = mode === 'LABEL' || mode === 'RELATION'

  const stdById = new Map(standardProps.map((p) => [p.propId, p]))
  const stuById = new Map(studentProps.map((p) => [p.propId, p]))
  const stuToStd = buildPropIdMap(standardProps, studentProps, fixed)

  const extraSegIssues = []
  const missedSegIssues = []
  const relMissedIssues = []
  const relExtraIssues = []
  const otherIssues = []

  raw.forEach((item, idx) => {
    const key = String(item.key || `issue-${idx}`)
    if (key.startsWith('SEG-EXTRA-')) extraSegIssues.push({ item, key, idx })
    else if (key.startsWith('SEG-')) missedSegIssues.push({ item, key, idx })
    else if (key.startsWith('REL-EXTRA-')) relExtraIssues.push({ item, key, idx })
    else if (key.startsWith('REL-')) relMissedIssues.push({ item, key, idx })
    else otherIssues.push({ item, key, idx })
  })

  const pairedExtra = new Set()
  const pairedMissed = new Set()
  const pairedStuByStdId = new Map()
  const result = []

  // 1. 将重叠的「多余切割 + 遗漏命题」智能配对为 1 条「边界划偏」
  const candidatePairs = []
  for (const ex of extraSegIssues) {
    const stuProp = stuById.get(ex.key.replace(/^SEG-EXTRA-/, ''))
    if (!stuProp) continue
    for (const ms of missedSegIssues) {
      const stdProp = stdById.get(ms.key.replace(/^SEG-/, ''))
      if (!stdProp) continue
      const iou = spanIoU(stuProp, stdProp)
      if (iou > 0) candidatePairs.push({ ex, ms, stuProp, stdProp, iou })
    }
  }
  candidatePairs.sort((a, b) => b.iou - a.iou)

  for (const pair of candidatePairs) {
    if (pairedExtra.has(pair.ex.key) || pairedMissed.has(pair.ms.key)) continue
    pairedExtra.add(pair.ex.key)
    pairedMissed.add(pair.ms.key)
    pairedStuByStdId.set(pair.stdProp.propId, pair.stuProp)
    const diff = buildCharDiff(body, pair.stuProp, pair.stdProp)
    const overlapPct = Math.round(pair.iou * 100)
    const diagKey = `BOUNDARY-${pair.stdProp.propId}`
    result.push({
      uid: diagKey,
      diagnosticKey: diagKey,
      rawKeys: [pair.ms.key, pair.ex.key],
      topic: 'segment',
      category: 'boundary',
      categoryLabel: '边界划偏',
      tagType: 'warn',
      shortBadge: diff.deltaSummary,
      preview: pair.stdProp.text,
      headline: `${pair.stdProp.propId} · 命题切分不完整`,
      conciseReason: diff.conciseSummary,
      scoringBasis: `作答与标准切分的字符重合度为 ${overlapPct}%（自动评分匹配阈值为 80%）。`,
      advice: `请对照上方红绿修订：${diff.conciseSummary}。调整起止范围覆盖完整句子即可得分。`,
      diff,
      overlapPct,
      stdProp: pair.stdProp,
      stuProp: pair.stuProp,
      excerpt: buildExcerpt(body, diff.minS, diff.maxE),
      targetPropId: pair.stdProp.propId,
      sourceKind: 'standard',
      drill: {
        type: 'segment',
        subkind: 'boundary',
        diff,
        stdProp: pair.stdProp,
        stuProp: pair.stuProp,
        conciseReason: diff.conciseSummary
      }
    })
  }

  // 2. 未配对的遗漏标准命题
  for (const ms of missedSegIssues) {
    if (pairedMissed.has(ms.key)) continue
    const propId = ms.key.replace(/^SEG-/, '')
    const stdProp = stdById.get(propId)
    const text = stdProp?.text || String(ms.item.expectedAnswer || ms.item.prompt || '')
    const missedExplanation = buildMissedExplanation(stdProp, text, standardRels, guide)
    result.push({
      uid: ms.key,
      diagnosticKey: ms.key,
      rawKeys: [ms.key],
      topic: 'segment',
      category: 'missed',
      categoryLabel: '遗漏命题',
      tagType: 'danger',
      shortBadge: `遗漏 ${propId}${stdProp?.tag ? ` · ${formatTagShort(stdProp.tag, guide)}` : ''}`,
      preview: text,
      headline: `${propId} · 遗漏标准命题`,
      conciseReason: missedExplanation,
      scoringBasis: '作答中未找到与该命题重合的片段。',
      advice: missedExplanation,
      stdProp,
      excerpt: stdProp ? buildExcerpt(body, stdProp.startPos, stdProp.endPos) : null,
      targetPropId: propId,
      sourceKind: 'standard',
      drill: {
        type: 'segment',
        subkind: 'missed',
        stdProp,
        preview: text
      }
    })
  }

  // 3. 未配对的多余切割
  for (const ex of extraSegIssues) {
    if (pairedExtra.has(ex.key)) continue
    const propId = ex.key.replace(/^SEG-EXTRA-/, '')
    const stuProp = stuById.get(propId)
    const text = stuProp?.text || String(ex.item.studentAnswer || ex.item.prompt || '')
    const extraExplanation = buildExtraExplanation(stuProp, text, standardProps)
    result.push({
      uid: ex.key,
      diagnosticKey: ex.key,
      rawKeys: [ex.key],
      topic: 'segment',
      category: 'extra',
      categoryLabel: '多余切割',
      tagType: 'warn',
      shortBadge: `多余片段 ${propId}`,
      preview: text,
      headline: `${propId} · 多余切割片段`,
      conciseReason: extraExplanation,
      scoringBasis: '该切分片段未与任何标准命题重合。',
      advice: extraExplanation,
      stuProp,
      excerpt: stuProp ? buildExcerpt(body, stuProp.startPos, stuProp.endPos) : null,
      targetPropId: propId,
      sourceKind: 'answer',
      drill: {
        type: 'segment',
        subkind: 'extra',
        stuProp,
        preview: text
      }
    })
  }

  // 4. 标签偏差与其他非关系项
  for (const entry of otherIssues) {
    const { item, key } = entry
    if (key.startsWith('LABEL-')) {
      const propId = key.replace(/^LABEL-/, '')
      const stdProp = stdById.get(propId)
      const pairedStu = pairedStuByStdId.get(propId)
      let stuCode = String(item.studentAnswer || '未作答').trim()
      const stdCode = String(item.expectedAnswer || stdProp?.tag || '').trim()

      // 若因边界轻微偏差触发级联 LABEL 报错，还原学生实际所选标签；标签选对则不再重复刷屏
      if (pairedStu && (stuCode === '未作答' || !stuCode)) {
        if (pairedStu.tag && pairedStu.tag === stdCode) continue
        if (pairedStu.tag) stuCode = pairedStu.tag
      }
      // 若该标准命题完全遗漏且学生未作答任何标签，则已在「遗漏命题」中提示，不再重复拆成第二道空标签错题
      if (!pairedStu && missedSegIssues.some((ms) => ms.key === `SEG-${propId}`) && (stuCode === '未作答' || !stuCode)) {
        continue
      }

      const text = stdProp?.text || String(item.prompt || '')
      const topic = classifyTagTopic(stuCode, stdCode)
      const advice = buildTagExplanation(stuCode, stdCode, text, stdProp, guide)
      result.push({
        uid: key,
        diagnosticKey: key,
        rawKeys: [key],
        topic,
        category: 'label',
        categoryLabel: topic === 'source' ? '法源辨析' : '标签偏差',
        tagType: 'warn',
        shortBadge: `${formatTagShort(stuCode, guide)} → ${formatTagShort(stdCode, guide)}`,
        preview: text,
        headline: `${propId} · ${topic === 'source' ? '法源类型辨析错误' : '命题定性错误'}`,
        studentCode: stuCode,
        expectedCode: stdCode,
        studentDisplay: formatTagName(stuCode, guide),
        expectedDisplay: formatTagName(stdCode, guide),
        advice,
        stdProp,
        excerpt: stdProp ? buildExcerpt(body, stdProp.startPos, stdProp.endPos) : null,
        targetPropId: propId,
        sourceKind: 'standard',
        drill: {
          type: 'tag',
          propId,
          promptText: text,
          expectedCode: stdCode,
          previousWrongCode: stuCode,
          options: buildTagOptionList(topic, stdCode, guide),
          explanation: advice,
          excerpt: stdProp ? buildExcerpt(body, stdProp.startPos, stdProp.endPos) : null
        }
      })
    } else {
      result.push({
        uid: key,
        diagnosticKey: key,
        rawKeys: [key],
        topic: 'label',
        category: 'other',
        categoryLabel: item.type || '批改项',
        tagType: 'warn',
        shortBadge: `${item.studentAnswer} → ${item.expectedAnswer}`,
        preview: String(item.prompt || ''),
        headline: `${item.type || '批改项'}差异`,
        studentDisplay: String(item.studentAnswer || ''),
        expectedDisplay: String(item.expectedAnswer || ''),
        advice: String(item.reason || ''),
        excerpt: null,
        targetPropId: '',
        sourceKind: 'standard',
        drill: null
      })
    }
  }

  // 5. 逻辑关系偏差：先将同一组成员集合的「遗漏关系 + 多余关系」1 对 1 归并为单一方向/类型错误，避免一错报两题
  const consumedExtraRelKeys = new Set()
  const extraRelPool = relExtraIssues.map((ex) => {
    const extraRelId = ex.key.replace(/^REL-EXTRA-/, '')
    const stuRel = studentRels.find((r) => r.relId === extraRelId) || null
    return { ...ex, extraRelId, stuRel }
  })

  for (const entry of relMissedIssues) {
    const { item, key } = entry
    const relId = key.replace(/^REL-/, '')
    const stdRel = standardRels.find((r) => r.relId === relId) || null

    let stuRel = null
    let matchedExtraKey = null
    if (stdRel) {
      const stdSet = new Set(stdRel.members || [])
      if (fixed) {
        stuRel = studentRels.find((r) => r.relId === stdRel.relId) || null
      } else if (stdSet.size) {
        // 优先从尚未配对的 REL-EXTRA-* 中按同成员集合配对（同类型方向颠倒优先于类型错误）
        const matchingExtras = extraRelPool.filter((ex) => {
          if (consumedExtraRelKeys.has(ex.key) || !ex.stuRel) return false
          const mapped = (ex.stuRel.members || []).map((id) => stuToStd.get(id) || id)
          return mapped.length === stdSet.size && mapped.every((id) => stdSet.has(id))
        })
        matchingExtras.sort((a, b) => Number(b.stuRel.type === stdRel.type) - Number(a.stuRel.type === stdRel.type))
        if (matchingExtras.length) {
          stuRel = matchingExtras[0].stuRel
          matchedExtraKey = matchingExtras[0].key
          consumedExtraRelKeys.add(matchedExtraKey)
        } else {
          stuRel = findMatchingStudentRel(stdRel, studentRels, stuToStd, false)
        }
      }
    }

    const members = resolveMemberPropsFromPools(stdRel, standardRels, standardProps)
    const firstProp = members[0] || null
    const stuText = stuRel
      ? formatRelExpr(`${stuRel.type}[${(stuRel.members || []).map((id) => stuToStd.get(id) || id).join(', ')}]`, guide)
      : formatRelExpr(item.studentAnswer, guide)
    const stdText = formatRelExpr(item.expectedAnswer, guide)

    let relationSubkind = 'missed'
    if (stuRel && stdRel) {
      const mappedStuMembers = (stuRel.members || []).map((id) => stuToStd.get(id) || id)
      const sameType = stuRel.type === stdRel.type
      const sameOrder = mappedStuMembers.length === (stdRel.members || []).length
        && mappedStuMembers.every((id, i) => id === stdRel.members[i])
      if (sameType && !sameOrder && isDirectedRelationType(stdRel.type)) relationSubkind = 'wrong-direction'
      else relationSubkind = 'wrong-type'
    }

    let headline = `${relId} · 逻辑关系偏差`
    if (relationSubkind === 'missed') {
      headline = `${relId} · 遗漏${stdRel?.type ? labelFor(stdRel.type, guide) : ''}推理关系`
    } else if (relationSubkind === 'wrong-direction') {
      headline = `${relId} · 推理箭头方向颠倒`
    } else {
      headline = `${relId} · 逻辑关系类型错误`
    }
    const advice = buildRelationAdvice(relationSubkind, stdRel, stuRel, stuText, stdText, guide)

    const summaryText = members.length
      ? members.map((m) => `${m.propId}「${m.text.slice(0, 14)}${m.text.length > 14 ? '…' : ''}」`).join(' → ')
      : String(item.prompt || relId)

    const miniGraph = {
      subkind: relationSubkind,
      members: members.map((m) => ({
        propId: m.propId,
        tag: m.tag || '',
        tagLabel: formatTagShort(m.tag, guide),
        text: m.text || ''
      })),
      expectedRel: stdRel ? {
        relId: stdRel.relId,
        type: stdRel.type,
        typeName: labelFor(stdRel.type, guide),
        members: stdRel.members || []
      } : null,
      studentRel: stuRel ? {
        relId: stuRel.relId,
        type: stuRel.type,
        typeName: labelFor(stuRel.type, guide),
        members: (stuRel.members || []).map((id) => (stuToStd.get(id) || id))
      } : null
    }

    const canDrillRelation = Boolean(
      stdRel && members.length >= 2 && members.every((m) => (stdRel.members || []).includes(m.propId))
    )

    result.push({
      uid: key,
      diagnosticKey: key,
      rawKeys: matchedExtraKey ? [key, matchedExtraKey] : [key],
      topic: 'relation',
      category: 'relation',
      categoryLabel: '关系偏差',
      tagType: 'danger',
      shortBadge: `${relId} · ${relationSubkind === 'missed' ? '遗漏' : relationSubkind === 'wrong-direction' ? '方向反' : '类型错'}`,
      preview: summaryText,
      headline,
      studentDisplay: stuText,
      expectedDisplay: stdText,
      advice,
      isRel: true,
      isExtra: false,
      relId,
      rawKey: key,
      relationSubkind,
      miniGraph,
      memberProps: members,
      excerpt: firstProp ? buildExcerpt(body, firstProp.startPos, firstProp.endPos) : null,
      targetPropId: firstProp?.propId || '',
      sourceKind: 'standard',
      drill: canDrillRelation ? {
        type: 'relation',
        relId,
        members: miniGraph.members,
        expectedType: stdRel.type,
        expectedMembers: [...stdRel.members],
        directed: isDirectedRelationType(stdRel.type) && stdRel.members.length === 2,
        previousWrongDisplay: stuText,
        explanation: advice,
        miniGraph
      } : {
        type: 'relation-review',
        relId,
        miniGraph,
        explanation: advice
      }
    })
  }

  // 仅保留真正独立的多余连线（未与遗漏标准关系配对）
  for (const ex of extraRelPool) {
    if (consumedExtraRelKeys.has(ex.key)) continue
    const { item, key, extraRelId: relId, stuRel } = ex
    const members = resolveMemberPropsFromPools(stuRel, studentRels, studentProps)
    const firstProp = members[0] || null
    const stuText = formatRelExpr(item.studentAnswer, guide)
    const stdText = formatRelExpr(item.expectedAnswer, guide)
    const summaryText = members.length
      ? members.map((m) => `${m.propId}「${m.text.slice(0, 14)}${m.text.length > 14 ? '…' : ''}」`).join(' → ')
      : String(item.prompt || relId)
    const advice = buildRelationAdvice('extra', null, stuRel, stuText, stdText, guide)
    const miniGraph = {
      subkind: 'extra',
      members: members.map((m) => ({
        propId: m.propId,
        tag: m.tag || '',
        tagLabel: formatTagShort(m.tag, guide),
        text: m.text || ''
      })),
      expectedRel: null,
      studentRel: stuRel ? {
        relId: stuRel.relId,
        type: stuRel.type,
        typeName: labelFor(stuRel.type, guide),
        members: stuRel.members || []
      } : null
    }
    result.push({
      uid: key,
      diagnosticKey: key,
      rawKeys: [key],
      topic: 'relation',
      category: 'relation',
      categoryLabel: '多余关系',
      tagType: 'warn',
      shortBadge: `多余 ${relId}`,
      preview: summaryText,
      headline: `${relId} · 多余逻辑连线`,
      studentDisplay: stuText,
      expectedDisplay: stdText,
      advice,
      isRel: true,
      isExtra: true,
      relId,
      rawKey: key,
      relationSubkind: 'extra',
      miniGraph,
      memberProps: members,
      excerpt: firstProp ? buildExcerpt(body, firstProp.startPos, firstProp.endPos) : null,
      targetPropId: firstProp?.propId || '',
      sourceKind: 'answer',
      drill: {
        type: 'relation-review',
        relId,
        miniGraph,
        explanation: advice
      }
    })
  }

  return result.map((r, i) => ({ ...r, index: i + 1 }))
}

/**
 * 基于 /teaching/mistakes/review-center 响应构建统一复习题库：
 * 保证每个案例的待复习数与批改报告完全一致，并区分「作业已订正」与「复习已通过」。
 */
export function buildReviewDeck(cases = [], reviews = {}) {
  const allPendingItems = []
  const caseGroups = []

  for (const c of cases) {
    // 满分答卷即使携带旧版批改明细，也不再生成复习题或订正入口。
    const complete = isFullScore(c.latestScore) || !c.latestIssues?.length
    const mergedPending = complete ? [] : buildSmartDiagnostics({
      guideConfig: c.guideConfig,
      issues: c.latestIssues || [],
      body: c.body || '',
      standard: c.standard || {},
      answer: c.latestAnswer || {},
      mode: c.mode || 'FULL_GRAPH'
    })

    const canRevise = Boolean(mergedPending.length && c.allowRetry && !c.overdue && !c.archived)
    const latestSubId = c.latestSubmissionId != null ? Number(c.latestSubmissionId) : 0
    // Keep the same numbering across questions, including paired boundary errors.
    const segmentHints = mergedPending.filter(d => d.topic === 'segment')
      .map(d => ({ student: d.stuProp?.propId, standard: d.stdProp?.propId ||
        (d.category === 'missed' ? d.targetPropId : undefined) }))
    const enrichedItems = mergedPending.map((diag) => {
      const reviewKey = `${c.assignmentId}:${c.assignmentCaseId || 0}:${diag.diagnosticKey}`
      const rv = reviews[reviewKey] || null
      const rvSubId = rv?.submissionId != null ? Number(rv.submissionId) : 0
      const reviewMatchesLatest = !latestSubId || !rvSubId || rvSubId === latestSubId
      const reviewPassed = Boolean(rv?.lastPassed && reviewMatchesLatest)
      return {
        ...diag,
        reviewKey,
        body: c.body || '',
        latestAnswer: c.latestAnswer,
        segmentHints,
        standardPropositions: c.standard?.propositions,
        standardRelations: c.standard?.relations,
        latestVersion: c.latestVersion,
        guideConfig: c.guideConfig,
        practice: c.practice,
        assignmentId: c.assignmentId,
        assignmentCaseId: c.assignmentCaseId || 0,
        assignmentTitle: c.assignmentTitle || '',
        caseTitle: c.caseTitle || '',
        mode: c.mode || 'FULL_GRAPH',
        latestSubmissionId: c.latestSubmissionId || null,
        canRevise,
        fixedInFormal: false,
        reviewRecord: rv,
        reviewPassed,
        attemptCount: Number(rv?.attemptCount || 0)
      }
    })

    allPendingItems.push(...enrichedItems)

    const fixedRawCount = (c.historicalMistakes || []).filter((h) => h.mastered).length
    caseGroups.push({
      practice: c.practice,
      scopeKey: c.scopeKey || `${c.assignmentId}:${c.assignmentCaseId || 0}`,
      assignmentId: c.assignmentId,
      assignmentCaseId: c.assignmentCaseId || 0,
      assignmentTitle: c.assignmentTitle || '',
      caseTitle: c.caseTitle || '未命名案例',
      mode: c.mode || 'FULL_GRAPH',
      tags: Array.isArray(c.tags) ? c.tags : [],
      latestSubmissionId: c.latestSubmissionId || null,
      latestVersion: c.latestVersion || null,
      latestScore: c.latestScore,
      canRevise,
      archived: Boolean(c.archived),
      overdue: Boolean(c.overdue),
      pendingCount: enrichedItems.length,
      reviewPassedCount: enrichedItems.filter((i) => i.reviewPassed).length,
      corrected: Boolean(latestSubId && complete && (fixedRawCount || c.previouslyIncorrect)),
      fixedInFormalCount: fixedRawCount,
      items: enrichedItems
    })
  }

  const topics = REVIEW_TOPICS.map((meta) => {
    const items = allPendingItems.filter((i) => i.topic === meta.key)
    const caseSet = new Set(items.map((i) => `${i.assignmentId}:${i.assignmentCaseId}`))
    const passedCount = items.filter((i) => i.reviewPassed).length
    const unpassedCount = items.length - passedCount
    return {
      ...meta,
      totalCount: items.length,
      unpassedCount,
      passedCount,
      caseCount: caseSet.size,
      items
    }
  })

  const totalPending = allPendingItems.length
  const totalReviewPassed = allPendingItems.filter((i) => i.reviewPassed).length
  const totalAttempted = allPendingItems.filter((i) => i.attemptCount > 0).length
  const totalFixedCases = caseGroups.filter((g) => g.corrected).length

  return {
    items: allPendingItems,
    topics,
    caseGroups,
    summary: {
      totalPending,
      needReviewCount: totalPending - totalReviewPassed,
      totalReviewPassed,
      totalAttempted,
      totalFixedCases
    }
  }
}
