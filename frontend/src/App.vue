<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'
import { canEndSession } from './teaching/usePendingChanges'
import { reportOrigin } from './teaching/reportNavigation'
import BrandLogo from './BrandLogo.vue'
import GoogleAvatar from './components/GoogleAvatar.vue'
import { Home, BookOpen, BookOpenCheck, ClipboardList, UserRound, Users, FolderOpen, Settings, LogOut, Search, Library, Compass, Scale, MessagesSquare } from 'lucide-vue-next'
import './teaching/teaching.css'
const auth = useAuthStore(), route = useRoute(), router = useRouter()
const query = ref('')
// 列表筛选由 TaskView 响应，输入时保持搜索框焦点和已加载的任务。
const viewKey = computed(() =>
  ['/learning/tasks', '/teaching/tasks', '/learning/cases', '/teaching/materials'].includes(route.path)
    ? route.path
    : route.fullPath
)
const teacher = computed(() => auth.user?.role === 'admin' || auth.user?.canCreateTask)
const admin = computed(() => auth.user?.role === 'admin')
const collaboration = ['/tasks', '协同标注', MessagesSquare]
const navigation = computed(() => [
  [teacher.value ? '/teaching' : '/learning', admin.value ? '教学概览' : '首页', Home],
  ...(teacher.value ? [
    ['/teaching/materials', '案例素材库', Library],
    ['/teaching/tasks', '教学任务', ClipboardList],
    collaboration,
    ['/teaching/classes', '班级与学生', Users]
  ] : [
    ['/learning/cases', '案例学习', Library],
    ['/learning/tasks', '教学任务', ClipboardList],
    collaboration,
    ['/learning/mistakes', '错题复习', BookOpenCheck],
    ['/learn/profile', '素养画像', Scale]
  ]),
  ...(admin.value ? [
    ['/documents', '文书管理', FolderOpen],
    ['/configs', '标签与指南', BookOpen],
    ['/users', '账号管理', Users],
    ['/mail-settings', '邮件服务', Settings]
  ] : []),
  ['/learn/guide', '标注指南', Compass],
  ['/account', '个人中心', UserRound]
])
const focused = computed(() => Boolean(route.meta.fullscreen || route.meta.immersive))
const currentSection = computed(() => {
  if (route.path.startsWith('/learning/submissions/') || route.path.startsWith('/learn/report/')) {
    return reportOrigin(route, teacher.value).section
  }
  if (route.path === '/learn/history') return '/learning/cases'
  if (route.path === '/teach/history') return '/teaching/tasks'
  return route.path
})
function active(path) {
  return currentSection.value === path ||
    (!['/learning', '/teaching'].includes(path) && currentSection.value.startsWith(path + '/'))
}
const rail = ref(null)
function revealSection() {
  const nav = rail.value
  const item = nav?.querySelector('[aria-current="page"]')
  if (!item) return
  const viewport = nav.getBoundingClientRect()
  const rect = item.getBoundingClientRect()
  if (nav.scrollWidth > nav.clientWidth && (rect.left < viewport.left + 6 || rect.right > viewport.right - 6)) {
    nav.scrollLeft += rect.left - viewport.left - (nav.clientWidth - rect.width) / 2
  }
  if (rect.top < viewport.top || rect.bottom > viewport.bottom) {
    nav.scrollTop += rect.top - viewport.top - (nav.clientHeight - rect.height) / 2
  }
}
watch([rail, currentSection, navigation], revealSection, { flush: 'post' })
watch(rail, (nav, _, cleanup) => {
  if (!nav || typeof ResizeObserver === 'undefined') return
  const observer = new ResizeObserver(revealSection)
  observer.observe(nav)
  cleanup(() => observer.disconnect())
})
async function logout() {
  if (!(await canEndSession())) return
  await auth.logout()
  await router.replace('/login')
}
watch(() => route.fullPath, () => {
  if (['/learning/cases', '/teaching/materials'].includes(route.path)) query.value = String(route.query.q || '')
}, { immediate: true })
function search() {
  const path = teacher.value ? '/teaching/materials' : '/learning/cases'
  router.push({ path, query: { q: query.value.trim() || undefined } })
}
watch(() => [auth.user?.role, auth.user?.canCreateTask], () => {
  if ((route.meta.adminOnly && !admin.value) || (route.meta.teachingOnly && !teacher.value)) router.replace(teacher.value ? '/teaching' : '/learning')
  else if (teacher.value && route.path.startsWith('/learning') && !route.path.startsWith('/learning/submissions')) router.replace('/teaching')
})
</script>

<template>
  <RouterView v-if="route.meta.public || !auth.isLoggedIn" />
  <div v-else class="g-shell teaching-shell">
    <header v-if="!focused" class="g-topbar">
      <RouterLink class="g-brand" :to="teacher ? '/teaching' : '/learning'"><BrandLogo /><span class="g-brand-title">明法智辩</span></RouterLink>
      <form class="g-search-wrap" @submit.prevent="search"><Search :size="18" class="g-search-icon" /><input v-model="query" class="g-search-input" type="search" aria-label="搜索案例" placeholder="搜索案号、争点或文书标签" /></form>
      <div class="g-topbar-right"><RouterLink class="g-avatar-btn" to="/account"><GoogleAvatar :seed="auth.user?.username || 'user'" :size="28" /><span>{{ auth.user?.realName }}</span></RouterLink><button class="g-icon-btn" aria-label="退出登录" @click="logout"><LogOut :size="18" /></button></div>
    </header>
    <div class="g-body">
      <nav v-if="!focused" ref="rail" class="g-rail" aria-label="主导航">
        <RouterLink v-for="[path, label, icon] in navigation" :key="path" :to="path" custom v-slot="{ href, navigate }">
          <a :href="href" class="g-nav-item" :class="{ active: active(path) }" :aria-current="active(path) ? 'page' : undefined" @click="navigate">
            <component :is="icon" :size="20" /><span>{{ label }}</span>
          </a>
        </RouterLink>
      </nav>
      <main class="g-main" :class="{ 'teaching-full': focused }"><h2 v-if="route.path === '/mail-settings'" class="page-title">邮件服务</h2><RouterView :key="viewKey + ':' + auth.user?.id + ':' + auth.user?.role + ':' + auth.user?.canCreateTask" /></main>
    </div>
  </div>
</template>

<style scoped>
.g-nav-item { flex-shrink: 0; }
@media (max-width: 900px) {
  .g-rail .g-nav-item { width: auto; gap: 6px; }
  .g-rail { scrollbar-width: thin; transition: none; }
}
</style>
