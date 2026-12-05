<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import { isTeacher, useRequest, formatTime, messageRoute } from './shared'
const auth = useAuthStore(), router = useRouter(), teacher = isTeacher(), data = ref({}), messages = ref([]), code = ref('')
const { busy, error, run } = useRequest()
async function load() { await run(async () => { const [d, m] = await Promise.all([client.get('/teaching/dashboard'), client.get('/messages')]); data.value = d; messages.value = m.list || [] }) }
async function join() { await run(async () => { await client.post('/teaching/classes/join', { code: code.value }); code.value = ''; ElMessage.success('已加入班级，教师补发任务后即可开始学习') }); await load() }
async function openMessage(m) { await client.put(`/messages/${m.id}/read`); const target = messageRoute(m); if (target) router.push(target); else await load() }
onMounted(load)
</script>
<template>
  <div class="teaching-page" v-loading="busy"><header class="teaching-heading"><div><h1>{{ auth.user?.realName }}，欢迎回来</h1><p>{{ teacher ? '查看班级进度，及时回应学生的论证思路。' : '从一份裁判文书开始，梳理事实、规范与论证。' }}</p></div><el-button @click="load">刷新数据</el-button></header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
    <div class="teaching-stats"><div class="teaching-stat"><span>{{ teacher ? '班级学生' : '我的任务' }}</span><strong>{{ teacher ? (data.totalStudents || 0) : (data.totalTasks || 0) }}</strong></div><div class="teaching-stat"><span>任务完成率</span><strong>{{ data.completionRate || 0 }}%</strong></div><div class="teaching-stat"><span>{{ teacher ? '班级最新成绩均分' : '已学习案例' }}</span><strong>{{ teacher ? (data.avgScore || 0) : (data.learnedCases || 0) }}</strong></div><div class="teaching-stat"><span>未读消息</span><strong>{{ messages.filter(m => !m.isRead && !m.read).length }}</strong></div></div>
    <div class="teaching-two"><section class="teaching-card"><div class="teaching-heading"><h2>{{ teacher ? '近期提交' : '近期学习记录' }}</h2><RouterLink :to="teacher ? '/teaching/tasks' : '/learning/tasks'">全部任务</RouterLink></div><div v-if="!data.recent?.length" class="teaching-empty">{{ teacher ? '发布任务后，学生提交会显示在这里。' : '还没有提交记录，进入我的任务开始学习。' }}</div><div v-for="a in data.recent" :key="a.id" class="teaching-row"><div><RouterLink :to="`/learning/submissions/${a.id}`">{{ a.title }}</RouterLink><p class="muted">{{ a.realName || '我的作答' }} · V{{ a.version }} · {{ formatTime(a.submittedAt) }}</p></div><strong>{{ a.totalScore }} 分</strong></div></section>
      <section class="teaching-card"><div class="teaching-heading"><h2>消息</h2><el-button v-if="messages.length" text @click="run(async () => { await client.put('/messages/read-all'); messages.forEach(m => m.isRead = true) })">全部已读</el-button></div><p v-if="!messages.length" class="teaching-empty">暂无消息</p><div v-for="m in messages.slice(0, 8)" :key="m.id" class="teaching-row"><div><strong>{{ m.title }}</strong><p class="muted">{{ m.content }}</p></div><el-button text @click="openMessage(m)">{{ m.isRead || m.read ? '查看' : '阅读' }}</el-button></div></section></div>
    <section v-if="!teacher" class="teaching-card"><div class="teaching-heading"><h2>我的班级</h2><form class="teaching-actions" @submit.prevent="join"><el-input v-model="code" aria-label="班级加入码" placeholder="输入教师提供的加入码" maxlength="32" /><el-button native-type="submit" :disabled="!code.trim()" :loading="busy">加入班级</el-button></form></div><div class="teaching-tags"><el-tag v-for="c in data.classes || []" :key="c.id">{{ c.name }}{{ c.archived ? '（已归档）' : '' }}</el-tag></div><p v-if="!data.classes?.length" class="muted">加入班级后，教师可以向你布置任务。</p></section>
    <section v-else class="teaching-card"><h2>班级高频错因</h2><p v-if="!data.topErrors?.length" class="muted">暂无错因记录</p><div v-for="e in data.topErrors || []" :key="e.label" class="teaching-row"><span>{{ e.label }}</span><el-tag>{{ e.count }} 次</el-tag></div></section>
  </div>
</template>
