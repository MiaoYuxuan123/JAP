import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp } from 'vue'
import client from '../../api/client'
import { useEmailBinding } from '../useEmailBinding'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../../stores/auth'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn(), success: vi.fn(), warning: vi.fn() } }))

let app
let requests
let response
let fail
let auth
const sessionToken = (version) => `header.${btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600, version }))}.signature`

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'] })
  localStorage.clear()
  sessionStorage.clear()
  setActivePinia(createPinia())
  auth = useAuthStore()
  auth.refreshSession({ token: sessionToken(0), user: { id: 3, realName: 'Account A' } }, false)
  requests = []
  response = { email: 'verified@example.com', pendingEmail: null, pendingExpiresAt: null, available: true }
  fail = false
  client.defaults.adapter = async (config) => {
    requests.push(config)
    if (fail) throw new Error('邮件发送失败，请重试')
    return { data: { code: 200, data: response }, status: 200, statusText: 'OK', headers: {}, config }
  }
})

afterEach(() => {
  app?.unmount()
  app = null
  vi.useRealTimers()
})

function mountBinding() {
  let binding
  app = createApp({ setup() { binding = useEmailBinding(); return () => null } })
  app.mount(document.createElement('div'))
  return binding
}

describe('private email binding', () => {
  it('loads verified and pending addresses without treating pending as verified', async () => {
    response.pendingEmail = 'pending@example.com'
    response.pendingExpiresAt = '2026-10-12T12:30:00'
    const binding = mountBinding()
    await binding.load()
    expect(binding.status.value).toEqual(response)
    expect(binding.email.value).toBe('pending@example.com')
    expect(requests[0].url).toBe('/users/me/email')
  })

  it('sends normalized email with current password, clears the secret and waits 60 seconds', async () => {
    const binding = mountBinding()
    await binding.load()
    binding.email.value = ' New@Example.com '
    binding.currentPassword.value = 'current-secret'
    await binding.send()
    const sent = requests.find((request) => request.method === 'post')
    expect(JSON.parse(sent.data)).toEqual({ email: 'new@example.com', currentPassword: 'current-secret' })
    expect(sent.timeout).toBeGreaterThan(15000)
    expect(binding.currentPassword.value).toBe('')
    expect(binding.cooldown.value).toBe(60)
    expect(binding.status.value.email).toBe('verified@example.com')
    binding.currentPassword.value = 'current-secret'
    await binding.send()
    expect(requests.filter((request) => request.method === 'post')).toHaveLength(1)
    vi.advanceTimersByTime(59000)
    await binding.send()
    expect(requests.filter((request) => request.method === 'post')).toHaveLength(1)
    vi.advanceTimersByTime(1000)
    await binding.send()
    expect(requests.filter((request) => request.method === 'post')).toHaveLength(2)
  })

  it.each([
    ['', 'password'], ['a@example.com', ''], ['bad-address', 'password'], [`${'a'.repeat(250)}@example.com`, 'password']
  ])('does not request a binding for incomplete or invalid input (%s)', async (email, password) => {
    const binding = mountBinding()
    await binding.load()
    binding.email.value = email
    binding.currentPassword.value = password
    await binding.send()
    expect(requests).toHaveLength(1)
    expect(binding.error.value).toBeTruthy()
  })

  it('disables sending when email delivery is unavailable', async () => {
    response.available = false
    const binding = mountBinding()
    await binding.load()
    binding.email.value = 'new@example.com'
    binding.currentPassword.value = 'password'
    await binding.send()
    expect(requests).toHaveLength(1)
    expect(binding.status.value.available).toBe(false)
  })

  it('keeps the verified email on failure and allows a retry', async () => {
    const binding = mountBinding()
    await binding.load()
    binding.email.value = 'new@example.com'
    binding.currentPassword.value = 'password'
    fail = true
    await binding.send()
    expect(binding.error.value).toContain('邮件发送失败')
    expect(binding.status.value.email).toBe('verified@example.com')
    expect(binding.cooldown.value).toBe(0)
    fail = false
    await binding.send()
    expect(binding.cooldown.value).toBe(60)
  })

  it('clears passwords and countdown timers on unmount', async () => {
    const binding = mountBinding()
    await binding.load()
    binding.email.value = 'new@example.com'
    binding.currentPassword.value = 'password'
    await binding.send()
    binding.currentPassword.value = 'another-secret'
    app.unmount()
    app = null
    expect(binding.currentPassword.value).toBe('')
    expect(vi.getTimerCount()).toBe(0)
  })

  it('discards a late binding success after changing accounts without clearing B secrets or starting A cooldown', async () => {
    const binding = mountBinding()
    await binding.load()
    binding.email.value = 'new-a@example.com'
    binding.currentPassword.value = 'a-password'
    let finishSend
    client.defaults.adapter = (config) => config.method === 'post' ? new Promise((resolve) => {
      finishSend = () => resolve({ data: { code: 200, data: null }, status: 200, statusText: 'OK', headers: {}, config })
    }) : Promise.resolve({ data: { code: 200, data: response }, status: 200, statusText: 'OK', headers: {}, config })
    const sending = binding.send()
    for (let i = 0; i < 5; i++) await Promise.resolve()
    auth.refreshSession({ token: sessionToken(2), user: { id: 8, realName: 'Account B' } }, false)
    binding.currentPassword.value = 'b-password'
    finishSend()
    await sending
    expect(binding.status.value.email).toBeNull()
    expect(binding.email.value).toBe('')
    expect(binding.currentPassword.value).toBe('b-password')
    expect(binding.cooldown.value).toBe(0)
    expect(vi.getTimerCount()).toBe(0)
  })
})
