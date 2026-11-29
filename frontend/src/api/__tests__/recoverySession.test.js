import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import client from '../client'
import { ElMessage } from 'element-plus'
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))
let assign
beforeEach(() => {
  localStorage.clear(); sessionStorage.clear(); vi.clearAllMocks()
  assign = vi.fn()
  vi.stubGlobal('window', { location: { pathname: '/tasks', assign } })
  localStorage.setItem('jap_token', 'account-a')
  localStorage.setItem('jap_user', '{"id":1}')
})
afterEach(() => vi.unstubAllGlobals())
function unauthorized(http) {
  client.defaults.adapter = async config => {
    if (http) throw { config, response: { status: 401 } }
    return { config, data: { code: 401, message: '登录已过期' } }
  }
}
describe('session-aware recovery HTTP boundary', () => {
  it.each([
    ['/auth/email/verify', true], ['/auth/password/forgot', true], ['/auth/password/reset', true],
    ['/auth/email/verify', false], ['/auth/password/forgot', false], ['/auth/password/reset', false],
    ['/users/me/email/verification', true], ['/users/me/email/verification', false]
  ])('leaves public recovery errors to local UI while keeping private errors (%s, HTTP=%s)', async (path, http) => {
    client.defaults.adapter = async config => {
      if (http) throw { config, response: { status: 400, data: { message: '可理解的错误' } } }
      return { config, data: { code: 400, message: '可理解的错误' } }
    }
    await expect(client.post(path, {})).rejects.toBeDefined()
    if (path === '/users/me/email/verification') expect(ElMessage.error).toHaveBeenCalledWith('可理解的错误')
    else expect(ElMessage.error).not.toHaveBeenCalled()
  })
  it.each([true, false])('still clears an active private session and redirects for its own 401 (HTTP=%s)', async http => {
    unauthorized(http)
    await expect(client.get('/users/me')).rejects.toBeDefined()
    expect(localStorage.getItem('jap_token')).toBeNull()
    expect(localStorage.getItem('jap_user')).toBeNull()
    expect(assign).toHaveBeenCalledWith('/login')
  })
  it.each([true, false])('retains a recovery page when the same stored JWT heartbeat returns 401 (HTTP=%s)', async http => {
    window.location.pathname = '/ReSeT-PaSsWoRd'
    unauthorized(http)
    await expect(client.get('/users/me')).rejects.toBeDefined()
    expect(assign).not.toHaveBeenCalled()
    expect(ElMessage.warning).not.toHaveBeenCalled()
    expect(localStorage.getItem('jap_token')).toBe('account-a')
  })
  it.each([true, false])('ignores a superseded account request even on private pages (HTTP=%s)', async http => {
    let finish, started
    const reached = new Promise(resolve => { started = resolve })
    client.defaults.adapter = async config => {
      started(); await new Promise(resolve => { finish = resolve })
      if (http) throw { config, response: { status: 401 } }
      return { config, data: { code: 401 } }
    }
    const request = client.get('/users/me').catch(() => {})
    await reached; localStorage.setItem('jap_token', 'account-b'); finish(); await request
    expect(assign).not.toHaveBeenCalled(); expect(localStorage.getItem('jap_token')).toBe('account-b')
  })
  it.each(['/auth/email/verify', '/auth/password/forgot', '/auth/password/reset'])('sends %s anonymously despite an old JWT', async path => {
    let received
    client.defaults.adapter = async config => { received = config; return { config, data: { code: 200 } } }
    await client.post(path, {})
    expect(received.headers.Authorization).toBeUndefined()
  })
})
