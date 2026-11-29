import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import client from '../../api/client'
import { useAuthStore } from '../auth'

vi.mock('../../api/client', () => ({ default: { post: vi.fn() } }))

const user = { id: 3, username: 'annotator1', realName: 'Test User', role: 'USER' }

function token(version) {
  const payload = btoa(JSON.stringify({ exp: Math.floor(Date.now() / 1000) + 3600, version }))
  return `header.${payload}.signature`
}

beforeEach(() => {
  localStorage.clear()
  sessionStorage.clear()
  vi.clearAllMocks()
  setActivePinia(createPinia())
})

describe('auth session renewal after profile update', () => {
  it.each([true, false])('keeps the current page session when rememberMe is %s', async (rememberMe) => {
    const firstToken = token(0)
    const renewedToken = token(1)
    client.post.mockResolvedValue({ token: firstToken, user })
    const auth = useAuthStore()

    await auth.login({ username: user.username, password: 'old-password', rememberMe })
    auth.refreshSession({ token: renewedToken, user: { ...user, realName: 'Updated Name' } })

    const activeStorage = rememberMe ? localStorage : sessionStorage
    const otherStorage = rememberMe ? sessionStorage : localStorage
    expect(auth.isLoggedIn).toBe(true)
    expect(auth.user.realName).toBe('Updated Name')
    expect(activeStorage.getItem('jap_token')).toBe(renewedToken)
    expect(otherStorage.getItem('jap_token')).toBeNull()
    expect(client.post).toHaveBeenCalledTimes(1)
  })
})
