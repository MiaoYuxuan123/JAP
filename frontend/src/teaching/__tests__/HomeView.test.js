import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { setImmediate } from 'node:timers'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import HomeView from '../HomeView.vue'

const stubs = {
  ElDialog: defineComponent({
    props: ['modelValue', 'title'],
    setup(props, { slots }) {
      return () => (props.modelValue ? h('section', { class: 'dialog-stub' }, slots.default?.()) : null)
    }
  }),
  ElDrawer: defineComponent({
    props: ['modelValue', 'title'],
    setup(props, { slots }) {
      return () => (props.modelValue ? h('aside', { class: 'drawer-stub' }, slots.default?.()) : null)
    }
  }),
  ElInput: defineComponent({
    props: ['modelValue', 'placeholder'],
    emits: ['update:modelValue'],
    setup(props, { emit }) {
      return () =>
        h('input', {
          value: props.modelValue,
          placeholder: props.placeholder,
          onInput: (e) => emit('update:modelValue', e.target.value)
        })
    }
  }),
  ElButton: defineComponent({
    props: ['disabled', 'nativeType'],
    emits: ['click'],
    setup(props, { slots, emit }) {
      return () =>
        h(
          'button',
          {
            type: props.nativeType || 'button',
            disabled: props.disabled,
            onClick: (e) => emit('click', e)
          },
          slots.default?.()
        )
    }
  })
}

const flush = async () => {
  await new Promise(setImmediate)
  await nextTick()
  await new Promise(setImmediate)
  await nextTick()
}

