import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import client from '../client'
import { ElMessage } from 'element-plus'
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), warning: vi.fn() } }))
let assign
beforeEach(() => { localStorage.clear(); sessionStorage.clear(); vi.clearAllMocks(); localStorage.setItem('jap_token', 'a'); localStorage.setItem('jap_user', '{"id":1}'); assign = vi.fn(); vi.stubGlobal('window', { location: { pathname: '/mail-settings', assign } }) })
afterEach(() => vi.unstubAllGlobals())
describe('scoped admin mail axios session boundary', () => {
  it.each([[false, 401], [false, 503], [true, 401], [true, 503]])('ignores stale errors before toast/session clear (HTTP=%s, code=%s)', async (http, code) => {
    client.defaults.adapter = async config => { if (http) throw { config, response: { status: code, data: { message: 'old error' } } }; return { config, data: { code, message: 'old error' } } }
    await expect(client.get('/admin/mail-settings', { _mailSettingsCurrent: () => false })).rejects.toBeDefined()
    expect(ElMessage.error).not.toHaveBeenCalled(); expect(ElMessage.warning).not.toHaveBeenCalled(); expect(assign).not.toHaveBeenCalled(); expect(localStorage.getItem('jap_token')).toBe('a')
  })
  it.each([true, false])('keeps current mail 401 cleanup (HTTP=%s)', async http => {
    client.defaults.adapter = async config => { if (http) throw { config, response: { status: 401 } }; return { config, data: { code: 401 } } }
    await expect(client.post('/admin/mail-settings/test', {}, { _mailSettingsCurrent: () => true })).rejects.toBeDefined()
    expect(localStorage.getItem('jap_token')).toBeNull(); expect(assign).toHaveBeenCalledWith('/login')
  })
  it.each([true, false])('keeps current non401 mail errors (HTTP=%s)', async http => {
    client.defaults.adapter = async config => { if (http) throw { config, response: { status: 503, data: { message: 'current error' } } }; return { config, data: { code: 503, message: 'current error' } } }
    await expect(client.put('/admin/mail-settings', {}, { _mailSettingsCurrent: () => true })).rejects.toBeDefined()
    expect(ElMessage.error).toHaveBeenCalledWith('current error'); expect(localStorage.getItem('jap_token')).toBe('a')
  })
  it('does not suppress unrelated endpoint errors even with a false callback', async () => {
    client.defaults.adapter = async config => ({ config, data: { code: 400, message: 'normal error' } })
    await expect(client.get('/users/me', { _mailSettingsCurrent: () => false })).rejects.toBeDefined(); expect(ElMessage.error).toHaveBeenCalledWith('normal error')
  })
})
