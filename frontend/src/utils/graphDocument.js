/**
 * 论证图文档模型 v2：用户从零绘制的完整画布状态。
 *
 * {
 *   version: 2,
 *   nodes: VueFlowNode[],
 *   edges: VueFlowEdge[]
 * }
 */

import { layoutArgumentGraphWithElk } from './argumentGraphElkLayout'
import {
  borderPointToward,
  cloneLayout,
  handleConnectionPoint,
  nodeRect,
  pointsToSvgPath,
  orthogonalPath
} from './graphLayoutOverride'
import { relationSemanticKey as buildRelationSemanticKey } from './reviewHelpers'

export const HANDLE_IDS = [
  'top', 'top-left', 'top-right',
  'right', 'bottom-right', 'bottom',
  'bottom-left', 'left'
]

export const CARDINAL_HANDLE_IDS = ['top', 'right', 'bottom', 'left']

export const HUB_HANDLE_IDS = ['center-source', 'center-target']

export function isHubNodeType(type) {
  return String(type || '').startsWith('hub-')
}

export function getNodeHandles(node) {
  return isHubNodeType(node?.type) ? HUB_HANDLE_IDS : HANDLE_IDS
}

function hubEndpointShape(node) {
  if (!node || !isHubNodeType(node.type)) return null
  const rect = nodeRect(node)
  return {
    type: 'hub',
    cx: rect.cx,
    cy: rect.cy,
    radius: Math.min(rect.width, rect.height) / 2
  }
}

export function edgeEndpointShapes(edge, nodeById) {
  return {
    source: hubEndpointShape(nodeById.get(edge.source)),
    target: hubEndpointShape(nodeById.get(edge.target))
  }
}

function pointOnCircleToward(shape, toward) {
  if (!shape || !toward) return null
  const dx = toward.x - shape.cx
  const dy = toward.y - shape.cy
  const len = Math.hypot(dx, dy)
  if (len < 0.001) return { x: shape.cx, y: shape.cy }
  return {
    x: shape.cx + (dx / len) * shape.radius,
    y: shape.cy + (dy / len) * shape.radius
  }
}

/** 关系节点仍以圆心作为真实连接点，但可见线条裁到圆边框处。 */
export function visibleEdgePoints(points = [], endpointShapes = {}) {
  const pts = (points || []).map((p) => ({ ...p }))
  if (pts.length < 2) return pts

  const sourceBorder = pointOnCircleToward(endpointShapes.source, pts[1])
  if (sourceBorder) pts[0] = sourceBorder

  const targetBorder = pointOnCircleToward(endpointShapes.target, pts[pts.length - 2])
  if (targetBorder) pts[pts.length - 1] = targetBorder

  return pts
}

export function decorateEdgeEndpointShapes(nodes, edges) {
  const nodeById = new Map((nodes || []).map((n) => [n.id, n]))
  return (edges || []).map((edge) => ({
    ...edge,
    data: {
      ...edge.data,
      endpointShapes: edgeEndpointShapes(edge, nodeById)
    }
  }))
}

/** 在画布坐标中查找最近的节点连接点 */
export function findNearestHandle(nodes, point, options = {}) {
  const { excludeNodeId = '', threshold = 28 } = options
  let best = null
  for (const node of nodes || []) {
    if (!node || node.id === excludeNodeId) continue
    for (const handleId of getNodeHandles(node)) {
      const anchor = handleConnectionPoint(node, handleId)
      const dist = Math.hypot(anchor.x - point.x, anchor.y - point.y)
      if (dist > threshold) continue
      if (!best || dist < best.dist) {
        best = { nodeId: node.id, handleId, dist, point: anchor }
      }
    }
  }
  return best
}

const PROP_W = 60
const PROP_H = 34
const HUB_SIZE = { S: 14, A: 18, M: 24, J: 24 }

export const EMPTY_DOCUMENT = () => ({
  version: 2,
  nodes: [],
  edges: []
})

export function propositionsForGraphEditor(currentPropositions, currentRelations, graphPropositions) {
  return currentRelations?.length ? (currentPropositions || []) : (graphPropositions || [])
}

export function cloneDocument(doc) {
  if (!doc) return EMPTY_DOCUMENT()
  return JSON.parse(JSON.stringify(doc))
}

export function isDocumentEmpty(doc) {
  return !doc?.nodes?.length && !doc?.edges?.length
}

export function hubTypeForRelation(relType) {
  const t = String(relType || 'S').toUpperCase()
  return `hub-${t.toLowerCase()}`
}

export function nextPropId(nodes) {
  const nums = nodes
    .filter((n) => n.type === 'prop')
    .map((n) => Number(String(n.data?.label || n.id).replace(/^P/, '')) || 0)
  const max = nums.length ? Math.max(...nums) : 0
  return `P${max + 1}`
}

export function nextRelationId(nodes) {
  const nums = nodes
    .filter((n) => String(n.type || '').startsWith('hub-'))
    .map((n) => Number(String(n.data?.relKey || n.id).replace(/^hub-R|^R/, '').replace(/\D/g, '')) || 0)
  const fromEdges = nodes // fallback
  void fromEdges
  const hubNums = nodes
    .filter((n) => n.data?.relKey)
    .map((n) => Number(String(n.data.relKey).replace(/^R/, '')) || 0)
  const max = hubNums.length ? Math.max(...hubNums) : 0
  return `R${max + 1}`
}

export function nextEdgeId(edges) {
  const nums = (edges || []).map((e) => Number(String(e.id).replace(/^e/, '')) || 0)
  return `e${(nums.length ? Math.max(...nums) : 0) + 1}`
}

export function createPropNode(id, x, y, label = id, extraData = {}) {
  const width = Math.max(PROP_W, String(label).length * 10 + 24)
  return {
    id,
    type: 'prop',
    position: { x: Math.round(x), y: Math.round(y) },
    data: { label, stableId: id, ...extraData },
    style: { width: `${width}px`, height: `${PROP_H}px` }
  }
}

export function createPropNodeFromProposition(proposition, x, y) {
  const id = proposition.propId
  return createPropNode(id, x, y, id, {
    stableId: id,
    tag: proposition.tag,
    text: proposition.text
  })
}

function uniquePropInstanceId(propId, existingNodes = []) {
  const existingIds = new Set((existingNodes || []).map((node) => String(node.id)))
  if (!existingIds.has(propId)) return propId
  let index = 2
  let candidate = `prop-${propId}-copy-${index}`
  while (existingIds.has(candidate)) {
    index += 1
    candidate = `prop-${propId}-copy-${index}`
  }
  return candidate
}

export function createPropNodeInstanceFromProposition(proposition, existingNodes, x, y) {
  const stableId = proposition.propId
  const id = uniquePropInstanceId(stableId, existingNodes)
  return createPropNode(id, x, y, stableId, {
    stableId,
    tag: proposition.tag,
    text: proposition.text,
    repeatInstance: id !== stableId
  })
}

/** 画布上已存在的要素 ID（含同一关系成员） */
export function getPropMemberIds(node) {
  if (node?.type !== 'prop') return []
  if (node.data?.identityMembers?.length) return [...node.data.identityMembers]
  const label = String(node.data?.label || node.id || '')
  if (label.includes('/')) {
    return label.split('/').map((part) => part.trim()).filter(Boolean)
  }
  return [node.data?.stableId || node.id]
}

