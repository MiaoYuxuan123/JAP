<template>
  <section class="email-binding-panel">
    <h3>邮箱绑定</h3>
    <p class="email-status">已验证邮箱：{{ status.email || '未绑定' }}</p>
    <p v-if="status.pendingEmail" class="email-status">
      待验证邮箱：{{ status.pendingEmail }}
      <span v-if="status.pendingExpiresAt">（有效至 {{ status.pendingExpiresAt.replace('T', ' ') }} UTC）</span>
    </p>
    <p class="email-hint">验证邮件中的链接确认后，绑定邮箱才会生效。已验证邮箱可用于找回密码。</p>
    <el-alert v-if="!loading && !status.available" title="邮箱验证服务暂不可用，请联系管理员" type="warning" :closable="false" />
    <el-form label-position="top" @submit.prevent>
      <el-form-item label="绑定邮箱">
        <el-input v-model="email" type="email" maxlength="254" autocomplete="email" :disabled="loading || sending || !status.available" />
      </el-form-item>
      <el-form-item label="当前密码（用于验证邮箱）">
        <el-input v-model="currentPassword" type="password" show-password autocomplete="current-password" :disabled="loading || sending || !status.available" />
      </el-form-item>
      <p v-if="error" class="email-error" role="alert">{{ error }}</p>
      <el-button type="primary" plain :loading="sending" :disabled="!active || loading || !status.available || cooldown > 0" @click="send">
        {{ cooldown > 0 ? `${cooldown} 秒后可重发` : '发送验证邮件' }}
      </el-button>
      <el-button v-if="error && !sending" text :disabled="loading" @click="load">刷新邮箱状态</el-button>
    </el-form>
    <p v-if="cooldown > 0" class="email-hint" role="status">验证邮件已发送，请检查收件箱及垃圾邮件。</p>
  </section>
</template>

<script setup>
import { watch } from 'vue'
import { useEmailBinding } from '../composables/useEmailBinding'
import { useAuthStore } from '../stores/auth'

const props = defineProps({ active: { type: Boolean, default: true } })
const auth = useAuthStore()
const { status, email, currentPassword, loading, sending, cooldown, error, load, send } = useEmailBinding()

watch(() => props.active, (active) => {
  currentPassword.value = ''
  if (active && auth.isLoggedIn) load()
}, { immediate: true, flush: 'sync' })

// Batch token/user updates before loading the new account's private status.
watch(() => [auth.token, auth.user?.id], () => {
  if (props.active && auth.isLoggedIn) load()
})
</script>

<style scoped>
.email-binding-panel h3 { margin: 0 0 12px; font-size: 16px; }
.email-status { margin: 8px 0; overflow-wrap: anywhere; }
.email-hint { color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.6; }
.email-error { color: var(--el-color-danger); font-size: 13px; }
.email-binding-panel .el-alert { margin-bottom: 16px; }
</style>
