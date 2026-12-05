<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../api/client'
const router = useRouter(), busy = ref(false), error = ref('')
const form = reactive({ username: '', realName: '', password: '', confirmPassword: '' })
async function register() {
  error.value = ''
  if (!/^[A-Za-z0-9_]{3,50}$/.test(form.username.trim())) { error.value = '账号须为3—50位字母、数字或下划线'; return }
  if (form.password.length < 8 || form.password !== form.confirmPassword) { error.value = '密码至少8位，且两次输入一致'; return }
  busy.value = true
  try { await client.post('/auth/register', form); ElMessage.success('注册成功，请登录'); router.replace('/login') }
  catch (e) { error.value = e.response?.data?.message || e.message } finally { busy.value = false }
}
</script>
<template>
  <main class="registration-page"><section class="registration-card"><RouterLink to="/login">返回登录</RouterLink><h1>注册学生账号</h1><p>加入班级，开始法律论证实训。</p><el-form label-position="top" @submit.prevent="register">
    <el-form-item label="账号"><el-input v-model="form.username" autocomplete="username" maxlength="50" placeholder="字母、数字或下划线，3—50位" required /></el-form-item>
    <el-form-item label="姓名"><el-input v-model="form.realName" autocomplete="name" maxlength="64" required /></el-form-item>
    <el-form-item label="密码"><el-input v-model="form.password" type="password" show-password autocomplete="new-password" minlength="8" maxlength="128" required /></el-form-item>
    <el-form-item label="确认密码"><el-input v-model="form.confirmPassword" type="password" show-password autocomplete="new-password" maxlength="128" required /></el-form-item>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p><el-button type="primary" native-type="submit" :loading="busy">注册</el-button>
  </el-form><p class="muted">教师账号由管理员创建或授权。</p></section></main>
</template>
