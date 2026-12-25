/**
 * 将要素显示编号统一取出。旧数据没有 propId 时回退为 P 序号。
 */
export function formatPropLabel(propOrSequenceNo) {
    if (propOrSequenceNo && typeof propOrSequenceNo === 'object') {
        return propOrSequenceNo.propId || `P${propOrSequenceNo.sequenceNo || ''}`
    }
    return `P${propOrSequenceNo}`
}

/**
 * 将要素数组快速转为 Map，方便高效查询
 */
export function propByIdMap(propositions) {
    return new Map((propositions || []).map((p) => [p.propId, p]))
}

export function relationMemberIds(relation) {
    return relation?.members?.length
        ? relation.members
        : [relation?.source, relation?.target].filter(Boolean)
}

export function selectedPropositionIds(selectedId, relations) {
    if (!selectedId) return []
    const ids = new Set([selectedId])
    const byId = new Map(relations.map(r => [r.relId, r]))
    for (const id of ids) {
        for (const member of relationMemberIds(byId.get(id))) ids.add(member)
    }
    return [...ids].filter(id => id && !byId.has(id))
}

const DEFAULT_RELATION_TYPE_LABELS = {
    S: '支持',
    A: '反驳',
    M: '匹配',
    J: '组合',
    I: '同一'
}

export function relationTypeText(type, relationTypes = []) {
    const matched = (relationTypes || []).find((item) => item.shortName === type || item.code === type)
    return (matched?.name || DEFAULT_RELATION_TYPE_LABELS[type] || type || '-').replace(/关系$/, '')
}

export function formatRelationExpression(rel, relationList = [], propositions = [], visited = new Set()) {
    if (!rel) return ''
    if (visited.has(rel.relId)) return rel.relId || ''
    visited.add(rel.relId)
    const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
    const members = relationMemberIds(rel).map((memberId) => {
        const value = String(memberId || '')
        if (propositionIds.has(value)) return value
        const child = (relationList || []).find((item) => item.relId === value)
        return child ? formatRelationExpression(child, relationList, propositions, new Set(visited)) : value
    })
    return `${rel.type || 'S'}(${members.join(',')})`
}

/** 与标注页「增添新关系」工作区从左到右一致：S → J → M → A → I */
export const RELATION_TYPE_DISPLAY_ORDER = ['S', 'J', 'M', 'A', 'I']

function collectRelationPropNumbers(rel, relationList = [], propositions = [], visited = new Set()) {
    if (!rel || visited.has(rel.relId)) return []
    visited.add(rel.relId)
    const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
    const numbers = []
    relationMemberIds(rel).forEach((memberId) => {
        const value = String(memberId || '')
        const child = (relationList || []).find((item) => item.relId === value)
        if (child && !propositionIds.has(value)) {
            numbers.push(...collectRelationPropNumbers(child, relationList, propositions, new Set(visited)))
        } else if (propositionIds.has(value) || value.startsWith('P')) {
            const matched = value.match(/\d+/)
            numbers.push(matched ? Number(matched[0]) : Number.MAX_SAFE_INTEGER)
        }
    })
    return [...new Set(numbers)].sort((a, b) => a - b)
}

function relationNestingDepth(rel, relationList = [], visited = new Set()) {
    if (!rel || visited.has(rel.relId)) return 0
    visited.add(rel.relId)
    return relationMemberIds(rel).reduce((depth, memberId) => {
        const value = String(memberId || '')
        const child = (relationList || []).find((item) => item.relId === value)
        if (!child) return depth
        return Math.max(depth, 1 + relationNestingDepth(child, relationList, new Set(visited)))
    }, 0)
}

/** 按已排序的要素编号逐位比较；若一方是另一方的真前缀，要素更少者优先。 */
function compareNumberArrays(a, b) {
    const minLength = Math.min(a.length, b.length)
    for (let i = 0; i < minLength; i += 1) {
        if (a[i] !== b[i]) return a[i] - b[i]
    }
    return a.length - b.length
}

export function relationRelIdNumber(rel) {
    return Number(String(rel?.relId || '').match(/\d+/)?.[0] || Number.MAX_SAFE_INTEGER)
}

