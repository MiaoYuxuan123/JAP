import { relationMemberIds, relationSemanticKey as buildRelationSemanticKey } from './reviewHelpers'

export function highlightGraphElements(
  graphNodes = [],
  graphEdges = [],
  relations = [],
  propositions = [],
  activeRelationId = '',
  activeRelationKey = '',
  options = {}
) {
  const { selectElements = true } = options
  const { relIds, relKeys, propIds, relations: activeRelations } = relationHighlightInfo(
    relations,
    propositions,
    activeRelationId,
    activeRelationKey
  )
  const nodeById = new Map(graphNodes.map((node) => [node.id, node]))
  const topology = graphHighlightTargets(graphNodes, graphEdges, activeRelations, relIds, relKeys, propIds, relations, propositions, activeRelationKey)
  const useSemanticFallback = topology.nodeIds.size === 0 && topology.edgeIds.size === 0
  const focusNodeIds = relationFocusNodeIds(graphNodes, graphEdges, relations, propositions, activeRelationId, activeRelationKey)

  return {
    focusNodeIds,
    nodes: graphNodes.map((node) => {
      const highlighted = topology.nodeIds.has(node.id) ||
        graphDataMatchesActive(node.data, relKeys, relIds, relations, propositions, activeRelationKey) ||
        (useSemanticFallback && propNodeMatches(node, propIds))
      return {
        ...node,
        selected: selectElements ? highlighted : !!node.selected,
        class: highlighted ? 'is-relation-highlighted' : undefined,
        data: { ...node.data, highlighted }
      }
    }),
    edges: graphEdges.map((edge) => {
      const highlighted = topology.edgeIds.has(edge.id) ||
        edgeMatchesHighlight(edge, nodeById, relIds, relKeys, propIds, relations, propositions, activeRelationKey, useSemanticFallback)
      return {
        ...edge,
        selected: selectElements ? highlighted : !!edge.selected,
        class: highlighted ? 'is-relation-highlighted' : undefined,
        data: { ...edge.data, highlighted }
      }
    })
  }
}

function relationFocusNodeIds(graphNodes, graphEdges, relations, propositions, activeRelationId, activeRelationKey) {
  const relation = (activeRelationKey
    ? (relations || []).find((item) => relationKeyFor(item, relations, propositions) === activeRelationKey)
    : null)
    || (relations || []).find((item) => item.relId === activeRelationId)
  if (!relation) return []

  const directKeys = new Set([relation.relId, relationKeyFor(relation, relations, propositions)].filter(Boolean))
  const matchesRelation = (data) => graphDataRelationKeys(data).some((key) => directKeys.has(key))
  const primaryHub = graphNodes.find((node) => node.type?.startsWith?.('hub-') && matchesRelation(node.data))
  const nodeIds = new Set(primaryHub ? [primaryHub.id] : [])
  const directEdges = graphEdges.filter((edge) => matchesRelation(edge.data))
  const nearbyEdges = primaryHub
    ? directEdges.filter((edge) => edge.source === primaryHub.id || edge.target === primaryHub.id)
    : directEdges
  ;(nearbyEdges.length ? nearbyEdges : primaryHub
    ? graphEdges.filter((edge) => edge.source === primaryHub.id || edge.target === primaryHub.id)
    : []).forEach((edge) => {
    nodeIds.add(edge.source)
    nodeIds.add(edge.target)
  })

  if (!nodeIds.size) {
    const directMembers = new Set(relationMembers(relation).map(String))
    graphNodes.forEach((node) => {
      if (node.type === 'prop' && propMemberIds(node).some((id) => directMembers.has(id))) nodeIds.add(node.id)
    })
  }
  return [...nodeIds].filter((id) => graphNodes.some((node) => node.id === id))
}

