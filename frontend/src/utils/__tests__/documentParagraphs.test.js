import { expect, it } from 'vitest'
import { documentParagraphs } from '../documentParagraphs'

it('keeps highlights when escaped newlines cross a segment boundary', () => {
  const paragraphs = documentParagraphs([
    { type: 'plain', text: '　前文\\' },
    { type: 'mark', text: 'n  命题\r\n续段', id: 'S1' },
    { type: 'plain', text: '。' }
  ])
  expect(paragraphs.map(group => group.map(part => part.text).join(''))).toEqual(['前文', '命题', '续段。'])
  expect(paragraphs[1][0]).toMatchObject({ id: 'S1', continued: false })
  expect(paragraphs[2][0]).toMatchObject({ id: 'S1', continued: true })
})
