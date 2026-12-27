import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { setImmediate } from 'node:timers'
import productionRouter from '../../router'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import MaterialView from '../MaterialView.vue'

vi.mock('element-plus', async importOriginal => ({
  ...await importOriginal(),
  ElMessageBox: { confirm: vi.fn().mockResolvedValue('confirm') }
}))

vi.mock('../../components/GraphCanvas.vue', () => ({
  default: defineComponent({
    name: 'GraphCanvasStub',
    props: ['propositions', 'relations', 'activeRelationId', 'focusRelationRequest', 'activeRelationKey', 'includeUnlinked', 'layoutOverride'],
    setup(props) {
      return () =>
        h('div', {
          class: 'graph-canvas-stub',
          'data-active-rel': props.activeRelationId || '',
          'data-key': props.activeRelationKey,
          'data-layout': JSON.stringify(props.layoutOverride),
          'data-unlinked': String(props.includeUnlinked != null),
          'data-focus-req': String(props.focusRelationRequest || 0),
          'data-prop-count': String((props.propositions || []).length),
          'data-rel-count': String((props.relations || []).length)
        })
    }
  })
}))

const stubs = {
  ElButton: defineComponent({
    props: ['disabled', 'loading', 'type'],
    emits: ['click'],
    setup(props, { slots, emit, attrs }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: 'button',
            disabled: props.disabled,
            onClick: (e) => emit('click', e)
          },
          slots.default?.()
        )
    }
  }),
  ElTag: defineComponent({
    setup(_, { slots, attrs }) {
      return () => h('span', { ...attrs, class: ['el-tag-stub', attrs.class] }, slots.default?.())
    }
  }),
  ElTooltip: defineComponent({
    inheritAttrs: false,
    props: ['content'],
    setup(_, { slots }) {
      return () => slots.default?.()
    }
  }),
  ElPopover: defineComponent({
    inheritAttrs: false,
    props: ['content'],
    setup(props, { slots }) {
      return () => h('div', { class: 'el-popover-stub', 'data-content': props.content }, slots.reference?.())
    }
  }),
  ElForm: defineComponent({
    setup(_, { slots }) {
      return () => h('form', {}, slots.default?.())
    }
  }),
  ElFormItem: defineComponent({
    props: ['label'],
    setup(props, { slots }) {
      return () => h('label', {}, [h('span', props.label), slots.default?.()])
    }
  }),
  ElInput: defineComponent({
    props: ['modelValue'],
    emits: ['update:modelValue'],
    setup(props, { emit }) {
      return () =>
        h('input', {
          value: props.modelValue,
          onInput: (e) => emit('update:modelValue', e.target.value)
        })
    }
  }),
  ElSelect: defineComponent({
    props: ['modelValue'],
    setup(_, { slots }) {
      return () => h('select', {}, slots.default?.())
    }
  }),
  ElOption: defineComponent({
    props: ['label', 'value'],
    setup(props) {
      return () => h('option', { value: props.value }, props.label)
    }
  }),
  ElCheckbox: defineComponent({
    props: ['modelValue'],
    setup(_, { slots }) {
      return () => h('label', {}, slots.default?.())
    }
  })
}

const flush = async () => {
  await new Promise(setImmediate)
  await nextTick()
  await new Promise(setImmediate)
  await nextTick()
}

const sampleMaterial = {
  id: 1,
  seedCode: 'CASE-01',
  title: '租赁合同维修义务纠纷案',
  caseNo: '（2025）苏01民终1001号',
  body: '甲乙双方签订房屋租赁合同。承租人多次催告出租人维修漏水屋顶未果。依据民法典第七百一十三条，承租人可自行维修。',
  tags: ['合同纠纷', '维修义务'],
  published: true,
  archived: false,
  revision: 2,
  studied: false,
  canEdit: true,
  standard: {
    propositions: [
      { propId: 'P1', startPos: 0, endPos: 13, text: '甲乙双方签订房屋租赁合同。', tag: 'SF' },
      { propId: 'P2', startPos: 13, endPos: 32, text: '承租人多次催告出租人维修漏水屋顶未果。', tag: 'SF' },
      { propId: 'P3', startPos: 32, endPos: 54, text: '依据民法典第七百一十三条，承租人可自行维修。', tag: 'SM' }
    ],
    relations: [
      { relId: 'R1', type: 'S', members: ['P2', 'P3'] }
    ]
  }
}