function relationHighlightInfo(relations, propositions, activeId, activeKey) {
  const byId = new Map((relations || []).map((rel) => [rel.relId, rel]))
  const propositionIds = new Set((propositions || []).map((prop) => prop.propId))
  const matchedId = activeKey
    ? (relations || []).find((rel) => relationKeyFor(rel, relations, propositions) === activeKey)?.relId
    : ''
  const startId = matchedId || activeId
  if (!startId) return { relIds: new Set(), relKeys: new Set(), propIds: new Set(), relations: [] }
  const relIds = new Set()
  const relKeys = new Set()
  const propIds = new Set()
  const activeRelations = []
  const visit = (relId) => {
    if (!relId || relIds.has(relId)) return
    const rel = byId.get(relId)
    if (!rel) return
    relIds.add(relId)
    const key = relationKeyFor(rel, relations, propositions)
    if (key) relKeys.add(key)
    activeRelations.push(rel)
    const members = rel.members?.length ? rel.members : [rel.source, rel.target].filter(Boolean)
    members.forEach((member) => {
      const value = String(member)
      if (propositionIds.has(value)) propIds.add(value)
      if (value.startsWith('R')) visit(value)
    })
  }
  visit(startId)
  return { relIds, relKeys, propIds, relations: activeRelations }
}

function relationKeyFor(relation, relations, propositions) {
  return buildRelationSemanticKey(relation, relations || [], propositions || [])
}

function relationKeyForId(relId, relations, propositions) {
  const value = String(relId || '')
  if (!value) return ''
  const relation = (relations || []).find((item) => item.relId === value)
  return relation ? relationKeyFor(relation, relations, propositions) : ''
}

function normalizeGraphRelKey(rawKey, relations, propositions) {
  const value = String(rawKey || '')
  if (!value) return ''
  const currentRelationKeys = new Set((relations || []).map((rel) => relationKeyFor(rel, relations, propositions)).filter(Boolean))
  if (currentRelationKeys.has(value)) return value
  return relationKeyForId(value, relations, propositions) || value
}

function relKeyMatchesActive(rawKey, relKeys, relIds, relations, propositions, activeRelationKey) {
  const value = String(rawKey || '')
  if (!value) return false
  const normalized = normalizeGraphRelKey(value, relations, propositions)
  if (relKeys.has(normalized)) return true
  return !activeRelationKey && relIds.has(value)
}

function relKeyMatchesMember(rawKey, memberId, relations, propositions) {
  const value = String(rawKey || '')
  const member = String(memberId || '')
  if (!value || !member) return false
  if (value === member) return true
  const memberKey = relationKeyForId(member, relations, propositions)
  return Boolean(memberKey && normalizeGraphRelKey(value, relations, propositions) === memberKey)
}

function graphDataRelationKeys(data = {}) {
  const keys = []
  const addKey = (key) => {
    const value = String(key || '').trim()
    if (value) keys.push(value)
  }
  addKey(data?.relSignature)
  addKey(data?.relKey)
  ;['relSignatures', 'relKeys', 'relationKeys'].forEach((field) => {
    if (Array.isArray(data?.[field])) data[field].forEach(addKey)
  })
  return [...new Set(keys)]
}

function graphDataMatchesActive(data, relKeys, relIds, relations, propositions, activeRelationKey) {
  return graphDataRelationKeys(data).some((key) => relKeyMatchesActive(key, relKeys, relIds, relations, propositions, activeRelationKey))
}

function graphDataMatchesMember(data, memberId, relations, propositions) {
  return graphDataRelationKeys(data).some((key) => relKeyMatchesMember(key, memberId, relations, propositions))
}

function edgeRelationKeys(edge, nodeById) {
  const keys = graphDataRelationKeys(edge?.data)
  const source = nodeById.get(edge?.source)
  const target = nodeById.get(edge?.target)
  ;[source, target].forEach((node) => {
    if (node?.type?.startsWith?.('hub-')) keys.push(...graphDataRelationKeys(node.data))
  })
  return [...new Set(keys)]
}

function edgeMatchesActiveRelation(edge, nodeById, relKeys, relIds, relations, propositions, activeRelationKey) {
  return edgeRelationKeys(edge, nodeById).some((key) => relKeyMatchesActive(key, relKeys, relIds, relations, propositions, activeRelationKey))
}