export function compareRelationsForDisplay(a, b, relationList = [], propositions = [], originalIndex = new Map()) {
    const depthDiff = relationNestingDepth(a, relationList) - relationNestingDepth(b, relationList)
    if (depthDiff !== 0) return depthDiff

    const propDiff = compareNumberArrays(
        collectRelationPropNumbers(a, relationList, propositions),
        collectRelationPropNumbers(b, relationList, propositions)
    )
    if (propDiff !== 0) return propDiff

    return (originalIndex.get(a?.relId) || 0) - (originalIndex.get(b?.relId) || 0)
}

export function relationDisplayRows(relations = [], propositions = [], relationTypes = []) {
    const originalIndex = new Map((relations || []).map((rel, index) => [rel.relId, index]))
    const rows = [...(relations || [])]
    rows.sort((a, b) => compareRelationsForDisplay(a, b, relations, propositions, originalIndex))
    return rows
        .map((relation, index) => ({
            ...relation,
            relation,
            relId: relation.relId || `R${index + 1}`,
            formula: formatRelationExpression(relation, relations, propositions),
            typeText: relationTypeText(relation.type, relationTypes)
        }))
}

/**
 * 核心纠正：兼顾旧代码和新视图的终极公式生成器
 */
export function formatRelationFormula(rel, propositions, index, relationList = []) {
    return formatRelationExpression(rel, relationList, propositions)
}

/**
 * 生成不依赖关系编号的语义键，供关系列表定位已保存图示中的对应关系。
 */
export function relationSemanticKey(relation, relationList = [], propositions = [], visited = new Set()) {
    if (!relation || visited.has(relation.relId)) return ''
    visited.add(relation.relId)
    const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
    const members = relationMemberIds(relation).map((id) => {
        const value = String(id || '')
        if (propositionIds.has(value)) return value
        const child = (relationList || []).find((item) => item.relId === value)
        return child ? relationSemanticKey(child, relationList, propositions, new Set(visited)) : value
    })
    return `${relation.type}(${members.join(',')})`
}

/**
 * 生成用于判重的关系语义键。S/A/M 保留成员方向；J/I 的成员没有顺序，
 * 因此会在递归展开嵌套关系后排序，避免 J(P1,P2) 与 J(P2,P1) 被重复添加。
 */
export function relationDuplicateKey(relation, relationList = [], propositions = [], visited = new Set()) {
    if (!relation) return ''
    const identity = relation.stableKey || relation.relId || ''
    if (identity && visited.has(identity)) return `@${identity}`

    const nextVisited = new Set(visited)
    if (identity) nextVisited.add(identity)
    const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
    const members = relationMemberIds(relation).map((id) => {
        const value = String(id || '')
        if (propositionIds.has(value)) return value
        const child = (relationList || []).find((item) => item.relId === value || item.stableKey === value)
        return child
            ? relationDuplicateKey(child, relationList, propositions, nextVisited)
            : value
    })
    const type = String(relation.type || '').toUpperCase()
    if (type === 'J' || type === 'I') members.sort((a, b) => a.localeCompare(b, undefined, { numeric: true }))
    return `${type}(${members.join(',')})`
}

export function findDuplicateRelation(candidate, relationList = [], propositions = [], ignoredRelId = '') {
    const candidateKey = relationDuplicateKey(candidate, relationList, propositions)
    if (!candidateKey) return null
    return (relationList || []).find((relation) =>
        relation.relId !== ignoredRelId
        && relationDuplicateKey(relation, relationList, propositions) === candidateKey
    ) || null
}

/**
 * 生成忽略当前关系类型的成员键，用于把 S(P1,P2) 与 A(P1,P2) 对齐为同一条冲突。
 * 嵌套关系仍保留子关系类型，避免把结构不同的关系错误合并。
 */
export function relationMemberKey(relation, relationList = [], propositions = []) {
    if (!relation) return ''
    const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
    return relationMemberIds(relation).map((id) => {
        const value = String(id || '')
        if (propositionIds.has(value)) return value
        const child = (relationList || []).find((item) => item.relId === value)
        return child ? relationSemanticKey(child, relationList, propositions) : value
    }).join(' -> ')
}

