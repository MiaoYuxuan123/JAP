import JSZip from 'jszip'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const saveBlobAsMock = vi.fn()
const renderGraphPngBlobMock = vi.fn()

vi.mock('../saveFile', () => ({
  saveBlobAs: (...args) => saveBlobAsMock(...args)
}))

vi.mock('../graphImageExport', () => ({
  renderGraphPngBlob: (...args) => renderGraphPngBlobMock(...args)
}))

import { exportTaskZip, exportTaskZipBatch } from '../taskZipExport.js'

describe('taskZipExport', () => {
  beforeEach(() => {
    saveBlobAsMock.mockReset()
    renderGraphPngBlobMock.mockReset()
    renderGraphPngBlobMock.mockResolvedValue(null)
    saveBlobAsMock.mockImplementation(async (_blob, suggestedName) => suggestedName)
  })

  function buildReview() {
    return {
      documents: [
        {
          document: { id: 101, title: '文书A', content: '依法成立的合同' },
          annotatorResults: [{
            userId: 1,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 4, text: '依法成立', tag: 'SF' }
            ],
            relations: [
              { relId: 'R1', type: 'S', members: ['P1', 'P1'] }
            ],
            graphLayout: null
          }],
          segmentationResults: [{
            userId: 1,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 2, text: '依法' },
              { propId: 'P2', sequenceNo: 2, startPos: 2, endPos: 6, text: '成立的合' }
            ]
          }],
          finalResult: {
            finalResult: true,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 2, text: '依法', tag: 'SF' },
              { propId: 'P2', sequenceNo: 2, startPos: 2, endPos: 4, text: '成立', tag: 'GM' }
            ],
            relations: [],
            graphLayout: null
          }
        },
        {
          document: { id: 102, title: '文书B', content: '合同生效后履行' },
          annotatorResults: [{
            userId: 1,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 4, text: '合同生效', tag: 'GF' }
            ],
            relations: [],
            graphLayout: null
          }],
          segmentationResults: [{
            userId: 1,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 2, text: '合同' },
              { propId: 'P2', sequenceNo: 2, startPos: 2, endPos: 5, text: '生效后' }
            ]
          }],
          finalResult: {
            finalResult: true,
            propositions: [
              { propId: 'P1', sequenceNo: 1, startPos: 0, endPos: 2, text: '合同', tag: 'SF' }
            ],
            relations: [],
            graphLayout: null
          }
        }
      ]
    }
  }

  const taskDetail = {
    summary: { taskName: '测试任务', taskId: 7 },
    annotators: [{ id: 1, realName: '张三' }]
  }

  it('exports single doc with segmented text docx included', async () => {
    const review = buildReview()
    await exportTaskZip({
      review,
      taskDetail,
      currentDocId: 101,
      annotatorId: null
    })

    expect(saveBlobAsMock).toHaveBeenCalledTimes(1)
    const [blob] = saveBlobAsMock.mock.calls[0]
    const zip = await JSZip.loadAsync(blob)
    const entries = Object.keys(zip.files)

    expect(entries).toContain('101_文书A/最终裁定结果/最终裁定文本切割.docx')
    expect(entries).toContain('101_文书A/张三/标注员原始文本切割.docx')
    expect(entries).toContain('101_文书A/张三/最终裁定文本切割.docx')
    expect(entries).not.toContain('101_文书A/张三/文本切割.docx')
    const relationsCsv = await zip.file('101_文书A/张三/关系列表.csv').async('text')
    expect(relationsCsv).toContain('序号,内容,类型')
    expect(relationsCsv).toContain('R1,"S(P1,P1)",支持')
    const docx = await zip.file('101_文书A/最终裁定结果/最终裁定文本切割.docx').async('uint8array')
    const docxZip = await JSZip.loadAsync(docx)
    const documentXml = await docxZip.file('word/document.xml').async('text')

    expect(documentXml).not.toContain('文本切割结果')
    expect(documentXml).not.toContain('任务名称')
    expect(documentXml).not.toContain('文书')
    expect(documentXml).not.toContain('版本')
    expect(documentXml).not.toContain('导出时间')
    expect(documentXml).toContain('w:color w:val="C00000"')
    expect(documentXml).toContain('依法')
    expect(documentXml).toContain('合同')
    expect(documentXml).toContain('w:sz w:val="22"')

    const originalDocx = await zip.file('101_文书A/张三/标注员原始文本切割.docx').async('uint8array')
    const originalDocxZip = await JSZip.loadAsync(originalDocx)
    const originalDocumentXml = await originalDocxZip.file('word/document.xml').async('text')
    expect(originalDocumentXml).toContain('依法')
    expect(originalDocumentXml).toContain('成立的合')
    expect(originalDocumentXml).not.toContain('依法成立</w:t>')

    const annotatorFinalDocx = await zip.file('101_文书A/张三/最终裁定文本切割.docx').async('uint8array')
    const annotatorFinalZip = await JSZip.loadAsync(annotatorFinalDocx)
    const annotatorFinalXml = await annotatorFinalZip.file('word/document.xml').async('text')
    expect(annotatorFinalXml).toContain('依法')
    expect(annotatorFinalXml).toContain('成立')
    expect(annotatorFinalXml).not.toContain('成立的合')
  })

  it('exports batch docs with segmented text docx in every subfolder', async () => {
    const review = buildReview()
    await exportTaskZipBatch({
      review,
      taskDetail,
      docIds: [101, 102],
      annotatorId: null
    })

    expect(saveBlobAsMock).toHaveBeenCalledTimes(1)
    const [blob] = saveBlobAsMock.mock.calls[0]
    const zip = await JSZip.loadAsync(blob)
    const entries = Object.keys(zip.files)

    expect(entries).toContain('101_文书A/最终裁定结果/最终裁定文本切割.docx')
    expect(entries).toContain('102_文书B/最终裁定结果/最终裁定文本切割.docx')
    expect(entries).toContain('101_文书A/张三/标注员原始文本切割.docx')
    expect(entries).toContain('102_文书B/张三/标注员原始文本切割.docx')
    expect(entries).toContain('101_文书A/张三/最终裁定文本切割.docx')
    expect(entries).toContain('102_文书B/张三/最终裁定文本切割.docx')

    const secondOriginalDocx = await zip.file('102_文书B/张三/标注员原始文本切割.docx').async('uint8array')
    const secondOriginalZip = await JSZip.loadAsync(secondOriginalDocx)
    const secondOriginalXml = await secondOriginalZip.file('word/document.xml').async('text')
    expect(secondOriginalXml).toContain('合同')
    expect(secondOriginalXml).toContain('生效后')
    expect(secondOriginalXml).not.toContain('合同生效</w:t>')
  })

  it('sorts exported relations by the shared display rule instead of numeric R sequence', async () => {
    const review = buildReview()
    review.documents[0].annotatorResults[0].relations = [
      { relId: 'R10', type: 'S', members: ['P5', 'P6'] },
      { relId: 'R2', type: 'A', members: ['P1', 'P4'] },
      { relId: 'R1', type: 'M', members: ['P3', 'P4'] }
    ]

    await exportTaskZip({
      review,
      taskDetail,
      currentDocId: 101,
      annotatorId: null
    })

    const [blob] = saveBlobAsMock.mock.calls[0]
    const zip = await JSZip.loadAsync(blob)
    const relationsCsv = await zip.file('101_文书A/张三/关系列表.csv').async('text')
    const relationIds = relationsCsv.split(/\r?\n/).slice(1).map((line) => line.split(',')[0])

    expect(relationIds).toEqual(['R2', 'R1', 'R10'])
  })
})
