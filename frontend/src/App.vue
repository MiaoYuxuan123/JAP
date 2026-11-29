<template>
  <router-view v-if="isStandalone" />
  <div v-else class="mf-shell">
    <aside class="mf-sidebar">
      <div class="mf-brand" @click="router.push(homePath)" style="cursor:pointer">
        <BrandLogo />
        <div>
          <strong>明法智辩</strong>
          <span>法律论证与说理实训平台</span>
        </div>
      </div>

      <template v-for="group in navGroups" :key="group.title">
        <div class="mf-nav-group-label">{{ group.title }}</div>
        <nav class="mf-nav" :aria-label="group.title">
          <button
            v-for="item in group.items"
            :key="item.path"
            type="button"
            class="mf-nav-btn"
            :class="{ active: isNavActive(item.path) }"
            @click="router.push(item.path)"
          >
            <component :is="item.icon" :size="19" />
            <span>{{ item.label }}</span>
          </button>
        </nav>
      </template>

      <div class="mf-sidebar-footer">
        <div class="mf-tip-box">
          <strong>司法三段论记忆口诀</strong>
          大前提（GM 规范）＋小前提（SF/GF 事实）→ 要件涵摄（M）→ 裁判结论（SM）。
        </div>
      </div>
    </aside>

    <div class="mf-main-wrap">
      <header class="mf-topbar">
        <div class="mf-topbar-left">
          <div class="mf-breadcrumb">
            <span>明法工作台 /</span>
            <strong>{{ pageTitle }}</strong>
          </div>
        </div>
        <div class="mf-topbar-right">
          <MessageCenter v-if="auth.user?.role !== 'admin'" />
          <span class="mf-role-pill">{{ roleLabel }}</span>
          <button type="button" class="mf-user-chip" @click="profileVisible = true">
            <span class="mf-avatar">{{ avatarChar }}</span>
            <span>{{ auth.user?.realName || auth.user?.username }}</span>
          </button>
          <el-button text type="danger" @click="logout">退出</el-button>
        </div>
      </header>

      <div class="mf-content-area">
        <router-view />
      </div>
    </div>
  </div>
  <ProfileDialog v-model="profileVisible" />
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Compass,
  BookOpen,
  Radar,
  Users,
  GraduationCap,
  BarChart3,
  FileSpreadsheet,
  Sliders,
  UserCog,
  Sparkles
} from 'lucide-vue-next'
import { useAuthStore } from './stores/auth'
import { getDefaultRoute } from './utils/defaultRoute'
import client from './api/client'
import BrandLogo from './mingfa-ui/BrandLogo.vue'
import MessageCenter from './views/MessageCenter.vue'
import ProfileDialog from './components/ProfileDialog.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const profileVisible = ref(false)

const isStandalone = computed(() => {
  return Boolean(route.meta.public || route.meta.fullscreen || route.meta.immersive || !auth.user)
})

const homePath = computed(() => getDefaultRoute(auth))

const avatarChar = computed(() => {
  const name = auth.user?.realName || auth.user?.username || '法'
  return String(name).trim().charAt(0).toUpperCase()
})

const roleLabel = computed(() => {
  if (auth.user?.role === 'admin') return '教研管理员'
  if (auth.user?.canCreateTask) return '授课教师'
  if (auth.user?.username === 'reviewer') return '裁定助教'
  return '法科学生'
})

const navGroups = computed(() => {
  if (auth.user?.role === 'admin') {
    return [
      {
        title: '教研资源与系统管理',
        items: [
          { path: '/documents', label: '裁判文书总库', icon: FileSpreadsheet },
          { path: '/learn/cases', label: '标准案例图谱库', icon: BookOpen },
          { path: '/configs', label: '论证指南配置', icon: Sliders },
          { path: '/users', label: '师生账号管理', icon: UserCog },
          { path: '/tasks', label: '协同标注任务', icon: Users }
        ]
      }
    ]
  }
  if (auth.user?.canCreateTask) {
    return [
      {
        title: '课堂实训与学情',
        items: [
          { path: '/teach', label: '教学与班级看板', icon: BarChart3 },
          { path: '/learn/cases', label: '标准案例透视库', icon: BookOpen },
          { path: '/learn/guide', label: '活体标注指南', icon: Sparkles }
        ]
      },
      {
        title: '协同研讨与数据集',
        items: [
          { path: '/tasks', label: '双人思辨 / 协同标注', icon: Users }
        ]
      }
    ]
  }
  return [
    {
      title: '法律论证思维实训',
      items: [
        { path: '/learn', label: '我的实训首页', icon: Compass },
        { path: '/learn/cases', label: '真实案例透视库', icon: BookOpen },
        { path: '/learn/profile', label: '法律素养画像', icon: Radar },
        { path: '/learn/guide', label: '活体法源词典', icon: GraduationCap }
      ]
    },
    {
      title: '同伴研讨与科研进阶',
      items: [
        { path: '/tasks', label: '双人同案思辨', icon: Users }
      ]
    }
  ]
})

function isNavActive(target) {
  if (route.path === target) return true
  if (target === '/learn/cases' && route.path.startsWith('/learn/cases')) return true
  if (target === '/tasks' && (route.path.startsWith('/tasks') || route.path.startsWith('/review') || route.path.startsWith('/results'))) return true
  return false
}

const pageTitle = computed(() => {
  const p = route.path
  if (p === '/learn') return '我的实训首页'
  if (p.startsWith('/learn/cases')) return '法学院真实裁判文书案例库'
  if (p.startsWith('/learn/report')) return '专家标准图谱四色对标诊断'
  if (p.startsWith('/learn/profile')) return '个人法律论证素养画像与错题本'
  if (p.startsWith('/learn/guide')) return '司法三段论与活体法源词典'
  if (p.startsWith('/teach')) return '课堂任务发布与班级典型错因统计'
  if (p.startsWith('/tasks')) return '双人同案背对背思辨与协同标注'
  if (p.startsWith('/documents')) return '裁判文书资源总库'
  if (p.startsWith('/configs')) return '论证标签与关系指南配置'
  if (p.startsWith('/users')) return '师生与标注员账号管理'
  return '明法智辩工作台'
})

async function logout() {
  await auth.logout()
  router.push('/login')
}

let heartbeat = null
onMounted(() => {
  heartbeat = setInterval(() => {
    if (!route.meta.public && auth.isLoggedIn) client.get('/users/me').catch(() => {})
  }, 60_000)
})
onUnmounted(() => {
  if (heartbeat) clearInterval(heartbeat)
})
</script>