function graphHighlightTargets(graphNodes, graphEdges, activeRelations, relIds, relKeys, propIds, relations, propositions, activeRelationKey) {
  const nodeIds = new Set()
  const edgeIds = new Set()
  const nodeById = new Map((graphNodes || []).map((node) => [node.id, node]))
  const edgeByHub = new Map()

  ;(graphEdges || []).forEach((edge) => {
    for (const id of [edge.source, edge.target]) {
      const node = nodeById.get(id)
      if (!node?.type?.startsWith?.('hub-')) continue
      if (!edgeByHub.has(id)) edgeByHub.set(id, [])
      edgeByHub.get(id).push(edge)
    }
  })

  const markElement = (node) => {
    if (!node) return
    nodeIds.add(node.id)
  }

  ;(activeRelations || []).forEach((relation) => {
    const type = String(relation.type || '').toUpperCase()
    const members = relationMembers(relation).map(String)
    const hubType = type === 'S' ? 'hub-s'
      : type === 'A' ? 'hub-a'
        : type === 'M' ? 'hub-m'
          : type === 'J' ? 'hub-j'
            : ''

    if (!hubType) {
      graphNodes.forEach((node) => {
        if (propNodeMatches(node, propIds)) markElement(node)
      })
      return
    }

    const candidateHubs = graphNodes.filter((node) => {
      if (node.type !== hubType) return false
      if (graphDataMatchesActive(node.data, relKeys, relIds, relations, propositions, activeRelationKey)) return true
      const linked = edgeByHub.get(node.id) || []
      return relationHubMatchesMembers(node, linked, nodeById, type, members, relations, propositions)
    })

    candidateHubs.forEach((hub) => {
      nodeIds.add(hub.id)
      const linked = edgeByHub.get(hub.id) || []
      linked.forEach((edge) => {
        const otherNode = nodeById.get(edge.source === hub.id ? edge.target : edge.source)
        if (!otherNode) return
        if (
          edgeMatchesActiveRelation(edge, nodeById, relKeys, relIds, relations, propositions, activeRelationKey) ||
          graphDataMatchesActive(otherNode.data, relKeys, relIds, relations, propositions, activeRelationKey) ||
          memberNodeMatchesAny(otherNode, members, propIds, relIds, relKeys, relations, propositions, activeRelationKey)
        ) {
          edgeIds.add(edge.id)
          nodeIds.add(otherNode.id)
        }
      })
    })
  })

  graphNodes.forEach((node) => {
    if (graphDataMatchesActive(node.data, relKeys, relIds, relations, propositions, activeRelationKey)) nodeIds.add(node.id)
  })

  return { nodeIds, edgeIds }
}

function relationHubMatchesMembers(hub, linkedEdges, nodeById, type, members, relations, propositions) {
  if (!members.length) return false
  const linkedNodes = linkedEdges
    .map((edge) => nodeById.get(edge.source === hub.id ? edge.target : edge.source))
    .filter(Boolean)

  if (type === 'J') {
    return members.every((member) => linkedNodes.some((node) => memberNodeMatches(node, member, relations, propositions)))
  }

  if (['S', 'A', 'M'].includes(type) && members.length >= 2) {
    const hasSource = linkedEdges.some((edge) => {
      if (edge.data?.directed || edge.target !== hub.id) return false
      return memberNodeMatches(nodeById.get(edge.source), members[0], relations, propositions)
    })
    const hasTarget = linkedEdges.some((edge) => {
      if (!edge.data?.directed || edge.source !== hub.id) return false
      return memberNodeMatches(nodeById.get(edge.target), members[1], relations, propositions)
    })
    return hasSource && hasTarget
  }

  return false
}

function memberNodeMatchesAny(node, members, propIds, relIds, relKeys, relations, propositions, activeRelationKey) {
  if (!node) return false
  if (graphDataMatchesActive(node.data, relKeys, relIds, relations, propositions, activeRelationKey) || propNodeMatches(node, propIds)) return true
  return members.some((member) => memberNodeMatches(node, member, relations, propositions))
}

