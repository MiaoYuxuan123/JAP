import { afterEach, describe, expect, it } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import SimilarCaseGraph from '../SimilarCaseGraph.vue'

const stubs = {
  ElSelect: defineComponent({
    props: ['modelValue'],
    emits: ['update:modelValue'],
    setup(props, { slots, emit }) {
      return () => h('select', {
        value: props.modelValue ?? '',
        onChange: (e) => emit('update:modelValue', Number(e.target.value))
      }, slots.default?.())
    }
  }),
  ElOption: defineComponent({
    props: ['label', 'value'],
    setup(props) {
      return () => h('option', { value: props.value }, props.label)
    }
  }),
  ElButton: defineComponent({
    props: ['disabled', 'type'],
    emits: ['click'],
    setup(props, { slots, emit, attrs }) {
      return () => h('button', { ...attrs, type: 'button', disabled: props.disabled, onClick: (e) => emit('click', e) }, slots.default?.())
    }
  }),
  ElTag: defineComponent({
    setup(_, { slots, attrs }) {
      return () => h('span', { ...attrs, class: ['el-tag-stub', attrs.class] }, slots.default?.())
    }
  })
}

const sampleGraph = {
  nodes: [
    {
      id: 1,
      title: '余某诉徐某劳务合同纠纷案',
      caseNo: '（2024）民初1号',
      tags: ['劳务合同纠纷', '基础'],
      propCount: 11,
      relCount: 7,
      hasStandard: true,
      snippet: '原告已依约提供劳务，被告尚欠劳务报酬11000元。'
    },
    {
      id: 2,
      title: '张某诉李某建设工程劳务报酬纠纷案',
      caseNo: '（2024）民初2号',
      tags: ['劳务合同纠纷'],
      propCount: 10,
      relCount: 6,
      hasStandard: true,
      snippet: '当事人应当按照约定全面履行义务，判令被告支付劳务报酬8000元。'
    },
    {
      id: 3,
      title: '王某诉赵某房屋租赁合同解除纠纷案',
      caseNo: '（2024）民初3号',
      tags: ['租赁合同纠纷'],
      propCount: 12,
      relCount: 8,
      hasStandard: true,
      snippet: '承租人在合理期限内可以自行维修，驳回原告解除合同的诉讼请求。'
    }
  ],
  edges: [
    {
      source: 1,
      target: 2,
      score: 0.72,
      sharedTags: ['劳务合同纠纷'],
      sharedStatutes: ['《民法典》第五百零二条'],
      keywords: ['劳务报酬', '欠条'],
      reasons: ['同属「劳务合同纠纷」', '共引《民法典》第五百零二条']
    },
    {
      source: 1,
      target: 3,
      score: 0.52,
      sharedTags: [],
      sharedStatutes: ['《民法典》'],
      keywords: ['合同义务'],
      reasons: ['同含匹配(M)·组合(J)结构', '共引《民法典》']
    }
  ]
}

describe('SimilarCaseGraph (Streamlined Star Focus + Preview Card)', () => {
  let app, root

  async function mount(initialFocusId = 1) {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: { template: '<div />' } },
        { path: '/learning/cases/:id', component: { template: '<div />' } },
        { path: '/learn/material/:id', component: { template: '<div />' } }
      ]
    })
    await router.push('/')
    await router.isReady()

    root = document.createElement('div')
    document.body.appendChild(root)
    app = createApp(SimilarCaseGraph, {
      graph: sampleGraph,
      initialFocusId,
      teacher: false,
      casePath: (id) => `/learning/cases/${id}`,
      practiceRoute: (m) => ({ path: `/learn/material/${m.id}` })
    })
    Object.entries(stubs).forEach(([k, v]) => app.component(k, v))
    app.use(router)
    app.mount(root)
    await nextTick()
  }

  afterEach(() => {
    app?.unmount()
    root?.remove()
  })

  it('renders center base case, outer neighbors by overall similarity, and concise preview card', async () => {
    await mount(1)

    expect(root.querySelector('.star-center-title').textContent).toContain('余某诉徐某劳务合同纠纷案')
    const sats = [...root.querySelectorAll('.star-sat-node')]
    expect(sats).toHaveLength(2)
    expect(sats[0].textContent).toContain('张某诉李某建设工程劳务报酬纠纷案')
    expect(sats[0].textContent).toContain('72%')

    expect(root.querySelector('.compare-title').textContent).toContain('张某诉李某建设工程劳务报酬纠纷案')
    expect(root.textContent).toContain('同属「劳务合同纠纷」')
    expect(root.textContent).toContain('判令被告支付劳务报酬8000元')
    expect(root.textContent).not.toContain('同含匹配(M)·组合(J)结构')

    // Click second satellite to preview case 3
    sats[1].click()
    await nextTick()
    expect(root.querySelector('.compare-title').textContent).toContain('王某诉赵某房屋租赁合同解除纠纷案')
    expect(root.textContent).not.toContain('同含匹配(M)·组合(J)结构')
  })

  it('omits view-mode switch and set-as-base button, and still allows switching focus via picker', async () => {
    await mount(1)

    expect(root.querySelector('.analogy-view-switch')).toBeNull()
    expect([...root.querySelectorAll('.compare-actions button')].find((b) => b.textContent.includes('设为新基准'))).toBeUndefined()

    const select = root.querySelector('select')
    select.value = '2'
    select.dispatchEvent(new Event('change'))
    await nextTick()

    expect(root.querySelector('.star-center-title').textContent).toContain('张某诉李某建设工程劳务报酬纠纷案')
    expect(root.querySelector('.compare-title').textContent).toContain('余某诉徐某劳务合同纠纷案')
  })

  it('cleans fragmented keyword reasons in star cards and detail panel', async () => {
    const noisyGraph = {
      nodes: sampleGraph.nodes,
      edges: [
        {
          source: 1,
          target: 2,
          score: 0.42,
          sharedTags: [],
          sharedStatutes: [],
          keywords: ['务合同纠纷案', '务报', '支付'],
          reasons: ['共涉「务合同纠纷案、务报、支付」']
        }
      ]
    }
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: { template: '<div />' } },
        { path: '/learning/cases/:id', component: { template: '<div />' } },
        { path: '/learn/material/:id', component: { template: '<div />' } }
      ]
    })
    await router.push('/')
    await router.isReady()

    root = document.createElement('div')
    document.body.appendChild(root)
    app = createApp(SimilarCaseGraph, {
      graph: noisyGraph,
      initialFocusId: 1,
      teacher: false,
      casePath: (id) => `/learning/cases/${id}`,
      practiceRoute: (m) => ({ path: `/learn/material/${m.id}` })
    })
    Object.entries(stubs).forEach(([k, v]) => app.component(k, v))
    app.use(router)
    app.mount(root)
    await nextTick()

    const reasonText = root.querySelector('.reason-chips')?.textContent || ''
    expect(reasonText).toContain('共涉「合同纠纷、支付」')
    expect(reasonText).not.toContain('务合同纠纷案')
    expect(reasonText).not.toContain('务报')
    expect(root.querySelector('.sat-reason')?.textContent).toBe('共涉「合同纠纷、支付」')
  })
})
