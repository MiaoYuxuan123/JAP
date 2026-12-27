import { createApp, h, nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import WorkbenchLayout from '../WorkbenchLayout.vue'
import CaseTagList from '../../teaching/CaseTagList.vue'
import { shortCaseTag } from '../../teaching/shared'

let root
let app

beforeEach(() => {
  localStorage.clear()
  root = document.createElement('div')
  document.body.appendChild(root)
})

afterEach(() => {
  app?.unmount()
  app = null
  root?.remove()
})

describe('WorkbenchLayout segmentation mode', () => {
  it('computes valid grid-template-columns without NaNpx so element list stays visible', async () => {
    app = createApp({
      render() {
        return h(
          WorkbenchLayout,
          { segmentation: true, userId: 42 },
          {
            elements: () => h('div', { class: 'stub-elements' }, '要素列表内容'),
            document: () => h('div', { class: 'stub-document' }, '正文内容')
          }
        )
      }
    })
    app.mount(root)
    await nextTick()

    const grid = root.querySelector('.editor-grid')
    const cols = grid.style.gridTemplateColumns
    expect(cols).toBeTruthy()
    expect(cols).not.toContain('NaN')
    expect(cols).toMatch(/^\d+px 14px minmax\(0, 1fr\)$/)
    expect(root.querySelector('.list-card .stub-elements')?.textContent).toBe('要素列表内容')
  })

  it('updates only --reading-font on the workbench when switching reading font', async () => {
    app = createApp({
      render() {
        return h(
          WorkbenchLayout,
          { userId: 42 },
          {
            elements: () => h('div', '要素'),
            document: () => h('div', '原文'),
            graph: () => h('div', '图谱')
          }
        )
      }
    })
    app.mount(root)
    await nextTick()

    const layout = root.querySelector('.editor-layout')
    expect(layout?.style.getPropertyValue('--reading-font')).toContain('Microsoft YaHei')
    expect(document.documentElement.style.getPropertyValue('--g-font')).toBe('')

    root.querySelector('.settings-trigger')?.click()
    await nextTick()
    const songtiBtn = [...root.querySelectorAll('.lo-seg-btn')].find(btn => btn.textContent.trim() === '宋体')
    expect(songtiBtn).toBeTruthy()
    songtiBtn.click()
    await nextTick()

    expect(layout?.style.getPropertyValue('--reading-font')).toContain('SimSun')
    expect(document.documentElement.style.getPropertyValue('--g-font')).toBe('')
  })
})

describe('CaseTagList and shortCaseTag', () => {
  it('shortens verbose legal case tags and shows overflow count with full aria-label', async () => {
    expect(shortCaseTag('担保与金融借款合同纠纷')).toBe('担保')
    expect(shortCaseTag('新就业形态劳动争议')).toBe('就业')
    expect(shortCaseTag('劳务合同纠纷')).toBe('劳务')
    expect(shortCaseTag('物权保护纠纷')).toBe('物权')

    app = createApp({
      render() {
        return h(CaseTagList, {
          tags: ['担保与金融借款合同纠纷', '新就业形态劳动争议', '劳务合同纠纷']
        })
      }
    })
    app.component('ElPopover', {
      props: ['content'],
      render() {
        return h('div', { class: 'popover-stub', 'data-content': this.content }, this.$slots.reference?.())
      }
    })
    app.mount(root)
    await nextTick()

    const pills = [...root.querySelectorAll('.case-tag')].map(el => el.textContent)
    expect(pills).toEqual(['担保', '就业'])
    expect(root.querySelector('.case-tag-more')?.textContent).toBe('+1')
    expect(root.querySelector('.popover-stub')?.dataset.content).toBe('担保与金融借款合同纠纷、新就业形态劳动争议、劳务合同纠纷')
  })
})