describe('HomeView KPI strip and unified teacher/student notice cards', () => {
  let app, root, router, auth
  let dashboardPayload, messagesPayload

  beforeEach(() => {
    localStorage.clear()
    sessionStorage.clear()
    vi.clearAllMocks()

    const pinia = createPinia()
    setActivePinia(pinia)
    auth = useAuthStore()

    dashboardPayload = {
      classes: [{ id: 1, name: '2024法学一班' }],
      totalStudents: 28,
      completionRate: 75,
      avgScore: 88,
      learnedCases: 4,
      tasks: [
        {
          id: 11,
          title: '第一周劳务合同实训',
          className: '2024法学一班',
          mode: 'FULL_GRAPH',
          deadline: '2026-12-30T23:59:00+08:00',
          status: '进行中',
          cases: [{ id: 101, title: '余某诉徐某劳务合同纠纷案', status: '未开始' }]
        }
      ],
      recent: [],
      pendingComments: [],
      topErrors: []
    }
    messagesPayload = { list: [] }

    client.defaults.adapter = async (config) => {
      const url = String(config.url || '')
      if (url === '/tasks/home-summary') {
        return { config, status: 200, headers: {}, data: { code: 200, data: { items: [
          { taskId: 11, taskName: '争点标注', status: '标注中' }
        ] } } }
      }
      if (url.includes('/messages')) {
        return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: messagesPayload } }
      }
      return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: dashboardPayload } }
    }

    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/tasks/:id/data', component: {template:'<div />'} },
        { path: '/tasks', component: {template:'<div />'} },
        { path: '/learning', component: HomeView },
        { path: '/teaching', component: HomeView },
        { path: '/learning/submissions/:id', component: { template: '<div />' } },
        { path: '/learning/tasks', component: { template: '<div />' } },
        { path: '/learning/cases', component: { template: '<div />' } },
        { path: '/teaching/tasks', component: { template: '<div />' } },
        { path: '/teaching/classes', component: { template: '<div />' } }
      ]
    })
  })

  afterEach(() => {
    if (app) app.unmount()
    if (root) root.remove()
  })

  async function mountPage(path) {
    await router.push(path)
    await router.isReady()
    root = document.createElement('div')
    document.body.appendChild(root)
    app = createApp(HomeView)
    app.directive('loading', {})
    app.use(router)
    for (const [name, comp] of Object.entries(stubs)) {
      app.component(name, comp)
    }
    app.mount(root)
    await flush()
  }

  it('keeps student todo KPI neutral on initial load and highlights unread KPI only when filter is toggled', async () => {
    auth.user = { id: 3, username: 'student1', realName: '林知夏', role: 'user', canCreateTask: false }
    messagesPayload = {
      list: [
        {
          id: 1,
          type: 'TEACHING_TASK',
          title: '新任务：第一周劳务合同实训',
          content: '案例：《余某诉徐某劳务合同纠纷案》。请逐案完成。',
          taskId: 11,
          isRead: false,
          createdAt: '2026-12-22T10:00:00+08:00'
        }
      ]
    }

    await mountPage('/learning')

    const todoKpi = root.querySelector('.student-kpi.kpi-todo')
    const unreadKpi = root.querySelector('.student-kpi.kpi-unread')
    expect(root.querySelector('.research-board a[href="/tasks/11/data"]').textContent).toBe('查看任务')
    expect(root.querySelector('.recent-board a[href="/learning/tasks"]').textContent).toContain('教学任务')
    const researchRow = root.querySelector('.research-board .home-feed-row')
    expect(researchRow.querySelector('.home-feed-title').textContent).toBe('争点标注')
    const teachingRow = root.querySelector('.recent-board .home-feed-row')
    for (const row of [researchRow, teachingRow]) {
      expect(row.querySelector('.home-feed-title')).not.toBeNull()
      expect(row.querySelector('.home-feed-category')).not.toBeNull()
      expect(row.querySelector('.home-feed-action')).not.toBeNull()
    }
    expect(todoKpi).not.toBeNull()
    expect(todoKpi.classList.contains('is-active')).toBe(false)
    expect(unreadKpi.classList.contains('is-active')).toBe(false)

    unreadKpi.click()
    await nextTick()
    expect(todoKpi.classList.contains('is-active')).toBe(false)
    expect(unreadKpi.classList.contains('is-active')).toBe(true)
  })

  it('shows only the eight latest grades in the teaching panel and restores todos on return', async () => {
    auth.user = { id: 3, username: 'student1', role: 'user', canCreateTask: false }
    dashboardPayload.recent = Array.from({ length: 9 }, (_, index) => ({
      id: 100 + index, title: `案例 ${index + 1}`, version: 1, totalScore: 88,
      submittedAt: '2026-12-22T10:00:00+08:00'
    }))
    messagesPayload = {
      list: [{ id: 1, type: 'TEACHING_TASK', taskId: 11, title: '新任务：练习', isRead: false }]
    }
    await mountPage('/learning')
    const board = root.querySelector('.recent-board')
    const toggle = board.querySelector('button.home-board-action')
    expect(board.querySelector('.home-feed-notice')).not.toBeNull()

    toggle.click()
    await nextTick()
    expect(board.querySelector('h2').textContent).toBe('最近 8 次提交')
    expect(board.querySelectorAll('.panel-scroll .home-feed-row')).toHaveLength(8)
    expect(board.querySelector('.home-feed-notice')).toBeNull()
    expect(board.querySelector('.home-feed-detail').textContent).toContain('88 分')
    expect(board.querySelector('.home-feed-action').getAttribute('href')).toBe('/learning/submissions/100?from=home')

    toggle.click()
    await nextTick()
    expect(board.querySelector('h2').textContent).toBe('教学待办')
    expect(board.querySelector('.home-feed-notice')).not.toBeNull()
  })

  it('renders teacher notices with unified student-notice cards, badges, cleaned titles, and context metadata', async () => {
    auth.user = { id: 2, username: 'teacher1', realName: '陈老师', role: 'user', canCreateTask: true }
    messagesPayload = {
      list: [
        {
          id: 21,
          type: 'SUBMISSION',
          title: '待裁定',
          content: '文书【余某诉徐某劳务合同纠纷案】已全员提交，状态变更为待裁定',
          taskId: 88,
          dataId: 9,
          isRead: false,
          createdAt: '2026-12-22T11:00:00+08:00'
        },
        {
          id: 22,
          type: 'ARBITRATION',
          title: '不予采纳',
          content: '您的标注【劳务纠纷】未被采纳，原因：关系缺失',
          taskId: 89,
          isRead: true,
          createdAt: '2026-12-22T10:30:00+08:00'
        },
        {
          id: 23,
          type: 'TEACHING_TASK',
          title: '新任务：第一周劳务合同实训',
          content: '案例：《余某诉徐某劳务合同纠纷案》。请逐案完成。',
          taskId: 11,
          isRead: true,
          createdAt: '2026-12-22T09:00:00+08:00'
        }
      ]
    }

    dashboardPayload.pendingComments = [{ id: 100, title: '待点评案例', version: 1, totalScore: 88 }]
    await mountPage('/teaching?panel=recent')
    const teachingBoard = root.querySelector('.recent-board')
    expect(teachingBoard.querySelector('h2').textContent).toBe('教学待办')
    expect(teachingBoard.textContent).not.toContain('最近提交')
    expect(teachingBoard.querySelector('a[href="/learning/submissions/100?from=comments&focus=write"]').textContent).toBe('写评语')

    const notices = [...root.querySelectorAll('.home-feed-notice')]
    expect(notices).toHaveLength(3)
    expect(root.querySelectorAll('.research-board > .panel-scroll > .home-feed-notice')).toHaveLength(2)
    expect(root.querySelectorAll('.recent-board > .panel-scroll > .home-feed-notice')).toHaveLength(1)
    expect(root.querySelector('.message-board')).toBeNull()

    // Unread SUBMISSION notice comes first
    expect(notices[0].querySelector('.home-feed-category').textContent).toBe('科研提交')
    expect(notices[0].querySelector('.home-feed-title').textContent).toBe('余某诉徐某劳务合同纠纷案')
    expect(notices[0].querySelector('.home-feed-detail').textContent).toBe('已全员提交，状态变更为待裁定')
    expect(notices[0].querySelector('time').textContent).toBe('2026-12-22 11:00')
    expect(notices[0].querySelector('.home-feed-date').nextElementSibling.classList.contains('home-feed-action')).toBe(true)
    expect(notices[0].querySelector('.home-feed-heading').firstElementChild.classList.contains('home-feed-category')).toBe(true)
    expect(notices[0].classList.contains('is-completion')).toBe(false)
    expect(notices[0].querySelector('.home-feed-action').textContent).toContain('查看进度')

    // Rejected ARBITRATION notice has its own category
    expect(notices[1].querySelector('.home-feed-category').textContent).toBe('裁定退回')

    // TEACHING_TASK strips redundant prefix and shows class/mode context + deadline status
    expect(notices[2].querySelector('.home-feed-category').textContent).toBe('新任务')
    expect(notices[2].querySelector('.home-feed-title').textContent).toBe('余某诉徐某劳务合同纠纷案')
    expect(notices[2].querySelector('.home-feed-context').textContent).toBe('2024法学一班 · 综合解构')
    expect(notices[2].querySelector('.home-feed-status').textContent).not.toMatch(/\d{4}-\d{2}-\d{2}/)
    expect(notices[2].querySelector('time').textContent).toBe('2026-12-22 09:00')
  })

  it.each([
    ['SUBMISSION', '请进行裁定', '待裁定', true, '去裁定', '/review/88?docId=9'],
    ['SUBMISSION', '请进行裁定', '待裁定', false, '查看进度', '/tasks/88/data'],
    ['ARBITRATION', '文本切割已统一', '待裁定', false, '查看进度', '/tasks/88/data'],
    ['ARBITRATION', '文本切割已统一', '待裁定', true, '去裁定', '/review/88?docId=9'],
    ['ARBITRATION', '文本切割已统一', '标注中', true, '去标注', '/annotate/88/9']
  ])('routes %s notices for %s (%s, assigned %s)', async (type, title, status, assigned, action, expectedPath) => {
    auth.user = { id: 2, username: 'teacher1', role: 'user', canCreateTask: true }
    messagesPayload = {
      list: [{ id: 21, type, title, taskId: 88, taskDocumentId: 9, isRead: true }]
    }
    const defaultAdapter = client.defaults.adapter
    client.defaults.adapter = async config => {
      const payloads = {
        '/tasks/88': { reviewers: assigned ? [{ id: 2 }] : [], annotators: assigned ? [{ id: 2 }] : [], documents: [{ id: 9, status }] },
        '/reviews/88': { documents: [{ document: { id: 9 } }] }
      }
      const payload = payloads[config.url]
      return payload ? { config, status: 200, headers: {}, data: { code: 200, data: payload } } : defaultAdapter(config)
    }
    router.addRoute({ path: '/review/:id', component: { template: '<div />' } })
    router.addRoute({ path: '/annotate/:id/:docId', component: { template: '<div />' } })
    await mountPage('/teaching')

    const notice = root.querySelector('.home-feed-notice')
    expect(notice.classList.contains('is-completion')).toBe(action !== '查看进度')
    expect(notice.querySelector('.home-feed-category').textContent).toBe(status)
    expect(notice.querySelector('.home-feed-date').textContent).toBe('暂无时间')
    const button = notice.querySelector('.home-feed-action')
    expect(button.textContent).toBe(action)
    button.click()
    await flush()
    expect(router.currentRoute.value.fullPath).toBe(expectedPath)
  })

})
