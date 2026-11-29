import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { setImmediate } from 'node:timers'
import client from '../../api/client'
import { useAuthStore } from '../../stores/auth'
import router from '../../router'
import App from '../../App.vue'
import { ElMessage } from 'element-plus'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), success: vi.fn(), warning: vi.fn() } }))
vi.mock('../../layouts/CreatorLayout.vue', () => ({ default: { render: () => null } }))
vi.mock('../../layouts/ParticipantLayout.vue', () => ({ default: { render: () => null } }))
vi.mock('../../components/ProfileDialog.vue', () => ({ default: { render: () => null } }))

const token = 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA'
const replacementToken = 'BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBA'
const jwt = (version = 0) => `header.${btoa(JSON.stringify({ exp: 4102444800, version }))}.signature`
const user = { id: 3, username: 'test', role: 'user' }
const generic = '如果该邮箱已绑定账号，我们会发送密码重置邮件，请检查收件箱及垃圾邮件。'
let app, root, auth, requests, reply
const flush = async () => { await new Promise(setImmediate); await nextTick() }
const wrapper = (tag = 'div') => defineComponent({ setup(_, { slots }) { return () => h(tag, [slots.default?.(), slots.footer?.()]) } })
const stubs = {
  ElDialog: defineComponent({ props: ['modelValue'], setup(props, { slots }) { return () => props.modelValue ? h('section', [slots.default?.(), slots.footer?.()]) : null } }),
  ElForm: defineComponent({ setup(_, { slots, expose }) { expose({ validate: async () => true }); return () => h('form', slots.default?.()) } }),
  ElFormItem: defineComponent({ props: ['label'], setup(props, { slots }) { return () => h('label', [props.label, slots.default?.()]) } }),
  ElInput: defineComponent({ props: ['modelValue', 'type', 'size'], emits: ['update:modelValue'], setup(props, { emit, attrs }) { return () => h('input', { ...attrs, value: props.modelValue, type: props.type || 'text', onInput: e => emit('update:modelValue', e.target.value) }) } }),
  ElButton: defineComponent({ props: ['loading', 'disabled'], setup(props, { slots, attrs }) { return () => h('button', { ...attrs, type: 'button', disabled: props.disabled || props.loading }, slots.default?.()) } }),
  ElCheckbox: wrapper(),
  ElMenuItem: wrapper(), ElMenu: wrapper(), ElAside: wrapper(), ElTag: wrapper(),
  ElHeader: wrapper(), ElMain: wrapper(), ElContainer: wrapper(),
  ElAlert: defineComponent({ props: ['title'], setup(props) { return () => h('div', { role: 'alert' }, props.title) } })
}
beforeEach(() => {
  localStorage.clear(); sessionStorage.clear(); vi.clearAllMocks()
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] })
  requests = []
  reply = async config => ({ data: { code: 200, data: null }, status: 200, statusText: 'OK', headers: {}, config })
  client.defaults.adapter = async config => { requests.push(config); return reply(config) }
  const pinia = createPinia(); setActivePinia(pinia); auth = useAuthStore(pinia)
  app = createApp(App).use(pinia)
  Object.entries(stubs).forEach(([name, component]) => app.component(name, component))
})
afterEach(() => { if (root) app.unmount(); root?.remove(); root = null; vi.useRealTimers() })
async function mount(path, loggedIn = false) {
  if (loggedIn) auth.refreshSession({ token: jwt(), user }, true)
  await router.push(path)
  app.use(router)
  root = document.createElement('div'); document.body.append(root); app.mount(root); await flush()
}
const button = text => [...root.querySelectorAll('button')].find(el => el.textContent.includes(text))
function input(label, value) {
  const el = [...root.querySelectorAll('label')].find(el => el.textContent.startsWith(label))?.querySelector('input')
  expect(el, `field ${label}`).toBeTruthy(); el.value = value; el.dispatchEvent(new Event('input', { bubbles: true }))
}

