<script setup>
import { computed, ref } from 'vue'
import BrandLogo from './BrandLogo.vue'
import StudentTasksView from './StudentTasksView.vue'
import AnnotationWorkspace from './AnnotationWorkspace.vue'
import MistakesView from './MistakesView.vue'
import CasesGraphView from './CasesGraphView.vue'
import GrowthProfileView from './GrowthProfileView.vue'
import {
  Menu,
  Search,
  Bell,
  ClipboardList,
  BookX,
  Network,
  TrendingUp,
  Sparkles
} from 'lucide-vue-next'

const role = ref(sessionStorage.getItem('mingfa-demo-role') === 'teacher' ? 'teacher' : 'student')
const isStudent = computed(() => role.value === 'student')

const activeTab = ref('tasks')
const workspaceOpen = ref(false)
const activeCaseTitle = ref('（2024）京0105民初12840号 · 房屋租赁合同解除纠纷')
const railCollapsed = ref(false)
const globalSearch = ref('')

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
  <div class="g-shell">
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
        <button class="g-role-pill" type="button" @click="toggleRole" title="切换演示视角">
          <Sparkles :size="14" color="#1a73e8" />
          {{ isStudent ? '学生视角' : '教师视角' }}
        </button>

        <button class="g-icon-btn" type="button" aria-label="错题提醒" @click="selectTab('mistakes')">
          <Bell :size="20" />
        </button>

        <button class="g-avatar-btn" type="button" @click="selectTab('growth')">
          <span class="g-avatar-circle">{{ isStudent ? '林' : '王' }}</span>
          <span>{{ isStudent ? '林同学' : '王老师' }}</span>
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
        <button
          class="g-nav-item"
          :class="{ active: activeTab === 'tasks' }"
          type="button"
          @click="selectTab('tasks')"
        >
          <ClipboardList :size="20" />
          <span v-if="!railCollapsed">学习任务</span>
        </button>

        <button
          class="g-nav-item"
          :class="{ active: activeTab === 'mistakes' }"
          type="button"
          @click="selectTab('mistakes')"
        >
          <BookX :size="20" />
          <span v-if="!railCollapsed">错题本</span>
        </button>

        <button
          class="g-nav-item"
          :class="{ active: activeTab === 'cases' }"
          type="button"
          @click="selectTab('cases')"
        >
          <Network :size="20" />
          <span v-if="!railCollapsed">案例与图谱</span>
        </button>

        <button
          class="g-nav-item"
          :class="{ active: activeTab === 'growth' }"
          type="button"
          @click="selectTab('growth')"
        >
          <TrendingUp :size="20" />
          <span v-if="!railCollapsed">成长档案</span>
        </button>
      </aside>

      <main class="g-main">
        <StudentTasksView
          v-if="activeTab === 'tasks'"
          @open-workspace="openWorkspace"
          @go-mistakes="selectTab('mistakes')"
        />
        <MistakesView
          v-else-if="activeTab === 'mistakes'"
          @open-workspace="openWorkspace"
        />
        <CasesGraphView
          v-else-if="activeTab === 'cases'"
          :initial-query="globalSearch"
          @open-workspace="openWorkspace"
        />
        <GrowthProfileView
          v-else-if="activeTab === 'growth'"
          @open-workspace="openWorkspace"
        />
      </main>
    </div>
  </div>
</template>
