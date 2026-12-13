import { describe, expect, it } from 'vitest'
import { buildSmartDiagnostics, buildReviewDeck, classifyTagTopic } from '../diagnosticEngine'

describe('diagnosticEngine', () => {
  const body = '本案中，崔某熙与七某传媒公司签订了《合作协议》。据此，本院认定双方之间存在劳动关系。'
  const standard = {
    propositions: [
      { propId: 'P1', startPos: 0, endPos: 24, text: body.slice(0, 24), tag: 'SF' },
      { propId: 'P2', startPos: 24, endPos: body.length, text: body.slice(24), tag: 'SM' }
    ],
    relations: [
      { relId: 'R1', type: 'S', members: ['P1', 'P2'] }
    ]
  }

  it('merges SEG-EXTRA + SEG + cascading LABEL into 1 boundary item when student tag is already correct', () => {
    const answer = {
      propositions: [
        // 漏划前 9 字，但标签选对了 SF
        { propId: 'A1', startPos: 9, endPos: 24, text: body.slice(9, 24), tag: 'SF' },
        { propId: 'A2', startPos: 24, endPos: body.length, text: body.slice(24), tag: 'SM' }
      ],
      relations: []
    }
    const rawIssues = [
      { key: 'SEG-P1', type: '切割', prompt: body.slice(0, 24), expectedAnswer: body.slice(0, 24), studentAnswer: '遗漏' },
      { key: 'SEG-EXTRA-A1', type: '切割', prompt: body.slice(9, 24), expectedAnswer: '', studentAnswer: body.slice(9, 24) },
      { key: 'LABEL-P1', type: '标签', prompt: body.slice(0, 24), expectedAnswer: 'SF', studentAnswer: '未作答' }
    ]

    const list = buildSmartDiagnostics({ issues: rawIssues, body, standard, answer, mode: 'FULL_GRAPH' })
    expect(list).toHaveLength(1)
    expect(list[0].category).toBe('boundary')
    expect(list[0].diagnosticKey).toBe('BOUNDARY-P1')
    expect(list[0].topic).toBe('segment')
    expect(list[0].diff.missedChars).toBe(9)
    expect(list[0].diff.extraChars).toBe(0)
  })

  it('keeps label diagnostic with real student tag when boundary is skewed AND tag is wrong', () => {
    const answer = {
      propositions: [
        { propId: 'A1', startPos: 9, endPos: 24, text: body.slice(9, 24), tag: 'SM' },
        { propId: 'A2', startPos: 24, endPos: body.length, text: body.slice(24), tag: 'SM' }
      ],
      relations: []
    }
    const rawIssues = [
      { key: 'SEG-P1', type: '切割', prompt: body.slice(0, 24), expectedAnswer: body.slice(0, 24), studentAnswer: '遗漏' },
      { key: 'SEG-EXTRA-A1', type: '切割', prompt: body.slice(9, 24), expectedAnswer: '', studentAnswer: body.slice(9, 24) },
      { key: 'LABEL-P1', type: '标签', prompt: body.slice(0, 24), expectedAnswer: 'SF', studentAnswer: '未作答' }
    ]

    const list = buildSmartDiagnostics({ issues: rawIssues, body, standard, answer, mode: 'FULL_GRAPH' })
    expect(list).toHaveLength(2)
    expect(list[0].category).toBe('boundary')
    expect(list[1].category).toBe('label')
    expect(list[1].studentCode).toBe('SM')
    expect(list[1].expectedCode).toBe('SF')
    expect(list[1].drill?.type).toBe('tag')
  })

  it('detects relation subkinds (missed, wrong-direction, wrong-type) and builds miniGraph', () => {
    const wrongDirAnswer = {
      propositions: standard.propositions,
      relations: [{ relId: 'R1', type: 'S', members: ['P2', 'P1'] }]
    }
    const issues = [
      { key: 'REL-R1', type: '关系', prompt: 'R1', studentAnswer: 'S[P2, P1]', expectedAnswer: 'S[P1, P2]' }
    ]
    const list = buildSmartDiagnostics({ issues, body, standard, answer: wrongDirAnswer, mode: 'RELATION' })
    expect(list).toHaveLength(1)
    expect(list[0].relationSubkind).toBe('wrong-direction')
    expect(list[0].miniGraph.members).toHaveLength(2)
    expect(list[0].miniGraph.expectedRel.members).toEqual(['P1', 'P2'])
    expect(list[0].miniGraph.studentRel.members).toEqual(['P2', 'P1'])
    expect(list[0].drill.type).toBe('relation')
    expect(list[0].drill.directed).toBe(true)
  })

  it('routes GM subtype confusions to legal source topic', () => {
    expect(classifyTagTopic('GM-L', 'GM-I')).toBe('source')
    expect(classifyTagTopic('SF', 'SM')).toBe('label')
    expect(classifyTagTopic('SF', 'GM-L')).toBe('label')
  })

  it('produces identical pending counts between review deck and submission diagnostics', () => {
    const answer = {
      propositions: [
        { propId: 'A1', startPos: 9, endPos: 24, text: body.slice(9, 24), tag: 'SF' },
        { propId: 'A2', startPos: 24, endPos: body.length, text: body.slice(24), tag: 'SF' }
      ],
      relations: []
    }
    const rawIssues = [
      { key: 'SEG-P1', type: '切割', expectedAnswer: body.slice(0, 24), studentAnswer: '遗漏' },
      { key: 'SEG-EXTRA-A1', type: '切割', studentAnswer: body.slice(9, 24) },
      { key: 'LABEL-P1', type: '标签', expectedAnswer: 'SF', studentAnswer: '未作答' },
      { key: 'LABEL-P2', type: '标签', expectedAnswer: 'SM', studentAnswer: 'SF' },
      { key: 'REL-R1', type: '关系', expectedAnswer: 'S[P1, P2]', studentAnswer: '遗漏' }
    ]

    const reportItems = buildSmartDiagnostics({ issues: rawIssues, body, standard, answer, mode: 'FULL_GRAPH' })
    expect(reportItems).toHaveLength(3) // 1 boundary + 1 label(P2) + 1 rel(R1)

    const deck = buildReviewDeck(
      [
        {
          scopeKey: '10:50',
          assignmentId: 10,
          assignmentCaseId: 50,
          assignmentTitle: '劳动法实训',
          caseTitle: '劳动关系认定案',
          mode: 'FULL_GRAPH',
          allowRetry: true,
          overdue: false,
          archived: false,
          latestSubmissionId: 99,
          body,
          standard,
          latestAnswer: answer,
          latestIssues: rawIssues,
          historicalMistakes: []
        }
      ],
      {
        '10:50:LABEL-P2': { attemptCount: 1, passCount: 1, lastPassed: true }
      }
    )

    expect(deck.caseGroups[0].pendingCount).toBe(reportItems.length)
    expect(deck.summary.totalPending).toBe(3)
    expect(deck.summary.totalReviewPassed).toBe(1)
    expect(deck.summary.needReviewCount).toBe(2)
  })
})
