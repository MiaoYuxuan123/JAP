<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import { isTeacher, useRequest, formatTime, messageRoute, modeLabels } from './shared'
const auth = useAuthStore(), router = useRouter(), teacher = isTeacher(), data = ref({}), messages = ref([])
const { busy, error, run } = useRequest()
const unreadCount = computed(() => messages.value.filter(m => !m.isRead && !m.read).length)
async function load() { await run(async () => { const [d, m] = await Promise.all([client.get('/teaching/dashboard'), client.get('/messages')]); data.value = d; messages.value = m.list || [] }) }
async function openMessage(m) { await client.put(`/messages/${m.id}/read`); const target = messageRoute(m); if (target) router.push(target); else await load() }
async function markAllRead() { await run(async () => { await client.put('/messages/read-all'); messages.value.forEach(m => { m.isRead = true }) }) }
function taskOf(m) {
  if (!m?.taskId || !String(m.type || '').startsWith('TEACHING_')) return null
  return (data.value.tasks || []).find(t => String(t.id) === String(m.taskId)) || null
}
function messageAction(m) {
  if (m.taskId) return m.isRead || m.read ? '打开任务' : '阅读并打开'
  return m.isRead || m.read ? '' : '标为已读'
}
onMounted(load)
</script>
<template>
  <div class="teaching-page home-page" v-loading="busy">
    <header class="teaching-heading">
      <div><h1>{{ auth.user?.realName }}，欢迎回来</h1></div>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
    <div class="teaching-stats">
      <div class="teaching-stat tone-blue"><span>{{ teacher ? '班级学生' : '我的任务' }}</span><strong>{{ teacher ? (data.totalStudents || 0) : (data.totalTasks || 0) }}</strong></div>
      <div class="teaching-stat tone-green"><span>任务完成率</span><strong>{{ data.completionRate || 0 }}%</strong></div>
      <div class="teaching-stat tone-amber"><span>{{ teacher ? '班级最新成绩均分' : '已学习案例' }}</span><strong>{{ teacher ? (data.avgScore || 0) : (data.learnedCases || 0) }}</strong></div>
      <div class="teaching-stat" :class="unreadCount ? 'tone-red' : 'tone-neutral'"><span>未读消息</span><strong>{{ unreadCount }}</strong></div>
    </div>
    <div class="teaching-two">
      <section class="teaching-card recent-board">
        <div class="teaching-heading"><h2>{{ teacher ? '近期提交' : '近期学习记录' }}</h2><RouterLink :to="teacher ? '/teaching/tasks' : '/learning/tasks'">全部任务</RouterLink></div>
        <div class="panel-scroll">
          <div v-if="!data.recent?.length" class="teaching-empty">暂无提交记录</div>
          <div v-for="a in data.recent" :key="a.id" class="teaching-row">
            <div><RouterLink :to="`/learning/submissions/${a.id}`">{{ a.title }}</RouterLink><p class="muted">{{ a.realName || '我的作答' }} · V{{ a.version }} · {{ formatTime(a.submittedAt) }}</p></div>
            <strong>{{ a.totalScore }} 分</strong>
          </div>
        </div>
      </section>
      <section class="teaching-card message-board">
        <div class="teaching-heading">
          <h2>消息</h2>
          <button v-if="unreadCount" type="button" class="msg-readall" @click="markAllRead">全部已读</button>
        </div>
        <div class="panel-scroll">
          <div v-if="!messages.length" class="teaching-empty">暂无消息</div>
          <article v-for="m in messages" :key="m.id" class="message-item" :class="{ unread: !(m.isRead || m.read) }">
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
          <div v-if="messageAction(m)" class="message-foot">
            <button type="button" class="msg-jump" @click="openMessage(m)">{{ messageAction(m) }}<span aria-hidden="true">→</span></button>
          </div>
          </article>
        </div>
      </section>
    </div>
    <section v-if="teacher" class="teaching-card">
      <h2>班级高频错因</h2>
      <p v-if="!data.topErrors?.length" class="muted">暂无错因记录</p>
      <div v-for="e in data.topErrors || []" :key="e.label" class="teaching-row"><span>{{ e.label }}</span><el-tag>{{ e.count }} 次</el-tag></div>
    </section>
  </div>
</template>

<style scoped>
/* 首页整体锁定在一屏内，内容在卡片内部滚动 */
.home-page {
  /* 64px 顶栏 + 24px 主区上内边距 + 4px .teaching-page 上内边距 + 48px 下内边距 */
  height: calc(100vh - 140px);
  min-height: 0;
  overflow: hidden;
}

