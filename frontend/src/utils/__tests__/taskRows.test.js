import { describe, expect, it } from 'vitest'
import {
  allAnnotatorsSubmitted,
  annotatorSegmentationActionLabel,
  annotatorSegmentationDocActionLabel,
  canParticipantAnnotateDoc,
  countDocumentsByStage,
  formatDocumentStageCounts,
  buildParticipantRows,
  hasAnyAnnotatorSubmitted,
  normalizeDocStatus,
  participantActions,
  resolveDocStage,
  resolveDocStageForParticipant,
  resolveAnnotatorTaskStage,
  resolveReviewerTaskStage,
  resolveTaskViewerRoles,
  reviewerCanAccessReview
} from '../taskRows.js'

describe('taskRows', () => {
  it('保留新版要素切分阶段', () => {
    expect(normalizeDocStatus('要素切分中')).toBe('要素切分中')
    expect(normalizeDocStatus('切分待裁定')).toBe('切分待裁定')
  })
  it('moves a submitted annotator document to arbitration stage', () => {
    const stage = resolveDocStage({
      annotatorResults: [
        { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
      ]
    }, { viewerRole: 'annotator', userId: 3, documentStatus: '标注中' })

    expect(stage).toBe('待裁定')
  })

  it('marks documents with final result as exportable', () => {
    const stage = resolveDocStage({
      finalResult: { finalResult: true, propositions: [{ propId: 'P1' }], relations: [] }
    }, { viewerRole: 'reviewer', documentStatus: '待裁定' })

    expect(stage).toBe('可导出')
  })

  it('returns both annotate and arbitrate entries for dual-role participants', () => {
    const roles = resolveTaskViewerRoles({
      annotators: [{ id: 3, username: 'annotator1' }],
      reviewer: { id: 3, username: 'annotator1' }
    }, { id: 3, username: 'annotator1' })

    expect(roles.map((role) => role.role)).toEqual(['annotate', 'arbitrate'])
  })

  it('recognizes a non-primary reviewer from the reviewers list', () => {
    const rows = buildParticipantRows(
      [{ taskId: 1001, taskName: '任务', reviewerName: '裁定者一' }],
      {
        1001: {
          summary: { status: '标注中' },
          documents: [],
          annotators: [{ id: 3 }],
          reviewer: { id: 5 },
          reviewers: [{ id: 5 }, { id: 6 }],
          _review: { documents: [] }
        }
      },
      { id: 6 }
    )

    expect(rows).toHaveLength(1)
    expect(rows[0].roles.map((role) => role.role)).toEqual(['arbitrate'])
  })

  it('offers export action when participant row is exportable', () => {
    const actions = participantActions({
      taskId: 1001,
      personalStage: '可导出',
      roles: [{ role: 'annotate' }],
      detail: { documents: [] }
    }, 3)

    expect(actions).toHaveLength(1)
    expect(actions[0].label).toBe('查看结果/导出')
  })

  it('allows reviewer early access when any annotator submitted', () => {
    const entry = {
      annotatorResults: [
        { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
      ]
    }
    expect(reviewerCanAccessReview(entry, { annotatorCount: 2, documentStatus: '标注中' })).toBe(true)
    expect(resolveDocStage(entry, { viewerRole: 'reviewer', annotatorCount: 2, documentStatus: '标注中' })).toBe('待裁定')
    expect(allAnnotatorsSubmitted(entry, 2)).toBe(false)
    expect(hasAnyAnnotatorSubmitted(entry)).toBe(true)
  })

  it('blocks final adjudication until all annotators submit', () => {
    const entry = {
      annotatorResults: [
        { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] },
        { userId: 4, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
      ]
    }
    expect(allAnnotatorsSubmitted(entry, 2)).toBe(true)
    expect(resolveDocStage(entry, { viewerRole: 'reviewer', annotatorCount: 2, documentStatus: '标注中' })).toBe('待裁定')
  })

  it('keeps dual-role participants in annotation until they submit even if others already did', () => {
    const entry = {
      annotatorResults: [
        { userId: 4, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
      ]
    }
    const options = {
      annotatorCount: 2,
      documentStatus: '标注中',
      userId: 3,
      isAnnotator: true,
      isReviewer: true
    }

    expect(resolveDocStageForParticipant(entry, options)).toBe('标注中')
    expect(canParticipantAnnotateDoc(entry, options)).toBe(true)
    expect(reviewerCanAccessReview(entry, options)).toBe(true)
    // Pure reviewer view would already be 待裁定 — dual-role must not use that
    expect(resolveDocStage(entry, { viewerRole: 'reviewer', annotatorCount: 2, documentStatus: '标注中' })).toBe('待裁定')
  })

  it('prioritizes personal annotator stage for dual-role participants after submit', () => {
    const entry = {
      annotatorResults: [
        { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
      ]
    }
    const options = {
      annotatorCount: 2,
      documentStatus: '标注中',
      userId: 3,
      isAnnotator: true,
      isReviewer: true
    }

    expect(resolveDocStageForParticipant(entry, options)).toBe('待裁定')
    expect(canParticipantAnnotateDoc(entry, options)).toBe(false)
    expect(reviewerCanAccessReview(entry, options)).toBe(true)
  })

  it('keeps an unsubmitted annotator in segmentation while another result is under review', () => {
    const options = {
      annotatorCount: 2,
      documentStatus: '切分待裁定',
      userId: 4,
      isAnnotator: true,
      segmentationSubmitted: false
    }

    expect(resolveDocStageForParticipant(null, options)).toBe('要素切分中')
    expect(resolveDocStageForParticipant(null, { ...options, segmentationSubmitted: true })).toBe('切分待裁定')

    const detail = {
      summary: { workflowVersion: 2 },
      documents: [{ id: 101, status: '切分待裁定' }],
      _segmentationStatus: { 101: false }
    }
    expect(resolveAnnotatorTaskStage(detail, { documents: [] }, 4)).toBe('要素切分中')
  })

  it('offers segmentation editing to an annotator who has not submitted yet', () => {
    const row = {
      taskId: 1001,
      personalStage: '要素切分中',
      roles: [{ role: 'annotate' }],
      detail: {
        summary: { workflowVersion: 2 },
        documents: [{ id: 101, status: '切分待裁定' }],
        annotators: [{ id: 3 }, { id: 4 }],
        _segmentationStatus: { 101: false },
        _review: { documents: [] }
      }
    }

    expect(participantActions(row, 4)[0]).toEqual({
      label: '开始/继续切割',
      color: 'orange',
      route: '/tasks/1001/data'
    })
  })

  it('lets reviewer start segmentation review when any single document is ready', () => {
    const detail = {
      documents: [
        { id: 101, status: '要素切分中' },
        { id: 102, status: '切分待裁定' }
      ],
      annotators: [{ id: 3 }, { id: 4 }]
    }
    const row = {
      taskId: 1001,
      roles: [{ role: 'arbitrate' }],
      detail
    }

    expect(resolveReviewerTaskStage(detail, { documents: [] })).toBe('切分待裁定')
    expect(participantActions(row, 5)).toEqual([
      { label: '开始切割裁定', color: 'orange', route: '/tasks/1001/data' }
    ])
  })

  it('shows data list entry when mixed document operations exist', () => {
    const detail = {
      summary: { workflowVersion: 2 },
      documents: [
        { id: 101, status: '要素切分中' },
        { id: 102, status: '切分待裁定' }
      ],
      annotators: [{ id: 3 }],
      _segmentationStatus: { 101: true },
      _review: { documents: [] }
    }
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }, { role: 'arbitrate' }],
      detail
    }

    expect(participantActions(row, 3)).toEqual([
      { label: '进入数据列表', color: 'green', route: '/tasks/1001/data' }
    ])
  })

  it('shows data list entry when annotate and arbitrate are both available', () => {
    const detail = {
      documents: [
        { id: 101, status: '标注中' },
        { id: 102, status: '待裁定' }
      ],
      annotators: [{ id: 3 }, { id: 4 }],
      _review: {
        documents: [
          {
            document: { id: 101, status: '标注中' },
            annotatorResults: []
          },
          {
            document: { id: 102, status: '待裁定' },
            annotatorResults: [
              { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] },
              { userId: 4, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
            ]
          }
        ]
      }
    }
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }, { role: 'arbitrate' }],
      detail
    }

    expect(participantActions(row, 3)).toEqual([
      { label: '进入数据列表', color: 'green', route: '/tasks/1001/data' }
    ])
  })

  it('shows a single annotate action when all actionable documents need annotation', () => {
    const detail = {
      documents: [
        { id: 101, status: '标注中' },
        { id: 102, status: '标注中' }
      ],
      annotators: [{ id: 3 }],
      _review: { documents: [] }
    }
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }],
      detail
    }

    expect(participantActions(row, 3)).toEqual([
      { label: '开始标注', color: 'orange', route: '/tasks/1001/data' }
    ])
  })

  it('shows view-my-segmentation label after annotator submits segmentation', () => {
    const detail = {
      summary: { workflowVersion: 2 },
      documents: [{ id: 101, status: '要素切分中' }],
      annotators: [{ id: 3 }]
    }
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }],
      detail: {
        ...detail,
        _segmentationStatus: { 101: true }
      }
    }

    expect(annotatorSegmentationDocActionLabel({ 101: true }, 101)).toBe('查看我的切割')
    expect(annotatorSegmentationDocActionLabel({ 101: false }, 101)).toBe('开始/继续切割')
    expect(annotatorSegmentationActionLabel(detail, { 101: true }, 3, '要素切分中')).toBe('查看我的切割')
    expect(annotatorSegmentationActionLabel(detail, { 101: false }, 3, '要素切分中')).toBe('开始/继续切割')
    expect(annotatorSegmentationActionLabel(detail, {}, 3, '切分待裁定')).toBe('查看我的切割')
    expect(participantActions(row, 3)[0].label).toBe('查看我的切割')
  })

  it('keeps a detail entry when reviewer has no current operation', () => {
    const row = {
      taskId: 1001,
      roles: [{ role: 'arbitrate' }],
      detail: {
        documents: [
          { id: 101, status: '要素切分中' },
          { id: 102, status: '要素切分中' }
        ],
        annotators: [{ id: 3 }, { id: 4 }]
      }
    }

    expect(participantActions(row, 5)).toEqual([
      { label: '查看详情', color: 'green', route: '/tasks/1001/data' }
    ])
  })

  it('keeps a detail entry for expired participant tasks', () => {
    const row = {
      taskId: 1001,
      roles: [{ role: 'arbitrate' }],
      detail: {
        summary: { deadline: '2000-01-01T00:00:00' },
        documents: [{ id: 101, status: '待裁定' }],
        annotators: [{ id: 3 }]
      }
    }

    expect(participantActions(row, 5)).toEqual([
      { label: '查看详情', color: 'green', route: '/tasks/1001/data' }
    ])
  })

  it('allows annotation after extending annot deadline even if seg deadline expired', () => {
    const future = new Date(Date.now() + 86400000).toISOString().slice(0, 19)
    const past = '2000-01-01T00:00:00'
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }],
      detail: {
        summary: {
          status: '要素切分中',
          workflowVersion: 2,
          segmentationDeadline: past,
          deadline: future
        },
        documents: [
          { id: 101, status: '标注中' },
          { id: 102, status: '要素切分中' }
        ],
        annotators: [{ id: 3 }],
        _review: {
          documents: [
            { document: { id: 101, status: '标注中' }, annotatorResults: [] },
            { document: { id: 102, status: '要素切分中' }, annotatorResults: [] }
          ]
        }
      }
    }

    expect(participantActions(row, 3)[0].label).toBe('开始标注')
  })

  it('still blocks segmentation when only annot deadline was extended', () => {
    const future = new Date(Date.now() + 86400000).toISOString().slice(0, 19)
    const past = '2000-01-01T00:00:00'
    const row = {
      taskId: 1001,
      roles: [{ role: 'annotate' }],
      detail: {
        summary: {
          status: '要素切分中',
          workflowVersion: 2,
          segmentationDeadline: past,
          deadline: future
        },
        documents: [{ id: 101, status: '要素切分中' }],
        annotators: [{ id: 3 }],
        _segmentationStatus: { 101: false },
        _review: {
          documents: [{ document: { id: 101, status: '要素切分中' }, annotatorResults: [] }]
        }
      }
    }

    expect(participantActions(row, 3)).toEqual([
      { label: '查看详情', color: 'green', route: '/tasks/1001/data' }
    ])
  })

  it('formats document stage counts for task list', () => {
    const detail = {
      summary: { workflowVersion: 2 },
      documents: [
        { id: 101, status: '要素切分中' },
        { id: 102, status: '切分待裁定' },
        { id: 103, status: '标注中' },
        { id: 104, status: '待裁定' },
        { id: 105, status: '可导出' }
      ],
      annotators: [{ id: 3 }, { id: 4 }]
    }

    expect(formatDocumentStageCounts(detail)).toBe(
      '文本切割中 1 · 切割裁定中 1 · 标注中 1 · 裁定中 1 · 可导出 1'
    )
  })

  it('counts documents by resolved reviewer stage', () => {
    const detail = {
      summary: { workflowVersion: 2 },
      documents: [{ id: 101, status: '标注中' }],
      annotators: [{ id: 3 }, { id: 4 }]
    }
    const review = {
      documents: [{
        document: { id: 101, status: '标注中' },
        annotatorResults: [
          { userId: 3, draft: false, propositions: [{ propId: 'P1' }], relations: [] }
        ]
      }]
    }

    const { counts } = countDocumentsByStage(detail, review)
    expect(counts['待裁定']).toBe(1)
    expect(formatDocumentStageCounts(detail, review)).toContain('裁定中 1')
  })

  it('uses three stages for legacy workflow version', () => {
    const detail = {
      summary: { workflowVersion: 1 },
      documents: [
        { id: 101, status: '标注中' },
        { id: 102, status: '可导出' }
      ],
      annotators: [{ id: 3 }]
    }

    expect(formatDocumentStageCounts(detail)).toBe('标注中 1 · 裁定中 0 · 可导出 1')
  })
})