export function isIdentityPropNode(node) {
  return node?.type === 'prop' && getPropMemberIds(node).length > 1
}

export function formatIdentityLabel(memberIds) {
  return memberIds.join(' / ')
}

function sortPropMemberIds(memberIds) {
  return [...memberIds].sort((a, b) => {
    const na = Number(String(a).replace(/^P/i, '')) || 0
    const nb = Number(String(b).replace(/^P/i, '')) || 0
    if (na !== nb) return na - nb
    return String(a).localeCompare(String(b))
  })
}

function dedupeEdges(edges) {
  const seen = new Set()
  return edges.filter((edge) => {
    const key = [
      edge.source,
      edge.target,
      edge.sourceHandle || '',
      edge.targetHandle || '',
      edge.data?.directed ? '1' : '0'
    ].join('|')
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
}

/** 将多个要素节点合并为同一关系（矩形内 P1 / P2 图示） */
export function mergePropNodesAsIdentity(nodes, edges, nodeIds) {
  const idSet = new Set(nodeIds || [])
  const selected = (nodes || []).filter((node) => idSet.has(node.id) && node.type === 'prop')
  if (selected.length < 2) return null

  const memberSet = new Set()
  selected.forEach((node) => {
    getPropMemberIds(node).forEach((id) => memberSet.add(id))
  })
  const members = sortPropMemberIds([...memberSet])
  const label = formatIdentityLabel(members)
  const mergedId = members[0]
  const removeIds = new Set(selected.map((node) => node.id))

  const rects = selected.map((node) => nodeRect(node))
  const minX = Math.min(...rects.map((rect) => rect.x))
  const minY = Math.min(...rects.map((rect) => rect.y))
  const maxX = Math.max(...rects.map((rect) => rect.x + rect.width))
  const maxY = Math.max(...rects.map((rect) => rect.y + rect.height))
  const width = Math.max(PROP_W, label.length * 10 + 24)
  const position = {
    x: Math.round((minX + maxX) / 2 - width / 2),
    y: Math.round((minY + maxY) / 2 - PROP_H / 2)
  }

  const idRemap = new Map(selected.map((node) => [node.id, mergedId]))
  const mergedTags = [...new Set(selected.map((node) => node.data?.tag).filter(Boolean))]
  const mergedTexts = selected.map((node) => node.data?.text).filter(Boolean)

  const mergedNode = createPropNode(mergedId, position.x, position.y, label, {
    stableId: mergedId,
    identityMembers: members,
    ...(mergedTags.length ? { tag: mergedTags.join('; ') } : {}),
    ...(mergedTexts.length ? { text: mergedTexts.join(' / ') } : {})
  })

  const nextEdges = dedupeEdges(
    (edges || [])
      .map((edge) => {
        const source = idRemap.get(edge.source) || edge.source
        const target = idRemap.get(edge.target) || edge.target
        if (source === target) return null
        return { ...edge, source, target }
      })
      .filter(Boolean)
  )

  const nextNodes = [
    ...(nodes || []).filter((node) => !removeIds.has(node.id) && node.id !== mergedId),
    mergedNode
  ]

  return {
    nodes: nextNodes,
    edges: rebuildEdgePaths(nextNodes, nextEdges),
    mergedNodeId: mergedId
  }
}

export function getCanvasPropIds(nodes) {
  const ids = new Set()
  for (const node of nodes || []) {
    if (node.type !== 'prop') continue
    getPropMemberIds(node).forEach((id) => ids.add(id))
  }
  return ids
}

/** 为新节点计算网格位置，避免与已有节点重叠（默认同排水平放置） */
export function computeGridPositions(existingNodes, count, anchor = null) {
  if (!count) return []
  const positions = []
  const gapX = 108
  const gapY = 72
  const cols = Math.min(4, Math.max(1, Math.ceil(Math.sqrt(count))))

  let baseX = 80
  let baseY = 80
  if (anchor) {
    baseX = anchor.x
    baseY = anchor.y
  } else if (existingNodes?.length) {
    const maxY = existingNodes.reduce((max, n) => {
      const h = parseFloat(n.style?.height) || PROP_H
      return Math.max(max, n.position.y + h)
    }, 0)
    baseX = existingNodes.reduce((min, n) => Math.min(min, n.position.x), existingNodes[0].position.x)
    baseY = maxY + 48
  }

  for (let i = 0; i < count; i += 1) {
    const col = i % cols
    const row = Math.floor(i / cols)
    positions.push({ x: baseX + col * gapX, y: baseY + row * gapY })
  }
  return positions
}

export function translateWaypoints(waypoints, dx, dy) {
  if (!waypoints?.length || (!dx && !dy)) return waypoints || []
  return waypoints.map((p) => ({ x: p.x + dx, y: p.y + dy }))
}

/**
 * 计算两个节点之间最干净的正交/直线连接几何（用于拖动单侧节点或一键规整连线）
 * - 水平或竖直近似对齐（<= 4px）时自动拉直为无折点直线；
 * - 要素 -> 关系枢纽（prop -> hub）采用经典 T/L 型汇入折线；
 * - 其余采用中点正交 Z 型折线，彻底消除歪斜对角折线。
 */
export function computeSmartEdgeGeometry(sourceNode, targetNode, existingEdge = {}) {
  if (!sourceNode || !targetNode) {
    return {
      sourceHandle: existingEdge.sourceHandle || 'right',
      targetHandle: existingEdge.targetHandle || 'left',
      waypoints: []
    }
  }

  const sRect = nodeRect(sourceNode)
  const tRect = nodeRect(targetNode)
  const sHub = isHubNodeType(sourceNode.type)
  const tHub = isHubNodeType(targetNode.type)
  const dx = tRect.cx - sRect.cx
  const dy = tRect.cy - sRect.cy
  const absDx = Math.abs(dx)
  const absDy = Math.abs(dy)
  const horizontalFlow = absDx >= absDy * 0.75

  const sourceHandle = sHub
    ? 'center-source'
    : (horizontalFlow ? (dx >= 0 ? 'right' : 'left') : (dy >= 0 ? 'bottom' : 'top'))
  const targetHandle = tHub
    ? 'center-target'
    : (horizontalFlow ? (dx >= 0 ? 'left' : 'right') : (dy >= 0 ? 'top' : 'bottom'))

  const pStart = handleConnectionPoint(sourceNode, sourceHandle)
  const pEnd = handleConnectionPoint(targetNode, targetHandle)

  // 已在水平或竖直方向对齐：直接生成笔直连线
  if (Math.abs(pStart.y - pEnd.y) <= 4 || Math.abs(pStart.x - pEnd.x) <= 4) {
    return { sourceHandle, targetHandle, waypoints: [] }
  }

  // 要素汇入关系圆点（如 P1/P2 -> +）：优先走单折角 L 型正交汇入，视觉最整洁
  if (!sHub && tHub) {
    if (horizontalFlow) {
      return {
        sourceHandle,
        targetHandle,
        waypoints: [{ x: Math.round(pEnd.x), y: Math.round(pStart.y) }]
      }
    }
    return {
      sourceHandle,
      targetHandle,
      waypoints: [{ x: Math.round(pStart.x), y: Math.round(pEnd.y) }]
    }
  }

  // 关系圆点指向关系圆点或结论要素：走标准中点正交折线
  if (horizontalFlow) {
    const midX = Math.round((pStart.x + pEnd.x) / 2)
    return {
      sourceHandle,
      targetHandle,
      waypoints: [
        { x: midX, y: Math.round(pStart.y) },
        { x: midX, y: Math.round(pEnd.y) }
      ]
    }
  }

  const midY = Math.round((pStart.y + pEnd.y) / 2)
  return {
    sourceHandle,
    targetHandle,
    waypoints: [
      { x: Math.round(pStart.x), y: midY },
      { x: Math.round(pEnd.x), y: midY }
    ]
  }
}

/** 节点拖动时，成组移动平移折点，单侧移动自动重算干净正交路径 */
export function applyNodeDragDelta(nodes, edges, deltas) {
  if (!deltas?.size) return edges
  const nodeById = new Map((nodes || []).map((n) => [n.id, n]))

  return edges.map((edge) => {
    const sourceDelta = deltas.get(edge.source)
    const targetDelta = deltas.get(edge.target)
    if (!sourceDelta && !targetDelta) return edge

    // 两端节点同时被选中拖动：保持内部折线相对形状整体平移
    if (sourceDelta && targetDelta) {
      const waypoints = edge.data?.waypoints || []
      if (!waypoints.length) return edge
      return {
        ...edge,
        data: {
          ...edge.data,
          waypoints: translateWaypoints(waypoints, sourceDelta.dx, sourceDelta.dy)
        }
      }
    }

    // 旧存档的折点未必带 customWaypoints，仍应随移动端平移。
    if (!edge.data?.locked && edge.data?.waypoints?.length &&
        !Object.hasOwn(edge.data, 'customWaypoints') && !edge.data?.points?.length && !edge.data?.path) {
      const delta = sourceDelta || targetDelta
      return { ...edge, data: { ...edge.data, waypoints: translateWaypoints(edge.data.waypoints, delta.dx, delta.dy) } }
    }
    // 锁定的连线或用户手动拉过自定义折点的连线：保留自定义折点不强制覆盖
    if (edge.data?.locked || edge.data?.customWaypoints) {
      return edge
    }

    const sourceNode = nodeById.get(edge.source)
    const targetNode = nodeById.get(edge.target)
    if (!sourceNode || !targetNode) return edge

    const smart = computeSmartEdgeGeometry(sourceNode, targetNode, edge)
    return {
      ...edge,
      sourceHandle: smart.sourceHandle,
      targetHandle: smart.targetHandle,
      data: {
        ...edge.data,
        sourceHandle: smart.sourceHandle,
        targetHandle: smart.targetHandle,
        waypoints: smart.waypoints,
        preserveGeometry: false
      }
    }
  })
}

export function updateEdgesAfterNodeMove(nodes, edges, deltas) {
  return rebuildEdgePaths(nodes, applyNodeDragDelta(nodes, edges, deltas), {
    preserveLocked: true,
    preserveGeometry: false
  })
}

/** 一键规整画布上所有未锁定连线为标准正交/直线 */
export function tidyUnlockedEdges(nodes, edges) {
  const nodeById = new Map((nodes || []).map((n) => [n.id, n]))
  const cleaned = (edges || []).map((edge) => {
    if (edge.data?.locked) return edge
    const sourceNode = nodeById.get(edge.source)
    const targetNode = nodeById.get(edge.target)
    if (!sourceNode || !targetNode) return edge
    const smart = computeSmartEdgeGeometry(sourceNode, targetNode, edge)
    const nextData = {
      ...edge.data,
      sourceHandle: smart.sourceHandle,
      targetHandle: smart.targetHandle,
      waypoints: smart.waypoints,
      customWaypoints: false,
      preserveGeometry: false
    }
    delete nextData.points
    delete nextData.path
    delete nextData.visiblePath
    return {
      ...edge,
      sourceHandle: smart.sourceHandle,
      targetHandle: smart.targetHandle,
      data: nextData
    }
  })
  return rebuildEdgePaths(nodes, cleaned, { preserveLocked: true })
}

/** 多选节点一键对齐 / 等距分布 */
export function alignNodePositions(nodes, selectedIds, mode = 'centerY') {
  const idSet = new Set(selectedIds || [])
  const targets = (nodes || []).filter((n) => idSet.has(n.id) && !n.data?.locked)
  if (targets.length < 2) return nodes

  const rects = new Map(targets.map((n) => [n.id, nodeRect(n)]))
  const nextPos = new Map()

  if (mode === 'left') {
    const minX = Math.round(Math.min(...targets.map((n) => rects.get(n.id).x)))
    targets.forEach((n) => nextPos.set(n.id, { x: minX, y: n.position.y }))
  } else if (mode === 'centerX') {
    const avgCx = targets.reduce((acc, n) => acc + rects.get(n.id).cx, 0) / targets.length
    targets.forEach((n) => {
      const r = rects.get(n.id)
      nextPos.set(n.id, { x: Math.round(avgCx - r.width / 2), y: n.position.y })
    })
  } else if (mode === 'centerY') {
    const avgCy = targets.reduce((acc, n) => acc + rects.get(n.id).cy, 0) / targets.length
    targets.forEach((n) => {
      const r = rects.get(n.id)
      nextPos.set(n.id, { x: n.position.x, y: Math.round(avgCy - r.height / 2) })
    })
  } else if (mode === 'distributeX' && targets.length >= 3) {
    const sorted = [...targets].sort((a, b) => rects.get(a.id).cx - rects.get(b.id).cx)
    const firstCx = rects.get(sorted[0].id).cx
    const lastCx = rects.get(sorted[sorted.length - 1].id).cx
    const step = (lastCx - firstCx) / (sorted.length - 1)
    sorted.forEach((n, idx) => {
      const r = rects.get(n.id)
      nextPos.set(n.id, { x: Math.round(firstCx + step * idx - r.width / 2), y: n.position.y })
    })
  } else if (mode === 'distributeY' && targets.length >= 3) {
    const sorted = [...targets].sort((a, b) => rects.get(a.id).cy - rects.get(b.id).cy)
    const firstCy = rects.get(sorted[0].id).cy
    const lastCy = rects.get(sorted[sorted.length - 1].id).cy
    const step = (lastCy - firstCy) / (sorted.length - 1)
    sorted.forEach((n, idx) => {
      const r = rects.get(n.id)
      nextPos.set(n.id, { x: n.position.x, y: Math.round(firstCy + step * idx - r.height / 2) })
    })
  }

  if (!nextPos.size) return nodes
  return nodes.map((n) => (nextPos.has(n.id) ? { ...n, position: nextPos.get(n.id) } : n))
}

export const ORTHO_SNAP_THRESHOLD = 6

/** 折点靠近相邻线段方向时吸附为水平/竖直 */
export function snapOrthogonalPoint(point, anchors, threshold = ORTHO_SNAP_THRESHOLD) {
  let { x, y } = point
  let snapH = false
  let snapV = false

  for (const anchor of anchors) {
    if (!anchor) continue
    if (Math.abs(y - anchor.y) <= threshold) {
      y = anchor.y
      snapH = true
    }
    if (Math.abs(x - anchor.x) <= threshold) {
      x = anchor.x
      snapV = true
    }
  }

  let hint = ''
  if (snapH && snapV) hint = 'both'
  else if (snapH) hint = 'horizontal'
  else if (snapV) hint = 'vertical'

  return { x, y, snapH, snapV, hint }
}

export function snapBendInPath(points, bendIndex, point, threshold = ORTHO_SNAP_THRESHOLD) {
  if (!points?.length || bendIndex <= 0 || bendIndex >= points.length - 1) {
    return snapOrthogonalPoint(point, [], threshold)
  }
  return snapOrthogonalPoint(point, [points[bendIndex - 1], points[bendIndex + 1]], threshold)
}

/** 仅采集中心轴对齐参考点（消除原先九宫格多锚点抖动，且允许与相连节点中心丝滑对齐） */
function collectNodeAlignAnchors(nodes, excludeIds = new Set()) {
  const anchors = []
  for (const node of nodes) {
    if (excludeIds.has(node.id)) continue
    const r = nodeRect(node)
    anchors.push({ x: r.cx, y: r.cy, left: isHubNode(node) ? null : r.x })
  }
  return anchors
}

export function getSnapAnchorExcludeIds(movingNodes, edges = []) {
  const excluded = new Set((movingNodes || []).map((node) => node.id))
  for (const node of movingNodes || []) {
    if (!isHubNodeType(node.type)) continue
    for (const edge of edges) {
      if (edge.source === node.id) excluded.add(edge.target)
      if (edge.target === node.id) excluded.add(edge.source)
    }
  }
  return excluded
}

function isHubNode(node) {
  return String(node?.type || '').startsWith('hub-')
}

/** 拖动节点时与附近节点中心轴水平/竖直对齐，并返回可视化辅助线坐标 */
export function snapNodePosition(node, position, allNodes, excludeIds = new Set(), threshold = ORTHO_SNAP_THRESHOLD) {
  const rect = nodeRect({ ...node, position })
  const { width, height } = rect
  const anchors = collectNodeAlignAnchors(allNodes, excludeIds)
  const hub = isHubNode(node)

  let x = position.x
  let y = position.y
  let guideX = null
  let guideY = null

  const cx = x + width / 2
  const cy = y + height / 2

  let bestXDist = threshold + 0.001
  for (const a of anchors) {
    const dCenter = Math.abs(cx - a.x)
    if (dCenter <= threshold && dCenter < bestXDist) {
      bestXDist = dCenter
      x = a.x - width / 2
      guideX = a.x
    } else if (!hub && a.left != null) {
      const dLeft = Math.abs(position.x - a.left)
      if (dLeft <= threshold - 1 && dLeft < bestXDist) {
        bestXDist = dLeft
        x = a.left
        guideX = a.left
      }
    }
  }

  let bestYDist = threshold + 0.001
  for (const a of anchors) {
    const dCenter = Math.abs(cy - a.y)
    if (dCenter <= threshold && dCenter < bestYDist) {
      bestYDist = dCenter
      y = a.y - height / 2
      guideY = a.y
    }
  }

  const snapV = guideX != null
  const snapH = guideY != null
  let hint = ''
  if (snapH && snapV) hint = 'both'
  else if (snapH) hint = 'horizontal'
  else if (snapV) hint = 'vertical'

  return {
    x: Math.round(x),
    y: Math.round(y),
    hint,
    guides: { x: guideX, y: guideY }
  }
}

/** 多选拖动时按首个节点中心轴吸附，整组同步偏移 */
export function snapNodesGroupPositions(movingNodes, allNodes, threshold = ORTHO_SNAP_THRESHOLD, edges = []) {
  if (!movingNodes?.length) return { positions: new Map(), hint: '', guides: { x: null, y: null } }

  const excludeIds = getSnapAnchorExcludeIds(movingNodes, edges)
  const lead = movingNodes[0]
  const snapped = snapNodePosition(lead, lead.position, allNodes, excludeIds, threshold)
  const dx = snapped.x - lead.position.x
  const dy = snapped.y - lead.position.y

  const positions = new Map()
  if (Math.abs(dx) < 0.01 && Math.abs(dy) < 0.01) {
    movingNodes.forEach((node) => positions.set(node.id, { ...node.position }))
    return { positions, hint: '', guides: snapped.guides }
  }

  movingNodes.forEach((node) => {
    positions.set(node.id, {
      x: Math.round(node.position.x + dx),
      y: Math.round(node.position.y + dy)
    })
  })
  return { positions, hint: snapped.hint, guides: snapped.guides }
}

export function createHubNode(relType, relKey, x, y, extraData = {}) {
  const type = hubTypeForRelation(relType)
  const size = HUB_SIZE[String(relType).toUpperCase()] || 24
  const id = `hub-${relKey}`
  return {
    id,
    type,
    position: { x: Math.round(x), y: Math.round(y) },
    data: {
      label: relType === 'J' || relType === 'M' ? '+' : '',
      hubKind: type,
      relKey,
      relType: String(relType).toUpperCase(),
      ...extraData
    },
    style: { width: `${size}px`, height: `${size}px` }
  }
}

export function createEdge(id, source, target, sourceHandle, targetHandle, extra = {}) {
  return {
    id,
    source,
    target,
    sourceHandle: sourceHandle || 'right',
    targetHandle: targetHandle || 'left',
    type: 'polyline',
    data: {
      points: [],
      directed: extra.directed ?? false,
      relKey: extra.relKey || '',
      ...extra
    }
  }
}

function drawableRelations(relations = []) {
  return (relations || []).filter((rel) => String(rel?.type || '').toUpperCase() !== 'I')
}

function sanitizeDocumentForDrawableRelations(doc, relations = []) {
  if (doc?.version !== 2) return doc
  const validRelKeys = new Set(drawableRelations(relations).map((rel) => String(rel.relId)))
  const nodes = (doc.nodes || []).filter((node) => {
    const relKey = String(node.data?.relKey || '')
    if (relKey && !validRelKeys.has(relKey)) return false
    if (isHubNodeType(node.type) && relKey && !validRelKeys.has(relKey)) return false
    if (node.type === 'prop' && getPropMemberIds(node).length > 1) return false
    return true
  })
  const nodeIds = new Set(nodes.map((node) => node.id))
  const edges = (doc.edges || []).filter((edge) => {
    if (!nodeIds.has(edge.source) || !nodeIds.has(edge.target)) return false
    const relKey = String(edge.data?.relKey || '')
    return !relKey || validRelKeys.has(relKey)
  })
  return { ...doc, nodes, edges }
}

function relationIdentityMap(relations = [], propositions = []) {
  const map = new Map()
  ;(relations || []).forEach((rel) => {
    const relId = String(rel?.relId || '')
    if (!relId) return
    const signature = buildRelationSemanticKey(rel, relations || [], propositions || [])
    if (signature) map.set(relId, signature)
  })
  return map
}

function withRelationIdentityData(data = {}, relationIdentityById = new Map()) {
  const relKey = String(data?.relKey || '')
  const relSignature = relKey ? relationIdentityById.get(relKey) : ''
  return {
    ...data,
    relSignature: relSignature || data?.relSignature || ''
  }
}

function normalizedRelKeyMap(relKeyMap) {
  if (!relKeyMap) return new Map()
  if (relKeyMap instanceof Map) return relKeyMap
  return new Map(Object.entries(relKeyMap))
}

function replaceRelationKeySegment(id, relKeyMap) {
  let nextId = String(id || '')
  relKeyMap.forEach((newKey, oldKey) => {
    if (!oldKey || !newKey || oldKey === newKey) return
    nextId = nextId.replace(new RegExp(`-${oldKey}(?=-|$)`, 'g'), `-${newKey}`)
  })
  return nextId
}

function remapDocumentRelationKeys(doc, relKeyMapInput) {
  const relKeyMap = normalizedRelKeyMap(relKeyMapInput)
  if (!relKeyMap.size || doc?.version !== 2) return doc

  const nodeIdMap = new Map()
  const nodes = (doc.nodes || []).map((node) => {
    const oldRelKey = String(node.data?.relKey || '')
    const newRelKey = relKeyMap.get(oldRelKey)
    const nextId = newRelKey ? replaceRelationKeySegment(node.id, relKeyMap) : node.id
    if (nextId !== node.id) nodeIdMap.set(node.id, nextId)
    return {
      ...node,
      id: nextId,
      data: newRelKey
        ? { ...node.data, relKey: newRelKey }
        : { ...node.data }
    }
  })

  const edges = (doc.edges || []).map((edge) => {
    const oldRelKey = String(edge.data?.relKey || '')
    const newRelKey = relKeyMap.get(oldRelKey)
    return {
      ...edge,
      id: newRelKey ? replaceRelationKeySegment(edge.id, relKeyMap) : edge.id,
      source: nodeIdMap.get(edge.source) || edge.source,
      target: nodeIdMap.get(edge.target) || edge.target,
      data: newRelKey
        ? { ...edge.data, relKey: newRelKey }
        : { ...edge.data }
    }
  })

  return { ...doc, nodes, edges }
}

function nodeMergeKey(node) {
  if (!node) return ''
  if (node.type === 'prop') return `prop:${node.data?.stableId || node.id}`
  if (isHubNodeType(node.type) && node.data?.relKey) {
    return `hub:${node.data.relKey}:${node.data.relType || node.type}`
  }
  return `id:${node.id}`
}

function shouldMatchBaseNodeBySemanticKey(node) {
  return !(node?.type === 'prop' && node.data?.repeatInstance)
}

function edgeEndpointMergeKey(nodeById, nodeId) {
  const node = nodeById.get(nodeId)
  return nodeMergeKey(node) || `node:${nodeId}`
}

function edgeMergeKey(edge, nodeById) {
  if (!edge) return ''
  return [
    edge.data?.relKey || '',
    edgeEndpointMergeKey(nodeById, edge.source),
    edgeEndpointMergeKey(nodeById, edge.target),
    edge.data?.directed ? '1' : '0'
  ].join('|')
}

function nodeSize(node) {
  return {
    width: parseFloat(node?.style?.width) || (isHubNodeType(node?.type) ? 24 : 56),
    height: parseFloat(node?.style?.height) || (isHubNodeType(node?.type) ? 24 : 36)
  }
}

function nodeBounds(node, padding = 20) {
  const { width, height } = nodeSize(node)
  return {
    left: node.position.x - padding,
    top: node.position.y - padding,
    right: node.position.x + width + padding,
    bottom: node.position.y + height + padding
  }
}

function boundsOverlap(a, b) {
  return a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
}

function avoidNodeOverlap(nodes, movableNodeIds) {
  if (!movableNodeIds?.size) return nodes
  const fixedNodes = nodes.filter((node) => !movableNodeIds.has(node.id))
  const placed = [...fixedNodes]
  const movedById = new Map()

  nodes.filter((node) => movableNodeIds.has(node.id)).forEach((node) => {
    let next = { ...node, position: { ...node.position } }
    let guard = 0
    while (placed.some((item) => boundsOverlap(nodeBounds(next), nodeBounds(item))) && guard < 80) {
      next = {
        ...next,
        position: {
          x: Math.round(next.position.x + 88),
          y: Math.round(next.position.y + (guard % 3 === 2 ? 64 : 0))
        }
      }
      guard += 1
    }
    placed.push(next)
    movedById.set(node.id, next)
  })

  return nodes.map((node) => movedById.get(node.id) || node)
}

export function reverseEdgeDirection(edge) {
  const waypoints = Array.isArray(edge?.data?.waypoints)
    ? edge.data.waypoints.map((p) => ({ ...p })).reverse()
    : (edge?.data?.points?.length > 2 ? edge.data.points.slice(1, -1).map((p) => ({ ...p })).reverse() : [])

  return {
    ...edge,
    source: edge.target,
    target: edge.source,
    sourceHandle: edge.targetHandle,
    targetHandle: edge.sourceHandle,
    data: {
      ...edge.data,
      directed: true,
      waypoints
    }
  }
}

/** 线段中点（draw.io 风格：拖拽中点生成折点） */
export function segmentMidpoints(points) {
  if (!points || points.length < 2) return []
  const mids = []
  for (let i = 0; i < points.length - 1; i += 1) {
    mids.push({
      segmentIndex: i,
      x: (points[i].x + points[i + 1].x) / 2,
      y: (points[i].y + points[i + 1].y) / 2
    })
  }
  return mids
}

/** 在线段中点插入折点并开始拖拽 */
export function insertBendAtSegment(points, segmentIndex) {
  const pts = points.map((p) => ({ ...p }))
  const a = pts[segmentIndex]
  const b = pts[segmentIndex + 1]
  const mid = { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 }
  pts.splice(segmentIndex + 1, 0, mid)
  return { points: pts, bendIndex: segmentIndex + 1 }
}

export function moveBendPoint(points, bendIndex, pos) {
  const pts = points.map((p) => ({ ...p }))
  if (bendIndex <= 0 || bendIndex >= pts.length - 1) return pts
  pts[bendIndex] = { x: pos.x, y: pos.y }
  return pts
}

export function removeBendPoint(points, bendIndex) {
  if (points.length <= 2) return points
  if (bendIndex <= 0 || bendIndex >= points.length - 1) return points
  return points.filter((_, i) => i !== bendIndex)
}

/** 根据连线路径端点推断节点连接点（自动布局导入 v2 时使用） */
export function inferHandleIdFromDirection(node, towardPoint) {
  if (isHubNodeType(node?.type)) return 'center-source'
  if (!node || !towardPoint) return 'right'
  const rect = nodeRect(node)
  const dx = towardPoint.x - rect.cx
  const dy = towardPoint.y - rect.cy
  if (Math.abs(dx) >= Math.abs(dy)) {
    return dx >= 0 ? 'right' : 'left'
  }
  return dy >= 0 ? 'bottom' : 'top'
}

export function inferHandleId(node, point) {
  if (!node || !point) return 'right'
  if (isHubNodeType(node.type)) return 'center-source'
  const handles = getNodeHandles(node)
  let bestId = handles[0]
  let bestDist = Infinity
  for (const handleId of handles) {
    const anchor = handleConnectionPoint(node, handleId)
    const dist = Math.hypot(anchor.x - point.x, anchor.y - point.y)
    if (dist < bestDist) {
      bestDist = dist
      bestId = handleId
    }
  }
  return bestId
}

function isNearHubCenter(node, point) {
  if (!node || !point || !isHubNodeType(node.type)) return false
  const rect = nodeRect(node)
  const r = Math.min(rect.width, rect.height) / 2
  return Math.hypot(point.x - rect.cx, point.y - rect.cy) <= r + 2
}

function hubHandleForEnd(end = 'source') {
  return end === 'target' ? 'center-target' : 'center-source'
}

function inferHandleForEndpoint(node, point, otherPoint, end = 'source') {
  if (!node || !point) return 'right'
  if (isHubNodeType(node.type)) return hubHandleForEnd(end)
  return inferHandleId(node, point)
}

function normalizeEdgePathPoints(edge, nodeById) {
  const raw = edge.data?.points || []
  if (raw.length < 2) return raw.map((p) => ({ ...p }))

  const points = raw.map((p) => ({ ...p }))
  const sourceNode = nodeById.get(edge.source)
  const targetNode = nodeById.get(edge.target)

  if (sourceNode && isHubNodeType(sourceNode.type)) {
    points[0] = handleConnectionPoint(sourceNode, 'center-source')
  }
  if (targetNode && isHubNodeType(targetNode.type)) {
    points[points.length - 1] = handleConnectionPoint(targetNode, 'center-target')
  }

  return points
}

function handleMatchesPoint(node, handleId, point, tolerance = 12) {
  if (!node || !handleId || !point) return false
  const anchor = handleConnectionPoint(node, handleId)
  return Math.hypot(anchor.x - point.x, anchor.y - point.y) <= tolerance
}

/** 从已有路径点补全/校正连线两端连接点（仅导入或缺失 handle 时使用） */
export function ensureEdgeHandles(edge, nodeById) {
  const points = normalizeEdgePathPoints(edge, nodeById)
  if (!points?.length) return edge

  const sourceNode = nodeById.get(edge.source)
  const targetNode = nodeById.get(edge.target)
  if (!sourceNode || !targetNode) return edge

  let sourceHandle = edge.sourceHandle || edge.data?.sourceHandle
  let targetHandle = edge.targetHandle || edge.data?.targetHandle
  const staleDefaults = sourceHandle === 'right' && targetHandle === 'left' && (
    !handleMatchesPoint(sourceNode, sourceHandle, points[0])
    || !handleMatchesPoint(targetNode, targetHandle, points[points.length - 1])
  )

  if (!sourceHandle || staleDefaults) {
    sourceHandle = inferHandleForEndpoint(sourceNode, points[0], points[points.length - 1], 'source')
  }
  if (!targetHandle || staleDefaults) {
    targetHandle = inferHandleForEndpoint(targetNode, points[points.length - 1], points[0], 'target')
  }

  return {
    ...edge,
    sourceHandle,
    targetHandle,
    data: {
      ...edge.data,
      points,
      sourceHandle,
      targetHandle
    }
  }
}

export function resolveEdgePoints(edge, nodeById) {
  const sourceNode = nodeById.get(edge.source)
  const targetNode = nodeById.get(edge.target)
  if (!sourceNode || !targetNode) return edge.data?.points || []

  const sourceHandle = edge.sourceHandle || edge.data?.sourceHandle
  const targetHandle = edge.targetHandle || edge.data?.targetHandle
  const sourceOut = sourceHandle
    ? handleConnectionPoint(sourceNode, sourceHandle)
    : handleConnectionPoint(sourceNode, 'right')
  const targetIn = targetHandle
    ? handleConnectionPoint(targetNode, targetHandle)
    : handleConnectionPoint(targetNode, 'left')

  const inner = Array.isArray(edge.data?.waypoints)
    ? edge.data.waypoints.map((p) => ({ ...p }))
    : (edge.data?.points?.length > 2 ? edge.data.points.slice(1, -1).map((p) => ({ ...p })) : [])

  if (inner.length) return [sourceOut, ...inner, targetIn]
  return [sourceOut, targetIn]
}

/** @param {{ inferHandles?: boolean }} options - inferHandles 仅用于导入/迁移，编辑中应传 false */
export function rebuildEdgePaths(nodes, edges, options = {}) {
  const { inferHandles = false, preserveLocked = false, preserveGeometry = false } = options
  const nodeById = new Map(nodes.map((n) => [n.id, n]))
  return edges.map((edge) => {
    if (
      preserveLocked &&
      (edge.data?.locked || (preserveGeometry && edge.data?.preserveGeometry)) &&
      (edge.data?.points?.length || edge.data?.path || edge.data?.visiblePath)
    ) {
      const working = (!edge.sourceHandle || !edge.targetHandle)
        ? ensureEdgeHandles(edge, nodeById)
        : edge
      const points = resolveEdgePoints(working, nodeById)
      const endpointShapes = edgeEndpointShapes(working, nodeById)
      const visiblePoints = points.length ? visibleEdgePoints(points, endpointShapes) : []
      return {
        ...working,
        data: {
          ...working.data,
          points,
          path: points.length ? pointsToSvgPath(points) : edge.data?.path,
          visiblePath: visiblePoints.length ? pointsToSvgPath(visiblePoints) : edge.data?.visiblePath,
          endpointShapes,
          waypoints: points.length > 2 ? points.slice(1, -1) : [],
          sourceHandle: working.sourceHandle,
          targetHandle: working.targetHandle
        }
      }
    }
    const working = inferHandles ? ensureEdgeHandles(edge, nodeById) : edge
    const points = resolveEdgePoints(working, nodeById)
    const endpointShapes = edgeEndpointShapes(working, nodeById)
    const visiblePoints = visibleEdgePoints(points, endpointShapes)
    return {
      ...working,
      sourceHandle: working.sourceHandle,
      targetHandle: working.targetHandle,
      data: {
        ...working.data,
        points,
        path: pointsToSvgPath(points),
        visiblePath: pointsToSvgPath(visiblePoints),
        endpointShapes,
        waypoints: points.length > 2 ? points.slice(1, -1) : [],
        sourceHandle: working.sourceHandle,
        targetHandle: working.targetHandle
      }
    }
  })
}

/** 重连端点吸附：优先当前端所在节点上的连接点，再考虑其他节点 */
export function findReconnectHandleSnap(nodes, flowPoint, edge, end, options = {}) {
  const withEndAwareHubHandle = (snap) => {
    if (!snap) return snap
    const node = (nodes || []).find((item) => item.id === snap.nodeId)
    if (!isHubNodeType(node?.type)) return snap
    return {
      ...snap,
      handleId: hubHandleForEnd(end),
      point: handleConnectionPoint(node, hubHandleForEnd(end))
    }
  }
  const anchorNodeId = end === 'source' ? edge.source : edge.target
  const otherNodeId = end === 'source' ? edge.target : edge.source
  const anchorNode = (nodes || []).find((node) => node.id === anchorNodeId)
  if (anchorNode) {
    const local = findNearestHandle([anchorNode], flowPoint, { threshold: options.localThreshold ?? 56 })
    if (local) return withEndAwareHubHandle(local)
  }
  return withEndAwareHubHandle(findNearestHandle(nodes, flowPoint, {
    excludeNodeId: otherNodeId,
    threshold: options.remoteThreshold ?? 40
  }))
}


export function decorateForEditor(nodes, edges, options = {}) {
  const { editable = true, tool = 'select', edgeReconnect = false } = options
  const showHandles = editable && (tool === 'connect' || edgeReconnect)
  const canSelect = editable && (tool === 'select' || tool === 'pan')
  return {
    nodes: nodes.map((node) => {
      const isSelected = !!node.selected
      const locked = !!node.data?.locked
      return {
        ...node,
        zIndex: isHubNodeType(node.type) ? 20 : node.zIndex,
        draggable: canSelect && !locked,
        selectable: canSelect,
        deletable: !locked,
        selected: isSelected,
        data: {
          ...node.data,
          locked,
          editable: canSelect && !locked,
          showHandles: showHandles && !locked,
          selected: isSelected,
          highlighted: isSelected
        }
      }
    }),
    edges: edges.map((edge) => {
      const isSelected = !!edge.selected
      const locked = !!edge.data?.locked
      return {
        ...edge,
        selectable: canSelect,
        deletable: !locked,
        selected: isSelected,
        data: {
          ...edge.data,
          locked,
          editable: editable && !locked,
          selected: isSelected
        }
      }
    })
  }
}

/** 从标注数据生成初始文档 */
export async function importFromAnnotation(propositions, relations, includeUnlinked = false) {
  if (!propositions?.length) return EMPTY_DOCUMENT()
  const graphRelations = drawableRelations(relations || [])
  const relationIdentityById = relationIdentityMap(graphRelations, propositions || [])
  const layout = await layoutArgumentGraphWithElk(propositions, graphRelations, includeUnlinked)
  const nodes = layout.nodes.map((n) => ({
    ...n,
    data: withRelationIdentityData(n.data, relationIdentityById)
  }))
  const nodeById = new Map(nodes.map((n) => [n.id, n]))
  const edges = layout.edges.map((e) => {
    const points = e.data?.points || []
    return ensureEdgeHandles({
      ...e,
      type: 'polyline',
      data: {
        ...withRelationIdentityData(e.data, relationIdentityById),
        waypoints: points.length > 2 ? points.slice(1, -1).map((p) => ({ ...p })) : []
      }
    }, nodeById)
  })
  return {
    version: 2,
    nodes,
    edges: rebuildEdgePaths(nodes, edges)
  }
}

/**
 * 将手工编辑后的 v2 画布与最新标注数据同步：
 * - 当前要素/关系重新生成一份自动图，确保新增关系一定出现；
 * - 已存在的节点保留手动位置、尺寸和编辑器里的节点数据；
 * - 已存在的边保留手动连接点、折点和箭头设置；
 * - 已从标注中删除的要素/关系不再保留，避免旧图示覆盖新数据；
 * - 编辑器手工新增的关系节点作为图示元素保留。
 */
export async function mergeDocumentWithAnnotation(existingDoc, propositions, relations, options = {}) {
  const { preserveUnlocked = true, relKeyMap = new Map() } = options
  const graphRelations = drawableRelations(relations || [])
  const base = await importFromAnnotation(propositions, graphRelations)
  const remappedExistingDoc = remapDocumentRelationKeys(existingDoc, relKeyMap)
  if (remappedExistingDoc?.version !== 2 || !remappedExistingDoc?.nodes?.length) return base

  const hasLocks = (remappedExistingDoc.nodes || []).some((node) => node.data?.locked)
    || (remappedExistingDoc.edges || []).some((edge) => edge.data?.locked)
  if (!preserveUnlocked && !hasLocks) return base
  const keepExisting = preserveUnlocked || hasLocks

  const validPropIds = new Set((propositions || []).map((p) => p.propId))
  const validRelKeys = new Set(graphRelations.map((rel) => String(rel.relId)))
  const relationIdentityById = relationIdentityMap(graphRelations, propositions || [])
  const baseNodeIds = new Set(base.nodes.map((node) => node.id))
  const baseNodeById = new Map(base.nodes.map((node) => [node.id, node]))
  const existingNodeById = new Map((remappedExistingDoc.nodes || []).map((node) => [node.id, node]))
  const existingNodeByKey = new Map(
    (remappedExistingDoc.nodes || [])
      .filter(shouldMatchBaseNodeBySemanticKey)
      .map((node) => [nodeMergeKey(node), node])
  )
  const nodeIdToBaseId = new Map()
  const movableNodeIds = new Set()

  let nodes = base.nodes.map((node) => {
    const existing = existingNodeById.get(node.id) || existingNodeByKey.get(nodeMergeKey(node))
    if (!existing) {
      movableNodeIds.add(node.id)
      return node
    }
    nodeIdToBaseId.set(existing.id, node.id)
    if (!keepExisting) return node
    return {
      ...node,
      position: { ...(existing.position || node.position) },
      style: { ...(node.style || {}), ...(existing.style || {}) },
      data: {
        ...node.data,
        ...existing.data,
        stableId: node.data?.stableId,
        tag: node.data?.tag,
        text: node.data?.text,
        relKey: node.data?.relKey,
        relSignature: node.data?.relSignature || relationIdentityById.get(String(node.data?.relKey || '')) || '',
        relType: node.data?.relType,
        hubKind: node.data?.hubKind,
        locked: !!existing.data?.locked
      }
    }
  })

  ;(remappedExistingDoc.nodes || []).forEach((node) => {
    if (baseNodeIds.has(node.id)) return
    if (nodeIdToBaseId.has(node.id)) return
    if (!keepExisting) return
    if (node.data?.locked && node.data?.relKey && validRelKeys.has(String(node.data.relKey))) {
      nodes.push(node)
      return
    }
    if (node.data?.manualGraphNode && isHubNodeType(node.type)) {
      nodes.push(node)
      return
    }
    if (node.type === 'prop') {
      const members = getPropMemberIds(node)
      if (members.length === 1 && validPropIds.has(members[0])) nodes.push(node)
    }
  })

  nodes = avoidNodeOverlap(nodes, movableNodeIds)

  const nodeIds = new Set(nodes.map((node) => node.id))
  const mergedNodeById = new Map(nodes.map((node) => [node.id, node]))
  const existingNodeForEdgeKeyById = new Map((remappedExistingDoc.nodes || []).map((node) => {
    const mappedId = nodeIdToBaseId.get(node.id) || node.id
    const mappedNode = mergedNodeById.get(mappedId) || node
    return [node.id, mappedNode]
  }))
  const existingEdgeById = new Map((remappedExistingDoc.edges || []).map((edge) => [edge.id, edge]))
  const existingEdgeByKey = new Map((remappedExistingDoc.edges || []).map((edge) => [
    edgeMergeKey(edge, existingNodeForEdgeKeyById),
    edge
  ]))
  const baseNodeForEdgeKeyById = new Map(base.nodes.map((node) => [node.id, node]))
  const consumedExistingEdgeIds = new Set()
  const edges = base.edges.map((edge) => {
    const existing = existingEdgeById.get(edge.id) || existingEdgeByKey.get(edgeMergeKey(edge, baseNodeForEdgeKeyById))
    if (!existing) return edge
    if (!keepExisting) return edge
    consumedExistingEdgeIds.add(existing.id)
    return {
      ...edge,
      source: nodeIds.has(nodeIdToBaseId.get(existing.source) || existing.source)
        ? (nodeIdToBaseId.get(existing.source) || existing.source)
        : edge.source,
      target: nodeIds.has(nodeIdToBaseId.get(existing.target) || existing.target)
        ? (nodeIdToBaseId.get(existing.target) || existing.target)
        : edge.target,
      sourceHandle: existing.sourceHandle || edge.sourceHandle,
      targetHandle: existing.targetHandle || edge.targetHandle,
      data: {
        ...edge.data,
        ...existing.data,
        relKey: edge.data?.relKey,
        relSignature: edge.data?.relSignature || relationIdentityById.get(String(edge.data?.relKey || '')) || existing.data?.relSignature || '',
        directed: existing.data?.directed ?? edge.data?.directed ?? false,
        points: existing.data?.points || edge.data?.points || [],
        path: existing.data?.path || edge.data?.path,
        visiblePath: existing.data?.visiblePath || edge.data?.visiblePath,
        endpointShapes: existing.data?.endpointShapes || edge.data?.endpointShapes,
        waypoints: existing.data?.waypoints || [],
        preserveGeometry: !!(existing.data?.points?.length || existing.data?.path || existing.data?.visiblePath),
        locked: !!existing.data?.locked
      }
    }
  })

  ;(remappedExistingDoc.edges || []).forEach((edge) => {
    if (consumedExistingEdgeIds.has(edge.id)) return
    if (!keepExisting) return
    const source = nodeIdToBaseId.get(edge.source) || edge.source
    const target = nodeIdToBaseId.get(edge.target) || edge.target
    if (!nodeIds.has(source) || !nodeIds.has(target)) return
    if (edge.data?.relKey) {
      if (!validRelKeys.has(String(edge.data.relKey))) return
    }
    edges.push({
      ...edge,
      source,
      target,
      data: {
        ...edge.data,
        relSignature: edge.data?.relSignature || relationIdentityById.get(String(edge.data?.relKey || '')) || '',
        preserveGeometry: !!(edge.data?.points?.length || edge.data?.path || edge.data?.visiblePath)
      }
    })
  })

  return {
    version: 2,
    nodes,
    edges: rebuildEdgePaths(nodes, edges, { preserveLocked: true, preserveGeometry: true })
  }
}

export function removeRelationsFromDocument(doc, relationIds = []) {
  if (doc?.version !== 2 || !relationIds?.length) return doc
  const relSet = new Set(relationIds.map(String))
  const removedNodeIds = new Set(
    (doc.nodes || [])
      .filter((node) => node.data?.relKey && relSet.has(String(node.data.relKey)))
      .map((node) => node.id)
  )
  const nodes = (doc.nodes || []).filter((node) => !removedNodeIds.has(node.id))
  const nodeIds = new Set(nodes.map((node) => node.id))
  const edges = (doc.edges || []).filter((edge) => {
    if (!nodeIds.has(edge.source) || !nodeIds.has(edge.target)) return false
    if (edge.data?.relKey && relSet.has(String(edge.data.relKey))) return false
    return true
  })
  return {
    ...doc,
    nodes,
    edges: rebuildEdgePaths(nodes, edges)
  }
}

export function clearGeneratedGraphPreserveLocked(doc) {
  if (doc?.version !== 2 || !doc.nodes?.length) return EMPTY_DOCUMENT()
  const lockedNodeIds = new Set(
    (doc.nodes || [])
      .filter((node) => node.data?.locked)
      .map((node) => node.id)
  )
  const keptEdges = (doc.edges || []).filter((edge) => {
    if (edge.data?.locked) return true
    return lockedNodeIds.has(edge.source) && lockedNodeIds.has(edge.target)
  })
  keptEdges.forEach((edge) => {
    lockedNodeIds.add(edge.source)
    lockedNodeIds.add(edge.target)
  })
  const nodes = (doc.nodes || []).filter((node) => lockedNodeIds.has(node.id))
  const nodeIds = new Set(nodes.map((node) => node.id))
  const edges = keptEdges.filter((edge) => nodeIds.has(edge.source) && nodeIds.has(edge.target))
  return {
    version: 2,
    nodes,
    edges: rebuildEdgePaths(nodes, edges, { preserveLocked: true, preserveGeometry: true })
  }
}

/** v1 layoutOverride 迁移到 v2 */
export async function migrateLayoutToDocument(graphLayout, propositions, relations) {
  if (graphLayout?.version === 2 && (graphLayout.nodes?.length || graphLayout.edges?.length)) {
    const doc = sanitizeDocumentForDrawableRelations(cloneDocument(graphLayout), relations || [])
    return {
      ...doc,
      edges: rebuildEdgePaths(doc.nodes, doc.edges, {
        preserveLocked: true,
        preserveGeometry: true
      })
    }
  }
  if (graphLayout?.version === 2) return cloneDocument(graphLayout)
  const base = await importFromAnnotation(propositions, relations, true)
  if (!graphLayout || graphLayout.version !== 1) return base

  const nodeById = new Map(base.nodes.map((n) => [n.id, n]))
  base.nodes = base.nodes.map((node) => {
    const pos = graphLayout.nodePositions?.[node.id]
    return pos ? { ...node, position: { x: pos.x, y: pos.y } } : node
  })

  base.edges = base.edges.map((edge) => {
    const style = graphLayout.edgeStyles?.[edge.id] || {}
    return {
      ...edge,
      sourceHandle: style.sourceHandle || edge.sourceHandle,
      targetHandle: style.targetHandle || edge.targetHandle,
      data: {
        ...edge.data,
        waypoints: style.waypoints || edge.data?.waypoints || [],
        directed: style.directed ?? edge.data?.directed ?? false,
        sourceHandle: style.sourceHandle,
        targetHandle: style.targetHandle
      }
    }
  })

  return { version: 2, nodes: base.nodes, edges: rebuildEdgePaths(base.nodes, base.edges) }
}

export function documentSummary(doc) {
  const propCount = (doc?.nodes || []).filter((n) => n.type === 'prop').length
  const hubCount = (doc?.nodes || []).filter((n) => String(n.type || '').startsWith('hub-')).length
  return {
    props: propCount,
    hubs: hubCount,
    edges: (doc?.edges || []).length
  }
}

export function savedGraphDocumentForDisplay(doc) {
  if (Number(doc?.version || 0) < 2) {
    return { nodes: doc?.nodes || [], edges: doc?.edges || [] }
  }
  const nodes = (doc.nodes || []).map((node) => ({
    ...node,
    position: { ...(node.position || { x: 0, y: 0 }) },
    data: { ...(node.data || {}) },
    style: node.style ? { ...node.style } : undefined
  }))
  const nodeIds = new Set(nodes.map((node) => node.id))
  const edges = (doc.edges || [])
    .filter((edge) => nodeIds.has(edge.source) && nodeIds.has(edge.target))
    .map((edge) => ({
      ...edge,
      data: {
        ...(edge.data || {}),
        points: Array.isArray(edge.data?.points)
          ? edge.data.points.map((point) => ({ ...point }))
          : [],
        waypoints: Array.isArray(edge.data?.waypoints)
          ? edge.data.waypoints.map((point) => ({ ...point }))
          : []
      }
    }))
  return { nodes, edges }
}

export { pointsToSvgPath, orthogonalPath, cloneLayout }
