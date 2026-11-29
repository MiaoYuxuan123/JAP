import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import client from '../../api/client'
import { useEmailRecovery } from '../useEmailRecovery'
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))
let app, root, recovery, requests, reply
beforeEach(() => {
  localStorage.clear(); sessionStorage.clear()
  requests = []
  reply = async config => ({ config, data: { code: 200 } })
  client.defaults.adapter = async config => { requests.push(config); return reply(config) }
  app = createApp({ setup() { recovery = useEmailRecovery(); return () => null } }).use(createPinia())
  root = document.createElement('div'); app.mount(root)
})
afterEach(() => { app.unmount(); vi.useRealTimers() })
describe('email recovery submission boundaries', () => {
  it.each(['invalid', 'network'])('clears previous success on an eligible %s retry', async failure => {
    vi.useFakeTimers()
    await recovery.requestReset('known@example.com')
    expect(recovery.message.value).toContain('检查收件箱')
    await vi.advanceTimersByTimeAsync(60000)
    expect(recovery.cooldown.value).toBe(0)
    reply = async () => { throw new Error('网络不可用') }
    await recovery.requestReset(failure === 'invalid' ? 'bad' : 'known@example.com')
    expect(recovery.error.value).toContain(failure === 'invalid' ? '有效邮箱' : '网络不可用')
    expect(recovery.message.value).toBe('')
    expect(recovery.cooldown.value).toBe(0)
    expect(requests).toHaveLength(failure === 'invalid' ? 1 : 2)
    reply = async config => ({ config, data: { code: 200 } })
    await recovery.requestReset('known@example.com')
    expect(recovery.error.value).toBe('')
    expect(recovery.message.value).toContain('检查收件箱')
  })
  it('normalizes an email, rejects malformed/oversized input and blocks concurrent duplicate sends', async () => {
    for (const email of ['', 'bad', 'a'.repeat(250) + '@x.com']) await recovery.requestReset(email)
    expect(requests).toHaveLength(0)
    let finish, started
    const reached = new Promise(resolve => { started = resolve })
    reply = async config => { started(); await new Promise(resolve => { finish = resolve }); return { config, data: { code: 200 } } }
    const first = recovery.requestReset('  USER@Example.COM  ')
    await reached; await recovery.requestReset('other@example.com')
    expect(recovery.busy.value).toBe(true); expect(requests).toHaveLength(1)
    finish(); await first
    expect(JSON.parse(requests[0].data)).toEqual({ email: 'user@example.com' })
    expect(recovery.cooldown.value).toBe(60)
  })
  it('keeps useful server errors without starting a cooldown and permits retry', async () => {
    reply = async config => { throw { config, response: { status: 429, data: { message: '请求过于频繁，请稍后重试' } } } }
    await recovery.requestReset('known@example.com')
    expect(recovery.error.value).toContain('稍后重试'); expect(recovery.cooldown.value).toBe(0); expect(recovery.busy.value).toBe(false)
    reply = async config => ({ config, data: { code: 200 } })
    await recovery.requestReset('known@example.com')
    expect(recovery.error.value).toBe(''); expect(recovery.cooldown.value).toBe(60)
  })
  it.each(['', 'A'.repeat(42), 'A'.repeat(44), 'A'.repeat(42) + 'B', 'A'.repeat(42) + '='])('rejects invalid canonical token %s for both operations', async token => {
    await recovery.verifyEmail(token); await recovery.resetPassword(token, 'password', 'password')
    expect(recovery.error.value).toContain('链接无效'); expect(requests).toHaveLength(0)
  })
})