.home-page > .teaching-heading,
.home-page > .teaching-stats,
.home-page > .teaching-card {
  flex: none;
}

.home-page > .teaching-card {
  min-height: 0;
  overflow-y: auto;
}

/* 四张指标卡：Google M3 色调，每个指标一种颜色 */
.home-page .teaching-stat {
  background: #f1f3f4;
  border: none;
  border-radius: 16px;
  padding: 20px 24px;
  color: #5f6368;
}

.home-page .teaching-stat span {
  color: inherit;
  opacity: 0.85;
}

.home-page .teaching-stat strong {
  color: inherit;
}

.home-page .teaching-stat.tone-blue { background: #e8f0fe; color: #0b57d0; }
.home-page .teaching-stat.tone-green { background: #e6f4ea; color: #137333; }
.home-page .teaching-stat.tone-amber { background: #fef7e0; color: #b06000; }
.home-page .teaching-stat.tone-red { background: #fce8e6; color: #b3261e; }
.home-page .teaching-stat.tone-neutral { background: #f1f3f4; color: #5f6368; }

/* 近期学习记录 / 消息：等宽等高，标题固定，内容在框内滚动 */
.home-page .teaching-two {
  flex: 1;
  min-height: 0;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  align-items: stretch;
}

.home-page .teaching-two > .teaching-card {
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.home-page .teaching-two > .teaching-card > .teaching-heading {
  flex: none;
  margin: -24px -24px 12px;
  padding: 14px 24px;
}

.home-page .teaching-two > .teaching-card > .teaching-heading h2 {
  margin: 0;
}

.home-page .recent-board > .teaching-heading {
  background: #e8f0fe;
}

.home-page .recent-board > .teaching-heading h2,
.home-page .recent-board > .teaching-heading a {
  color: #1967d2;
}

.home-page .recent-board > .teaching-heading a {
  font-weight: 500;
}

.home-page .message-board > .teaching-heading {
  background: #f3e8fd;
}

.home-page .message-board > .teaching-heading h2,
.home-page .message-board > .teaching-heading :deep(.el-button) {
  color: #681da8;
}

/* 消息与近期提交：统一卡片行，条目之间留白一致 */
.home-page .panel-scroll {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-width: thin;
  scrollbar-color: #dadce0 transparent;
}

.home-page .recent-board .teaching-row {
  margin: 0;
  padding: 13px 16px;
  border: 1px solid #e8eaed;
  border-radius: 14px;
}

.home-page .recent-board .teaching-row:last-child {
  border-bottom: 1px solid #e8eaed;
}

.home-page .recent-board .teaching-row strong {
  color: #0b57d0;
  font-size: 16px;
  white-space: nowrap;
}

.home-page .message-board .message-item,
.home-page .message-board .message-item.unread {
  margin: 0;
  padding: 14px 16px;
  background: #ffffff;
  border: 1px solid #e8eaed;
  border-radius: 14px;
}

.home-page .message-board .message-item.unread {
  background: #f8fbff;
  border-color: #d2e3fc;
}

.home-page .message-board .message-item.unread .message-item-top strong::before {
  content: "";
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-right: 8px;
  border-radius: 50%;
  background: #1a73e8;
  vertical-align: 2px;
}

.home-page .message-foot {
  display: flex;
  justify-content: flex-end;
  margin-top: 2px;
}

.home-page .msg-jump {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border: 0;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-family: inherit;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.15s ease;
}

.home-page .msg-jump:hover {
  background: #d3e3fd;
}

.home-page .msg-readall {
  height: 30px;
  padding: 0 14px;
  border: 0;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-family: inherit;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.15s ease;
}

.home-page .msg-readall:hover {
  background: #d3e3fd;
}

.home-page .panel-scroll::-webkit-scrollbar {
  width: 8px;
}

.home-page .panel-scroll::-webkit-scrollbar-thumb {
  background: #dadce0;
  border-radius: 999px;
}

.home-page .panel-scroll::-webkit-scrollbar-thumb:hover {
  background: #bdc1c6;
}

.home-page .panel-scroll::-webkit-scrollbar-track {
  background: transparent;
}

@media (max-width: 900px) {
  .home-page {
    height: auto;
    overflow: visible;
  }

  .home-page .teaching-two > .teaching-card > .teaching-heading {
    margin: -18px -18px 12px;
    padding: 12px 18px;
  }
}
</style>
