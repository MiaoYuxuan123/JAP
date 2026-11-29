import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import ProfileDialog from '../ProfileDialog.vue'
import { ElMessage } from 'element-plus'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), success: vi.fn(), warning: vi.fn() } }))

let app
let root
let visible
let auth
let router
let requests
let emailStatus
let holdPut
let finishPut
let holdGet
let failGet
let finishGet
const user = { id: 3, username: 'annotator1', realName: 'Test User', role: 'user', canCreateTask: false }
let expiresAt
const token = (version) => `header.${btoa(JSON.stringify({ exp: expiresAt, version }))}.signature`

const wrapper = (tag = 'div') => defineComponent({ setup(_, { slots }) { return () => h(tag, [slots.default?.(), slots.footer?.()]) } })
const stubs = {
  ElDialog: defineComponent({ props: ['modelValue'], setup(props, { slots }) {
    // Element Plus retains its body by default: closing must still clear secrets.
    return () => h('section', { style: { display: props.modelValue ? '' : 'none' } }, [slots.default?.(), slots.footer?.()])
  } }),
  ElForm: wrapper('form'),
  ElFormItem: defineComponent({ props: ['label'], setup(props, { slots }) { return () => h('label', [props.label, slots.default?.()]) } }),
  ElInput: defineComponent({ props: ['modelValue', 'type', 'disabled'], emits: ['update:modelValue'], setup(props, { emit, attrs }) {
    return () => h('input', { ...attrs, value: props.modelValue, type: props.type || 'text', disabled: props.disabled,
      onInput: (event) => emit('update:modelValue', event.target.value) })
  } }),
  ElButton: defineComponent({ props: ['loading', 'disabled'], setup(props, { slots, attrs }) {
    return () => h('button', { ...attrs, type: 'button', disabled: props.disabled || props.loading }, slots.default?.())
  } }),
  ElDivider: wrapper(), ElTag: wrapper(),
  ElAlert: defineComponent({ props: ['title'], setup(props) { return () => h('div', props.title) } })
}

beforeEach(() => {
  localStorage.clear()
  sessionStorage.clear()
  expiresAt = Math.floor(Date.now() / 1000) + 3600
  vi.clearAllMocks()
  requests = []
  emailStatus = { email: 'verified@example.com', pendingEmail: 'pending@example.com', pendingExpiresAt: '2026-10-12T12:30:00', available: true }
  holdPut = false
  holdGet = false
  failGet = false
  client.defaults.adapter = async (config) => {
    requests.push(config)
    let data = emailStatus
    if (config.method === 'get' && holdGet) {
      holdGet = false
      await new Promise((resolve) => { finishGet = resolve })
    } else if (config.method === 'get' && failGet) throw new Error('状态加载失败')
    if (config.method === 'put' && holdPut) await new Promise((resolve) => { finishPut = resolve })
    if (config.method === 'put') data = { token: token(1), user: { ...user, realName: JSON.parse(config.data).realName } }
    return { data: { code: 200, data }, status: 200, statusText: 'OK', headers: {}, config }
  }
})

afterEach(() => { app?.unmount(); app = null; root?.remove() })
const flush = async () => { await new Promise((resolve) => setTimeout(resolve, 0)); await nextTick() }

async function mountDialog(rememberMe = false) {
  const pinia = createPinia()
  auth = useAuthStore(pinia)
  auth.refreshSession({ token: token(0), user }, rememberMe)
  router = createRouter({ history: createMemoryHistory(), routes: [
    { path: '/tasks', component: { render: () => null } }, { path: '/login', component: { render: () => null } }
  ] })
  router.beforeEach(() => auth.isLoggedIn || '/login')
  await router.push('/tasks')
  visible = ref(true)
  app = createApp({ setup: () => () => h(ProfileDialog, { modelValue: visible.value, 'onUpdate:modelValue': (value) => { visible.value = value } }) })
  app.use(pinia).use(router)
  Object.entries(stubs).forEach(([name, component]) => app.component(name, component))
  root = document.createElement('div')
  document.body.append(root)
  app.mount(root)
  await flush()
}

