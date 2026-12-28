import { expect, it } from 'vitest'
import { usesDecodedReviewOffsets } from '../reviewOffsets'

it('recognizes old answer offsets only when the saved standard confirms the decoded coordinates', () => {
  const original = '导语\\n，甲句。乙句。丙句'
  const decoded = original.replace('\\n', '\n')
  const standard = ['甲句', '乙句', '丙句'].map(text => {
    const startPos = decoded.indexOf(text)
    return { startPos, endPos: startPos + text.length, text }
  })
  const answer = standard.map(item => ({ ...item, text: original.slice(item.startPos, item.endPos) }))
  expect(usesDecodedReviewOffsets(original, decoded, standard, answer)).toBe(true)
  expect(usesDecodedReviewOffsets(original, decoded, standard, answer.map(item => ({
    startPos: item.startPos + 1, endPos: item.endPos + 1
  })))).toBe(false)
})
