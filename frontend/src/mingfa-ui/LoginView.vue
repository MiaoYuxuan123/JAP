<template>
  <main class="login-page">
    <section class="login-hero">
      <div class="login-brand">
        <h1><span>明法智辩</span><i>——</i><strong>法律论证智能分析平台</strong></h1>
        <p class="login-intro">集法律论证逻辑刻画、结构图示、能力训练、<br class="desktop-break">质量评估与法律AI支持于一体的综合性智能平台。</p>
      </div>

      <div class="login-features">
        <article v-for="feature in features" :key="feature.title" class="login-feature">
          <div class="feature-icon" :class="feature.tone"><img :src="feature.icon" :alt="`${feature.title}图标`"></div>
          <h3>{{ feature.title }}</h3>
          <p>{{ feature.description }}</p>
        </article>
      </div>
      <div class="login-scene" aria-hidden="true">
        <div class="scene-books"><i></i><i></i><i></i><b></b></div>
        <div class="scene-scales"><span></span><i></i><b></b></div>
        <div class="scene-flow"><i></i><i></i><i></i><i></i></div>
      </div>
    </section>

    <section class="login-side">
      <img class="login-campus-decoration" src="./assets/login-campus-decoration.png" alt="" aria-hidden="true">
      <div class="login-orb" aria-hidden="true"></div>
      <div class="login-card">
        <header class="login-card-heading">
          <p class="login-welcome">欢迎使用明法智辩平台</p>
        </header>
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
          <el-form-item label="账号" prop="username">
            <el-input v-model="form.username" placeholder="请输入账号" autocomplete="username" size="large">
              <template #prefix><img class="input-icon" :src="accountIcon" alt="" draggable="false"></template>
            </el-input>
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" autocomplete="current-password" size="large">
              <template #prefix><img class="input-icon password-icon" :src="passwordIcon" alt="" draggable="false"></template>
            </el-input>
          </el-form-item>
          <div class="login-options">
            <el-checkbox v-model="remember">记住我</el-checkbox>
            <button type="button" class="forgot-link" @click="showForgotPassword">忘记密码？</button>
          </div>
          <el-button class="login-submit" type="primary" size="large" :loading="loading" @click="submit">
            登录 <span class="submit-arrow">⟶</span>
          </el-button>
        </el-form>
      </div>
    </section>

    <footer class="login-footer">
      <strong>版权所有：南京大学法学院数字法治研究中心</strong>
      <span>联合建设 / 技术支持：南京大学法学院&nbsp;&nbsp; · &nbsp;&nbsp;南京大学软件学院&nbsp;&nbsp; · &nbsp;&nbsp;南京通达海科技有限公司</span>
    </footer>
  </main>
  <ForgotPasswordDialog v-model="forgotVisible" />
</template>

<script setup>
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import argumentationIcon from './assets/login-feature-argumentation.png'
import structureIcon from './assets/login-feature-structure.png'
import trainingIcon from './assets/login-feature-training.png'
import evaluationIcon from './assets/login-feature-evaluation.png'
import aiSupportIcon from './assets/login-feature-ai-support.png'
import accountIcon from './assets/login-account-icon.png'
import passwordIcon from './assets/login-password-icon.png'
import ForgotPasswordDialog from './ForgotPasswordDialog.vue'

const emit = defineEmits(['login'])
const loading = ref(false)
const forgotVisible = ref(false)
const formRef = ref()
const remember = ref(true)
const form = reactive({ username: '', password: '' })
const features = [
  { icon: argumentationIcon, title: '论证刻画', description: '揭示论证要素与关系', tone: 'blue' },
  { icon: structureIcon, title: '结构图示', description: '可视化呈现论证逻辑', tone: 'purple' },
  { icon: trainingIcon, title: '能力训练', description: '提升法律论证能力', tone: 'green' },
  { icon: evaluationIcon, title: '论证评估', description: '法律论证有效性评估', tone: 'orange' },
  { icon: aiSupportIcon, title: '法律AI支持', description: '专业 · 可信 · 可解释', tone: 'sky' }
]
const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}
function showForgotPassword() { forgotVisible.value = true }
async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const username = form.username.trim()
    if (form.password !== '123456' || !['annotator1', 'annotator2', 'creator', 'reviewer'].includes(username)) {
      ElMessage.error('登录失败')
      return
    }
    emit('login', username === 'creator' || username === 'reviewer' ? 'teacher' : 'student')
  } finally {
    loading.value = false
  }
}
</script>