/** 将两个标注版本的关系列表按成员语义对齐，并标记一致、类型冲突和单方独有。 */
export function buildRelationComparison(leftData = {}, rightData = {}) {
    const leftRelations = leftData.relations || []
    const rightRelations = rightData.relations || []
    const leftProps = leftData.propositions || []
    const rightProps = rightData.propositions || []
    const leftMap = new Map(leftRelations.map((relation) => [
        relationMemberKey(relation, leftRelations, leftProps),
        relation
    ]))
    const rightMap = new Map(rightRelations.map((relation) => [
        relationMemberKey(relation, rightRelations, rightProps),
        relation
    ]))
    const keys = [...new Set([...leftMap.keys(), ...rightMap.keys()])]

    return keys.map((key) => {
        const left = leftMap.get(key) || null
        const right = rightMap.get(key) || null
        let status = 'same'
        if (!left) status = 'right-only'
        else if (!right) status = 'left-only'
        else if (relationSemanticKey(left, leftRelations, leftProps)
            !== relationSemanticKey(right, rightRelations, rightProps)) status = 'different'

        return {
            key,
            left,
            right,
            leftFormula: left ? formatRelationExpression(left, leftRelations, leftProps) : '',
            rightFormula: right ? formatRelationExpression(right, rightRelations, rightProps) : '',
            status
        }
    }).sort((a, b) => {
        const aDifferent = a.status === 'same' ? 1 : 0
        const bDifferent = b.status === 'same' ? 1 : 0
        return aDifferent - bDifferent || a.key.localeCompare(b.key, undefined, { numeric: true })
    })
}

function propositionIdentity(proposition) {
    if (!proposition) return ''
    if (proposition.propId) return proposition.propId
    return `${proposition.startPos ?? ''}:${proposition.endPos ?? ''}:${proposition.text || ''}`
}

/** 按稳定要素编号（旧数据回退为文本区间）对齐两个版本的要素及类型标签。 */
export function buildPropositionComparison(leftData = {}, rightData = {}) {
    const leftMap = new Map((leftData.propositions || []).map((prop) => [propositionIdentity(prop), prop]))
    const rightMap = new Map((rightData.propositions || []).map((prop) => [propositionIdentity(prop), prop]))
    const keys = [...new Set([...leftMap.keys(), ...rightMap.keys()])]

    return keys.map((key) => {
        const left = leftMap.get(key) || null
        const right = rightMap.get(key) || null
        let status = 'same'
        if (!left) status = 'right-only'
        else if (!right) status = 'left-only'
        else if ((left.tag || '') !== (right.tag || '') || left.text !== right.text) status = 'different'
        return { key, left, right, status }
    }).sort((a, b) => {
        const aDifferent = a.status === 'same' ? 1 : 0
        const bDifferent = b.status === 'same' ? 1 : 0
        const aSeq = a.left?.sequenceNo ?? a.right?.sequenceNo ?? Number.MAX_SAFE_INTEGER
        const bSeq = b.left?.sequenceNo ?? b.right?.sequenceNo ?? Number.MAX_SAFE_INTEGER
        return aDifferent - bDifferent || aSeq - bSeq
    })
}

function spansOverlap(aStart, aEnd, bStart, bEnd) {
    return Math.max(aStart, bStart) < Math.min(aEnd, bEnd)
}

function isInsideAnnotationMark(node) {
    const el = node?.nodeType === Node.TEXT_NODE ? node.parentElement : node
    return Boolean(el?.closest?.('.annotation-mark, [data-selection-label="true"]'))
}

function nodeContentLength(node) {
    if (!node || isInsideAnnotationMark(node)) return 0
    if (node.nodeType === Node.TEXT_NODE) return node.textContent.length
    if (node.nodeType === Node.ELEMENT_NODE && node.tagName === 'BR') return 1
    return Array.from(node.childNodes || []).reduce((sum, child) => sum + nodeContentLength(child), 0)
}

