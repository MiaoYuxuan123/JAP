<script setup>
import { computed, ref } from 'vue'
import LoginView from './views/LoginView.vue'
import BrandLogo from './BrandLogo.vue'
import StudentTasksView from './StudentTasksView.vue'
import AnnotationWorkspace from './AnnotationWorkspace.vue'
import MistakesView from './MistakesView.vue'
import CasesGraphView from './CasesGraphView.vue'
import CaseLearningView from './CaseLearningView.vue'
import GrowthProfileView from './GrowthProfileView.vue'
import ProfileCenterView from './ProfileCenterView.vue'
import TeacherPortalView from './TeacherPortalView.vue'
import {
  Menu,
  Search,
  Bell,
  Home,
  BookOpen,
  Network,
  ClipboardList,
  BookX,
  UserRound,
  FolderOpen,
  FileDown,
  Users,
  LogOut
} from 'lucide-vue-next'

const savedRole = sessionStorage.getItem('mingfa-demo-role')
const role = ref(savedRole === 'teacher' ? 'teacher' : 'student')
const loggedIn = ref(savedRole === 'student' || savedRole === 'teacher')
const isStudent = computed(() => role.value === 'student')

const activeTab = ref('home')
const workspaceOpen = ref(false)
const activeCaseTitle = ref('（2024）京0105民初12840号 · 房屋租赁合同解除纠纷')
const railCollapsed = ref(false)
const globalSearch = ref('')

function login(selectedRole) {
  role.value = selectedRole
  activeTab.value = 'home'
  workspaceOpen.value = false
  loggedIn.value = true
  sessionStorage.setItem('mingfa-demo-role', selectedRole)
}

function logout() {
  loggedIn.value = false
  workspaceOpen.value = false
  sessionStorage.removeItem('mingfa-demo-role')
}

