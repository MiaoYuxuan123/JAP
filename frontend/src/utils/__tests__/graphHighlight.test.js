import { describe, expect, it } from 'vitest'
import {
  createEdge,
  createHubNode,
  createPropNodeFromProposition,
  createPropNodeInstanceFromProposition
} from '../graphDocument.js'
import { highlightGraphElements } from '../graphHighlight.js'
import { relationSemanticKey } from '../reviewHelpers.js'

describe('graphHighlight', () => {
  it('focuses the clicked relation and its direct members instead of the entire nested branch', () => {
    const propositions = ['P1', 'P2', 'P3'].map((propId) => ({ propId, tag: 'SF', text: propId }))
    const nodes = [
      ...propositions.map((p, index) => createPropNodeFromProposition(p, index * 120, 0)),
      createHubNode('S', 'R1', 60, 100),
      createHubNode('S', 'R2', 180, 300)
    ]
    const edges = [
      createEdge('r1-in', 'P1', 'hub-R1', 'right', 'center-target', { relKey: 'R1' }),
      createEdge('r1-out', 'hub-R1', 'P2', 'center-source', 'left', { relKey: 'R1', directed: true }),
      createEdge('r2-in', 'hub-R1', 'hub-R2', 'right', 'center-target', { relKey: 'R2' }),
      createEdge('r2-out', 'hub-R2', 'P3', 'center-source', 'left', { relKey: 'R2', directed: true })
    ]
    const relations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['R1', 'P3'] }
    ]

    const result = highlightGraphElements(nodes, edges, relations, propositions, 'R2')

    expect(result.focusNodeIds).toEqual(['hub-R2', 'hub-R1', 'P3'])
    expect(result.focusNodeIds).not.toContain('P1')
    expect(result.focusNodeIds).not.toContain('P2')
  })

  it('uses the semantic relation key when the displayed relation IDs have changed', () => {
    const propositions = ['P1', 'P2', 'P3'].map((propId) => ({ propId, tag: 'SF', text: propId }))
    const relations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['P2', 'P3'] }
    ]
    const nodes = [
      ...propositions.map((p, index) => createPropNodeFromProposition(p, index * 120, 0)),
      createHubNode('S', 'R1', 60, 80),
      createHubNode('S', 'R2', 180, 80)
    ]
    const edges = [
      createEdge('r1-in', 'P1', 'hub-R1', 'right', 'center-target', { relKey: 'R1' }),
      createEdge('r1-out', 'hub-R1', 'P2', 'center-source', 'left', { relKey: 'R1', directed: true }),
      createEdge('r2-in', 'P2', 'hub-R2', 'right', 'center-target', { relKey: 'R2' }),
      createEdge('r2-out', 'hub-R2', 'P3', 'center-source', 'left', { relKey: 'R2', directed: true })
    ]

    const keyForR2 = relationSemanticKey(relations[1], relations, propositions)
    const result = highlightGraphElements(nodes, edges, relations, propositions, 'R1', keyForR2)

    expect(result.focusNodeIds).toEqual(['hub-R2', 'P2', 'P3'])
  })

  it('highlights only the repeated proposition instance connected to the active relation', () => {
    const p1 = { propId: 'P1', tag: 'SF', text: 'one' }
    const p2 = { propId: 'P2', tag: 'SF', text: 'two' }
    const p3 = { propId: 'P3', tag: 'SF', text: 'three' }
    const propositions = [p1, p2, p3]
    const p1Node = createPropNodeFromProposition(p1, 0, 0)
    const p2Node = createPropNodeFromProposition(p2, 120, 0)
    const duplicateP2 = createPropNodeInstanceFromProposition(p2, [p1Node, p2Node], 0, 120)
    const p3Node = createPropNodeFromProposition(p3, 120, 120)
    const r1Hub = createHubNode('S', 'R1', 60, 0)
    const r2Hub = createHubNode('S', 'R2', 60, 120)
    const nodes = [p1Node, p2Node, duplicateP2, p3Node, r1Hub, r2Hub]
    const edges = [
      createEdge('e-r1-in', 'P1', 'hub-R1', 'right', 'center-target', { directed: false, relKey: 'R1' }),
      createEdge('e-r1-out', 'hub-R1', 'P2', 'center-source', 'left', { directed: true, relKey: 'R1' }),
      createEdge('e-r2-in', duplicateP2.id, 'hub-R2', 'right', 'center-target', { directed: false, relKey: 'R2' }),
      createEdge('e-r2-out', 'hub-R2', 'P3', 'center-source', 'left', { directed: true, relKey: 'R2' })
    ]
    const relations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['P2', 'P3'] }
    ]

    const highlighted = highlightGraphElements(nodes, edges, relations, propositions, 'R1', '')
    const highlightedNodeIds = highlighted.nodes.filter((node) => node.data.highlighted).map((node) => node.id)

    expect(highlightedNodeIds).toEqual(expect.arrayContaining(['P1', 'P2', 'hub-R1']))
    expect(highlightedNodeIds).not.toContain(duplicateP2.id)
    expect(highlighted.edges.filter((edge) => edge.data.highlighted).map((edge) => edge.id)).toEqual(['e-r1-in', 'e-r1-out'])
  })

  it('can highlight without changing editor selection state', () => {
    const p1 = { propId: 'P1', tag: 'SF', text: 'one' }
    const p2 = { propId: 'P2', tag: 'SF', text: 'two' }
    const hub = createHubNode('S', 'R1', 60, 0)
    const nodes = [createPropNodeFromProposition(p1, 0, 0), createPropNodeFromProposition(p2, 120, 0), hub]
    const edges = [
      createEdge('e-r1-in', 'P1', 'hub-R1', 'right', 'center-target', { directed: false, relKey: 'R1' }),
      createEdge('e-r1-out', 'hub-R1', 'P2', 'center-source', 'left', { directed: true, relKey: 'R1' })
    ]

    const highlighted = highlightGraphElements(
      nodes,
      edges,
      [{ relId: 'R1', type: 'S', members: ['P1', 'P2'] }],
      [p1, p2],
      'R1',
      '',
      { selectElements: false }
    )

    expect(highlighted.nodes.filter((node) => node.data.highlighted)).toHaveLength(3)
    expect(highlighted.nodes.some((node) => node.selected)).toBe(false)
    expect(highlighted.edges.filter((edge) => edge.data.highlighted)).toHaveLength(2)
    expect(highlighted.edges.some((edge) => edge.selected)).toBe(false)
  })
})
