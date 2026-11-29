import { layoutArgumentGraphWithElk, pointsToSvgPath } from './argumentGraphElkLayout'
import { applyLayoutOverride, EMPTY_LAYOUT } from './graphLayoutOverride'
import { decorateEdgeEndpointShapes, rebuildEdgePaths, visibleEdgePoints } from './graphDocument'
import { saveBlobAs } from './saveFile'

const PAD = 40

function hubRadius(kind) {
  if (kind === 'hub-s') return 5
  if (kind === 'hub-a') return 8
  return 11
}

function renderToSvgString(layout) {
  const { nodes, edges } = layout
  if (!nodes.length) return null
  const drawableEdges = decorateEdgeEndpointShapes(nodes, edges)

  let minX = Infinity
  let minY = Infinity
  let maxX = -Infinity
  let maxY = -Infinity

  const touch = (x, y) => {
    minX = Math.min(minX, x)
    minY = Math.min(minY, y)
    maxX = Math.max(maxX, x)
    maxY = Math.max(maxY, y)
  }

  const parts = []

  drawableEdges.forEach((e) => {
    const visiblePoints = visibleEdgePoints(e.data?.points || [], e.data?.endpointShapes)
    const d = pointsToSvgPath(visiblePoints)
    if (!d) return
    parts.push(`<path d="${d}" fill="none" stroke="#111" stroke-width="1.2"/>`)
    if (e.data?.directed && visiblePoints?.length >= 2) {
      const pts = visiblePoints
      const a = pts[pts.length - 2]
      const b = pts[pts.length - 1]
      const ang = Math.atan2(b.y - a.y, b.x - a.x)
      const size = 7
      const x1 = b.x - size * Math.cos(ang - 0.4)
      const y1 = b.y - size * Math.sin(ang - 0.4)
      const x2 = b.x - size * Math.cos(ang + 0.4)
      const y2 = b.y - size * Math.sin(ang + 0.4)
      parts.push(`<polygon points="${b.x},${b.y} ${x1},${y1} ${x2},${y2}" fill="#111"/>`)
    }
    ;(e.data?.points || visiblePoints)?.forEach((p) => touch(p.x, p.y))
  })

  nodes.forEach((n) => {
    const w = parseFloat(n.style?.width) || 48
    const h = parseFloat(n.style?.height) || 32
    const x = n.position.x
    const y = n.position.y
    touch(x, y)
    touch(x + w, y + h)

    if (n.type === 'prop') {
      parts.push(
        `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="#fff" stroke="#111" stroke-width="1.2"/>`,
        `<text x="${x + w / 2}" y="${y + h / 2 + 1}" text-anchor="middle" dominant-baseline="middle" font-size="13" font-weight="600" fill="#111" font-family="Inter,'Microsoft YaHei',sans-serif">${escapeXml(n.data?.label || '')}</text>`
      )
      return
    }

    const r = hubRadius(n.type)
    const cx = x + w / 2
    const cy = y + h / 2
    if (n.type === 'hub-s') {
      parts.push(`<circle cx="${cx}" cy="${cy}" r="${r}" fill="#111"/>`)
    } else {
      parts.push(`<circle cx="${cx}" cy="${cy}" r="${r}" fill="#fff" stroke="#111" stroke-width="1.8"/>`)
      if (n.data?.label) {
        parts.push(
          `<text x="${cx}" y="${cy + 1}" text-anchor="middle" dominant-baseline="middle" font-size="14" font-weight="700" fill="#111">+</text>`
        )
      }
    }
  })

  if (!Number.isFinite(minX)) return null

  const vx = minX - PAD
  const vy = minY - PAD
  const vw = maxX - minX + PAD * 2
  const vh = maxY - minY + PAD * 2

  return `<svg xmlns="http://www.w3.org/2000/svg" width="${Math.ceil(vw)}" height="${Math.ceil(vh)}" viewBox="${vx} ${vy} ${vw} ${vh}">${parts.join('')}</svg>`
}

function escapeXml(s) {
  return String(s)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

async function svgStringToPngBlob(svgString) {
  const url = URL.createObjectURL(new Blob([svgString], { type: 'image/svg+xml;charset=utf-8' }))
  try {
    const img = new Image()
    await new Promise((resolve, reject) => {
      img.onload = resolve
      img.onerror = reject
      img.src = url
    })
    const canvas = document.createElement('canvas')
    canvas.width = img.width
    canvas.height = img.height
    const ctx = canvas.getContext('2d')
    ctx.fillStyle = '#ffffff'
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(img, 0, 0)
    return await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'))
  } finally {
    URL.revokeObjectURL(url)
  }
}

/**
 * 离屏渲染论证图示并导出 PNG（支持 v1 覆盖层或 v2 完整文档）
 */
export async function renderGraphPngBlob(propositions, relations, graphLayout = null) {
  if (graphLayout?.version === 2) {
    return renderGraphDocumentPngBlob(graphLayout)
  }
  if (!propositions?.length) return null
  const auto = await layoutArgumentGraphWithElk(propositions, relations || [])
  const layout = applyLayoutOverride(auto, graphLayout || EMPTY_LAYOUT())
  const svg = renderToSvgString(layout)
  if (!svg) return null
  return svgStringToPngBlob(svg)
}

export async function exportGraphPng(propositions, relations, filename, layoutOverride = null) {
  const blob = await renderGraphPngBlob(propositions, relations, layoutOverride)
  if (!blob) return null
  await saveBlobAs(blob, filename || 'argument-graph.png', {
    extension: '.png',
    description: 'PNG 图片',
    mimeType: 'image/png'
  })
  return blob
}

/** 从 v2 文档直接导出 PNG */
export async function renderGraphDocumentPngBlob(document) {
  if (!document?.nodes?.length) return null
  const edges = rebuildEdgePaths(document.nodes, document.edges || [])
  const svg = renderToSvgString({ nodes: document.nodes, edges })
  if (!svg) return null
  return svgStringToPngBlob(svg)
}

export async function exportGraphDocumentPng(document, filename) {
  const blob = await renderGraphDocumentPngBlob(document)
  if (!blob) return null
  await saveBlobAs(blob, filename || 'argument-graph.png', {
    extension: '.png',
    description: 'PNG 图片',
    mimeType: 'image/png'
  })
  return blob
}

export { pointsToSvgPath }
