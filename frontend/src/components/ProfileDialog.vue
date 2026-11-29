<template>
  <el-dialog :model-value="modelValue" title="个人中心" width="460px" @update:model-value="emit('update:modelValue', $event)">
    <el-form label-position="top" @submit.prevent>
      <el-form-item label="账号"><el-input :model-value="auth.user?.username" disabled /></el-form-item>
      <el-form-item label="姓名"><el-input v-model="form.realName" :disabled="saving" /></el-form-item>
      <el-form-item label="新密码">
        <el-input v-model="form.password" type="password" show-password autocomplete="new-password" placeholder="留空则不修改" :disabled="saving" />
      </el-form-item>
    </el-form>
    <el-divider />
    <EmailBindingPanel :active="modelValue && auth.isLoggedIn" />
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button type="primary" :loading="saving" :disabled="!auth.isLoggedIn" @click="save">保存姓名 / 新密码</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { onUnmounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import client from '../api/client'
import { useAuthStore } from '../stores/auth'
import { getToken } from '../utils/authStorage'
import EmailBindingPanel from './EmailBindingPanel.vue'

const props = defineProps({ modelValue: Boolean })
const emit = defineEmits(['update:modelValue'])
const auth = useAuthStore()
const saving = ref(false)
const form = reactive({ realName: '', password: '' })
let sessionVersion = 0
let disposed = false

watch(() => [auth.token, auth.user?.id], () => {
  sessionVersion += 1
  saving.value = false
  form.password = ''
  form.realName = auth.user?.realName || ''
}, { flush: 'sync' })

onUnmounted(() => { disposed = true })

watch(() => props.modelValue, (visible) => {
  form.password = ''
  if (visible) form.realName = auth.user?.realName || ''
}, { immediate: true, flush: 'sync' })

async function save() {
  if (saving.value || !props.modelValue || !auth.isLoggedIn) return
  const version = sessionVersion
  const token = auth.token
  const initiatingUser = auth.user
  const userId = initiatingUser.id
  const isCurrentSession = () => version === sessionVersion && auth.isLoggedIn
    && auth.token === token && auth.user === initiatingUser && getToken() === token
  saving.value = true
  const password = form.password
  try {
    const updated = await client.put(`/users/${userId}`, {
      realName: form.realName,
      password: password || undefined
    })
    if (!isCurrentSession()) return
    // Navigating away must still renew this session after a password change.
    auth.refreshSession(updated)
    if (disposed) return
    ElMessage.success(password ? '密码已修改' : '个人信息已更新')
    emit('update:modelValue', false)
  } catch (e) {
    if (!disposed && isCurrentSession()) ElMessage.error(e.response?.data?.message || e.message || '修改失败')
  } finally {
    if (!disposed && isCurrentSession()) saving.value = false
  }
}
</script>
