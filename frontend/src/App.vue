<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'
import BrandLogo from './BrandLogo.vue'
import GoogleAvatar from './components/GoogleAvatar.vue'
import { Home, BookOpen, ClipboardList, UserRound, Users, FolderOpen, Settings, LogOut, Search, Library, Compass, Microscope, GraduationCap, NotebookTabs } from 'lucide-vue-next'
import './teaching/teaching.css'
const auth = useAuthStore(), route = useRoute(), router = useRouter()
const query = ref('')
const searchInput = ref(null)
const teacher = computed(() => auth.user?.role === 'admin' || auth.user?.canCreateTask)
const admin = computed(() => auth.user?.role === 'admin')
const guideLink = ['/learn/guide', '标注指南', Compass]
const links = computed(() => admin.value ? [
  ['/documents', '文书管理', FolderOpen], ['/configs', '标签与标注指南', BookOpen], ['/users', '账号管理', Users], ['/mail-settings', '邮件服务', Settings],
  ['/tasks', '我的科研', Microscope],
  ['/teaching', '教学概览', Home], ['/teaching/materials', '案例库', Library], ['/teaching/tasks', '我的教学', GraduationCap], ['/teaching/classes', '班级与学生', Users], guideLink
] : teacher.value ? [
  ['/teaching', '首页', Home], ['/tasks', '我的科研', Microscope], ['/teaching/materials', '案例库', Library], ['/teaching/tasks', '我的教学', GraduationCap], ['/teaching/classes', '班级与学生', Users], guideLink, ['/account', '个人中心', UserRound]
] : [
  ['/learning', '首页', Home], ['/tasks', '我的科研', Microscope], ['/learning/cases', '案例库', Library], ['/learning/tasks', '我的课程', NotebookTabs], ['/learning/mistakes', '错题复习', BookOpen], guideLink, ['/account', '个人中心', UserRound]
])
const exactNav = new Set(['/learning', '/teaching', '/learn', '/teach'])
const focused = computed(() => Boolean(route.meta.fullscreen || route.meta.immersive))
function active(path) { return route.path === path || (!exactNav.has(path) && route.path.startsWith(path + '/')) }
async function logout() { await auth.logout(); await router.replace('/login') }
function search() {
  const path = teacher.value ? '/teaching/materials' : '/learning/cases'
  router.push({ path, query: { q: query.value } })
}
function focusSearchShortcut(event) {
  if (event.key !== '/' || event.ctrlKey || event.metaKey || event.altKey) return
  const target = event.target
  if (target instanceof HTMLElement && (target.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName))) return
  if (!searchInput.value) return
  event.preventDefault()
  searchInput.value.focus()
}
onMounted(() => window.addEventListener('keydown', focusSearchShortcut))
onBeforeUnmount(() => window.removeEventListener('keydown', focusSearchShortcut))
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
      <form class="g-search-wrap" @submit.prevent="search"><Search :size="18" class="g-search-icon" /><input ref="searchInput" v-model="query" class="g-search-input" type="search" aria-label="搜索案号、争点或标签" placeholder="搜索案号 / 争点 / 标签" /><kbd class="g-search-kbd" aria-hidden="true">/</kbd></form>
      <div class="g-topbar-right"><RouterLink class="g-avatar-btn" to="/account"><GoogleAvatar :seed="auth.user?.username || 'user'" :avatar="auth.user?.avatar || ''" :size="28" /><span>{{ auth.user?.realName }}</span></RouterLink><button class="g-icon-btn" aria-label="退出登录" @click="logout"><LogOut :size="18" /></button></div>
    </header>
    <div class="g-body">
      <aside v-if="!focused" class="g-rail"><RouterLink v-for="[path, label, icon] in links" :key="path" :to="path" class="g-nav-item" :class="{ active: active(path) }"><component :is="icon" :size="20" /><span>{{ label }}</span></RouterLink></aside>
      <main class="g-main" :class="{ 'teaching-full': focused }"><h2 v-if="route.path === '/mail-settings'" class="page-title">邮件服务</h2><RouterView :key="route.fullPath + ':' + auth.user?.id + ':' + auth.user?.role + ':' + auth.user?.canCreateTask" /></main>
    </div>
  </div>
</template>
