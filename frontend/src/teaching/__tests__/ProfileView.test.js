import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { setImmediate } from 'node:timers'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import ProfileView from '../ProfileView.vue'

const stubs = {
  ElDialog: defineComponent({
    props: ['modelValue', 'title'],
    emits: ['update:modelValue', 'closed'],
    setup(props, { slots }) {
      return () =>
        props.modelValue
          ? h('section', { class: 'dialog-stub', 'data-title': props.title }, slots.default?.())
          : null
    }
  }),
  ElSkeleton: defineComponent({
    setup() {
      return () => h('div', { class: 'skeleton-stub' }, 'loading')
    }
  }),
  ElForm: defineComponent({
    emits: ['submit'],
    setup(_, { slots, emit }) {
      return () =>
        h(
          'form',
          {
            onSubmit: (e) => {
              e.preventDefault()
              emit('submit', e)
            }
          },
          slots.default?.()
        )
    }
  }),
  ElFormItem: defineComponent({
    props: ['label'],
    setup(props, { slots }) {
      return () => h('label', { class: 'form-item-stub' }, [h('span', props.label), slots.default?.()])
    }
  }),
  ElInput: defineComponent({
    props: ['modelValue', 'placeholder', 'type'],
    emits: ['update:modelValue'],
    setup(props, { emit }) {
      return () =>
        h('input', {
          type: props.type || 'text',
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

describe('ProfileView (Clean Hero + Concentric Literacy Rings + Bento Personal Center)', () => {
  let app, root, router, auth
  let classesPayload, dashboardPayload, eventsPayload, mistakesPayload

  beforeEach(() => {
    localStorage.clear()
    sessionStorage.clear()
    vi.clearAllMocks()

    const pinia = createPinia()
    setActivePinia(pinia)
    auth = useAuthStore()
    auth.user = { id: 3, username: 'student1', realName: '林知夏', email: '', role: 'user', canCreateTask: false }

    classesPayload = [{ id: 10, name: '2024法学一班', studentCount: 42 }]
    dashboardPayload = {
      capabilityProfile: {
        completedCases: 0,
        totalCases: 8,
        attemptCount: 0,
        elementCapability: 0,
        relationCapability: 0,
        structureCapability: 0,
        evaluationCapability: 0,
        mistakes: []
      },
      myAttempts: []
    }
    eventsPayload = { events: [], nextCursor: null, hasMore: false, totalCount: 0 }
    mistakesPayload = []

    client.defaults.adapter = async (config) => {
      const url = String(config.url || '')
      if (url.includes('/teaching/classes')) {
        return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: classesPayload } }
      }
      if (url.includes('/training/literacy/events')) {
        return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: eventsPayload } }
      }
      if (url.includes('/teaching/mistakes')) {
        return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: mistakesPayload } }
      }
      return { config, status: 200, statusText: 'OK', headers: {}, data: { code: 200, data: dashboardPayload } }
    }

    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/account', component: ProfileView },
        { path: '/learning/mistakes', component: { template: '<div />' } },
        { path: '/learning/tasks', component: { template: '<div />' } },
        { path: '/learning/cases', component: { template: '<div />' } },
        { path: '/teaching/classes', component: { template: '<div />' } }
      ]
    })
  })

  afterEach(() => {
    if (app) app.unmount()
    if (root) root.remove()
  })

  async function mountPage(path = '/account') {
    await router.push(path)
    await router.isReady()
    root = document.createElement('div')
    document.body.appendChild(root)
    app = createApp(ProfileView)
    app.use(router)
    for (const [name, comp] of Object.entries(stubs)) {
      app.component(name, comp)
    }
    app.mount(root)
    await flush()
  }

  it('omits duplicate top-right hero buttons and renders 3-source concentric rings + weakest CTA', async () => {
    eventsPayload = {
      events: [
        {
          eventId: 'TEACHING:101',
          source: 'TEACHING',
          submissionId: 101,
          assignmentId: 11,
          assignmentCaseId: 111,
          materialId: 501,
          caseTitle: '劳动合同解除纠纷案',
          trainingMode: 'FULL_GRAPH',
          submittedAt: '2026-12-10T10:00:00+08:00',
          totalScore: 84,
          elementScore: 90,
          relationScore: 68,
          structureScore: 86,
          dimensions: ['element', 'relation', 'structure']
        },
        {
          eventId: 'PRACTICE:201',
          source: 'PRACTICE',
          attemptId: 201,
          materialId: 502,
          caseTitle: '房屋租赁违约金纠纷案',
          trainingMode: 'LABEL',
          submittedAt: '2026-12-11T10:00:00+08:00',
          totalScore: 94,
          elementScore: 94,
          relationScore: 0,
          structureScore: 0,
          dimensions: ['element']
        }
      ],
      hasMore: false,
      totalCount: 2
    }
    mistakesPayload = [
      { id: 1, mastered: false },
      { id: 2, mastered: true }
    ]

    await mountPage('/account')

    // Only the avatar edit button exists in hero header, and the secondary hero-meta line is removed
    const heroButtons = root.querySelectorAll('.profile-hero button')
    expect(heroButtons).toHaveLength(1)
    expect(heroButtons[0].classList.contains('avatar-edit-btn')).toBe(true)
    expect(root.querySelector('.hero-meta')).toBeNull()

    expect(root.textContent).toContain('林知夏')
    expect(root.textContent).toContain('法理素养概览')
    expect(root.querySelectorAll('.ring-arc')).toHaveLength(3)
    expect(root.textContent).toContain('要素定性')
    expect(root.textContent).toContain('92%')
    expect(root.textContent).toContain('论证连线')
    expect(root.textContent).toContain('68%')
    expect(root.textContent).toContain('命题切分')
    expect(root.textContent).toContain('86%')
    expect(root.querySelector('.eval-card')).toBeNull()
    expect(root.querySelector('.weak-cta-btn')).toBeNull()
    expect(root.textContent).toContain('2024法学一班')
    expect(root.textContent).toContain('去绑定')

    // Clicking a ring or dimension row stays on /account (pure visualization)
    root.querySelector('.ring-group').dispatchEvent(new MouseEvent('click', { bubbles: true }))
    root.querySelector('.dim-row').click()
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/account')

    // Clicking the bottom mistake KPI navigates to /learning/mistakes
    root.querySelector('.kpi-cell-btn').click()
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/learning/mistakes')
  })

  it('renders zero-activity guidance overlay when student has no submissions', async () => {
    await mountPage('/account')

    expect(root.querySelector('.radar-empty-overlay')).not.toBeNull()
    expect(root.textContent).toContain('完成首篇实训，点亮法理素养环')
    expect(root.querySelectorAll('.ring-arc')).toHaveLength(0)
  })

  it('hides student literacy card and shows class management shortcut for teachers', async () => {
    auth.user = { id: 2, username: 'teacher1', realName: '陈老师', email: 'chen@nju.edu.cn', role: 'user', canCreateTask: true }
    await mountPage('/account')

    expect(root.querySelector('.radar-card')).toBeNull()
    expect(root.textContent).toContain('授课教师')
    expect(root.textContent).toContain('管理班级')
    expect(root.textContent).toContain('更换')
  })

  it('validates password confirmation via the account security password button', async () => {
    const updateSpy = vi.spyOn(auth, 'updateProfile').mockResolvedValue()
    await mountPage('/account')

    const pwdBtn = root.querySelector('[data-testid="edit-password-btn"]')
    expect(pwdBtn).not.toBeNull()
    pwdBtn.click()
    await nextTick()

    const dialog = root.querySelector('[data-title="修改登录密码"]')
    expect(dialog).not.toBeNull()
    const inputs = dialog.querySelectorAll('input')
    inputs[0].value = 'abc12345'
    inputs[0].dispatchEvent(new Event('input'))
    inputs[1].value = 'different'
    inputs[1].dispatchEvent(new Event('input'))
    await nextTick()

    dialog.querySelector('form').dispatchEvent(new Event('submit', { cancelable: true }))
    await nextTick()

    expect(dialog.textContent).toContain('两次输入的新密码不一致')
    expect(updateSpy).not.toHaveBeenCalled()
  })

  it('opens avatar dialog from avatar edit button and saves selected preset avatar', async () => {
    const updateSpy = vi.spyOn(auth, 'updateProfile').mockResolvedValue()
    await mountPage('/account')

    const editBtn = root.querySelector('.avatar-edit-btn')
    expect(editBtn).not.toBeNull()
    editBtn.click()
    await nextTick()

    const dialog = root.querySelector('[data-title="更换头像"]')
    expect(dialog).not.toBeNull()
    const presets = dialog.querySelectorAll('.avatar-preset-item')
    expect(presets).toHaveLength(6)
    presets[2].click()
    await nextTick()

    const saveBtn = [...dialog.querySelectorAll('button')].find((b) => b.textContent.includes('保存头像'))
    expect(saveBtn).toBeTruthy()
    saveBtn.click()
    await flush()

    expect(updateSpy).toHaveBeenCalledWith({ avatar: 'preset:2' })
  })
})
