import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { setImmediate } from 'node:timers'
import { useAuthStore } from '../../stores/auth'
import client from '../../api/client'
import App from '../../App.vue'
import router from '../../router'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))
vi.mock('../../components/ProfileDialog.vue', () => ({ default: { render: () => null } }))
vi.mock('../../layouts/CreatorLayout.vue', () => ({ default: { render: () => null } }))
vi.mock('../../layouts/ParticipantLayout.vue', () => ({ default: { render: () => null } }))
const wrap = () => defineComponent({ setup(_, { slots }) { return () => h('div', slots.default?.()) } })
const stubs = {
  ElDialog: defineComponent({ props: ['modelValue'], setup(p, { slots }) { return () => p.modelValue ? h('section', slots.default?.()) : null } }),
  ElContainer: wrap(), ElAside: wrap(), ElHeader: wrap(), ElMain: wrap(), ElMenu: wrap(), ElTag: wrap(), ElCard: wrap(),
  ElMenuItem: defineComponent({ props: ['index'], setup(p, { slots }) { return () => h('a', { href: p.index }, slots.default?.()) } }),
  ElForm: defineComponent({ setup(_, { slots }) { return () => h('form', slots.default?.()) } }),
  ElFormItem: defineComponent({ props: ['label'], setup(p, { slots }) { return () => h('label', [p.label, slots.default?.()]) } }),
  ElInput: defineComponent({ props: ['modelValue', 'type'], emits: ['update:modelValue'], setup(p, { emit, attrs }) { return () => h('input', { ...attrs, type: p.type || 'text', value: p.modelValue, onInput: e => emit('update:modelValue', e.target.value) }) } }),
  ElInputNumber: defineComponent({ props: ['modelValue'], emits: ['update:modelValue'], setup(p, { emit }) { return () => h('input', { type: 'number', value: p.modelValue, onInput: e => emit('update:modelValue', Number(e.target.value)) }) } }),
  ElSwitch: defineComponent({ props: ['modelValue'], emits: ['update:modelValue'], setup(p, { emit }) { return () => h('input', { type: 'checkbox', checked: p.modelValue, onChange: e => emit('update:modelValue', e.target.checked) }) } }),
  ElSelect: defineComponent({ props: ['modelValue'], emits: ['update:modelValue'], setup(p, { emit, slots }) { return () => h('select', { value: p.modelValue, onChange: e => emit('update:modelValue', e.target.value) }, slots.default?.()) } }),
  ElOption: defineComponent({ props: ['value', 'label'], setup(p) { return () => h('option', { value: p.value }, p.label) } }),
  ElButton: defineComponent({ props: ['loading', 'disabled'], setup(p, { attrs, slots }) { return () => h('button', { ...attrs, type: 'button', disabled: p.loading || p.disabled }, slots.default?.()) } }),
  ElAlert: defineComponent({ props: ['title'], setup(p) { return () => h('div', { role: 'alert' }, p.title) } })
}
let app, root, auth, requests, data, reply
const jwt = 'header.eyJleHAiOjQxMDI0NDQ4MDB9.signature'
const flush = async () => { await new Promise(setImmediate); await nextTick() }
beforeEach(() => {
  localStorage.clear(); sessionStorage.clear(); vi.clearAllMocks(); const pinia = createPinia(); setActivePinia(pinia); auth = useAuthStore()
  auth.refreshSession({ token: jwt, user: { id: 1, role: 'admin', canCreateTask: true } }, false)
  data = { source: 'DATABASE', revision: 4, enabled: false, productName: 'Platform', publicBaseUrl: 'https://platform.example', fromAddress: 'sender@example.com', smtpHost: 'smtp.example.com', smtpPort: 465, smtpUsername: 'sender@example.com', smtpAuth: true, securityMode: 'SSL', hasPassword: true, available: false, problem: '邮件功能已关闭' }
  requests = []; reply = async c => ({ config: c, data: { code: 200, data } }); client.defaults.adapter = async c => {
    if (c.url === '/messages') return { config: c, data: { code: 200, data: [] } }
    requests.push(c)
    return reply(c)
  }
  app = createApp(App).use(pinia); Object.entries(stubs).forEach(([name, component]) => app.component(name, component)); app.directive('loading', {})
})
afterEach(() => { if (root) app.unmount(); root?.remove(); root = null })
async function mount() { await router.push('/mail-settings'); app.use(router); root = document.createElement('div'); document.body.append(root); app.mount(root); await flush() }
const button = text => [...root.querySelectorAll('button')].find(b => b.textContent.includes(text))
const field = label => [...root.querySelectorAll('label')].find(e => e.textContent.startsWith(label))?.querySelector('input, select')
async function input(label, value) { const el = field(label); expect(el).toBeTruthy(); el.value = value; el.dispatchEvent(new Event('input', { bubbles: true })); await nextTick() }
describe('mail settings in the admin shell', () => {
  it('shows the admin menu/title and safe saved credential and availability states', async () => {
    await mount(); expect(root.querySelector('a[href="/mail-settings"]')?.textContent).toBe('邮件服务'); expect(root.querySelector('.page-title')?.textContent).toBe('邮件服务')
    expect(root.textContent).toContain('平台保存'); expect(root.textContent).toContain('已保存授权码'); expect(root.textContent).toContain('邮件功能已关闭'); expect(field('授权码').type).toBe('password'); expect(field('授权码').value).toBe('')
    expect(root.textContent).toContain('留空'); expect(root.textContent).toContain('保留')
  })
  it('offers one exclusive security choice and submits changed mode', async () => {
    await mount(); const el = field('加密模式'); expect([...el.options].map(o => o.value)).toEqual(['SSL', 'STARTTLS', 'NONE'])
    el.value = 'STARTTLS'; el.dispatchEvent(new Event('change', { bubbles: true })); await nextTick(); button('保存').click(); await flush()
    expect(JSON.parse(requests[1].data).securityMode).toBe('STARTTLS')
  })
  it('saves the typed secret then clears the visible input', async () => {
    await mount(); await input('授权码', 'synthetic-secret'); data = { ...data, revision: 5 }; button('保存').click(); await flush()
    expect(JSON.parse(requests[1].data).password).toBe('synthetic-secret'); expect(field('授权码').value).toBe(''); expect(root.textContent).toContain('已保存')
  })
  it('shows validation and asks to save changes before SMTP testing', async () => {
    await mount(); await input('测试收件邮箱', 'test@example.com'); await input('产品名称', 'changed'); button('发送测试邮件').click(); await flush()
    expect(root.textContent).toContain('请先保存'); expect(requests).toHaveLength(1)
  })
  it('disables save and test during a pending operation and permits retry after error', async () => {
    await mount(); await input('测试收件邮箱', 'test@example.com'); let finish
    reply = c => new Promise(resolve => { finish = () => resolve({ config: c, data: { code: 503, message: '测试邮件发送失败，请检查配置后重试' } }) })
    button('发送测试邮件').click(); await flush(); expect(button('保存').disabled).toBe(true); expect(button('发送测试邮件').disabled).toBe(true)
    finish(); await flush(); expect(root.textContent).toContain('测试邮件发送失败'); expect(button('发送测试邮件').disabled).toBe(false)
  })
  it('clears old configuration and secrets immediately after role removal', async () => {
    await mount(); await input('授权码', 'synthetic-secret'); auth.user.role = 'user'; await flush()
    expect(root.textContent).not.toContain('smtp.example.com'); expect(root.querySelector('a[href="/mail-settings"]')).toBeNull(); expect(root.querySelector('input[value="synthetic-secret"]')).toBeNull()
  })
  it('leaves and reopens the actual page without restoring a typed authorization code', async () => {
    await mount(); await input('授权码', 'synthetic-secret'); await router.push('/reset-password'); await flush(); await router.push('/mail-settings'); await flush()
    expect(field('授权码').value).toBe(''); expect(root.textContent).not.toContain('synthetic-secret'); expect(requests.filter(r => r.url === '/admin/mail-settings')).toHaveLength(2)
  })
})
