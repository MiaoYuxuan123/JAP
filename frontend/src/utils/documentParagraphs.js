export const paragraphBreaks = /\\r\\n|\\[rn]|\r\n|[\r\n]/g

export function decodeDocumentBreaks(text = '') {
  return String(text ?? '').replace(paragraphBreaks, '\n')
}

// Split the joined text so a break is still recognized when a highlight
// boundary falls between the backslash and the following letter.
export function documentParagraphs(parts) {
  const text = parts.map(part => part.text).join('')
  const paragraphs = []
  let from = 0
  let index = 0
  let offset = 0
  let shown = false

  function append(end) {
    const leading = text.slice(from, end).match(/^[\t \u00a0\u3000]+/)?.[0].length || 0
    const start = from + leading
    const chunks = []
    while (index < parts.length && offset < end) {
      const part = parts[index]
      const next = offset + part.text.length
      const left = Math.max(offset, start)
      if (left < Math.min(next, end)) {
        chunks.push({ ...part, text: part.text.slice(left - offset, end - offset), continued: shown })
        shown = true
      }
      if (next > end) break
      index++
      shown = false
      offset = next
    }
    paragraphs.push(chunks)
  }

  for (const match of text.matchAll(paragraphBreaks)) {
    append(match.index)
    from = match.index + match[0].length
  }
  append(text.length)
  return paragraphs
}
