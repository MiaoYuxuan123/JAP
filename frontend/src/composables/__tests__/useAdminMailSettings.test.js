import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../../stores/auth'
import client from '../../api/client'
import { useAdminMailSettings } from '../useAdminMailSettings'
import { ElMessage } from 'element-plus'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))
const jwt = v => `header.${btoa(JSON.stringify({ exp: 4102444800, v }))}.signature`
const complete = () => ({ source: 'DATABASE', revision: 7, enabled: true, productName: 'Platform', publicBaseUrl: 'https://platform.example', fromAddress: 'sender@example.com', smtpHost: 'smtp.example.com', smtpPort: 465, smtpUsername: 'sender@example.com', smtpAuth: true, securityMode: 'SSL', hasPassword: true, available: true, problem: null })
let app, auth, requests, data, reply
const respond = (config, value = data, code = 200) => ({ config, status: 200, headers: {}, data: { code, data: value, message: code === 200 ? 'success' : '安全错误' } })
beforeEach(() => {
  localStorage.clear(); sessionStorage.clear(); vi.clearAllMocks(); setActivePinia(createPinia())
  auth = useAuthStore(); auth.refreshSession({ token: jwt(1), user: { id: 1, role: 'admin' } }, false)
  requests = []; data = complete(); reply = async c => respond(c)
  client.defaults.adapter = async c => { requests.push(c); return reply(c) }
})
afterEach(() => { app?.unmount(); app = null })
function mount() { let state; app = createApp({ setup() { state = useAdminMailSettings(); return () => null } }); app.mount(document.createElement('div')); return state }
const waitStarted = async () => { for (let i = 0; i < 10; i++) await Promise.resolve() }

