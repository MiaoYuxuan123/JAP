<template>
  <main class="recovery-page">
    <section class="recovery-card">
      <h1>验证邮箱</h1>
      <template v-if="success">
        <p role="status">邮箱验证成功。此浏览器当前登录账号不会改变。</p>
        <el-button @click="router.push('/')">返回平台</el-button>
      </template>
      <template v-else>
        <p>请确认使用此邮件链接验证邮箱。打开页面不会自动完成验证。</p>
        <el-alert v-if="!valid || error" :title="error || '链接无效，请重新申请'" type="error" :closable="false" />
        <el-button type="primary" :loading="busy" :disabled="!valid" @click="verify">验证邮箱</el-button>
        <el-button @click="reapply = true">重新申请验证邮件</el-button>
        <p v-if="reapply">请登录需要绑定邮箱的账号，在个人中心重新发送验证邮件。无法登录时请联系管理员。</p>
        <el-button v-if="reapply" @click="router.push('/')">前往平台个人中心</el-button>
      </template>
    </section>
  </main>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { isRecoveryToken, useEmailRecovery } from '../composables/useEmailRecovery'
import '../styles/email-recovery.css'
const route = useRoute()
const router = useRouter()
const token = ref(new URLSearchParams(route.hash.slice(1)).get('token') || '')
const valid = computed(() => isRecoveryToken(token.value))
const reapply = ref(false)
const { busy, error, success, verifyEmail, resetLinkState } = useEmailRecovery()
let navigation = 0
let completedLocation = null
watch(() => route.fullPath, location => {
  if (location === completedLocation && success.value) { completedLocation = null; return }
  completedLocation = null
  navigation += 1
  token.value = new URLSearchParams(route.hash.slice(1)).get('token') || ''
  reapply.value = false
  resetLinkState()
}, { flush: 'sync' })
async function verify() {
  const submittedNavigation = navigation
  await verifyEmail(token.value)
  if (success.value && submittedNavigation === navigation) {
    token.value = ''
    const cleared = { path: route.path, query: route.query, hash: '' }
    completedLocation = router.resolve(cleared).fullPath
    await router.replace(cleared)
  }
}
onUnmounted(() => { navigation += 1; token.value = '' })
</script>