describe('MaterialView (Three-column synchronized workbench)', () => {
  let app, root, router, auth

  async function mountAt(path, user, material = sampleMaterial) {
    const pinia = createPinia()
    setActivePinia(pinia)
    auth = useAuthStore()
    auth.user = user

    vi.spyOn(client, 'get').mockResolvedValue(JSON.parse(JSON.stringify(material)))

    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/learning/cases', component: { template: '<div />' } },
        { path: '/learning/cases/:id', component: MaterialView, meta: { fullscreen: true } },
        { path: '/teaching/materials', component: { template: '<div />' } },
        { path: '/teaching/materials/new', component: MaterialView, meta: { teachingOnly: true } },
        { path: '/annotate/:taskId/:dataId', component: { template: '<div />' } },
        { path: '/learn/material/:materialId', component: { template: '<div />' } },
        { path: '/teaching/materials/:id', component: MaterialView, meta: { teachingOnly: true, fullscreen: true } },
        { path: '/learn/workbench/:code', component: { template: '<div />' } }
      ]
    })
    await router.push(path)
    await router.isReady()

    root = document.createElement('div')
    document.body.appendChild(root)
    app = createApp(MaterialView)
    app.directive('loading', () => {})
    Object.entries(stubs).forEach(([name, comp]) => app.component(name, comp))
    app.use(pinia)
    app.use(router)
    app.mount(root)
    await flush()
  }

  beforeEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  afterEach(() => {
    app?.unmount()
    root?.remove()
  })

  it('renders 3-column workbench with layout presets and bidirectional linkage for students', async () => {
    await mountAt('/learning/cases/1', { id: 3, username: 'stu1', realName: '林知夏', role: 'user', canCreateTask: false })

    expect(root.querySelector('.material-workbench-page')).not.toBeNull()
    expect(root.querySelector('.list-card')).not.toBeNull()
    expect(root.querySelector('.material-text-card')).not.toBeNull()
    expect(root.querySelector('.material-graph-card')).not.toBeNull()
    expect(root.querySelectorAll('.proposition-table-row')).toHaveLength(3)
    expect(root.querySelectorAll('.relation-table-row')).toHaveLength(1)

    // Click proposition row -> highlights source mark & focus pill
    root.querySelector('[data-list-prop-id="P2"]').click()
    await nextTick()
    expect(root.querySelector('[data-list-prop-id="P2"]').classList.contains('active')).toBe(true)
    expect(root.querySelector('.annotation-mark[data-prop-id="P2"]').classList.contains('active')).toBe(true)
    expect(root.querySelector('.material-focus-pill')?.textContent).toContain('P2')

    // Click relation row -> focuses graph & highlights member propositions
    root.querySelector('[data-list-rel-id="R1"]').click()
    await nextTick()
    const graphStub = root.querySelector('.graph-canvas-stub')
    expect(graphStub.getAttribute('data-active-rel')).toBe('R1')
    expect(graphStub.getAttribute('data-focus-req')).toBe('1')
    expect(root.querySelector('.annotation-mark[data-prop-id="P2"]').classList.contains('active')).toBe(true)
    expect(root.querySelector('.annotation-mark[data-prop-id="P3"]').classList.contains('active')).toBe(true)

    // Topbar omits redundant layout preset switch and displays compact case tags
    expect(root.querySelector('.mf-mode-btn')).toBeNull()
    expect([...root.querySelectorAll('.material-topbar-tags .case-tag')].map(el => el.textContent)).toEqual(['合同', '维修'])

    // Toggle panels via 显示设置 popover
    root.querySelector('.settings-trigger').click()
    await nextTick()
    const togglePanel = (name) => {
      const tile = [...root.querySelectorAll('.lo-panel-tile')].find(el => el.textContent.includes(name))
      tile.querySelector('input').click()
    }
    togglePanel('论证图谱')
    await nextTick()
    expect(root.querySelector('.list-card')).not.toBeNull()
    expect(root.querySelector('.material-graph-card')).toBeNull()

    togglePanel('论证图谱')
    togglePanel('要素列表')
    togglePanel('关系列表')
    await nextTick()
    expect(root.querySelector('.list-card')).toBeNull()
    expect(root.querySelector('.material-graph-card')).not.toBeNull()
  })

  it('synchronizes teacher preview mode and toggles cleanly into edit mode', async () => {
    await mountAt('/teaching/materials/1', { id: 1, username: 't1', realName: '王老师', role: 'user', canCreateTask: true })

    expect(root.querySelector('.mf-wb-badge')?.textContent.trim()).toBe('标准案例')
    expect(root.querySelector('.material-workbench')).not.toBeNull()

    const editBtn = [...root.querySelectorAll('button')].find((b) => b.textContent.includes('编辑标准案例'))
    expect(editBtn).toBeTruthy()
    editBtn.click()
    await nextTick()
    expect(root.querySelector('.material-edit-scroll')).not.toBeNull()
    expect(root.querySelector('.material-workbench .builder')).not.toBeNull()

    const cancelBtn = [...root.querySelectorAll('button')].find((b) => b.textContent.includes('取消编辑'))
    cancelBtn.click()
    await flush()
    expect(root.querySelector('.material-workbench')).not.toBeNull()
  })

  const student = { id: 3, role: 'user', canCreateTask: false }
  const teacher = { id: 1, role: 'user', canCreateTask: true }
  const button = text => [...root.querySelectorAll('button')].find(b => b.textContent.includes(text))
  const nested = {
    ...sampleMaterial,
    standard: {
      propositions: sampleMaterial.standard.propositions,
      relations: [
        { relId: 'groupA', type: 'J', members: ['P1', 'P2'] },
        { relId: 'R2', type: 'S', members: ['groupA', 'P3'] }
      ]
    }
  }

  it('uses the real route meta without changing the new material form or history links', () => {
    expect(productionRouter.resolve('/learning/cases/4').meta.fullscreen).toBe(true)
    expect(productionRouter.resolve('/teaching/materials/4').meta).toMatchObject({ fullscreen: true, teachingOnly: true })
    expect(productionRouter.resolve('/teaching/materials/new').meta).toEqual({ teachingOnly: true })
    expect(productionRouter.resolve('/learning/mistakes').matched.length).toBe(1)
    expect(productionRouter.resolve('/learn/history').matched[0].redirect).toContain('tab=history')
  })

  it('expands nested relations by ID, re-focuses and clears the graph', async () => {
    await mountAt('/learning/cases/1', student, nested)
    const row = root.querySelector('[data-list-rel-id="R2"]')
    const graph = root.querySelector('.graph-canvas-stub')
    row.click()
    await flush()
    expect(root.querySelectorAll('.annotation-text.active')).toHaveLength(3)
    expect(graph.dataset.key).toBe('S(J(P1,P2),P3)')
    row.click()
    await flush()
    expect(graph.dataset.focusReq).toBe('2')
    button('取消选中').click()
    await flush()
    expect(graph.dataset.activeRel).toBe('')
    expect(root.querySelectorAll('.annotation-text.active,.locating')).toHaveLength(0)
  })

  it('locates the list row from the text and drops the previous locating marker', async () => {
    await mountAt('/learning/cases/1', student)
    const row = root.querySelector('[data-list-prop-id="P2"]')
    row.scrollIntoView = vi.fn()
    root.querySelector('[data-list-prop-id="P1"]').click()
    await flush()
    root.querySelector('mark[data-prop-id="P2"]').click()
    await flush()
    expect(row.scrollIntoView).toHaveBeenCalled()
    expect(row.classList.contains('active')).toBe(true)
    expect(root.querySelector('.locating')).toBeNull()
  })

  it('discards edits even when the network is offline and cascades nested deletes', async () => {
    await mountAt('/teaching/materials/1', teacher, nested)
    button('编辑标准案例').click()
    await flush()
    const title = root.querySelector('input:not([type=file])')
    title.value = 'unsaved'
    title.dispatchEvent(new Event('input'))
    root.querySelector('[aria-label="删除P1"]').click()
    await flush()
    expect(root.querySelectorAll('.relation-table-row')).toHaveLength(0)
    client.get.mockRejectedValue(new Error('offline'))
    button('取消编辑').click()
    await flush()
    expect(root.querySelector('.material-title-group strong').textContent).toBe(sampleMaterial.title)
    expect(root.querySelectorAll('.relation-table-row')).toHaveLength(2)
    expect(client.get).toHaveBeenCalledTimes(1)
  })

  it('omits redundant study and xray controls and includes isolated nodes', async () => {
    await mountAt('/learning/cases/1', student, {
      ...sampleMaterial, standard: { propositions: sampleMaterial.standard.propositions, relations: [] }
    })
    expect(button('标记已学习')).toBeUndefined()
    expect(button('已学习')).toBeUndefined()
    expect(button('说理透视镜')).toBeUndefined()
    expect(button('自选练习')).toBeTruthy()
    expect(root.querySelector('.graph-canvas-stub').dataset.unlinked).toBe('true')
  })

  it('does not offer practice with missing body text', async () => {
    await mountAt('/learning/cases/1', student, { ...sampleMaterial, body: '' })
    expect(button('自选练习')).toBeUndefined()
    expect(button('说理透视镜')).toBeUndefined()
  })

  it('keeps another teacher’s published material read-only', async () => {
    await mountAt('/teaching/materials/1', teacher, { ...sampleMaterial, canEdit: false })
    expect(button('编辑标准案例')).toBeUndefined()
    expect(button('复制为我的案例')).toBeTruthy()
    expect(button('编写标准答案')).toBeUndefined()
  })

  it('ends dragging on pointer cancellation, window blur and layout unmount', async () => {
    await mountAt('/learning/cases/1', student)
    for (const event of ['pointercancel', 'blur', 'unmount']) {
      root.querySelector('.resize-handle--column').dispatchEvent(new MouseEvent('pointerdown', { clientX: 10 }))
      expect(document.body.classList.contains('resizing-workspace')).toBe(true)
      if (event === 'unmount') {
        root.querySelector('.settings-trigger').click()
        await nextTick()
        const graphTile = [...root.querySelectorAll('.lo-panel-tile')].find(el => el.textContent.includes('论证图谱'))
        graphTile.querySelector('input').click()
        await flush()
      } else window.dispatchEvent(new Event(event))
      expect(document.body.classList.contains('resizing-workspace')).toBe(false)
    }
  })

  it('renders the new material form and replaces its route after creation', async () => {
    const post = vi.spyOn(client, 'post').mockResolvedValue({ id: 9 })
    await mountAt('/teaching/materials/new', teacher)
    expect(client.get).not.toHaveBeenCalled()
    expect(root.querySelector('.mat-head')).toBeTruthy()
    expect(button('取消编辑')).toBeUndefined()
    const inputs = root.querySelectorAll('input:not([type=file])')
    for (const [index, value] of [[0, '案例'], [3, '正文']]) {
      inputs[index].value = value
      inputs[index].dispatchEvent(new Event('input'))
    }
    button('保存素材').click()
    await flush()
    expect(post).toHaveBeenCalledWith('/teaching/materials', expect.objectContaining({ title: '案例', body: '正文' }))
    expect(router.currentRoute.value.path).toBe('/teaching/materials/9')
  })

  it('keeps a failed edit open and retries saving before entering the gold workbench', async () => {
    const put = vi.spyOn(client, 'put').mockRejectedValueOnce(new Error('save failed')).mockResolvedValue(sampleMaterial)
    const post = vi.spyOn(client, 'post').mockResolvedValue({ taskId: 2, dataId: 3 })
    await mountAt('/teaching/materials/1', teacher)
    button('编辑标准案例').click()
    await flush()
    button('编写标准答案').click()
    await flush()
    expect(post).not.toHaveBeenCalled()
    expect(root.querySelector('[role="alert"]').textContent).toContain('save failed')
    button('编写标准答案').click()
    await flush()
    expect(put).toHaveBeenCalledTimes(2)
    expect(post).toHaveBeenCalledWith('/teaching/materials/1/gold')
    expect(router.currentRoute.value.fullPath).toBe('/annotate/2/3?goldMaterial=1')
  })

  it('shows a readable document without a standard and hides practice links', async () => {
    await mountAt('/learning/cases/1', student, { ...sampleMaterial, standard: null })
    expect(root.querySelector('.source-text').textContent).toBe(sampleMaterial.body)
    expect(root.querySelector('.graph-placeholder')).toBeTruthy()
    expect(button('自选练习')).toBeUndefined()
    expect(button('说理透视镜')).toBeUndefined()
    expect(button('标记已学习')).toBeUndefined()
  })

  it('retains each overlapping marker without duplicating the text', async () => {
    const propositions = [
      { propId: 'P1', startPos: 0, endPos: 4, tag: 'SF' },
      { propId: 'P2', startPos: 2, endPos: 5, tag: 'SM' }
    ]
    await mountAt('/learning/cases/1', student, {
      ...sampleMaterial, body: '甲乙丙丁戊', standard: { propositions, relations: [] }
    })
    const source = root.querySelector('.source-text')
    expect([...source.querySelectorAll('.annotation-mark')].map(el => el.textContent)).toEqual(['P1', 'P2'])
    expect([...source.querySelectorAll('.annotation-text')].map(el => el.textContent).join('')).toBe('甲乙丙丁戊')
    source.querySelector('mark[data-prop-id="P2"]').dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await flush()
    expect([...source.querySelectorAll('.annotation-text.active')].map(el => el.textContent).join('')).toBe('丙丁戊')
  })

  it('preserves saved positions across presets and invalidates them for changed topology only', async () => {
    const graphLayout = { version: 1, nodePositions: { 'prop-P1-1': { x: 60, y: 30 } } }
    await mountAt('/teaching/materials/1', teacher, {
      ...sampleMaterial, standard: { ...sampleMaterial.standard, graphLayout }
    })
    const layout = () => JSON.parse(root.querySelector('.graph-canvas-stub').dataset.layout)
    root.querySelector('.settings-trigger').click()
    await nextTick()
    const graphTile = [...root.querySelectorAll('.lo-panel-tile')].find(el => el.textContent.includes('论证图谱'))
    graphTile.querySelector('input').click()
    await flush()
    graphTile.querySelector('input').click()
    await flush()
    expect(layout()).toEqual(graphLayout)
    button('编辑标准案例').click()
    await flush()
    root.querySelector('[aria-label="删除P1"]').click()
    await flush()
    expect(layout().nodePositions).toEqual({})
    button('取消编辑').click()
    await flush()
    expect(layout()).toEqual(graphLayout)
  })

  it('ignores other pointers and removes the body class when disconnected mid-drag', async () => {
    await mountAt('/learning/cases/1', student)
    const handle = root.querySelector('.resize-handle--row')
    handle.dispatchEvent(Object.assign(new MouseEvent('pointerdown'), { pointerId: 2 }))
    window.dispatchEvent(Object.assign(new Event('pointerup'), { pointerId: 1 }))
    expect(document.body.classList.contains('resizing-workspace')).toBe(true)
    app.unmount()
    app = null
    expect(document.body.classList.contains('resizing-workspace')).toBe(false)
  })
})
