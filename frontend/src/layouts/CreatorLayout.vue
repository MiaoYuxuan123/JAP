<template>
  <div class="task-shell creator-shell">
    <header v-if="!isAnnotatePage" class="task-shell-header">
      <div class="task-shell-header-left">
        <span class="task-shell-title">任务目录</span>
      </div>
      <div class="task-shell-header-right">
        <MessageCenter v-if="auth.user?.role !== 'admin'" />
        <el-button text @click="profileVisible = true">个人中心</el-button>
        <el-tag effect="dark" type="warning" size="small">任务创建者</el-tag>
        <span>{{ auth.user?.realName }}</span>
        <el-button text @click="logout">退出</el-button>
      </div>
    </header>
    <div class="task-shell-body">
      <slot />
    </div>
  </div>
  <ProfileDialog v-model="profileVisible" />
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import MessageCenter from '../views/MessageCenter.vue'
import ProfileDialog from '../components/ProfileDialog.vue'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const profileVisible = ref(false)
const isAnnotatePage = computed(() => route.path.startsWith('/annotate/'))

async function logout() {
  await auth.logout()
  router.push('/login')
}
</script>

<style scoped>
.creator-shell .task-shell-header {
  background: linear-gradient(135deg, #1a1817 0%, #2c1f1a 50%, #1a1817 100%);
}
</style>
