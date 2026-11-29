import { describe, expect, it } from 'vitest'
import {
  createPropNode,
  createPropNodeFromProposition,
  createPropNodeInstanceFromProposition,
  createHubNode,
  createEdge,
  segmentMidpoints,
  insertBendAtSegment,
  moveBendPoint,
  getSnapAnchorExcludeIds,
  snapBendInPath,
  snapNodePosition,
  snapNodesGroupPositions,
  EMPTY_DOCUMENT,
  nextPropId,
  getCanvasPropIds,
  computeGridPositions,
  findNearestHandle,
  findReconnectHandleSnap,
  getNodeHandles,
  HUB_HANDLE_IDS,
  mergePropNodesAsIdentity,
  rebuildEdgePaths,
  inferHandleId,
  inferHandleIdFromDirection,
  ensureEdgeHandles,
  updateEdgesAfterNodeMove,
  reverseEdgeDirection,
  visibleEdgePoints,
  mergeDocumentWithAnnotation,
  propositionsForGraphEditor,
  savedGraphDocumentForDisplay
} from '../graphDocument.js'

describe('graphDocument', () => {
  it('provides current annotation propositions to a cleared graph editor when relations still exist', () => {
    const currentPropositions = [
      { propId: 'P1', tag: 'F', text: 'one' },
      { propId: 'P2', tag: 'F', text: 'two' }
    ]
    const currentRelations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] }
    ]
    const result = propositionsForGraphEditor(currentPropositions, currentRelations, [])

    expect(result).toEqual(currentPropositions)
  })

  it('creates proposition and hub nodes', () => {
    const prop = createPropNode('P1', 10, 20)
    expect(prop.type).toBe('prop')
    expect(prop.position).toEqual({ x: 10, y: 20 })

    const hub = createHubNode('S', 'R1', 100, 100)
    expect(hub.type).toBe('hub-s')
    expect(hub.data.relKey).toBe('R1')
  })

  it('generates next proposition id', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 0, 0)]
    expect(nextPropId(nodes)).toBe('P3')
  })

  it('computes segment midpoints for draw.io style editing', () => {
    const points = [{ x: 0, y: 0 }, { x: 100, y: 0 }, { x: 100, y: 50 }]
    const mids = segmentMidpoints(points)
    expect(mids).toHaveLength(2)
    expect(mids[0]).toMatchObject({ segmentIndex: 0, x: 50, y: 0 })
    expect(mids[1]).toMatchObject({ segmentIndex: 1, x: 100, y: 25 })
  })

  it('inserts bend at segment midpoint', () => {
    const points = [{ x: 0, y: 0 }, { x: 100, y: 0 }]
    const { points: next, bendIndex } = insertBendAtSegment(points, 0)
    expect(next).toHaveLength(3)
    expect(next[1]).toEqual({ x: 50, y: 0 })
    expect(bendIndex).toBe(1)
  })

  it('moves interior bend point', () => {
    const points = [{ x: 0, y: 0 }, { x: 50, y: 0 }, { x: 100, y: 0 }]
    const moved = moveBendPoint(points, 1, { x: 50, y: 40 })
    expect(moved[1]).toEqual({ x: 50, y: 40 })
  })

  it('rebuilds edge paths from node handles', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const edges = [createEdge('e1', 'P1', 'P2', 'right', 'left')]
    const rebuilt = rebuildEdgePaths(nodes, edges)
    expect(rebuilt[0].data.points.length).toBeGreaterThanOrEqual(2)
    expect(rebuilt[0].data.path).toContain('M')
  })

  it('infers top/bottom handles when importing auto-layout edges', () => {
    const nodes = [createPropNode('P1', 100, 100), createPropNode('P2', 100, 200)]
    const sourceBottom = { x: 130, y: 134 }
    const targetTop = { x: 130, y: 200 }
    const edges = [{
      id: 'e1',
      source: 'P1',
      target: 'P2',
      type: 'polyline',
      data: {
        points: [sourceBottom, targetTop],
        directed: true
      }
    }]
    const rebuilt = rebuildEdgePaths(nodes, edges, { inferHandles: true })
    expect(rebuilt[0].sourceHandle).toBe('bottom')
    expect(rebuilt[0].targetHandle).toBe('top')
    expect(inferHandleId(nodes[0], sourceBottom)).toBe('bottom')
    expect(inferHandleId(nodes[1], targetTop)).toBe('top')
  })

  it('preserves target handle when only source handle changes', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const edges = [{
      id: 'e1',
      source: 'P1',
      target: 'P2',
      sourceHandle: 'right',
      targetHandle: 'left',
      type: 'polyline',
      data: {
        points: [{ x: 60, y: 17 }, { x: 200, y: 17 }],
        waypoints: [],
        directed: false
      }
    }]
    const updated = [{
      ...edges[0],
      sourceHandle: 'bottom'
    }]
    const rebuilt = rebuildEdgePaths(nodes, updated, { inferHandles: false })
    expect(rebuilt[0].sourceHandle).toBe('bottom')
    expect(rebuilt[0].targetHandle).toBe('left')
  })

  it('findReconnectHandleSnap prefers handles on the anchor node', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const edge = { source: 'P1', target: 'P2' }
    const topHandle = { x: 30, y: 0 }
    const snap = findReconnectHandleSnap(nodes, topHandle, edge, 'source')
    expect(snap?.nodeId).toBe('P1')
    expect(snap?.handleId).toBe('top')
  })

  it('corrects mismatched default left/right handles from saved paths', () => {
    const nodes = [createPropNode('P1', 100, 100), createPropNode('P2', 100, 220)]
    const edges = [{
      id: 'e1',
      source: 'P1',
      target: 'P2',
      sourceHandle: 'right',
      targetHandle: 'left',
      type: 'polyline',
      data: {
        points: [{ x: 130, y: 134 }, { x: 130, y: 220 }],
        directed: true
      }
    }]
    const rebuilt = rebuildEdgePaths(nodes, edges, { inferHandles: true })
    expect(rebuilt[0].sourceHandle).toBe('bottom')
    expect(rebuilt[0].targetHandle).toBe('top')
  })

  it('keeps relation hub endpoints centered while drawing visible lines to the border', () => {
    const hub = createHubNode('J', 'R1', 200, 100)
    const left = createPropNode('P1', 100, 100)
    const right = createPropNode('P2', 280, 100)
    const nodes = [left, hub, right]
    const hubCenter = { x: 212, y: 112 }

    const edges = [{
      id: 'e1',
      source: 'P1',
      target: hub.id,
      type: 'polyline',
      data: { points: [{ x: 160, y: 117 }, hubCenter], directed: false }
    }, {
      id: 'e2',
      source: hub.id,
      target: 'P2',
      type: 'polyline',
      data: { points: [hubCenter, { x: 280, y: 117 }], directed: false }
    }]

    const rebuilt = rebuildEdgePaths(nodes, edges, { inferHandles: true })
    expect(rebuilt[0].targetHandle).toBe('center-target')
    expect(rebuilt[1].sourceHandle).toBe('center-source')

    const inEnd = rebuilt[0].data.points[rebuilt[0].data.points.length - 1]
    const outStart = rebuilt[1].data.points[0]
    expect(inEnd).toEqual(hubCenter)
    expect(outStart).toEqual(hubCenter)

    const visibleIn = visibleEdgePoints(rebuilt[0].data.points, rebuilt[0].data.endpointShapes)
    const visibleOut = visibleEdgePoints(rebuilt[1].data.points, rebuilt[1].data.endpointShapes)
    const visibleInEnd = visibleIn[visibleIn.length - 1]
    const visibleOutStart = visibleOut[0]
    expect(Math.hypot(visibleInEnd.x - hubCenter.x, visibleInEnd.y - hubCenter.y)).toBeCloseTo(12, 4)
    expect(Math.hypot(visibleOutStart.x - hubCenter.x, visibleOutStart.y - hubCenter.y)).toBeCloseTo(12, 4)
    expect(inferHandleIdFromDirection(hub, left.position)).toBe('center-source')
  })

  it('empty document template', () => {
    expect(EMPTY_DOCUMENT()).toEqual({ version: 2, nodes: [], edges: [] })
  })

  it('tracks canvas proposition ids', () => {
    const nodes = [createPropNode('P1', 0, 0), createHubNode('S', 'R1', 0, 0)]
    expect(getCanvasPropIds(nodes)).toEqual(new Set(['P1']))
  })

  it('merges proposition nodes into identity group', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 120, 0)]
    const edges = [createEdge('e1', 'P1', 'P2', 'right', 'left')]
    const result = mergePropNodesAsIdentity(nodes, edges, ['P1', 'P2'])
    expect(result.nodes).toHaveLength(1)
    expect(result.nodes[0].data.label).toBe('P1 / P2')
    expect(result.nodes[0].data.identityMembers).toEqual(['P1', 'P2'])
    expect(getCanvasPropIds(result.nodes)).toEqual(new Set(['P1', 'P2']))
    expect(result.edges).toHaveLength(0)
  })

  it('merges edges when combining identity nodes', () => {
    const hub = createHubNode('S', 'R1', 60, 0)
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 120, 0), hub]
    const edges = [
      createEdge('e1', 'P1', hub.id, 'right', 'left'),
      createEdge('e2', 'P2', hub.id, 'right', 'left')
    ]
    const result = mergePropNodesAsIdentity(nodes, edges, ['P1', 'P2'])
    expect(result.nodes).toHaveLength(2)
    expect(result.edges).toHaveLength(1)
    expect(result.edges[0].source).toBe('P1')
    expect(result.edges[0].target).toBe(hub.id)
  })

  it('computes grid positions for batch add', () => {
    const positions = computeGridPositions([], 3)
    expect(positions).toHaveLength(3)
    expect(positions[0]).toEqual({ x: 80, y: 80 })
  })

  it('creates prop node from proposition data', () => {
    const node = createPropNodeFromProposition({ propId: 'P2', tag: 'SF', text: 'hello' }, 10, 20)
    expect(node.id).toBe('P2')
    expect(node.data.tag).toBe('SF')
  })

  it('creates repeatable visual proposition instances with stable semantic ids', () => {
    const proposition = { propId: 'P2', tag: 'SF', text: 'hello' }
    const existing = [createPropNodeFromProposition(proposition, 10, 20)]
    const duplicate = createPropNodeInstanceFromProposition(proposition, existing, 120, 20)

    expect(duplicate.id).not.toBe('P2')
    expect(duplicate.id).not.toBe(existing[0].id)
    expect(duplicate.data.label).toBe('P2')
    expect(duplicate.data.stableId).toBe('P2')
    expect(getCanvasPropIds([...existing, duplicate])).toEqual(new Set(['P2']))
  })

  it('preserves repeated visual proposition instances when regenerating from annotations', async () => {
    const propositions = [{ propId: 'P2', tag: 'SF', text: 'hello' }]
    const existingDoc = {
      version: 2,
      nodes: [
        createPropNodeFromProposition(propositions[0], 10, 20),
        createPropNodeInstanceFromProposition(
          propositions[0],
          [createPropNodeFromProposition(propositions[0], 10, 20)],
          120,
          20
        )
      ],
      edges: []
    }

    const merged = await mergeDocumentWithAnnotation(existingDoc, propositions, [])

    expect(merged.nodes.filter((node) => node.type === 'prop' && node.data?.stableId === 'P2')).toHaveLength(2)
  })

  it('translates edge waypoints when nodes move', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const edges = [{
      ...createEdge('e1', 'P1', 'P2', 'right', 'left'),
      data: { waypoints: [{ x: 100, y: 0 }, { x: 100, y: 20 }] }
    }]
    const deltas = new Map([['P1', { dx: 10, dy: 5 }]])
    const updated = updateEdgesAfterNodeMove(nodes, edges, deltas)
    expect(updated[0].data.waypoints[0]).toEqual({ x: 110, y: 5 })
  })

  it('snaps bend points to horizontal and vertical guides', () => {
    const points = [{ x: 0, y: 0 }, { x: 52, y: 18 }, { x: 100, y: 0 }]
    const horizontal = snapBendInPath(points, 1, { x: 50, y: 3 })
    expect(horizontal.y).toBe(0)
    expect(horizontal.hint).toBe('horizontal')

    const vertical = snapBendInPath(points, 1, { x: 98, y: 40 })
    expect(vertical.x).toBe(100)
    expect(vertical.hint).toBe('vertical')
  })

  it('clears waypoints when explicitly empty', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const edges = [{
      ...createEdge('e1', 'P1', 'P2', 'right', 'left'),
      data: {
        waypoints: [],
        points: [{ x: 0, y: 17 }, { x: 100, y: 17 }, { x: 100, y: 0 }, { x: 200, y: 17 }]
      }
    }]
    const rebuilt = rebuildEdgePaths(nodes, edges)
    expect(rebuilt[0].data.waypoints).toEqual([])
    expect(rebuilt[0].data.points).toHaveLength(2)
  })

  it('reverses directed edge endpoints and waypoints', () => {
    const edge = {
      ...createEdge('e1', 'P1', 'P2', 'right', 'left'),
      data: {
        directed: true,
        waypoints: [{ x: 80, y: 10 }, { x: 120, y: 20 }]
      }
    }

    const reversed = reverseEdgeDirection(edge)
    expect(reversed.source).toBe('P2')
    expect(reversed.target).toBe('P1')
    expect(reversed.sourceHandle).toBe('left')
    expect(reversed.targetHandle).toBe('right')
    expect(reversed.data.directed).toBe(true)
    expect(reversed.data.waypoints).toEqual([{ x: 120, y: 20 }, { x: 80, y: 10 }])
  })

  it('snaps dragged node to nearby node alignment', () => {
    const nodes = [createPropNode('P1', 0, 0), createPropNode('P2', 200, 0)]
    const snapped = snapNodePosition(nodes[1], { x: 198, y: 6 }, nodes, new Set(['P2']))
    expect(snapped.y).toBe(0)
    expect(snapped.hint).toBe('horizontal')
  })

  it('does not snap hub to connected proposition nodes', () => {
    const nodes = [createPropNode('P1', 0, 0), createHubNode('S', 'R1', 100, 10)]
    const hub = { ...nodes[1], position: { x: 100, y: 6 } }
    const edges = [createEdge('e1', 'P1', hub.id, 'right', 'left')]
    const excludeIds = getSnapAnchorExcludeIds([hub], edges)
    const snapped = snapNodePosition(hub, hub.position, nodes, excludeIds)
    expect(snapped.y).toBe(6)
    expect(snapped.hint).toBe('')
  })

  it('finds the single center handle for hub nodes', () => {
    const nodes = [createHubNode('S', 'R1', 100, 100)]
    const near = findNearestHandle(nodes, { x: nodes[0].position.x + 7, y: nodes[0].position.y + 7 })
    expect(near?.handleId).toBe('center-source')
    expect(getNodeHandles(nodes[0])).toEqual(HUB_HANDLE_IDS)
  })

  it('preserves saved manual edges to relation hubs when regenerating from annotations', async () => {
    const propositions = [
      { propId: 'P5', tag: 'F', text: 'five' },
      { propId: 'P6', tag: 'F', text: 'six' },
      { propId: 'P7', tag: 'F', text: 'seven' }
    ]
    const relations = [
      { relId: 'R1', type: 'J', source: 'P5', target: 'P6', members: ['P5', 'P6'] }
    ]
    const hub = createHubNode('J', 'R1', 160, 120)
    const nodes = [
      createPropNodeFromProposition(propositions[0], 0, 120),
      createPropNodeFromProposition(propositions[1], 80, 220),
      createPropNodeFromProposition(propositions[2], 240, 220),
      hub
    ]
    const manualEdge = createEdge('e-manual', 'P7', hub.id, 'left', 'center-target', {
      directed: false
    })
    const existingDoc = {
      version: 2,
      nodes,
      edges: [manualEdge]
    }

    const merged = await mergeDocumentWithAnnotation(existingDoc, propositions, relations)

    const mergedNodeById = new Map(merged.nodes.map((node) => [node.id, node]))
    expect(merged.edges.some((edge) => {
      const source = mergedNodeById.get(edge.source)
      const target = mergedNodeById.get(edge.target)
      return edge.id === 'e-manual'
        && source?.data?.stableId === 'P7'
        && target?.data?.relKey === 'R1'
    })).toBe(true)
  })

  it('preserves editor-added relation hubs and their edges when regenerating', async () => {
    const propositions = [
      { propId: 'P1', tag: 'F', text: 'one' },
      { propId: 'P2', tag: 'F', text: 'two' }
    ]
    const manualHub = createHubNode('S', 'R2', 120, 80, { manualGraphNode: true })
    const existingDoc = {
      version: 2,
      nodes: [
        createPropNodeFromProposition(propositions[0], 0, 120),
        createPropNodeFromProposition(propositions[1], 240, 120),
        manualHub
      ],
      edges: [
        createEdge('e1', 'P1', manualHub.id, 'right', 'center-target'),
        createEdge('e2', manualHub.id, 'P2', 'center-source', 'left')
      ]
    }

    const merged = await mergeDocumentWithAnnotation(existingDoc, propositions, [])

    expect(merged.nodes).toContainEqual(expect.objectContaining({
      id: manualHub.id,
      data: expect.objectContaining({ manualGraphNode: true })
    }))
    expect(merged.edges).toEqual(expect.arrayContaining([
      expect.objectContaining({ id: 'e1', source: 'P1', target: manualHub.id }),
      expect.objectContaining({ id: 'e2', source: manualHub.id, target: 'P2' })
    ]))
  })

  it('keeps relation-keyed saved graph edges for read-only display', () => {
    const nodes = [
      createPropNode('P1', 0, 0),
      createHubNode('J', 'R1', 90, 5),
      createPropNode('P2', 180, 0)
    ]
    const edges = [
      createEdge('e1', 'P1', 'hub-R1', 'right', 'center-target', { relKey: 'R1' }),
      createEdge('e2', 'hub-R1', 'P2', 'center-source', 'left', { relKey: 'R1' }),
      createEdge('orphan', 'P1', 'missing', 'right', 'left', { relKey: 'R2' })
    ]

    const display = savedGraphDocumentForDisplay({ version: 2, nodes, edges })

    expect(display.nodes.map((node) => node.id)).toEqual(['P1', 'hub-R1', 'P2'])
    expect(display.edges.map((edge) => edge.id)).toEqual(['e1', 'e2'])
  })
})