/** 将原文展示区内的选区端点映射为 content 中的字符下标 */
export function domPointToContentOffset(sourceRoot, container, offset) {
    if (!sourceRoot || !container) return -1

    let total = 0
    let found = false

    function walk(node) {
        if (!node || found) return

        if (node === container) {
            if (node.nodeType === Node.TEXT_NODE) {
                total += Math.max(0, Math.min(offset, node.textContent.length))
            } else {
                const children = Array.from(node.childNodes || [])
                for (let i = 0; i < Math.min(offset, children.length); i += 1) {
                    total += nodeContentLength(children[i])
                }
            }
            found = true
            return
        }

        if (isInsideAnnotationMark(node)) return
        if (node.nodeType === Node.TEXT_NODE) {
            total += node.textContent.length
            return
        }
        if (node.nodeType === Node.ELEMENT_NODE && node.tagName === 'BR') {
            total += 1
            return
        }
        Array.from(node.childNodes || []).forEach(walk)
    }

    walk(sourceRoot)
    return found ? total : -1
}

/**
 * 根据 DOM 选区计算在 document.content 中的起止位置（保留空格，不依赖 indexOf）
 */
export function selectionSpanFromSourceElement(sourceEl, content) {
    const selection = window.getSelection()
    if (!selection?.rangeCount || selection.isCollapsed) return null

    const range = selection.getRangeAt(0)
    if (!sourceEl?.contains(range.startContainer) || !sourceEl.contains(range.endContainer)) {
        return null
    }

    let start = domPointToContentOffset(sourceEl, range.startContainer, range.startOffset)
    let end = domPointToContentOffset(sourceEl, range.endContainer, range.endOffset)
    if (start < 0 || end < 0) return null
    if (start > end) [start, end] = [end, start]
    if (start === end) return null

    const sourceText = String(content || '')
    start = Math.max(0, Math.min(start, sourceText.length))
    end = Math.max(0, Math.min(end, sourceText.length))
    // 鼠标拖选到段尾时浏览器可能把换行一并包含；边界换行不属于要素正文。
    while (start < end && (sourceText[start] === '\n' || sourceText[start] === '\r')) start += 1
    while (end > start && (sourceText[end - 1] === '\n' || sourceText[end - 1] === '\r')) end -= 1
    const text = sourceText.slice(start, end)
    if (!text.trim()) return null

    return { start, end, text }
}

/**
 * 标注页选区：在原文中找不与其他要素重叠的匹配片段
 */
export function findAvailableTextSpan(content, text, propositions, preferredStart = 0) {
    const needle = String(text || '').trim()
    if (!needle || !content) return { start: -1, end: -1 }

    const ranges = (propositions || [])
        .filter((p) => p.startPos != null && p.endPos != null)
        .map((p) => [p.startPos, p.endPos])

    let from = Math.max(0, preferredStart)
    while (from <= content.length) {
        const idx = content.indexOf(needle, from)
        if (idx < 0) break
        const end = idx + needle.length
        const blocked = ranges.some(([s, e]) => spansOverlap(idx, end, s, e))
        if (!blocked) return { start: idx, end }
        from = idx + 1
    }
    return { start: -1, end: -1 }
}

function clampPos(value, min, max) {
    return Math.max(min, Math.min(value, max))
}

/**
 * 文本切片：完整保留原文，仅按 startPos/endPos 高亮对应片段
 */
export function buildAnnotatedParts(content, propositions) {
    if (!content) return []

    const sorted = [...(propositions || [])]
        .filter((p) => p.startPos != null && p.endPos != null && p.endPos > p.startPos)
        .sort((a, b) => a.startPos - b.startPos || (a.sequenceNo || 0) - (b.sequenceNo || 0))

    const parts = []
    let cursor = 0

    for (const p of sorted) {
        const start = clampPos(p.startPos, 0, content.length)
        const end = clampPos(p.endPos, start, content.length)

        // 重叠区间跳过，避免打乱原文顺序
        if (start < cursor) continue

        if (start > cursor) {
            parts.push({ type: 'text', text: content.slice(cursor, start) })
        }

        parts.push({
            type: 'prop',
            text: content.slice(start, end),
            propId: p.propId || `P${p.sequenceNo || ''}`,
            sequenceNo: p.sequenceNo,
            label: formatPropLabel(p),
            tag: p.tag || 'SF'
        })

        cursor = end
    }

    if (cursor < content.length) {
        parts.push({ type: 'text', text: content.slice(cursor) })
    }
    if (!parts.length) {
        parts.push({ type: 'text', text: content })
    }

    return parts
}

export function circledNo(propOrSequenceNo) {
    return formatPropLabel(propOrSequenceNo)
}
