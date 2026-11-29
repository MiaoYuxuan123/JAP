import { describe, expect, it } from 'vitest'
import {
  buildAnnotatedParts,
  buildPropositionComparison,
  buildRelationComparison,
  compareRelationsForDisplay,
  domPointToContentOffset,
  findDuplicateRelation,
  findAvailableTextSpan,
  formatRelationFormula,
  relationDisplayRows,
  relationSemanticKey,
  selectionSpanFromSourceElement
} from '../reviewHelpers.js'

describe('reviewHelpers', () => {
  it('计算选区偏移时忽略动态插入的要素编号', () => {
    const root = document.createElement('div')
    root.innerHTML = '甲<mark class="annotation-mark">P1</mark><span>乙丙</span>丁'
    document.body.appendChild(root)
    const textNode = root.querySelector('span').firstChild

    expect(domPointToContentOffset(root, textNode, 2)).toBe(3)
    root.remove()
  })
  it('finds the next available non-overlapping text span', () => {
    const content = '合同成立。合同生效。'
    const result = findAvailableTextSpan(content, '合同', [
      { startPos: 0, endPos: 2 }
    ])

    expect(result).toEqual({ start: 5, end: 7 })
  })

  it('maps segmented selections to source text without counting inserted labels or losing line breaks', () => {
    const root = document.createElement('div')
    root.innerHTML = 'A<mark class="annotation-mark">P1</mark><span>BC</span>D<br><span>EFG</span>'
    document.body.appendChild(root)
    const finalText = root.querySelectorAll('span')[1].firstChild
    const range = document.createRange()
    range.setStart(finalText, 0)
    range.setEnd(finalText, 3)
    window.getSelection().removeAllRanges()
    window.getSelection().addRange(range)

    expect(selectionSpanFromSourceElement(root, 'ABCD\nEFG')).toEqual({
      start: 5,
      end: 8,
      text: 'EFG'
    })

    window.getSelection().removeAllRanges()
    root.remove()
  })

  it('builds annotated text parts while preserving plain text', () => {
    const parts = buildAnnotatedParts('依法成立的合同', [
      { sequenceNo: 1, startPos: 0, endPos: 4, tag: 'GM-L' }
    ])

    expect(parts).toEqual([
      { type: 'prop', text: '依法成立', sequenceNo: 1, label: 'P1', propId: 'P1', tag: 'GM-L' },
      { type: 'text', text: '的合同' }
    ])
  })

  it('formats relation formulas with P-style proposition labels', () => {
    const formula = formatRelationFormula(
      { relId: 'R1', type: 'S', source: 'P1', target: 'P2' },
      [
        { propId: 'P1', sequenceNo: 1 },
        { propId: 'P2', sequenceNo: 2 }
      ]
    )

    expect(formula).toBe('S(P1,P2)')
  })

  it('formats every member of a multi-member relation', () => {
    const formula = formatRelationFormula(
      { relId: 'R1', type: 'J', members: ['P1', 'P2', 'P3'] },
      [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]
    )

    expect(formula).toBe('J(P1,P2,P3)')
  })

  it('builds stable semantic keys for nested relations', () => {
    const relations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'J', members: ['R1', 'P3'] }
    ]
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]

    expect(relationSemanticKey(relations[1], relations, propositions)).toBe('J(S(P1,P2),P3)')
  })

  it('aligns relations by members and reports type conflicts', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]
    const rows = buildRelationComparison(
      {
        propositions,
        relations: [
          { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
          { relId: 'R2', type: 'M', members: ['P2', 'P3'] }
        ]
      },
      {
        propositions,
        relations: [
          { relId: 'R8', type: 'A', members: ['P1', 'P2'] },
          { relId: 'R9', type: 'M', members: ['P2', 'P3'] }
        ]
      }
    )

    expect(rows).toHaveLength(2)
    expect(rows[0]).toMatchObject({
      leftFormula: 'S(P1,P2)',
      rightFormula: 'A(P1,P2)',
      status: 'different'
    })
    expect(rows[1].status).toBe('same')
  })

  it('reports relations that only exist in one annotation', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }]
    const rows = buildRelationComparison(
      { propositions, relations: [{ relId: 'R1', type: 'S', members: ['P1', 'P2'] }] },
      { propositions, relations: [] }
    )

    expect(rows[0].status).toBe('left-only')
    expect(rows[0].right).toBeNull()
  })

  it('aligns propositions and reports label differences', () => {
    const rows = buildPropositionComparison(
      { propositions: [
        { propId: 'P1', sequenceNo: 1, text: '甲', tag: 'GM-L' },
        { propId: 'P2', sequenceNo: 2, text: '乙', tag: 'SF' }
      ] },
      { propositions: [
        { propId: 'P1', sequenceNo: 1, text: '甲', tag: 'GM-I' },
        { propId: 'P2', sequenceNo: 2, text: '乙', tag: 'SF' }
      ] }
    )

    expect(rows).toHaveLength(2)
    expect(rows[0]).toMatchObject({ key: 'P1', status: 'different' })
    expect(rows[1]).toMatchObject({ key: 'P2', status: 'same' })
  })

  it('keeps original order when nesting depth and proposition numbers are identical', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }]
    const relations = [
      { relId: 'R1', type: 'A', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R3', type: 'M', members: ['P1', 'P2'] }
    ]
    const sorted = [...relations].sort((a, b) => compareRelationsForDisplay(a, b, relations, propositions))
    expect(sorted.map((item) => item.type)).toEqual(['A', 'S', 'M'])
  })

  it('prefers shorter join when its members are a prefix of a longer join', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]
    const shortJoin = { relId: 'R1', type: 'J', members: ['P1', 'P2'] }
    const longJoin = { relId: 'R2', type: 'J', members: ['P1', 'P2', 'P3'] }
    const relations = [longJoin, shortJoin]
    expect(compareRelationsForDisplay(longJoin, shortJoin, relations, propositions)).toBeGreaterThan(0)
    const sorted = [...relations].sort((a, b) => compareRelationsForDisplay(a, b, relations, propositions))
    expect(sorted.map((item) => item.relId)).toEqual(['R1', 'R2'])
  })

  it('prefers shorter join when sorted props are a prefix even if member order differs', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]
    const shortJoin = { relId: 'R1', type: 'J', members: ['P1', 'P2'] }
    const longJoin = { relId: 'R2', type: 'J', members: ['P1', 'P3', 'P2'] }
    const relations = [longJoin, shortJoin]
    expect(compareRelationsForDisplay(longJoin, shortJoin, relations, propositions)).toBeGreaterThan(0)
    const sorted = [...relations].sort((a, b) => compareRelationsForDisplay(a, b, relations, propositions))
    expect(sorted.map((item) => item.relId)).toEqual(['R1', 'R2'])
  })

  it('keeps longer join below its shorter prefix among other joins', () => {
    const propositions = [
      { propId: 'P2' }, { propId: 'P3' }, { propId: 'P4' }, { propId: 'P5' }, { propId: 'P6' }
    ]
    const relations = [
      { relId: 'R1', type: 'J', members: ['P2', 'P3', 'P4'] },
      { relId: 'R2', type: 'J', members: ['P5', 'P6'] },
      { relId: 'R3', type: 'J', members: ['P2', 'P3'] }
    ]
    const sorted = [...relations].sort((a, b) => compareRelationsForDisplay(a, b, relations, propositions))
    expect(sorted.map((item) => item.relId)).toEqual(['R3', 'R1', 'R2'])
  })

  it('uses the same automatic sort for display rows instead of relation id order', () => {
    const propositions = [
      { propId: 'P2' },
      { propId: 'P3' },
      { propId: 'P4' },
      { propId: 'P5' },
      { propId: 'P6' }
    ]
    const relations = [
      { relId: 'R8', type: 'S', members: ['R9', 'P4'] },
      { relId: 'R6', type: 'J', members: ['P5', 'P6'] },
      { relId: 'R9', type: 'J', members: ['P2', 'P3'] }
    ]
    const rows = relationDisplayRows(relations, propositions)
    expect(rows.map((item) => item.relId)).toEqual(['R9', 'R6', 'R8'])
  })

  it('rejects an identical directed relation while preserving direction', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }]
    const relations = [{ relId: 'R1', type: 'S', members: ['P1', 'P2'] }]

    expect(findDuplicateRelation(
      { relId: 'R2', type: 'S', members: ['P1', 'P2'] },
      relations,
      propositions
    )?.relId).toBe('R1')
    expect(findDuplicateRelation(
      { relId: 'R2', type: 'S', members: ['P2', 'P1'] },
      relations,
      propositions
    )).toBeNull()
  })

  it('treats J and I members as unordered when checking duplicates', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }, { propId: 'P3' }]
    const relations = [{ relId: 'R1', type: 'J', members: ['P1', 'P2', 'P3'] }]

    expect(findDuplicateRelation(
      { relId: 'R2', type: 'J', members: ['P3', 'P1', 'P2'] },
      relations,
      propositions
    )?.relId).toBe('R1')
  })

  it('ignores the relation being edited but still rejects another duplicate', () => {
    const propositions = [{ propId: 'P1' }, { propId: 'P2' }]
    const relations = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'A', members: ['P1', 'P2'] }
    ]

    expect(findDuplicateRelation(relations[0], relations, propositions, 'R1')).toBeNull()
    expect(findDuplicateRelation(
      { relId: 'R2', type: 'S', members: ['P1', 'P2'] },
      relations,
      propositions,
      'R2'
    )?.relId).toBe('R1')
  })
})
