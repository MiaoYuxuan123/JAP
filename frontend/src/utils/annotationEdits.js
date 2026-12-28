import { findDuplicateRelation, formatRelationExpression, relationMemberIds } from './reviewHelpers'

export function dependents(relations, id) {
  const ids = new Set([id])
  for (const key of ids) {
    for (const row of relations) {
      if (relationMemberIds(row).includes(key)) ids.add(row.relId)
    }
  }
  return ids
}

export function nextAnnotationId(ids, prefix) {
  const max = ids.reduce((n, id) => {
    const match = String(id).match(/^([PER])(\d+)$/)
    return match?.[1] === prefix ? Math.max(n, Number(match[2])) : n
  }, 0)
  return prefix + (max + 1)
}

function checkRelation(row, relations, propositions) {
  const ids = new Set([...relations.map(r => r.relId), ...propositions.map(p => p.propId)])
  const members = row.members
  if (!row.type || members.length < 2 || members.some(m => !ids.has(m)) || new Set(members).size !== members.length)
    throw new Error('请选择至少两个不同且有效的成员')
  if (!['J', 'I'].includes(row.type) && members.length !== 2) throw new Error('该关系只允许两个成员')
  const blocked = dependents(relations, row.relId)
  if (members.some(m => blocked.has(m))) throw new Error('关系不能引用自身或形成循环')
  const duplicate = findDuplicateRelation(row, relations, propositions, row.relId)
  if (duplicate) throw new Error('与已有关系 ' + duplicate.relId + ' 重复')
}

// Only proposition display numbers change. Relation IDs and persisted elementIds stay stable.
function renumber(next, previous) {
  const map = new Map()
  next.propositions = next.propositions.map((p, index) => {
    const propId = 'P' + (index + 1)
    map.set(p.propId, propId)
    return { ...p, propId, sequenceNo: index + 1, sortOrder: index + 1 }
  })
  const deleted = new Set(previous.propositions.filter(p => !map.has(p.propId)).map(p => p.propId))
  remapPropositionReferences(next, map, deleted)
}

// Call on a new snapshot. Relations and layout nodes must follow the same IDs.
export function remapPropositionReferences(next, map, deleted = new Set()) {
  const ref = id => map.get(id) || id
  next.selectedId = ref(next.selectedId)
  next.relations = next.relations.map((r, index) => {
    const members = relationMemberIds(r).map(ref)
    const type = r.type || r.relationType
    return { ...r, relId: ref(r.relId), type, relationType: type, sequenceNo: index + 1, members, source: members[0], target: members[1] }
  })
  for (const r of next.relations) {
    r.expression = r.formula = formatRelationExpression(r, next.relations, next.propositions)
  }
  const layout = next.graphLayout
  if (!layout) return
  const replaceId = id => id.replace(/\b[PSRT]\d+\b/g, key => deleted.has(key) ? '__removed__' : ref(key))
  if (layout.version === 1) {
    const positions = {}
    for (const [key, value] of Object.entries(layout.nodePositions || {})) {
      const id = replaceId(key)
      if (!id.includes('__removed__')) positions[id] = value
    }
    next.graphLayout = { ...layout, nodePositions: positions, edgeStyles: {} }
  } else if (layout.version === 2) {
    // Move the saved instances before the graph document merges the new topology.
    const nodes = layout.nodes.map(node => {
      const data = { ...node.data }
      if (node.type === 'prop') {
        for (const key of ['stableId', 'label']) if (data[key]) data[key] = replaceId(data[key])
        if (data.identityMembers) data.identityMembers = data.identityMembers.map(replaceId)
        return { ...node, id: replaceId(node.id), data }
      }
      if (data.relKey) data.relKey = replaceId(data.relKey)
      if (data.stableId) data.stableId = replaceId(data.stableId)
      return { ...node, id: replaceId(node.id), data }
    }).filter(n => !n.id.includes('__removed__') && !n.data?.stableId?.includes('__removed__'))
    const ids = new Set(nodes.map(n => n.id))
    const edges = (layout.edges || []).map(e => ({ ...e, source: replaceId(e.source), target: replaceId(e.target) }))
      .filter(e => ids.has(e.source) && ids.has(e.target))
    next.graphLayout = { ...layout, nodes, edges }
  }
}

export function applyAnnotationEdit(state, command, permissions = {}) {
  const { id, kind } = command
  if (permissions.readonly) throw new Error('当前仅可查看')
  const next = { ...state, propositions: [...state.propositions], relations: [...state.relations] }
  const index = next.propositions.findIndex(p => p.propId === id)
  if (permissions.locked && (['insert','move'].includes(kind) || (kind === 'remove' && index >= 0)))
    throw new Error('已裁定的切分不能修改')
  if (kind === 'layout') return { ...next, graphLayout: command.layout }
  if (kind === 'tag') {
    if (index < 0) throw new Error('要素不存在')
    next.propositions[index] = { ...next.propositions[index], tag: command.tag }
    next.selectedId = id
    return next
  }
  if (kind === 'remove' || (kind === 'relation' && id)) {
    const affected = dependents(next.relations, id)
    const layout = next.graphLayout
    if ([...(layout?.nodes || []), ...(layout?.edges || [])].some(n => n.data?.locked && affected.has(n.data.relKey)))
      throw new Error('请先在图示编辑器解锁关联关系')
  }
  if (kind === 'insert') {
    const { text, startPos, endPos, tag = '' } = command
    if (!text?.trim() || startPos < 0 || endPos - startPos !== text.length) throw new Error('请选择有效的原文')
    if (state.propositions.some(p => p.startPos < endPos && startPos < p.endPos)) throw new Error('所选范围与已有要素重叠')
    const propId = nextAnnotationId(state.propositions.map(p => p.propId), 'P')
    const elementId = nextAnnotationId(state.propositions.map(p => p.elementId), 'E')
    next.propositions.push({ propId, elementId, startPos, endPos, text, tag })
    if (!state.manualOrder) next.propositions.sort((a, b) => a.startPos - b.startPos)
    next.selectedId = propId
  } else if (kind === 'move') {
    if (index < 0 || command.to < 0 || command.to >= next.propositions.length) throw new Error('无效位置')
    next.propositions.splice(command.to, 0, ...next.propositions.splice(index, 1))
    next.manualOrder = true
    next.selectedId = id
  } else if (kind === 'remove') {
    const affected = dependents(state.relations, id)
    next.propositions = next.propositions.filter(p => p.propId !== id)
    next.relations = next.relations.filter(r => !affected.has(r.relId))
    if (affected.has(next.selectedId)) next.selectedId = ''
  } else if (kind === 'relation') {
    const old = next.relations.find(r => r.relId === id)
    if (id && !old) throw new Error('关系不存在')
    const relId = id || nextAnnotationId(next.relations.map(r => r.relId), 'R')
    const row = { ...old, relId, type: command.type, members: [...command.members] }
    checkRelation(row, next.relations, next.propositions)
    if (old) next.relations[next.relations.indexOf(old)] = row
    else next.relations.push(row)
    next.selectedId = relId
  } else throw new Error('未知编辑操作')
  renumber(next, state)
  return next
}
