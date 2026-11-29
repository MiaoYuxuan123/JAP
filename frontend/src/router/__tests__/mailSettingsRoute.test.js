import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../../stores/auth'
import router from '../index'
vi.mock('../../views/LoginView.vue', () => ({ default: { render: () => null } }))
vi.mock('../../views/TaskListEntry.vue', () => ({ default: { render: () => null } }))
beforeEach(() => { localStorage.clear(); sessionStorage.clear(); setActivePinia(createPinia()) })
const session = role => useAuthStore().refreshSession({ token: 'header.eyJleHAiOjQxMDI0NDQ4MDB9.signature', user: { id: 1, role } }, false)
describe('actual mail settings router guard', () => {
  it('marks the real route adminOnly and allows an administrator', async () => { session('admin'); await router.push('/mail-settings'); expect(router.currentRoute.value.path).toBe('/mail-settings'); expect(router.currentRoute.value.meta.adminOnly).toBe(true) })
  it('redirects a normal authenticated user to tasks', async () => { await router.push('/login'); session('user'); await router.push('/mail-settings'); expect(router.currentRoute.value.path).toBe('/tasks') })
  it('redirects anonymous visits to login preserving destination', async () => { await router.push('/mail-settings'); expect(router.currentRoute.value.path).toBe('/login'); expect(router.currentRoute.value.query.redirect).toBe('/mail-settings') })
})