function field(label) {
  const field = [...root.querySelectorAll('label')].find((item) => item.textContent.startsWith(label))?.querySelector('input')
  expect(field, `input for ${label}`).toBeTruthy()
  return field
}
function input(label, value) {
  const element = field(label)
  element.value = value
  element.dispatchEvent(new Event('input', { bubbles: true }))
  return element
}
function button(text) { return [...root.querySelectorAll('button')].find((item) => item.textContent.includes(text)) }

describe('shared personal center interactions', () => {
  it('labels the pending email deadline with its UTC timezone', async () => {
    await mountDialog()
    expect(root.querySelector('.email-binding-panel').textContent).toContain('2026-10-12 12:30:00 UTC')
  })
  it.each([true, false])('renews the session in the selected storage without login navigation (rememberMe=%s)', async (rememberMe) => {
    await mountDialog(rememberMe)
    input('姓名', 'Updated Name')
    input('新密码', '123456') // Existing personal password policy is preserved.
    button('保存').click()
    await flush()
    expect(auth.isLoggedIn).toBe(true)
    expect(auth.user.realName).toBe('Updated Name')
    expect((rememberMe ? localStorage : sessionStorage).getItem('jap_token')).toBe(token(1))
    expect((rememberMe ? sessionStorage : localStorage).getItem('jap_token')).toBeNull()
    expect(router.currentRoute.value.path).toBe('/tasks')
    expect(requests.filter((request) => request.method === 'post')).toHaveLength(0)
    expect(JSON.parse(requests.find((request) => request.method === 'put').data)).toEqual({ realName: 'Updated Name', password: '123456' })
  })

  it('shows verified and pending email separately, and disables delivery when unavailable', async () => {
    emailStatus.available = false
    await mountDialog()
    expect(root.textContent).toContain('已验证邮箱')
    expect(root.textContent).toContain('verified@example.com')
    expect(root.textContent).toContain('待验证邮箱')
    expect(root.textContent).toContain('pending@example.com')
    expect(root.textContent).toContain('暂不可用')
    expect(button('发送验证邮件').disabled).toBe(true)
  })

  it('sends email binding independently of the profile form and guards duplicate sending', async () => {
    await mountDialog()
    input('姓名', 'Unsaved Name')
    input('新密码', 'unsaved-password')
    input('绑定邮箱', 'new@example.com')
    input('当前密码（用于验证邮箱）', 'current-password')
    button('发送验证邮件').click()
    button('发送验证邮件').click()
    await flush()
    expect(requests.filter((request) => request.method === 'put')).toHaveLength(0)
    expect(requests.filter((request) => request.method === 'post')).toHaveLength(1)
    expect(root.textContent).toContain('60')
    expect(field('当前密码（用于验证邮箱）').type).toBe('password')
    expect(field('当前密码（用于验证邮箱）').value).toBe('')
    expect(auth.user.realName).toBe('Test User')
  })

  it('guards duplicate profile saves while the first request is pending', async () => {
    await mountDialog()
    holdPut = true
    button('保存').click()
    button('保存').click()
    await flush()
    expect(requests.filter((request) => request.method === 'put')).toHaveLength(1)
    finishPut()
    await flush()
    expect(visible.value).toBe(false)
  })

  it('discards both passwords on close and reloads email status on reopen with a retained dialog body', async () => {
    await mountDialog()
    input('新密码', 'new-secret')
    input('当前密码（用于验证邮箱）', 'current-secret')
    await flush()
    visible.value = false
    await flush()
    expect([...root.querySelectorAll('input')].some((field) => field.value.includes('secret'))).toBe(false)
    emailStatus = { email: 'new@example.com', pendingEmail: null, pendingExpiresAt: null, available: true }
    visible.value = true
    await flush()
    expect(root.textContent).toContain('new@example.com')
    expect(root.textContent).not.toContain('pending@example.com')
    expect(field('当前密码（用于验证邮箱）').value).toBe('')
    expect(field('新密码').value).toBe('')
    expect(requests.filter((request) => request.method === 'get')).toHaveLength(2)
  })

  it('retains the resend cooldown across closing and reopening', async () => {
    await mountDialog()
    input('绑定邮箱', 'new@example.com')
    input('当前密码（用于验证邮箱）', 'current-secret')
    button('发送验证邮件').click()
    await flush()
    visible.value = false
    await flush()
    visible.value = true
    await flush()
    expect(button('秒后可重发').disabled).toBe(true)
    expect(field('当前密码（用于验证邮箱）').value).toBe('')
  })

  it.each([
    ['logout', false], ['switch', false], ['logout', true], ['switch', true]
  ])('does not restore a delayed profile response after %s (unmounted=%s)', async (transition, unmounted) => {
    await mountDialog(true)
    input('姓名', 'A edited name')
    holdPut = true
    button('保存').click()
    await flush()
    visible.value = false
    await flush()
    if (unmounted) { app.unmount(); app = null }
    await auth.logout()
    const otherUser = { ...user, id: 8, username: 'account-b', realName: 'Account B' }
    if (transition === 'switch') auth.refreshSession({ token: token(2), user: otherUser }, false)
    await flush()
    finishPut()
    await flush()
    if (transition === 'logout') {
      expect(auth.isLoggedIn).toBe(false)
      expect(auth.user).toBeNull()
      expect(sessionStorage.getItem('jap_token')).toBeNull()
    } else {
      expect(auth.user.id).toBe(8)
      expect(auth.token).toBe(token(2))
      expect(sessionStorage.getItem('jap_token')).toBe(token(2))
    }
    expect(localStorage.getItem('jap_token')).toBeNull()
    expect(ElMessage.success).not.toHaveBeenCalled()
  })

  it('renews the same authenticated session after unmount without component UI effects', async () => {
    await mountDialog()
    input('新密码', '123456')
    holdPut = true
    button('保存').click()
    await flush()
    app.unmount()
    app = null
    finishPut()
    await flush()
    expect(auth.token).toBe(token(1))
    expect(auth.isLoggedIn).toBe(true)
    expect(sessionStorage.getItem('jap_token')).toBe(token(1))
    expect(ElMessage.success).not.toHaveBeenCalled()
    expect(visible.value).toBe(true)
  })

  it('removes account A private email state while B loads and when B loading fails', async () => {
    await mountDialog()
    input('绑定邮箱', 'draft-a@example.com')
    input('当前密码（用于验证邮箱）', 'a-secret')
    await flush()
    visible.value = false
    await flush()
    await auth.logout()
    failGet = true
    auth.refreshSession({ token: token(2), user: { ...user, id: 8, realName: 'Account B' } }, false)
    visible.value = true
    await nextTick()
    expect(root.textContent).not.toContain('verified@example.com')
    expect(root.textContent).not.toContain('pending@example.com')
    expect(field('绑定邮箱').value).toBe('')
    await flush()
    expect(root.textContent).toContain('状态加载失败')
    expect(root.textContent).not.toContain('verified@example.com')
    expect(field('绑定邮箱').value).toBe('')
    expect(field('当前密码（用于验证邮箱）').value).toBe('')
  })

  it('rejects an earlier A status response after B opens with a failing status request', async () => {
    await mountDialog()
    visible.value = false
    await flush()
    holdGet = true
    visible.value = true
    await flush()
    visible.value = false
    await flush()
    await auth.logout()
    failGet = true
    auth.refreshSession({ token: token(2), user: { ...user, id: 8, realName: 'Account B' } }, false)
    visible.value = true
    await flush()
    finishGet()
    await flush()
    expect(root.textContent).not.toContain('verified@example.com')
    expect(root.textContent).not.toContain('pending@example.com')
    expect(root.textContent).toContain('状态加载失败')
    expect(field('绑定邮箱').value).toBe('')
  })
})
