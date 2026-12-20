<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { isFullScore } from './reportNavigation'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import { isTeacher, useRequest, formatTime, messageRoute, modeLabels } from './shared'

const auth = useAuthStore(), router = useRouter(), teacher = isTeacher(), data = ref({}), messages = ref([])
const { busy, error, run } = useRequest()
const loaded = ref(false)
const panel = useRoute().query.panel
const leftTab = ref(teacher
  ? (panel === 'comments' ? 'comments' : 'recent')
  : (panel === 'recent' ? 'recent' : 'todo'))
const pendingComments = computed(() => {
  const tasks = new Map((data.value.tasks || []).map(t => [String(t.id), t]))
  return (data.value.pendingComments || []).map(row => {
    const task = tasks.get(String(row.assignmentId))
    const doc = row.caseId ? task?.cases?.find(c => String(c.id) === String(row.caseId)) : task?.cases?.[0]
    return { ...row, context: [task?.className, doc?.title].filter(Boolean).join(' · ') }
  })
})
const joinCode = ref('')
const joinBusy = ref(false)
const joinError = ref('')
const joinCodeValid = computed(() => /^[a-z0-9]{4,32}$/i.test(joinCode.value.trim()))
const joinDialog = ref(false)

const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

const unreadCount = computed(() => messages.value.filter(m => !m.isRead && !m.read).length)
const hasClasses = computed(() => (data.value.classes || []).length > 0)

const selectedError = ref(null)
const sourceQuery = ref('')
const errorSources = computed(() => {
  const tasks = new Map((data.value.tasks || []).map(t => [String(t.id), t]))
  return (selectedError.value?.sources || []).map(row => {
    const task = tasks.get(String(row.assignmentId))
    const doc = row.caseId ? task?.cases?.find(c => String(c.id) === String(row.caseId)) : task?.cases?.[0]
    return { ...row, className: task?.className, taskTitle: task?.title, caseTitle: doc?.title }
  })
})
const matchingSources = computed(() => {
  const term = sourceQuery.value.trim().toLowerCase()
  return errorSources.value.filter(r => [r.student, r.className, r.taskTitle, r.caseTitle]
    .some(value => String(value || '').toLowerCase().includes(term)))
})
function showSources(item) {
  sourceQuery.value = ''
  selectedError.value = item
}

const topErrorsTotal = computed(() => data.value.errorTotal ?? (data.value.topErrors || []).reduce((acc, item) => acc + Number(item.count || 0), 0))

const topErrorBars = computed(() => {
  const list = data.value.topErrors || []
  if (!list.length) return []
  const total = topErrorsTotal.value
  const toneMap = { '标签': 'blue', '关系': 'purple', '切割': 'amber', '图示': 'teal' }
  return list.map((e, idx) => {
    const raw = String(e.label || '')
    const sep = raw.indexOf('：')
    const category = sep > 0 ? raw.slice(0, sep) : '错因'
    const reason = sep > 0 ? raw.slice(sep + 1) : raw
    const count = Math.max(0, Number(e.count || 0))
    const sharePct = total > 0 ? Math.round((count / total) * 100) : 0
    return {
      rank: idx + 1,
      sources: e.sources || [],
      label: raw,
      category,
      reason,
      count,
      tone: toneMap[category] || 'blue',
      sharePct,
      barPct: count <= 0 ? 0 : sharePct
    }
  })
})

const needsAnswer = c => c.status !== '已完成' && !isFullScore(c.score)
const pendingTasks = computed(() => {
  const list = (data.value.tasks || []).filter(t =>
    t.status !== '已完成' && (!t.cases?.length || t.cases.some(needsAnswer)) && !t.archived && !t.overdue && (!t.deadline || Date.parse(t.deadline) > Date.now()))
  return list.sort((a, b) => {
    const aTime = a.deadline ? new Date(a.deadline).getTime() : Number.MAX_SAFE_INTEGER
    const bTime = b.deadline ? new Date(b.deadline).getTime() : Number.MAX_SAFE_INTEGER
    return aTime - bTime
  })
})