describe('public recovery pages and login entry', () => {
  it.each(['/verify-email', '/reset-password'])('uses replacement fragment after expired link on %s without remounting', async path => {
    await mount(`${path}#token=${token}`)
    reply = async config => { throw { config, response: { status: 410, data: { message: '旧链接已失效' } } } }
    if (path === '/reset-password') { input('新密码', 'password'); input('确认密码', 'password') }
    button(path === '/verify-email' ? '验证邮箱' : '重置密码').click(); await flush()
    expect(root.textContent).toContain('旧链接已失效')
    await router.push(`${path}#token=${replacementToken}`); await flush()
    expect(root.textContent).not.toContain('旧链接已失效')
    expect(requests).toHaveLength(1)
    reply = async config => ({ config, data: { code: 200 } })
    if (path === '/reset-password') { input('新密码', 'new-pass'); input('确认密码', 'new-pass') }
    button(path === '/verify-email' ? '验证邮箱' : '重置密码').click(); await flush()
    expect(JSON.parse(requests[1].data).token).toBe(replacementToken)
    expect(root.textContent).toContain(path === '/verify-email' ? '邮箱验证成功' : '密码重置成功')
    expect(window.location.hash).toBe('')
  })
  it.each(['/verify-email', '/reset-password'])('opens a fresh form after successful link on %s', async path => {
    await mount(`${path}#token=${token}`)
    if (path === '/reset-password') { input('新密码', 'password'); input('确认密码', 'password') }
    button(path === '/verify-email' ? '验证邮箱' : '重置密码').click(); await flush()
    expect(root.textContent).toContain(path === '/verify-email' ? '邮箱验证成功' : '密码重置成功')
    await router.push(`${path}#token=${replacementToken}`); await flush()
    expect(root.textContent).not.toContain(path === '/verify-email' ? '邮箱验证成功' : '密码重置成功')
    expect(button(path === '/verify-email' ? '验证邮箱' : '重置密码').disabled).toBe(false)
    expect(requests).toHaveLength(1)
  })
  it.each([
    ['/verify-email', true], ['/reset-password', true],
    ['/verify-email', false], ['/reset-password', false]
  ])('ignores superseded %s response UI (success=%s) while retaining the replacement fragment', async (path, succeeds) => {
    await mount(`${path}#token=${token}`, true)
    let finish, started
    const reached = new Promise(resolve => { started = resolve })
    reply = async config => {
      started(); await new Promise(resolve => { finish = resolve })
      if (!succeeds) throw { config, response: { status: 400, data: { message: '旧请求错误' } } }
      return { config, data: { code: 200 } }
    }
    if (path === '/reset-password') { input('新密码', 'password'); input('确认密码', 'password') }
    button(path === '/verify-email' ? '验证邮箱' : '重置密码').click(); await reached
    await router.push(`${path}#token=${replacementToken}`); await flush()
    finish(); await flush()
    expect(window.location.hash).toBe(`#token=${replacementToken}`)
    expect(root.textContent).not.toContain('旧请求错误')
    expect(ElMessage.error).not.toHaveBeenCalled()
    expect(root.textContent).not.toContain(path === '/verify-email' ? '邮箱验证成功' : '密码重置成功')
    expect(button(path === '/verify-email' ? '验证邮箱' : '重置密码').disabled).toBe(false)
    expect(requests).toHaveLength(1)
    if (path === '/reset-password' && succeeds) expect(auth.isLoggedIn).toBe(false)
    else expect(auth.isLoggedIn).toBe(true)
  })
  it('treats an accepted mixed-case recovery route as private from third-party resources', async () => {
    await mount(`/ReSeT-PaSsWoRd#token=${token}`, true)
    expect(router.currentRoute.value.meta.public).toBe(true)
    expect(root.textContent).toContain('重置密码')
    expect(document.querySelector('link[data-platform-fonts]')).toBeNull()
    expect(document.querySelector('meta[name="referrer"]').content).toBe('no-referrer')
  })
  it.each(['/verify-email', '/reset-password'])('opens %s with an old JWT without consuming token or heartbeats', async path => {
    await mount(`${path}#token=${token}`, true)
    expect(router.currentRoute.value.path).toBe(path)
    expect(root.textContent).toContain(path === '/verify-email' ? '验证邮箱' : '重置密码')
    await vi.advanceTimersByTimeAsync(120000); await flush()
    expect(requests).toHaveLength(0)
    expect(document.querySelector('meta[name="referrer"]')?.content).toBe('no-referrer')
    expect([...document.querySelectorAll('link[href],script[src],img[src]')].filter(el => /^https?:/.test(el.getAttribute('href') || el.getAttribute('src')))).toHaveLength(0)
    expect(localStorage.getItem('jap_token')).toBe(jwt())
  })
  it('unknown and known email requests show the same generic response with a 60 second resend wait', async () => {
    await mount('/login')
    button('忘记密码').click(); await flush()
    input('已验证邮箱', 'unknown@example.com'); button('发送重置邮件').click(); await flush()
    expect(root.textContent).toContain(generic)
    expect(requests.filter(r => r.url === '/auth/password/forgot')).toHaveLength(1)
    expect(button('60').disabled).toBe(true)
    await vi.advanceTimersByTimeAsync(59000); await flush(); expect(button('1 秒').disabled).toBe(true)
    await vi.advanceTimersByTimeAsync(1000); await flush()
    input('已验证邮箱', 'known@example.com'); button('发送重置邮件').click(); await flush()
    expect(root.textContent).toContain(generic)
    expect(requests.filter(r => r.url === '/auth/password/forgot').map(r => JSON.parse(r.data))).toEqual([{ email: 'unknown@example.com' }, { email: 'known@example.com' }])
  })
  it.each([6, 7, 128])('resets with a %i character password and clears all local session data without logging in/out', async size => {
    await mount(`/reset-password#token=${token}`, true)
    sessionStorage.setItem('jap_token', 'stale'); sessionStorage.setItem('jap_user', '{}'); sessionStorage.setItem('jap_remembered_credentials', 'stale')
    localStorage.setItem('jap_remembered_credentials', '{"password":"old"}')
    input('新密码', 'a'.repeat(size)); input('确认密码', 'a'.repeat(size))
    button('重置密码').click(); await flush()
    expect(requests.map(r => [r.method, r.url, JSON.parse(r.data)])).toEqual([['post', '/auth/password/reset', { token, newPassword: 'a'.repeat(size) }]])
    expect(auth.isLoggedIn).toBe(false); expect(auth.user).toBeNull(); expect(auth.token).toBe('')
    for (const storage of [localStorage, sessionStorage]) for (const key of ['jap_token', 'jap_user', 'jap_remembered_credentials']) expect(storage.getItem(key)).toBeNull()
    expect(root.textContent).toContain('请重新登录'); expect(button('前往登录')).toBeTruthy()
    expect(router.currentRoute.value.path).toBe('/reset-password'); expect(window.location.hash).toBe('')
  })
  it.each([[5, 5], [129, 129], [6, 7]])('rejects password lengths/mismatch %i/%i before network', async (size, confirm) => {
    await mount(`/reset-password#token=${token}`)
    input('新密码', 'a'.repeat(size)); input('确认密码', 'a'.repeat(confirm)); button('重置密码').click(); await flush()
    expect(requests).toHaveLength(0); expect(root.textContent).toMatch(/6–128|两次密码/)
  })
  it.each(['/verify-email', '/reset-password'])('malformed tokens on %s never submit and offer recovery', async path => {
    await mount(`${path}#token=${'A'.repeat(42)}B`)
    expect(root.textContent).toContain('链接无效'); expect(button('重新申请')).toBeTruthy()
    button(path === '/verify-email' ? '验证邮箱' : '重置密码')?.click(); await flush()
    expect(requests).toHaveLength(0)
  })
  it('verification POST succeeds without changing the current browser account', async () => {
    await mount(`/verify-email#token=${token}`, true)
    button('验证邮箱').click(); await flush()
    expect(requests.map(r => [r.method, r.url, JSON.parse(r.data)])).toEqual([['post', '/auth/email/verify', { token }]])
    expect(auth.isLoggedIn).toBe(true); expect(auth.user.id).toBe(3); expect(localStorage.getItem('jap_token')).toBe(jwt())
    expect(window.location.hash).toBe(''); expect(root.textContent).toContain('邮箱验证成功')
  })
  it.each(['/verify-email', '/reset-password'])('expired/used link keeps %s open and offers another request', async path => {
    reply = async config => { throw { config, response: { status: 410, data: { message: '链接已失效，请重新申请' } } } }
    await mount(`${path}#token=${token}`, true)
    if (path === '/reset-password') { input('新密码', 'password'); input('确认密码', 'password') }
    button(path === '/verify-email' ? '验证邮箱' : '重置密码').click(); await flush()
    expect(router.currentRoute.value.path).toBe(path); expect(root.textContent).toContain('链接已失效'); expect(button('重新申请')).toBeTruthy()
  })
  it.each([true, false])('ignores an inflight old-session heartbeat 401 (HTTP=%s) on recovery pages', async http => {
    auth.refreshSession({ token: jwt(), user }, true)
    let finish
    const reached = new Promise(resolve => { reply = async config => { resolve(); await new Promise(r => { finish = r }); if (http) throw { config, response: { status: 401 } }; return { data: { code: 401 }, config } } })
    const oldRequest = client.get('/users/me').catch(() => {})
    await reached
    await mount(`/verify-email#token=${token}`)
    auth.refreshSession({ token: jwt(1), user: { ...user, id: 8 } }, true)
    finish(); await oldRequest; await flush()
    expect(localStorage.getItem('jap_token')).toBe(jwt(1)); expect(auth.user.id).toBe(8)
    expect(router.currentRoute.value.path).toBe('/verify-email')
  })
  it.each([[true, false], [false, true], [true, true]])('settles reset against its initiating session (switch=%s, unmount=%s)', async (switchAccount, unmount) => {
    await mount(`/reset-password#token=${token}`, true)
    auth.refreshSession({ token: jwt(1), user: { ...user, id: 8 } }, true)
    localStorage.setItem('jap_remembered_credentials', 'old-b-credentials')
    let finish, started
    const reached = new Promise(resolve => { started = resolve })
    reply = async config => { started(); await new Promise(resolve => { finish = resolve }); return { config, data: { code: 200 } } }
    input('新密码', 'password'); input('确认密码', 'password'); button('重置密码').click()
    await reached
    if (unmount) { app.unmount(); root.remove(); root = null }
    if (switchAccount) {
      auth.refreshSession({ token: jwt(2), user: { ...user, id: 9 } }, false)
      localStorage.setItem('jap_remembered_credentials', 'new-c-credentials')
    }
    const pendingRoute = router.currentRoute.value.path
    finish(); await flush()
    if (switchAccount) {
      expect(auth.isLoggedIn).toBe(true); expect(auth.user.id).toBe(9)
      expect(sessionStorage.getItem('jap_token')).toBe(jwt(2))
      expect(localStorage.getItem('jap_remembered_credentials')).toBe('new-c-credentials')
    } else {
      expect(auth.isLoggedIn).toBe(false); expect(auth.token).toBe('')
      expect(localStorage.getItem('jap_token')).toBeNull(); expect(localStorage.getItem('jap_remembered_credentials')).toBeNull()
    }
    expect(router.currentRoute.value.path).toBe(pendingRoute)
    if (unmount) expect(window.location.hash).toBe(`#token=${token}`)
    expect(requests.map(r => r.url)).toEqual(['/auth/password/reset'])
  })
})
