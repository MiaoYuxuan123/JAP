<template>
  <main class="recovery-page">
    <section class="recovery-card">
      <h1>重置密码</h1>
      <template v-if="success">
        <p role="status">密码重置成功，请重新登录。</p>
        <el-button type="primary" @click="router.push('/login')">前往登录</el-button>
      </template>
      <el-form v-else @submit.prevent="reset">
        <p>新密码须为 6–128 个字符。重置后原有登录状态将失效。</p>
        <el-form-item label="新密码">
          <el-input v-model="password" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input v-model="confirmation" type="password" show-password autocomplete="new-password" @keyup.enter="reset" />
        </el-form-item>
        <el-alert v-if="!valid || error" :title="error || '链接无效，请重新申请'" type="error" :closable="false" />
        <el-button type="primary" :loading="busy" :disabled="!valid" @click="reset">重置密码</el-button>
        <el-button @click="forgotVisible = true">重新申请重置邮件</el-button>
      </el-form>
    </section>
    <ForgotPasswordDialog v-model="forgotVisible" />
  </main>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ForgotPasswordDialog from '../components/ForgotPasswordDialog.vue'
import { isRecoveryToken, useEmailRecovery } from '../composables/useEmailRecovery'
import '../styles/email-recovery.css'
const route = useRoute()
const router = useRouter()
const token = ref(new URLSearchParams(route.hash.slice(1)).get('token') || '')
const valid = computed(() => isRecoveryToken(token.value))
const password = ref('')
const confirmation = ref('')
const forgotVisible = ref(false)
const { busy, error, success, resetPassword, resetLinkState } = useEmailRecovery()
let navigation = 0
let completedLocation = null
watch(() => route.fullPath, location => {
  if (location === completedLocation && success.value) { completedLocation = null; return }
  completedLocation = null
  navigation += 1
  token.value = new URLSearchParams(route.hash.slice(1)).get('token') || ''
  password.value = ''; confirmation.value = ''; forgotVisible.value = false
  resetLinkState()
}, { flush: 'sync' })
async function reset() {
  const submittedNavigation = navigation
  await resetPassword(token.value, password.value, confirmation.value)
  if (success.value && submittedNavigation === navigation) {
    token.value = ''; password.value = ''; confirmation.value = ''
    const cleared = { path: route.path, query: route.query, hash: '' }
    completedLocation = router.resolve(cleared).fullPath
    await router.replace(cleared)
  }
}
onUnmounted(() => { navigation += 1; token.value = ''; password.value = ''; confirmation.value = '' })
</script>