function deadlineBadge(t) {
  if (!t.deadline) return { text: '不限时', tone: 'neutral' }
  const diff = new Date(t.deadline).getTime() - Date.now()
  if (diff <= 0 || t.overdue) return { text: '已截止', tone: 'danger' }
  if (diff <= 24 * 3600 * 1000) return { text: '24小时内截止', tone: 'warn' }
  return { text: `截止 ${formatTime(t.deadline)}`, tone: 'info' }
}

function completedCaseCount(t) {
  return (t.cases || []).filter(c => !needsAnswer(c)).length
}

function openPendingTask(t) {
  const nextCase = t.cases?.find(needsAnswer)
  if (nextCase) {
    router.push({
      path: `/learn/assignment/${t.id}/cases/${nextCase.id}`,
      query: { mode: trainModeMap[t.mode] || 'FULL_GRAPH' }
    })
  } else {
    router.push(`/learning/tasks/${t.id}`)
  }
}

async function load() {
  await run(async () => {
    const [d, m] = await Promise.all([client.get('/teaching/dashboard'), client.get('/messages')])
    data.value = d
    messages.value = m.list || []
    loaded.value = true
    if (!teacher && !pendingTasks.value.length && (d.recent || []).length) {
      leftTab.value = 'recent'
    }
  })
}

async function joinClass() {
  const code = joinCode.value.trim()
  if (joinBusy.value) return
  if (!joinCodeValid.value) {
    joinError.value = '加入码应为 4 至 32 位字母或数字，不区分大小写。'
    return
  }
  joinError.value = ''
  joinBusy.value = true
  try {
    await client.post('/teaching/classes/join', { code })
    joinCode.value = ''
    joinDialog.value = false
    ElMessage.success('已成功加入班级')
    await load()
  } catch (e) {
    joinError.value = e.response?.data?.message || '加入失败，请检查班级加入码后重试。'
  } finally {
    joinBusy.value = false
  }
}

async function openMessage(m) { await client.put(`/messages/${m.id}/read`); const target = messageRoute(m); if (target) router.push(target); else await load() }
async function markAllRead() { await run(async () => { await client.put('/messages/read-all'); messages.value.forEach(m => { m.isRead = true }) }) }
function taskOf(m) {
  if (!m?.taskId || !String(m.type || '').startsWith('TEACHING_')) return null
  return (data.value.tasks || []).find(t => String(t.id) === String(m.taskId)) || null
}
function messageAction(m) {
  if (m.type === 'TEACHING_COMMENT' && m.dataId) return '查看本次评语'
  if (m.taskId) return m.isRead || m.read ? '打开任务' : '阅读并打开'
  return m.isRead || m.read ? '' : '标为已读'
}
onMounted(load)
</script>