describe('administrator mail settings', () => {
  it('loads safe states with a blank secret and a clean form', async () => {
    const s = mount(); await s.load()
    expect(s.form.smtpHost).toBe('smtp.example.com'); expect(s.form.password).toBe('')
    expect(s.status.value).toMatchObject({ revision: 7, hasPassword: true, available: true }); expect(s.dirty.value).toBe(false)
  })
  it('saves revision and fresh secret, clears it and does not persist it in browser storage', async () => {
    const s = mount(); await s.load(); s.form.password = 'synthetic-secret'
    data = { ...complete(), revision: 8 }; await s.save()
    expect(JSON.parse(requests[1].data)).toEqual({ revision: 7, enabled: true, productName: 'Platform', publicBaseUrl: 'https://platform.example', fromAddress: 'sender@example.com', smtpHost: 'smtp.example.com', smtpPort: 465, smtpUsername: 'sender@example.com', smtpAuth: true, securityMode: 'SSL', password: 'synthetic-secret' })
    expect(s.form.password).toBe(''); expect(s.status.value.revision).toBe(8); expect(s.dirty.value).toBe(false)
    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('synthetic-secret')
  })
  it('retains an existing same-identity secret using a blank password', async () => {
    const s = mount(); await s.load(); s.form.productName = 'New product'; await s.save()
    expect(JSON.parse(requests[1].data).password).toBeNull()
  })
  it.each(['smtpHost', 'smtpUsername'])('requires a fresh secret when %s changes with auth enabled', async field => {
    const s = mount(); await s.load(); s.form[field] = 'new.example.com'; await s.save()
    expect(requests).toHaveLength(1); expect(s.error.value).toContain('重新输入授权码')
  })
  it('requires a fresh secret for changed identity on a disabled saved row even without a retained secret', async () => {
    data = { ...complete(), enabled: false, hasPassword: false }; const s = mount(); await s.load(); s.form.smtpHost = 'new.example.com'; await s.save()
    expect(requests).toHaveLength(1); expect(s.error.value).toContain('重新输入授权码')
  })
  it('sends a test at the revision returned by the latest successful save', async () => {
    const s = mount(); await s.load(); s.form.productName = 'new'; data = { ...complete(), productName: 'new', revision: 8 }; await s.save()
    s.recipient.value = 'test@example.com'; await s.sendTest(); expect(JSON.parse(requests[2].data)).toEqual({ revision: 8, email: 'test@example.com' })
  })
  it('allows changed SMTP identity without a secret when authentication is off', async () => {
    const s = mount(); await s.load(); s.form.smtpAuth = false; s.form.smtpHost = 'new.example.com'; await s.save()
    expect(JSON.parse(requests[1].data)).toMatchObject({ smtpAuth: false, smtpHost: 'new.example.com', password: null })
  })
  it('allows an incomplete disabled draft and normalizes null controls without dirtying it', async () => {
    data = { ...complete(), enabled: false, productName: null, publicBaseUrl: null, fromAddress: null, smtpHost: null, smtpPort: null, smtpUsername: null, smtpAuth: false, securityMode: null, hasPassword: false, available: false }
    const s = mount(); await s.load(); expect(s.dirty.value).toBe(false); await s.save()
    expect(requests).toHaveLength(2); expect(JSON.parse(requests[1].data).enabled).toBe(false)
  })
  it.each(['http://platform.example', 'http://198.51.100.10:8086', 'http://[2001:db8::1]:8086', 'http://localhost:5173', 'https://platform.example'])('saves the public website address %s', async publicBaseUrl => {
    const s = mount(); await s.load(); s.form.publicBaseUrl = publicBaseUrl
    data = { ...complete(), publicBaseUrl, revision: 8 }; await s.save()
    expect(s.error.value).toBe(''); expect(requests).toHaveLength(2)
    expect(JSON.parse(requests[1].data).publicBaseUrl).toBe(publicBaseUrl)
    expect(s.form.publicBaseUrl).toBe(publicBaseUrl); expect(s.dirty.value).toBe(false)
  })
  it.each([['publicBaseUrl', 'ftp://example.com'], ['publicBaseUrl', 'http://user:pass@example.com'], ['publicBaseUrl', 'http://example.com/?a=1'], ['publicBaseUrl', 'http://example.com/#x'], ['publicBaseUrl', 'http://example.com/%2e%2e/x'], ['publicBaseUrl', 'https://user:pass@example.com'], ['publicBaseUrl', 'https://example.com/?a=1'], ['publicBaseUrl', 'https://example.com/#x'], ['publicBaseUrl', 'https://example.com/../x'], ['smtpHost', 'https://smtp.example.com'], ['smtpHost', 'bad/path'], ['smtpPort', 0], ['smtpPort', 65536], ['fromAddress', 'bad'], ['productName', 'a\nsecret'], ['smtpUsername', 'a\u0000b'], ['securityMode', 'BOTH'], ['password', 'a'.repeat(2049)]])('rejects a filled invalid %s even in disabled drafts', async (field, value) => {
    const s = mount(); await s.load(); s.form.enabled = false; s.form[field] = value; await s.save()
    expect(requests).toHaveLength(1); expect(s.error.value).toBeTruthy()
  })
  it('requires complete website fields when enabling recovery', async () => {
    data = { ...complete(), enabled: false, productName: null, publicBaseUrl: null }
    const s = mount(); await s.load(); s.form.enabled = true; await s.save()
    expect(requests).toHaveLength(1); expect(s.error.value).toBeTruthy()
  })
  it('requires a saved database revision and saving edits before testing', async () => {
    data = { ...complete(), source: 'ENVIRONMENT', revision: 0 }; const s = mount(); await s.load(); s.recipient.value = 'test@example.com'; await s.sendTest()
    expect(requests).toHaveLength(1); expect(s.error.value).toContain('保存')
    data = complete(); await s.load(); s.form.productName = 'Edited'; await s.sendTest()
    expect(requests).toHaveLength(2); expect(s.error.value).toContain('保存')
  })
  it('tests disabled SMTP-only settings at the saved revision with a 60 second timeout', async () => {
    data = { ...complete(), enabled: false, productName: null, publicBaseUrl: null, available: false }
    const s = mount(); await s.load(); s.recipient.value = ' Test@Example.com '; await s.sendTest()
    expect(JSON.parse(requests[1].data)).toEqual({ revision: 7, email: 'test@example.com' }); expect(requests[1].timeout).toBe(60000)
    expect(s.message.value).toContain('SMTP'); expect(s.testing.value).toBe(false)
  })
  it.each(['', 'invalid', 'a\n@example.com', `${'a'.repeat(250)}@example.com`])('rejects invalid recipient %s', async recipient => {
    const s = mount(); await s.load(); s.recipient.value = recipient; await s.sendTest(); expect(requests).toHaveLength(1); expect(s.error.value).toBeTruthy()
  })
  it('does not test an incomplete disabled SMTP draft', async () => {
    data = { ...complete(), enabled: false, smtpHost: null }; const s = mount(); await s.load(); s.recipient.value = 'test@example.com'; await s.sendTest()
    expect(requests).toHaveLength(1); expect(s.error.value).toContain('SMTP')
  })
  it.each(['save', 'sendTest'])('blocks duplicate and cross operations while %s is pending', async operation => {
    const s = mount(); await s.load(); s.recipient.value = 'test@example.com'; let finish
    reply = c => new Promise(resolve => { finish = () => resolve(respond(c)) }); const pending = s[operation](); await waitStarted()
    await s.save(); await s.sendTest(); expect(requests).toHaveLength(2); finish(); await pending
  })
  it('handles HTTP200 application failures and allows a failed test retry', async () => {
    const s = mount(); await s.load(); s.recipient.value = 'test@example.com'; reply = async c => respond(c, null, 503); await s.sendTest()
    expect(s.error.value).toBe('安全错误'); expect(s.message.value).toBe(''); expect(s.testing.value).toBe(false)
    reply = async c => respond(c, null); await s.sendTest(); expect(s.message.value).toContain('SMTP'); expect(requests).toHaveLength(3)
  })
  it.each(['token', 'id', 'role'])('clears all config and secrets on %s switch and ignores late load', async identity => {
    const s = mount(); await s.load(); s.form.password = 'old-secret'; let finish
    reply = c => new Promise(resolve => { finish = () => resolve(respond(c)) }); const pending = s.load(); await waitStarted()
    if (identity === 'token') auth.refreshSession({ token: jwt(2), user: { id: 1, role: 'admin' } }, false)
    if (identity === 'id') auth.user.id = 2
    if (identity === 'role') auth.user.role = 'user'
    expect(s.form.password).toBe(''); expect(s.form.smtpHost).toBe(''); finish(); await pending
    expect(s.form.smtpHost).toBe(''); expect(s.status.value.revision).toBe(0)
  })
  it('ignores late save and errors after switching identity without clearing a new secret', async () => {
    const s = mount(); await s.load(); let finish; reply = c => new Promise(resolve => { finish = () => resolve(respond(c, null, 503)) })
    s.form.password = 'old-secret'; const pending = s.save(); await waitStarted(); auth.user.id = 2; s.form.password = 'new-secret'; finish(); await pending
    expect(s.form.password).toBe('new-secret'); expect(s.error.value).toBe(''); expect(ElMessage.error).not.toHaveBeenCalled()
  })
  it('clears secrets on leaving and ignores late test success', async () => {
    const s = mount(); await s.load(); s.recipient.value = 'test@example.com'; let finish
    reply = c => new Promise(resolve => { finish = () => resolve(respond(c, null)) }); const pending = s.sendTest(); await waitStarted()
    s.form.password = 'secret'; app.unmount(); app = null; finish(); await pending
    expect(s.form.password).toBe(''); expect(s.message.value).toBe('')
  })
  it('never loads settings for a non administrator', async () => { auth.user.role = 'user'; const s = mount(); await s.load(); expect(requests).toHaveLength(0) })
})
