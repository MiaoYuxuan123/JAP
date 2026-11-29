import JSZip from 'jszip'
import { formatPropLabel } from './reviewHelpers'

const WORD_NAMESPACE = 'http://schemas.openxmlformats.org/wordprocessingml/2006/main'
const REL_NAMESPACE = 'http://schemas.openxmlformats.org/package/2006/relationships'
const OFFICE_REL_NAMESPACE = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'

function xmlEscape(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;')
}

function runProps({ bold = false, size = null, color = null, border = null } = {}) {
  const props = []
  if (bold) props.push('<w:b/>')
  if (color) props.push(`<w:color w:val="${xmlEscape(color)}"/>`)
  if (size) props.push(`<w:sz w:val="${xmlEscape(size)}"/><w:szCs w:val="${xmlEscape(size)}"/>`)
  if (border) {
    const val = xmlEscape(border.val || 'single')
    const sz = xmlEscape(border.sz || 8)
    const space = xmlEscape(border.space || 2)
    const colorVal = xmlEscape(border.color || '000000')
    props.push(`<w:bdr w:val="${val}" w:sz="${sz}" w:space="${space}" w:color="${colorVal}"/>`)
  }
  return props.length ? `<w:rPr>${props.join('')}</w:rPr>` : ''
}

function buildTextNodes(text) {
  const chunks = String(text ?? '').split(/\r\n|\r|\n/)
  return chunks.map((chunk, index) => {
    const prefix = index > 0 ? '<w:br/>' : ''
    return `${prefix}<w:t xml:space="preserve">${xmlEscape(chunk)}</w:t>`
  }).join('')
}

function textRun(text, options = {}) {
  const body = buildTextNodes(text)
  return `<w:r>${runProps(options)}${body}</w:r>`
}

function boxedRun(text, options = {}) {
  return textRun(text, {
    ...options,
    border: options.border || { val: 'single', sz: 10, space: 3, color: '000000' }
  })
}

function paragraph(runs, { spacingAfter = 160 } = {}) {
  return [
    '<w:p>',
    `<w:pPr><w:spacing w:after="${spacingAfter}"/></w:pPr>`,
    ...runs,
    '</w:p>'
  ].join('')
}

function sortPropositions(propositions) {
  return [...(propositions || [])].sort((a, b) => {
    const aStart = Number.isFinite(a?.startPos) ? a.startPos : Number.MAX_SAFE_INTEGER
    const bStart = Number.isFinite(b?.startPos) ? b.startPos : Number.MAX_SAFE_INTEGER
    return aStart - bStart || (a?.sequenceNo || 0) - (b?.sequenceNo || 0)
  })
}

function clampPos(value, min, max) {
  return Math.max(min, Math.min(value, max))
}

function buildInlineAnnotatedRuns(content, propositions) {
  const sorted = sortPropositions(propositions).filter((p) =>
    Number.isFinite(p?.startPos) &&
    Number.isFinite(p?.endPos) &&
    p.endPos > p.startPos
  )

  if (!content) {
    return sorted.flatMap((prop) => [
      textRun(`${formatPropLabel(prop)} `, { bold: true, color: 'C00000' }),
      boxedRun(prop?.text || '', { size: 22 })
    ])
  }

  const runs = []
  let cursor = 0

  for (const prop of sorted) {
    const start = clampPos(prop.startPos, 0, content.length)
    const end = clampPos(prop.endPos, start, content.length)
    if (start < cursor) continue

    if (start > cursor) {
      runs.push(textRun(content.slice(cursor, start)))
    }

    runs.push(textRun(`${formatPropLabel(prop)} `, { bold: true, color: 'C00000' }))
    runs.push(boxedRun(content.slice(start, end), { size: 22 }))
    cursor = end
  }

  if (cursor < content.length) {
    runs.push(textRun(content.slice(cursor)))
  }

  return runs.length ? runs : [textRun(content)]
}

function buildDocumentXml({ propositions, documentContent = '' }) {
  const sorted = sortPropositions(propositions)
  const body = []

  const content = String(documentContent || '')
  if (content) {
    body.push(paragraph(buildInlineAnnotatedRuns(content, sorted), { spacingAfter: 220 }))
  } else if (sorted.length) {
    for (const prop of sorted) {
      body.push(paragraph([
        textRun(`${formatPropLabel(prop)} `, { bold: true, color: 'C00000' }),
        boxedRun(prop?.text || '', { size: 22 })
      ], { spacingAfter: 180 }))
    }
  } else {
    body.push(paragraph([textRun('暂无文本切割结果。')]))
  }

  body.push(
    '<w:sectPr>',
    '<w:pgSz w:w="11906" w:h="16838"/>',
    '<w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="720" w:footer="720" w:gutter="0"/>',
    '</w:sectPr>'
  )

  return [
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
    `<w:document xmlns:w="${WORD_NAMESPACE}"><w:body>`,
    ...body,
    '</w:body></w:document>'
  ].join('')
}

function contentTypesXml() {
  return [
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
    '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">',
    '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>',
    '<Default Extension="xml" ContentType="application/xml"/>',
    '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>',
    '</Types>'
  ].join('')
}

function rootRelationshipsXml() {
  return [
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
    `<Relationships xmlns="${REL_NAMESPACE}">`,
    `<Relationship Id="rId1" Type="${OFFICE_REL_NAMESPACE}/officeDocument" Target="word/document.xml"/>`,
    '</Relationships>'
  ].join('')
}

export async function buildSegmentedTextDocx(options) {
  const zip = new JSZip()
  zip.file('[Content_Types].xml', contentTypesXml())
  zip.folder('_rels').file('.rels', rootRelationshipsXml())
  zip.folder('word').file('document.xml', buildDocumentXml(options || {}))
  return zip.generateAsync({ type: 'uint8array', compression: 'DEFLATE', compressionOptions: { level: 6 } })
}

export const __docxExportInternals = {
  buildDocumentXml,
  sortPropositions,
  xmlEscape,
  buildInlineAnnotatedRuns,
  boxedRun
}
