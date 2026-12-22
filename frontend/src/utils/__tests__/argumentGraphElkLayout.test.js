import { describe, expect, it } from 'vitest'
import { highlightGraphElements } from '../graphHighlight.js'
import { buildElkGraph } from '../argumentGraphElkLayout.js'

const propositions = [
  { propId: 'P1', sequenceNo: 1 },
  { propId: 'P2', sequenceNo: 2 },
  { propId: 'P3', sequenceNo: 3 },
  { propId: 'P4', sequenceNo: 4 }
]

function center(node) {
  const width = Number.parseFloat(node.style.width)
  const height = Number.parseFloat(node.style.height)
  return {
    x: node.position.x + width / 2,
    y: node.position.y + height / 2
  }
}

function nodeByLabel(graph, label) {
  return graph.nodes.find((node) => node.data?.label === label)
}

function nodesByType(graph, type) {
  return graph.nodes.filter((node) => node.type === type)
}

describe('argumentGraphElkLayout', () => {
  it('lays out and highlights a nested relation even when its ID starts with P', () => {
    const relations = [
      { relId: 'Proof', type: 'J', members: ['P1', 'P2'] },
      { relId: 'Conclusion', type: 'S', members: ['Proof', 'P3'] }
    ]
    const { nodes, edges } = buildElkGraph(propositions, relations)
    const group = nodes.find(n => n.data.relKey === 'Proof')
    const conclusion = nodes.find(n => n.data.relKey === 'Conclusion')
    expect(edges.some(edge => edge.source === group.id && edge.target === conclusion.id)).toBe(true)
    const result = highlightGraphElements(nodes, edges, relations, propositions, 'Conclusion')
    expect(result.focusNodeIds).toContain(group.id)
    expect(result.nodes.find(n => n.data.stableId === 'P1').data.highlighted).toBe(true)
  })

  it('reuses the J plus for M(J(P1,P2,P3), P4)', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'J', members: ['P1', 'P2', 'P3'] },
      { relId: 'R2', type: 'M', members: ['R1', 'P4'] }
    ])

    const jHubs = nodesByType(graph, 'hub-j')
    expect(jHubs).toHaveLength(1)
    expect(nodesByType(graph, 'hub-m')).toHaveLength(0)

    const p4 = nodeByLabel(graph, 'P4')
    const directedToP4 = graph.edges.find((edge) => edge.data.directed && edge.target === p4.id)
    expect(directedToP4?.source).toBe(jHubs[0].id)
  })

  it('aligns A(P3, S(P1,P2)) relation hubs on one axis', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'A', members: ['P3', 'R1'] }
    ])

    const aHub = nodesByType(graph, 'hub-a')[0]
    const sHub = nodesByType(graph, 'hub-s')[0]
    const p3 = nodeByLabel(graph, 'P3')
    expect(Math.abs(center(aHub).y - center(sHub).y)).toBeLessThan(1)
    expect(Math.abs(center(aHub).y - center(p3).y)).toBeLessThan(1)

    const edge = graph.edges.find((candidate) => candidate.source === aHub.id && candidate.target === sHub.id)
    expect(edge?.data.directed).toBe(true)
  })

  it('places the support dot between P2 and P3 for S(M(P1,P2), P3)', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'M', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['R1', 'P3'] }
    ])

    const p2 = nodeByLabel(graph, 'P2')
    const p3 = nodeByLabel(graph, 'P3')
    const sHub = nodesByType(graph, 'hub-s')[0]
    const sCenter = center(sHub)

    expect(sCenter.y).toBeGreaterThan(center(p2).y)
    expect(sCenter.y).toBeLessThan(center(p3).y)
    expect(graph.edges.some((edge) => edge.source === p2.id && edge.target === sHub.id)).toBe(true)
  })

  it('renders I(P1,P2) as a single merged proposition rectangle', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'I', members: ['P1', 'P2'] }
    ])

    const propNodes = nodesByType(graph, 'prop')
    expect(propNodes).toHaveLength(1)
    expect(propNodes[0].data.label).toBe('P1 / P2')
  })

  it('fans out multiple directed relations from one proposition without overlapping hubs', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['P1', 'P3'] },
      { relId: 'R3', type: 'S', members: ['P1', 'P4'] }
    ])

    const p1 = nodeByLabel(graph, 'P1')
    const p2 = nodeByLabel(graph, 'P2')
    const p3 = nodeByLabel(graph, 'P3')
    const p4 = nodeByLabel(graph, 'P4')
    const hubs = nodesByType(graph, 'hub-s')

    expect(hubs).toHaveLength(3)
    expect(new Set(hubs.map((hub) => `${Math.round(center(hub).x)},${Math.round(center(hub).y)}`)).size).toBe(3)
    expect(center(p2).y).toBeGreaterThan(center(p1).y)
    expect(center(p3).x).toBeLessThan(center(p1).x)
    expect(center(p4).x).toBeGreaterThan(center(p1).x)
  })

  it('fans in multiple source propositions to one target without overlapping hubs', () => {
    const graph = buildElkGraph(propositions, [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['P3', 'P2'] }
    ])

    const p1 = nodeByLabel(graph, 'P1')
    const p2 = nodeByLabel(graph, 'P2')
    const p3 = nodeByLabel(graph, 'P3')
    const hubs = nodesByType(graph, 'hub-s')

    expect(hubs).toHaveLength(2)
    expect(new Set(hubs.map((hub) => `${Math.round(center(hub).x)},${Math.round(center(hub).y)}`)).size).toBe(2)
    expect(center(p1).y).toBeLessThan(center(p2).y)
    expect(center(p3).y).toBeCloseTo(center(p2).y, 0)
    expect(center(p3).x).toBeGreaterThan(center(p2).x)
  })

  it('keeps a chain of connected relations compact without changing its order', () => {
    const chain = Array.from({ length: 4 }, (_, index) => ({
      relId: `R${index + 1}`,
      type: 'S',
      members: [`P${index + 1}`, `P${index + 2}`]
    }))
    const props = Array.from({ length: 5 }, (_, index) => ({
      propId: `P${index + 1}`,
      sequenceNo: index + 1
    }))
    const graph = buildElkGraph(props, chain)

    expect(graph.bounds.height).toBeLessThan(1050)
    const positions = props.map((prop) => center(nodeByLabel(graph, prop.propId)).y)
    expect(positions).toEqual([...positions].sort((a, b) => a - b))
    expect(nodesByType(graph, 'hub-s')).toHaveLength(4)
  })

  it('keeps shared-source branches near their source without overlapping nodes', () => {
    const props = Array.from({ length: 6 }, (_, index) => ({
      propId: `P${index + 1}`,
      sequenceNo: index + 1
    }))
    const graph = buildElkGraph(props, Array.from({ length: 5 }, (_, index) => ({
      relId: `R${index + 1}`,
      type: 'S',
      members: ['P1', `P${index + 2}`]
    })))

    expect(graph.bounds.width).toBeLessThan(600)
    expect(nodesByType(graph, 'hub-s')).toHaveLength(5)
    const propsInGraph = nodesByType(graph, 'prop')
    for (let i = 0; i < propsInGraph.length; i += 1) {
      for (let j = i + 1; j < propsInGraph.length; j += 1) {
        const a = propsInGraph[i]
        const b = propsInGraph[j]
        const separated = a.position.x + parseFloat(a.style.width) <= b.position.x ||
          b.position.x + parseFloat(b.style.width) <= a.position.x ||
          a.position.y + parseFloat(a.style.height) <= b.position.y ||
          b.position.y + parseFloat(b.style.height) <= a.position.y
        expect(separated).toBe(true)
      }
    }
  })
})