<template>
  <div class="teaching-page home-page" v-loading="busy">
    <header class="teaching-heading">
      <div><h1>{{ auth.user?.realName }}，欢迎回来</h1></div>
      <div v-if="!teacher && hasClasses" class="teaching-actions">
        <el-button type="primary" plain @click="joinDialog = true">加入新班级</el-button>
      </div>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }} <el-button link type="primary" @click="load">重新加载</el-button></p>

    <div class="teaching-stats">
      <div class="teaching-stat tone-blue"><span>{{ teacher ? '班级学生' : '教学任务' }}</span><strong>{{ teacher ? (data.totalStudents || 0) : (data.totalTasks || 0) }}</strong></div>
      <div class="teaching-stat tone-green"><span>任务完成率</span><strong>{{ data.completionRate || 0 }}%</strong></div>
      <div class="teaching-stat tone-amber"><span>{{ teacher ? '班级最新成绩均分' : '已学习案例' }}</span><strong>{{ teacher ? (data.avgScore || 0) : (data.learnedCases || 0) }}</strong></div>
      <div class="teaching-stat" :class="unreadCount ? 'tone-red' : 'tone-neutral'"><span>未读消息</span><strong>{{ unreadCount }}</strong></div>
    </div>

    <!-- 新学生未加入任何班级时的首页直接引导条 -->
    <section v-if="!teacher && loaded && !hasClasses" class="join-onboarding-bar">
      <div class="join-ob-copy">
        <strong>还没有加入课堂班级</strong>
        <span>输入教师提供的班级加入码，即可接收课堂任务并同步学习进度。</span>
      </div>
      <form class="join-ob-form" @submit.prevent="joinClass">
        <el-input v-model="joinCode" aria-label="班级加入码" @input="joinError = ''" placeholder="输入班级加入码" maxlength="32" clearable style="width: 220px" />
        <el-button type="primary" native-type="submit" :loading="joinBusy" :disabled="!joinCode.trim()">立即加入</el-button>
      </form>
      <span v-if="joinError" role="alert" class="join-error">{{ joinError }}</span>
    </section>

    <div class="teaching-two">
      <section class="teaching-card recent-board">
        <div class="teaching-heading">
          <div v-if="!teacher" class="mf-lock-pills" role="tablist" aria-label="切换待办任务与近期记录">
            <button type="button" class="mf-lock-pill" :class="{ active: leftTab === 'todo' }" @click="leftTab = 'todo'">
              待办任务 <span class="mf-lock-count">{{ pendingTasks.length }}</span>
            </button>
            <button type="button" class="mf-lock-pill" :class="{ active: leftTab === 'recent' }" @click="leftTab = 'recent'">
              近期记录 <span class="mf-lock-count">{{ (data.recent || []).length }}</span>
            </button>
          </div>
          <div v-else class="mf-lock-pills" role="group" aria-label="答卷筛选">
            <button type="button" class="mf-lock-pill" :class="{ active: leftTab === 'recent' }" :aria-pressed="leftTab === 'recent'" @click="leftTab = 'recent'">近期提交</button>
            <button type="button" class="mf-lock-pill" :class="{ active: leftTab === 'comments' }" :aria-pressed="leftTab === 'comments'" @click="leftTab = 'comments'">
              待点评 <span class="mf-lock-count">{{ pendingComments.length }}</span>
            </button>
          </div>
          <RouterLink :to="teacher ? '/teaching/tasks' : '/learning/tasks'" class="home-all-link">全部任务 →</RouterLink>
        </div>

        <div class="panel-scroll">
          <!-- 学生待办任务列表 -->
          <template v-if="!teacher && leftTab === 'todo'">
            <div v-if="!pendingTasks.length" class="home-empty">
              <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
                <rect x="32" y="16" width="56" height="64" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
                <rect x="48" y="9" width="24" height="14" rx="7" fill="#e8f0fe" stroke="#c6dafc" stroke-width="2" />
                <path d="m48 50 8 8 16-18" stroke="#1a73e8" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
              <p class="home-empty-text">{{ hasClasses ? '太棒了，当前没有待完成的课堂任务' : '加入班级后，教师布置的任务会第一时间显示在这里' }}</p>
              <RouterLink to="/learning/cases" class="home-empty-cta">前往案例库自选练习 <span aria-hidden="true">→</span></RouterLink>
            </div>
            <div v-for="t in pendingTasks" :key="t.id" class="teaching-row todo-row">
              <div class="todo-main">
                <div class="todo-title-line">
                  <strong>{{ t.title }}</strong>
                  <span class="due-pill" :class="deadlineBadge(t).tone">{{ deadlineBadge(t).text }}</span>
                </div>
                <p class="muted todo-meta">
                  {{ t.className }} · {{ modeLabels[t.mode] || t.mode }} · 已完成 {{ completedCaseCount(t) }} / {{ (t.cases || []).length || 1 }} 个案例
                </p>
              </div>
              <button type="button" class="home-row-cta" @click="openPendingTask(t)">
                去作答 →
              </button>
            </div>
          </template>

          <template v-else-if="teacher && leftTab === 'comments'">
            <p class="muted">{{ pendingComments.length ? '每名学生每篇文书只列出尚无评语的最新答卷。' : '暂无待点评答卷。' }}</p>
            <div v-for="a in pendingComments" :key="a.id" class="teaching-row">
              <div><RouterLink :to="`/learning/submissions/${a.id}?from=comments`">{{ a.title }} · {{ a.realName }}</RouterLink>
                <p class="muted">{{ a.context }} · V{{ a.version }} · {{ a.totalScore }} 分</p>
              </div>
              <RouterLink class="home-all-link" :to="`/learning/submissions/${a.id}?from=comments&focus=write`">写评语</RouterLink>
            </div>
          </template>
          <!-- 近期学习记录 / 教师近期提交 -->
          <template v-else>
            <div v-if="!data.recent?.length" class="home-empty">
              <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
                <rect x="26" y="16" width="68" height="60" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
                <path d="M42 36h36M42 48h36M42 60h22" stroke="#dadce0" stroke-width="2.4" stroke-linecap="round" />
              </svg>
              <p class="home-empty-text">{{ teacher ? '发布任务后，学生提交会显示在这里' : '还没有提交记录，进入教学任务开始学习' }}</p>
            </div>
            <div v-for="a in data.recent" :key="a.id" class="teaching-row">
              <div><RouterLink :to="`/learning/submissions/${a.id}?from=home`">{{ a.title }}</RouterLink><p class="muted">{{ a.realName || '我的作答' }} · V{{ a.version }} · {{ formatTime(a.submittedAt) }}</p></div>
              <strong>{{ a.totalScore }} 分</strong>
            </div>
          </template>
        </div>
      </section>

      <section class="teaching-card message-board">
        <div class="teaching-heading">
          <h2>消息</h2>
          <button v-if="unreadCount" type="button" class="msg-readall" @click="markAllRead">全部已读</button>
        </div>
        <div class="panel-scroll">
          <div v-if="!messages.length" class="home-empty">
            <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
              <rect x="24" y="22" width="72" height="50" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
              <path d="m27 25 33 23 33-23" stroke="#dadce0" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
              <circle cx="94" cy="24" r="10" fill="#e8f0fe" stroke="#c6dafc" stroke-width="2" />
              <path d="M94 19v10M89 24h10" stroke="#1a73e8" stroke-width="2.2" stroke-linecap="round" />
            </svg>
            <p class="home-empty-text">暂无消息</p>
          </div>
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

    <section v-if="teacher" class="teaching-card top-errors-card">
      <div class="teaching-heading" style="margin-bottom: 10px !important">
        <div>
          <h2 style="margin: 0">班级高频错因分布</h2>
        </div>
        <span v-if="topErrorBars.length" class="err-summary-pill">
          最新答卷共 {{ topErrorsTotal }} 条错误记录 · 展示前 {{ topErrorBars.length }} 类
        </span>
      </div>
      <p v-if="!topErrorBars.length && loaded" class="muted" style="margin: 0">{{ data.recent?.length ? '最新答卷中没有错误记录。' : '尚未收到答卷。学生提交后，这里会汇总常见错误。' }}</p>
      <div v-else class="err-bar-grid">
        <button v-for="item in topErrorBars" :key="item.label" class="err-bar-item" type="button"
          :disabled="!item.sources.length" @click="showSources(item)">
          <span class="err-bar-top">
            <span class="err-rank">#{{ item.rank }}</span>
            <span class="err-cat" :class="`tone-${item.tone}`">{{ item.category }}</span>
            <span class="err-reason" :title="item.reason">{{ item.reason }}</span>
            <strong class="err-count">{{ item.count }} 次 <small>({{ item.sharePct }}%)</small></strong>
          </span>
          <span class="err-track">
            <i class="err-fill" :class="`tone-${item.tone}`" :style="{ width: `${item.barPct}%` }" />
          </span>
          <span v-if="item.sources.length" class="err-open">查看 {{ item.sources.length }} 份答卷 →</span>
        </button>
      </div>
    </section>

    <el-drawer v-if="teacher" :model-value="!!selectedError" title="相关答卷" size="min(520px, 100vw)" @close="selectedError = null">
      <template v-if="selectedError">
        <h3 class="source-title">{{ selectedError.label }}</h3>
        <p class="muted">{{ selectedError.count }} 次错误，涉及 {{ errorSources.length }} 份答卷。每名学生每篇文书取最新提交。</p>
        <el-input v-model="sourceQuery" clearable placeholder="搜索学生、班级、任务或文书" aria-label="筛选相关答卷" />
        <p role="status" class="muted">{{ matchingSources.length ? '找到 ' + matchingSources.length + ' 份答卷' : '没有匹配答卷，请更换关键词。' }}</p>
        <RouterLink v-for="row in matchingSources" :key="row.submissionId"
          :to="{ path: '/learning/submissions/' + row.submissionId, query: { from: 'home', issueKey: row.issueKey } }" class="source-row">
          <strong>{{ row.student }} · {{ row.className }} · V{{ row.version }}</strong>
          <span>{{ row.taskTitle }} · {{ row.caseTitle }}</span>
          <span class="err-open">同类错误 {{ row.count }} 次 · 查看批改 →</span>
        </RouterLink>
      </template>
    </el-drawer>

    <el-dialog v-model="joinDialog" title="加入新班级" width="min(420px, 94vw)" @closed="joinError = ''">
      <p class="muted" style="margin-top: 0">输入教师提供的班级加入码即可加入对应课堂。</p>
      <form class="join-ob-form" @submit.prevent="joinClass">
        <el-input v-model="joinCode" aria-label="班级加入码" @input="joinError = ''" placeholder="输入班级加入码" maxlength="32" clearable style="flex: 1" />
        <el-button type="primary" native-type="submit" :loading="joinBusy" :disabled="!joinCode.trim()">加入班级</el-button>
      </form>
      <p v-if="joinError" role="alert" class="join-error">{{ joinError }}</p>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 首页整体锁定在一屏内，内容在卡片内部滚动 */
