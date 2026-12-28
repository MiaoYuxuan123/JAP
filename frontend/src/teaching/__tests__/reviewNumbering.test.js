import { describe, expect, it } from 'vitest'
import { reviewDisplay, reviewNumbering } from '../reviewNumbering'

describe('reviewNumbering and reviewDisplay', () => {
  it('remaps legacy S-prefixed propositions to P and T-prefixed relations to R including nested members', () => {
    const standardProps = [
      { propId: 'P1', startPos: 0, endPos: 10, text: '甲乙签订合同。', tag: 'SF' },
      { propId: 'P2', startPos: 10, endPos: 20, text: '乙方未按约付款。', tag: 'SF' },
      { propId: 'P3', startPos: 20, endPos: 30, text: '乙方应支付货款。', tag: 'SM' }
    ]
    const standardRels = [
      { relId: 'R1', type: 'J', members: ['P1', 'P2'] },
      { relId: 'R2', type: 'S', members: ['R1', 'P3'] }
    ]
    const answer = {
      propositions: [
        { propId: 'S1', startPos: 0, endPos: 10, text: '甲乙签订合同。', tag: 'SF' },
        { propId: 'S2', startPos: 10, endPos: 20, text: '乙方未按约付款。', tag: 'SF' },
        { propId: 'S3', startPos: 20, endPos: 30, text: '乙方应支付货款。', tag: 'SM' }
      ],
      relations: [
        { relId: 'T1', type: 'J', members: ['S1', 'S2'] },
        { relId: 'T2', type: 'S', members: ['T1', 'S3'] },
        { relId: 'T3', type: 'A', members: ['S2', 'S3'] }
      ]
    }

    const { answer: mapped, ids } = reviewNumbering(answer, standardProps, [], standardRels)
    expect(mapped.propositions.map(p => p.propId)).toEqual(['P1', 'P2', 'P3'])
    expect(mapped.relations.map(r => r.relId)).toEqual(['R1', 'R2', 'R3'])
    expect(mapped.relations[1].members).toEqual(['R1', 'P3'])
    expect(mapped.relations[1].formula).toBe('S(J(P1,P2),P3)')
    expect(mapped.relations[2].members).toEqual(['P2', 'P3'])
    expect(ids.get('T1')).toBe('R1')
    expect(ids.get('T2')).toBe('R2')
    expect(ids.get('T3')).toBe('R3')
  })

  it('rewrites extra relation headlines, miniGraph studentRel, target selection, and advice from T to R', () => {
    const standardProps = [
      { propId: 'P1', startPos: 0, endPos: 10, text: '甲乙签订合同。', tag: 'SF' },
      { propId: 'P2', startPos: 10, endPos: 20, text: '乙方未按约付款。', tag: 'SF' }
    ]
    const standardRels = [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] }
    ]
    const snapshot = {
      propositions: [
        { propId: 'S1', startPos: 0, endPos: 10, text: '甲乙签订合同。', tag: 'SF' },
        { propId: 'S2', startPos: 10, endPos: 20, text: '乙方未按约付款。', tag: 'SF' }
      ],
      relations: [
        { relId: 'T1', type: 'A', members: ['S2', 'S1'] }
      ]
    }
    const item = {
      category: 'relation',
      isRel: true,
      isExtra: true,
      sourceKind: 'answer',
      relId: 'T1',
      targetPropId: 'S2',
      headline: 'T1 · 多余逻辑连线',
      advice: '你添加了「反驳(S2 → S1)」（T1），标准图谱中无此连线。',
      preview: 'S2「乙方未按约付款。」 → S1「甲乙签订合同。」',
      drill: { explanation: '请核对 T1 与标准关系 R1 的差异。' },
      miniGraph: {
        subkind: 'extra',
        members: [
          { propId: 'S2', tag: 'SF', text: '乙方未按约付款。' },
          { propId: 'S1', tag: 'SF', text: '甲乙签订合同。' }
        ],
        expectedRel: null,
        studentRel: { relId: 'T1', type: 'A', members: ['S2', 'S1'] }
      }
    }

    const display = reviewDisplay(item, snapshot, standardProps, false, standardRels)
    expect(display.headline).toBe('R1 · 多余逻辑连线')
    expect(display.target).toBe('R1')
    expect(display.miniGraph.studentRel.relId).toBe('R1')
    expect(display.miniGraph.studentRel.members).toEqual(['P2', 'P1'])
    expect(display.miniGraph.members.map(m => m.propId)).toEqual(['P2', 'P1'])
    expect(display.advice).toBe('你添加了「反驳(P2 → P1)」（R1），标准图谱中无此连线。')
    expect(display.explanation).toBe('请核对 R1 与标准关系 R1 的差异。')
    expect(display.preview).toBe('P2「乙方未按约付款。」 → P1「甲乙签订合同。」')
  })
})
