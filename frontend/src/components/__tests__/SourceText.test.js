import { createApp, h } from 'vue'
import { expect, it, vi } from 'vitest'
import SourceText from '../annotation/SourceText.vue'

it('renders escaped and actual line breaks as indented paragraphs while retaining selection offsets', () => {
  const body = '　第一段\\n  第二段\r\n第三段'
  const start = body.indexOf('第二段')
  const capture = vi.fn()
  const root = document.createElement('div')
  document.body.append(root)
  const app = createApp({
    render: () => h(SourceText, {
      body,
      propositions: [{ propId: 'P1', startPos: start, endPos: start + 3 }],
      onCapture: capture
    })
  })
  try {
    app.mount(root)
    const paragraphs = [...root.querySelectorAll('.source-paragraph')]
    expect(paragraphs).toHaveLength(3)
    expect([...root.querySelectorAll('.source-offset-text')].map(el => el.textContent))
      .toEqual(['　', '\\n', '  ', '\r\n'])
    const node = root.querySelector('.annotation-text').firstChild
    const range = document.createRange()
    range.selectNodeContents(node)
    window.getSelection().addRange(range)
    node.parentElement.dispatchEvent(new MouseEvent('mouseup', { bubbles: true }))
    expect(capture.mock.calls[0]?.[0]).toEqual({ startPos: start, endPos: start + 3, text: '第二段' })
  } finally {
    window.getSelection().removeAllRanges()
    app.unmount()
    root.remove()
  }
})
