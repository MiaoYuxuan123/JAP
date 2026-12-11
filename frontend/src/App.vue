<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'
import BrandLogo from './BrandLogo.vue'
import GoogleAvatar from './components/GoogleAvatar.vue'
import { Home, BookOpen, ClipboardList, UserRound, Users, FolderOpen, Settings, LogOut, Search } from 'lucide-vue-next'
import './teaching/teaching.css'
const auth = useAuthStore(), route = useRoute(), router = useRouter()
const query = ref('')
const teacher = computed(() => auth.user?.role === 'admin' || auth.user?.canCreateTask)
const admin = computed(() => auth.user?.role === 'admin')
const links = computed(() => admin.value ? [
  ['/documents', '文书管理', FolderOpen], ['/configs', '标签与指南', BookOpen], ['/users', '账号管理', Users], ['/mail-settings', '邮件服务', Settings],
  ['/teaching', '教学概览', Home], ['/teaching/materials', '案例素材库', FolderOpen], ['/teaching/tasks', '任务管理', ClipboardList], ['/teaching/classes', '班级与学生', Users]
] : teacher.value ? [
  ['/teaching', '首页', Home], ['/teaching/materials', '案例素材库', FolderOpen], ['/teaching/tasks', '任务管理', ClipboardList], ['/teaching/classes', '班级 / 学生管理', Users], ['/account', '个人中心', UserRound]
] : [['/learning', '首页', Home], ['/learning/cases', '案例学习', BookOpen], ['/learning/tasks', '我的任务', ClipboardList], ['/account', '个人中心', UserRound]])
function active(path) { return route.path === path || (path !== '/learning' && path !== '/teaching' && route.path.startsWith(path + '/')) }
async function logout() { await auth.logout(); await router.replace('/login') }
function search() { router.push({ path: teacher.value ? '/teaching/materials' : '/learning/cases', query: { q: query.value } }) }
watch(() => [auth.user?.role, auth.user?.canCreateTask], () => {
  if ((route.meta.adminOnly && !admin.value) || (route.meta.teachingOnly && !teacher.value)) router.replace(teacher.value ? '/teaching' : '/learning')
  else if (teacher.value && route.path.startsWith('/learning') && !route.path.startsWith('/learning/submissions')) router.replace('/teaching')
})
</script>

<template>
  <RouterView v-if="route.meta.public || !auth.isLoggedIn" />
  <div v-else class="g-shell teaching-shell">
    <header class="g-topbar">
      <RouterLink class="g-brand" :to="teacher ? '/teaching' : '/learning'"><BrandLogo /><div><span class="g-brand-title">明法智辩</span><span class="g-brand-sub">法律论证实训</span></div></RouterLink>
      <form class="g-search-wrap" @submit.prevent="search"><Search :size="18" /><input v-model="query" class="g-search-input" type="search" aria-label="搜索案例" placeholder="搜索案号、争点或文书标签" /></form>
      <div class="g-topbar-right"><RouterLink class="g-avatar-btn" to="/account"><GoogleAvatar :seed="auth.user?.username || 'user'" :size="28" /><span>{{ auth.user?.realName }}</span></RouterLink><button class="g-icon-btn" aria-label="退出登录" @click="logout"><LogOut :size="18" /></button></div>
    </header>
    <div class="g-body">
      <aside v-if="!route.meta.fullscreen" class="g-rail"><RouterLink v-for="[path, label, icon] in links" :key="path" :to="path" class="g-nav-item" :class="{ active: active(path) }"><component :is="icon" :size="20" /><span>{{ label }}</span></RouterLink></aside>
      <main class="g-main" :class="{ 'teaching-full': route.meta.fullscreen }"><h2 v-if="route.path === '/mail-settings'" class="page-title">邮件服务</h2><RouterView :key="route.fullPath + ':' + auth.user?.id + ':' + auth.user?.role + ':' + auth.user?.canCreateTask" /></main>
    </div>
  </div>
</template>