function memberNodeMatches(node, memberId, relations, propositions) {
  const value = String(memberId || '')
  if (!node || !value) return false
  if (graphDataMatchesMember(node.data, value, relations, propositions)) return true
  if (node.type === 'prop') return propMemberIds(node).includes(value)
  return false
}

function relationMembers(relation) {
  return relationMemberIds(relation)
}

function propNodeMatches(node, propIds) {
  if (!propIds.size || node.type !== 'prop') return false
  const memberIds = propMemberIds(node)
  return memberIds.some((id) => propIds.has(id))
}

function propMemberIds(node) {
  const ids = []
  if (node.data?.stableId) ids.push(node.data.stableId)
  if (Array.isArray(node.data?.identityMembers)) ids.push(...node.data.identityMembers)
  ids.push(
    ...String(node.data?.label || '')
      .split('/')
      .map((item) => item.trim())
      .filter(Boolean)
  )
  return [...new Set(ids)]
}

function edgeMatchesHighlight(edge, nodeById, relIds, relKeys, propIds, relations, propositions, activeRelationKey, useSemanticFallback) {
  if (edgeMatchesActiveRelation(edge, nodeById, relKeys, relIds, relations, propositions, activeRelationKey)) return true
  const source = nodeById.get(edge.source)
  const target = nodeById.get(edge.target)
  if (!source || !target) return false

  const sourceRelMatch = graphDataMatchesActive(source.data, relKeys, relIds, relations, propositions, activeRelationKey)
  const targetRelMatch = graphDataMatchesActive(target.data, relKeys, relIds, relations, propositions, activeRelationKey)
  const sourcePropMatch = propNodeMatches(source, propIds)
  const targetPropMatch = propNodeMatches(target, propIds)

  if (sourceRelMatch || targetRelMatch) return true
  if (useSemanticFallback && sourcePropMatch && targetPropMatch) return true

  const activeDirectRels = [...relIds]
    .map((id) => (relations || []).find((rel) => rel.relId === id))
    .filter(Boolean)
  return activeDirectRels.some((rel) => edgeMatchesRelationMembers(edge, source, target, rel, relations, propositions))
}

function edgeMatchesRelationMembers(edge, source, target, relation, relations, propositions) {
  const members = relationMembers(relation).map(String)
  if (!members.length) return false

  const sourceIds = graphElementIds(source, relations, propositions)
  const targetIds = graphElementIds(target, relations, propositions)
  const memberKeys = members.flatMap((id) => {
    const key = relationKeyForId(id, relations, propositions)
    return key ? [id, key] : [id]
  })
  if (memberKeys.some((id) => sourceIds.has(id)) && memberKeys.some((id) => targetIds.has(id))) return true

  const type = String(relation.type || '').toUpperCase()
  if (['S', 'A', 'M'].includes(type) && members.length >= 2) {
    const sourceMember = relationKeyForId(members[0], relations, propositions) || members[0]
    const targetMember = relationKeyForId(members[1], relations, propositions) || members[1]
    return connectsMemberPair(sourceIds, targetIds, members[0], members[1]) ||
      connectsMemberPair(sourceIds, targetIds, sourceMember, targetMember)
  }

  return false
}

function graphElementIds(node, relations, propositions) {
  const ids = new Set()
  if (!node) return ids
  graphDataRelationKeys(node.data).forEach((key) => {
    ids.add(key)
    const normalized = normalizeGraphRelKey(key, relations, propositions)
    if (normalized) ids.add(normalized)
  })
  if (node.type === 'prop') propMemberIds(node).forEach((id) => ids.add(id))
  return ids
}

function connectsMemberPair(sourceIds, targetIds, a, b) {
  return (sourceIds.has(a) && targetIds.has(b)) || (sourceIds.has(b) && targetIds.has(a))
}
