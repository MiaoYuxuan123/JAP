<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import { isTeacher, useRequest, formatTime, messageRoute, modeLabels } from './shared'
const auth = useAuthStore(), router = useRouter(), teacher = isTeacher(), data = ref({}), messages = ref([]), code = ref('')
const { busy, error, run } = useRequest()
async function load() { await run(async () => { const [d, m] = await Promise.all([client.get('/teaching/dashboard'), client.get('/messages')]); data.value = d; messages.value = m.list || [] }) }
async function join() { await run(async () => { await client.post('/teaching/classes/join', { code: code.value }); code.value = ''; ElMessage.success('已加入班级，教师补发任务后即可开始学习') }); await load() }
async function openMessage(m) { await client.put(`/messages/${m.id}/read`); const target = messageRoute(m); if (target) router.push(target); else await load() }
function taskOf(m) {
  if (!m?.taskId || !String(m.type || '').startsWith('TEACHING_')) return null
  return (data.value.tasks || []).find(t => String(t.id) === String(m.taskId)) || null
}
function classTasks(c) { return (data.value.tasks || []).filter(t => String(t.classId) === String(c.id)) }
function nextTask(c) {
  const list = classTasks(c).filter(t => t.deadline)
  if (!list.length) return classTasks(c)[0] || null
  return [...list].sort((a, b) => String(a.deadline).localeCompare(String(b.deadline)))[0]
}
function messageAction(m) {
  if (m.taskId) return m.isRead || m.read ? '打开任务' : '阅读并打开'
  return m.isRead || m.read ? '已读' : '标为已读'
}
onMounted(load)
</script>
<template>
  <div class="teaching-page" v-loading="busy">
    <header class="teaching-heading">
      <div><h1>{{ auth.user?.realName }}，欢迎回来</h1></div>
      <el-button @click="load">刷新数据</el-button>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
    <div class="teaching-stats">
      <div class="teaching-stat"><span>{{ teacher ? '班级学生' : '我的任务' }}</span><strong>{{ teacher ? (data.totalStudents || 0) : (data.totalTasks || 0) }}</strong></div>
      <div class="teaching-stat"><span>任务完成率</span><strong>{{ data.completionRate || 0 }}%</strong></div>
      <div class="teaching-stat"><span>{{ teacher ? '班级最新成绩均分' : '已学习案例' }}</span><strong>{{ teacher ? (data.avgScore || 0) : (data.learnedCases || 0) }}</strong></div>
      <div class="teaching-stat"><span>未读消息</span><strong>{{ messages.filter(m => !m.isRead && !m.read).length }}</strong></div>
    </div>
    <div class="teaching-two">
      <section class="teaching-card">
        <div class="teaching-heading"><h2>{{ teacher ? '近期提交' : '近期学习记录' }}</h2><RouterLink :to="teacher ? '/teaching/tasks' : '/learning/tasks'">全部任务</RouterLink></div>
        <div v-if="!data.recent?.length" class="teaching-empty">{{ teacher ? '发布任务后，学生提交会显示在这里。' : '还没有提交记录，进入我的任务开始学习。' }}</div>
        <div v-for="a in data.recent" :key="a.id" class="teaching-row">
          <div><RouterLink :to="`/learning/submissions/${a.id}`">{{ a.title }}</RouterLink><p class="muted">{{ a.realName || '我的作答' }} · V{{ a.version }} · {{ formatTime(a.submittedAt) }}</p></div>
          <strong>{{ a.totalScore }} 分</strong>
        </div>
      </section>
      <section class="teaching-card message-board">
        <div class="teaching-heading">
          <h2>消息</h2>
          <el-button v-if="messages.length" text @click="run(async () => { await client.put('/messages/read-all'); messages.forEach(m => m.isRead = true) })">全部已读</el-button>
        </div>
        <div v-if="!messages.length" class="teaching-empty">暂无消息</div>
        <article v-for="m in messages.slice(0, 8)" :key="m.id" class="message-item" :class="{ unread: !m.isRead && !m.read }">
          <div class="message-item-top">
            <strong>{{ m.title }}</strong>
            <time>{{ formatTime(m.createdAt) }}</time>
          </div>
          <p class="message-copy">{{ m.content }}</p>
          <div v-if="taskOf(m)" class="message-task">
            <span>任务 {{ taskOf(m).title }}</span>
            <span>班级 {{ taskOf(m).className }}</span>
            <span>{{ modeLabels[taskOf(m).mode] || taskOf(m).mode }}</span>
            <span>截止 {{ formatTime(taskOf(m).deadline) }}</span>
            <span v-if="!teacher && taskOf(m).latest">最新 {{ taskOf(m).latest.totalScore }} 分</span>
            <span v-else-if="!teacher">{{ taskOf(m).status }}</span>
          </div>
          <div v-else-if="m.taskId && String(m.type || '').startsWith('TEACHING_')" class="message-task">
            <span>关联任务 #{{ m.taskId }}</span>
          </div>
          <el-button text @click="openMessage(m)">{{ messageAction(m) }}</el-button>
        </article>
      </section>
    </div>
    <section v-if="!teacher" class="teaching-card class-home">
      <div class="teaching-heading"><h2>我的班级</h2></div>
      <form class="class-join" @submit.prevent="join">
        <el-input v-model="code" size="large" aria-label="班级加入码" placeholder="输入教师提供的加入码" maxlength="32" />
        <el-button size="large" native-type="submit" type="primary" :disabled="!code.trim()" :loading="busy">加入班级</el-button>
      </form>
      <div v-if="data.classes?.length" class="class-home-grid">
        <article v-for="c in data.classes" :key="c.id" class="class-home-card">
          <h3>{{ c.name }}</h3>
          <div class="class-home-meta">
            <span>{{ c.studentCount || 0 }} 名同学</span>
            <span>{{ classTasks(c).length }} 个任务</span>
          </div>
          <p v-if="nextTask(c)" class="class-home-next">最近任务：{{ nextTask(c).title }} · 截止 {{ formatTime(nextTask(c).deadline) }}</p>
          <p v-else class="class-home-next">教师布置任务后会显示在这里。</p>
        </article>
      </div>
      <div v-else class="teaching-empty">加入班级后，教师可以向你布置任务。</div>
    </section>
    <section v-else class="teaching-card">
      <h2>班级高频错因</h2>
      <p v-if="!data.topErrors?.length" class="muted">暂无错因记录</p>
      <div v-for="e in data.topErrors || []" :key="e.label" class="teaching-row"><span>{{ e.label }}</span><el-tag>{{ e.count }} 次</el-tag></div>
    </section>
  </div>
</template>