.home-page {
  height: calc(100vh - 140px);
  min-height: 0;
  overflow: hidden;
  gap: 14px;
}

/* 首页标题紧贴指标卡，去掉标题下的空带 */
.home-page > .teaching-heading {
  margin-bottom: 0 !important;
}

.home-page > .teaching-heading h1 {
  margin-bottom: 0;
}

.home-page > .teaching-heading,
.home-page > .teaching-stats,
.home-page > .teaching-card,
.home-page > .join-onboarding-bar {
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

.join-onboarding-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 14px 20px;
  border-radius: 16px;
  background: #f0f6ff;
  border: 1px solid #c2d7fa;
}
.join-ob-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.join-ob-copy strong {
  font-size: 14.5px;
  color: #174ea6;
}
.join-ob-copy span {
  font-size: 13px;
  color: #3c4043;
}
.join-error { color: #a02920; font-size: 14px; }
.join-ob-form {
  display: flex;
  align-items: center;
  gap: 10px;
}

.home-empty {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 24px 16px;
  text-align: center;
}

.home-empty-art {
  width: 108px;
  height: auto;
  flex: none;
}

.home-empty-text {
  margin: 0;
  color: #5f6368;
  font-size: 13.5px;
}

.home-empty-cta {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 38px;
  padding: 0 18px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-size: 13.5px;
  font-weight: 600;
  text-decoration: none;
  transition: background 0.15s ease;
}

.home-empty-cta:hover {
  background: #d3e3fd;
}

.home-row-cta {
  flex: none;
  height: 32px;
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

.home-row-cta:hover {
  background: #d3e3fd;
}

.todo-row {
  align-items: center;
}
.todo-main {
  min-width: 0;
  flex: 1;
}
.todo-title-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.todo-meta {
  margin: 4px 0 0 !important;
}
.due-pill {
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
}
.due-pill.danger { background: #fce8e6; color: #b3261e; }
.due-pill.warn { background: #fef7e0; color: #b06000; }
.due-pill.info { background: #e8f0fe; color: #174ea6; }
.due-pill.neutral { background: #f1f3f4; color: #5f6368; }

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
  box-sizing: border-box;
  height: 64px;
  margin: -24px -24px 12px;
  padding: 0 24px;
  align-items: center;
}

.home-page .teaching-two > .teaching-card > .teaching-heading h2 {
  margin: 0;
}

.home-page .recent-board > .teaching-heading {
  background: #e8f0fe;
}

.home-page .recent-board > .teaching-heading h2 {
  color: #1967d2;
}

.home-page .recent-board .mf-lock-pills {
  background: rgba(255, 255, 255, 0.55);
}

.home-page .recent-board .mf-lock-pill {
  color: #174ea6;
}

.home-page .recent-board .mf-lock-pill:hover {
  color: #0b57d0;
}

.home-page .recent-board .mf-lock-pill.active {
  background: #ffffff;
  color: #0b57d0;
  box-shadow: 0 1px 2px rgba(60, 64, 67, 0.3);
}

.home-page .recent-board .mf-lock-count {
  background: #d3e3fd;
  color: #0b57d0;
}

.home-page .message-board > .teaching-heading {
  background: #f3e8fd;
}

.home-page .message-board > .teaching-heading h2 {
  color: #681da8;
}

.home-all-link {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 14px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #ffffff;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 500;
  text-decoration: none;
  transition: background 0.15s ease, color 0.15s ease;
}

.home-all-link:hover {
  background: #f8f9fa;
  color: #174ea6;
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
    height: 60px;
    margin: -18px -18px 12px;
    padding: 0 18px;
  }

  .err-bar-grid {
    grid-template-columns: 1fr;
    overflow: visible;
  }

  .top-errors-card {
    max-height: none;
    overflow: visible;
  }
}

.top-errors-card {
  padding: 16px 20px;
  max-height: 215px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.err-summary-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 3px 10px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #5f6368;
}
.err-bar-grid {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding-right: 4px;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr));
  gap: 10px 20px;
  align-content: start;
}
.err-bar-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
}
.err-bar-top {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  min-width: 0;
}
.err-rank {
  font-size: 11.5px;
  font-weight: 700;
  color: #80868b;
}
.err-cat {
  flex: none;
  font-size: 11.5px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 999px;
}
.err-cat.tone-blue { background: #e8f0fe; color: #174ea6; }
.err-cat.tone-purple { background: #f3e8fd; color: #681da8; }
.err-cat.tone-amber { background: #fef7e0; color: #b06000; }
.err-cat.tone-teal { background: #e4f7fb; color: #007b83; }
.err-reason {
  flex: 1;
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  color: #1f1f1f;
}
.err-count {
  flex: none;
  font-size: 12.5px;
  color: #1f1f1f;
}
.err-count small {
  font-weight: 500;
  color: #5f6368;
}
.err-track {
  height: 7px;
  border-radius: 999px;
  background: #eef2f6;
  overflow: hidden;
}
.err-fill {
  display: block;
  height: 100%;
  border-radius: 999px;
  transition: width 0.35s ease;
}
.err-fill.tone-blue { background: linear-gradient(90deg, #4285f4, #1a73e8); }
.err-fill.tone-purple { background: linear-gradient(90deg, #a142f4, #7627bb); }
.err-fill.tone-amber { background: linear-gradient(90deg, #fbbc04, #e37400); }
.err-fill.tone-teal { background: linear-gradient(90deg, #24c1e0, #007b83); }
.err-bar-item {
  min-width: 0;
  text-align: left;
  background: transparent;
  border: 0;
  padding: 6px 8px;
  border-radius: 8px;
  font: inherit;
}
.err-bar-item:enabled { cursor: pointer; }
.err-bar-item:enabled:hover, .source-row:hover { background: #f1f6ff; }
.err-bar-item:focus-visible, .source-row:focus-visible { outline: 2px solid #0b57d0; outline-offset: -2px; }
.err-open { color: #0b57d0; font-size: 13px; }
.source-row { display: grid; gap: 6px; padding: 14px 8px; color: #334155; border-bottom: 1px solid #dde4ee; text-decoration: none; overflow-wrap: anywhere; }
.source-title { margin: 0; line-height: 1.5; }
@media (max-width: 900px) {
  .top-errors-card { max-height: none; overflow: visible; }
  .err-bar-grid { grid-template-columns: 1fr; overflow: visible; }
}
@media (max-height: 760px) {
  .home-page { height: auto; overflow: visible; }
  .home-page .teaching-two { min-height: 320px; }
}
@media (max-width: 600px) {
  .join-ob-form, .join-onboarding-bar { flex-wrap: wrap; max-width: 100%; }
  .join-ob-form .el-input { max-width: 100%; }
}
</style>
