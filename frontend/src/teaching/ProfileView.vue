<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import EmailBindingPanel from '../components/EmailBindingPanel.vue'
import client from '../api/client'
import { useRequest } from './shared'
const auth = useAuthStore(), { busy, error, run } = useRequest(), saved = ref(false)
const form = reactive({ realName: auth.user?.realName || '', password: '' })
async function save() { await run(async () => { const payload = { realName: form.realName }; if (form.password) payload.password = form.password; const data = await client.put(`/users/${auth.user.id}`, payload); auth.refreshSession(data); form.password = ''; saved.value = true; ElMessage.success('个人资料已保存') }) }
</script>
<template><div class="teaching-page"><header><h1>个人中心</h1><p class="muted">管理个人资料与账号安全。</p></header><div class="teaching-two"><section class="teaching-card"><h2>个人资料</h2><p>账号：{{ auth.user?.username }}</p><p>身份：{{ auth.user?.role === 'admin' ? '管理员' : auth.user?.canCreateTask ? '教师' : '学生' }}</p><el-form label-position="top" @submit.prevent="save"><el-form-item label="姓名"><el-input v-model="form.realName" maxlength="64" required /></el-form-item><el-form-item label="新密码（留空则不修改）"><el-input v-model="form.password" type="password" show-password autocomplete="new-password" maxlength="128" /></el-form-item><p v-if="error" class="teaching-error" role="alert">{{ error }}</p><el-button type="primary" native-type="submit" :loading="busy" :disabled="!form.realName.trim()">保存资料</el-button></el-form><p v-if="saved" class="teaching-success" role="status">资料已保存</p></section><section class="teaching-card"><EmailBindingPanel /></section></div></div></template>