function selectTab(tab) {
  workspaceOpen.value = false
  activeTab.value = tab
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function handleSearchSubmit() {
  workspaceOpen.value = false
  activeTab.value = 'cases'
}

function openWorkspace(caseTitle) {
  if (caseTitle) activeCaseTitle.value = caseTitle
  workspaceOpen.value = true
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function closeWorkspace() {
  workspaceOpen.value = false
}

function toggleRole() {
  role.value = role.value === 'student' ? 'teacher' : 'student'
  sessionStorage.setItem('mingfa-demo-role', role.value)
}
</script>

<template>
  <div v-if="!loggedIn" style="position: relative; min-height: 100vh;">
    <LoginView @login="login" />
    <div
      style="
        position: fixed;
        bottom: 24px;
        left: 50%;
        transform: translateX(-50%);
        z-index: 100;
        background: rgba(255, 255, 255, 0.96);
        border: 1px solid var(--g-border);
        border-radius: 999px;
        padding: 8px 16px;
        display: flex;
        align-items: center;
        gap: 10px;
        box-shadow: var(--g-shadow-md);
      "
    >
      <span style="font-size: 12px; color: var(--g-text-muted);">离线演示快捷入口：</span>
      <button class="g-btn-primary" style="height: 32px; font-size: 13px;" type="button" @click="login('student')">
        学生端登录
      </button>
      <button class="g-btn-tonal" style="height: 32px; font-size: 13px;" type="button" @click="login('teacher')">
        教师端登录
      </button>
    </div>
  </div>
  <div v-else class="g-shell">
    <!-- Google Workspace Style Top App Bar -->
    <header class="g-topbar">
      <div class="g-topbar-left">
        <button
          class="g-icon-btn"
          type="button"
          aria-label="切换导航栏"
          @click="railCollapsed = !railCollapsed"
        >
          <Menu :size="20" />
        </button>
        <div class="g-brand" @click="selectTab('tasks')">
          <BrandLogo />
          <div>
            <span class="g-brand-title">明法智辩</span>
            <span class="g-brand-sub">法学思维训练平台</span>
          </div>
        </div>
      </div>

      <form class="g-search-wrap" @submit.prevent="handleSearchSubmit">
        <Search :size="18" class="g-search-icon" />
        <input
          v-model="globalSearch"
          class="g-search-input"
          type="search"
          placeholder="搜索案号、案由、法律争点或文书标签（回车直达案例图谱）..."
        />
      </form>

      <div class="g-topbar-right">
        <button class="g-icon-btn" type="button" aria-label="错题提醒" @click="selectTab('mistakes')">
          <Bell :size="20" />
        </button>

        <button class="g-avatar-btn" type="button" @click="selectTab('profile')">
          <span class="g-avatar-circle">{{ isStudent ? '林' : '王' }}</span>
          <span>{{ isStudent ? '林同学' : '王老师' }}</span>
        </button>

        <button class="g-icon-btn" type="button" title="退出登录" @click="logout">
          <LogOut :size="18" />
        </button>
      </div>
    </header>

    <!-- Full-focus Workbench -->
    <AnnotationWorkspace
      v-if="workspaceOpen"
      :case-title="activeCaseTitle"
      @back="closeWorkspace"
      @go-mistakes="selectTab('mistakes')"
    />

    <!-- Navigation Rail + Main Content -->
    <div v-else class="g-body">
      <aside class="g-rail" :class="{ collapsed: railCollapsed }">
        <template v-if="isStudent">
          <button class="g-nav-item" :class="{ active: activeTab === 'home' }" type="button" @click="selectTab('home')">
            <Home :size="20" /><span v-if="!railCollapsed">首页</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'cases' }" type="button" @click="selectTab('cases')">
            <BookOpen :size="20" /><span v-if="!railCollapsed">案例学习</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'knowledge' }" type="button" @click="selectTab('knowledge')">
            <Network :size="20" /><span v-if="!railCollapsed">知识库</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'tasks' }" type="button" @click="selectTab('tasks')">
            <ClipboardList :size="20" /><span v-if="!railCollapsed">我的任务</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'mistakes' }" type="button" @click="selectTab('mistakes')">
            <BookX :size="20" /><span v-if="!railCollapsed">错题本</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'profile' }" type="button" @click="selectTab('profile')">
            <UserRound :size="20" /><span v-if="!railCollapsed">个人中心</span>
          </button>
        </template>
        <template v-else>
          <button class="g-nav-item" :class="{ active: activeTab === 'home' }" type="button" @click="selectTab('home')">
            <Home :size="20" /><span v-if="!railCollapsed">首页概览</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'cases' }" type="button" @click="selectTab('cases')">
            <FolderOpen :size="20" /><span v-if="!railCollapsed">案例素材库</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'tasks' }" type="button" @click="selectTab('tasks')">
            <FileDown :size="20" /><span v-if="!railCollapsed">任务管理</span>
          </button>
          <button class="g-nav-item" :class="{ active: activeTab === 'profile' }" type="button" @click="selectTab('profile')">
            <Users :size="20" /><span v-if="!railCollapsed">班级与学生</span>
          </button>
        </template>
      </aside>

      <main class="g-main">
        <TeacherPortalView
          v-if="!isStudent"
          :active-tab="activeTab"
        />
        <GrowthProfileView
          v-else-if="activeTab === 'home'"
          @open-workspace="openWorkspace"
        />
        <ProfileCenterView
          v-else-if="activeTab === 'profile'"
        />
        <CaseLearningView
          v-else-if="activeTab === 'cases'"
          @open-workspace="openWorkspace"
        />
        <CasesGraphView
          v-else-if="activeTab === 'knowledge'"
          :initial-query="globalSearch"
          @open-workspace="openWorkspace"
        />
        <StudentTasksView
          v-else-if="activeTab === 'tasks'"
          @open-workspace="openWorkspace"
          @go-mistakes="selectTab('mistakes')"
        />
        <MistakesView
          v-else-if="activeTab === 'mistakes'"
          @open-workspace="openWorkspace"
        />
      </main>
    </div>
  </div>
</template>
