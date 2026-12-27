<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Bell, BookOpen, CheckCircle2, ClipboardList, Users, ChartNoAxesColumn } from 'lucide-vue-next'
import ResearchSummary from './ResearchSummary.vue'
import { isFullScore } from './reportNavigation'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import { isTeacher, useRequest, formatTime, messageRoute } from './shared'

import { useNoticesStore, isUnread, messageGroup } from '../stores/notices'
const notices = useNoticesStore()
const auth = useAuthStore(), router = useRouter(), teacher = isTeacher(), data = ref({})
const { busy, error, run } = useRequest()
const { busy: reading, error: readError, run: markRead } = useRequest()
const recentTitle = teacher ? '最近提交（最多 12 条）' : '最近 8 次提交'
const loaded = ref(false)
const panel = useRoute().query.panel
const leftTab = ref(teacher
  ? (panel === 'recent' ? 'recent' : 'comments')
  : (panel === 'recent' ? 'recent' : 'todo'))
const assignmentsById = computed(() => new Map((data.value.tasks || []).map(t => [String(t.id), t])))
function withSubmissionContext(row) {
  const task = assignmentsById.value.get(String(row.assignmentId))
  const id = row.caseId || row.assignmentCaseId
  const doc = id ? task?.cases?.find(c => String(c.id) === String(id)) : task?.cases?.[0]
  return { ...row, context: [task?.className, doc?.title].filter(Boolean).join(' · ') }
}
const pendingComments = computed(() => (data.value.pendingComments || []).map(withSubmissionContext))
const recentRows = computed(() => {
  const rows = (data.value.recent || []).slice(0, teacher ? 12 : 8)
  return teacher ? rows.map(withSubmissionContext) : rows
})
const joinCode = ref('')
const joinBusy = ref(false)
const joinError = ref('')
const joinCodeValid = computed(() => /^[a-z0-9]{4,32}$/i.test(joinCode.value.trim()))
const joinDialog = ref(false)

import { trainModeMap, taskState, modeName } from './taskPresentation'

const hasClasses = computed(() => (data.value.classes || []).length > 0)

function taskOf(m) {
  if (!m?.taskId || !String(m.type || '').startsWith('TEACHING_')) return null
  return assignmentsById.value.get(String(m.taskId)) || null
}
const cleanMessages = computed(() => notices.clean)
const unreadCount = computed(() => notices.unreadCounts.all)
const messageBoard = ref(null)
const messageList = ref(null)
const sources = { all:'全部', research:'科研任务', teaching:'教学任务', home:'系统消息' }
const expanded = ref(new Set())
function toggleThread(key) {
  if (expanded.value.has(key)) expanded.value.delete(key)
  else expanded.value.add(key)
}
function resetInbox() {
  expanded.value.clear()
  if (messageList.value) messageList.value.scrollTop = 0
}
function selectSource(key) {
  noticeSource.value = key
  resetInbox()
}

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
  const list = [...(data.value.topErrors || [])].sort((a,b) => b.count - a.count).slice(0, 5)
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
      barPct: count > 0 ? count / list[0].count * 100 : 0
    }
  })
})

const needsAnswer = c => c.status !== '已完成' && !isFullScore(c.score)
const taskCaseTotal = t => (t.cases || []).length || 1
const completedCaseCount = t => (t.cases || []).filter(c => !needsAnswer(c)).length
const taskProgressPct = t => Math.round(Math.min(1, completedCaseCount(t) / taskCaseTotal(t)) * 100)
const deadlineState = t => taskState(t, teacher ? 'teacher' : 'student')
const taskIsDone = t => t.status === '已完成'
const taskHasStarted = t => Boolean(t.latest || completedCaseCount(t) > 0)

const pendingTasks = computed(() => {
  const list = (data.value.tasks || []).filter(t =>
    !taskIsDone(t) && (!t.cases?.length || t.cases.some(needsAnswer)) && !deadlineState(t).isExpired)
  return list.sort((a, b) => {
    const aTime = a.deadline ? new Date(a.deadline).getTime() : Number.MAX_SAFE_INTEGER
    const bTime = b.deadline ? new Date(b.deadline).getTime() : Number.MAX_SAFE_INTEGER
    return aTime - bTime
  })
})

const resumeTask = computed(() => {
  if (!pendingTasks.value.length) return null
  const pendingIds = new Set(pendingTasks.value.map(t => String(t.id)))
  const recentTask = (data.value.recent || []).find(a => pendingIds.has(String(a.assignmentId)))
  if (recentTask) {
    const found = pendingTasks.value.find(t => String(t.id) === String(recentTask.assignmentId))
    if (found) return found
  }
  return pendingTasks.value.find(taskHasStarted) || pendingTasks.value[0]
})
const resumeStarted = computed(() => Boolean(resumeTask.value && taskHasStarted(resumeTask.value)))

function formatCompactTime(value) {
  if (!value) return ''
  return new Date(value).toLocaleString('zh-CN', {
    timeZone: 'Asia/Shanghai',
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false
  })
}

function deadlineBadge(t) {
  const meta = deadlineState(t)
  if (meta.isExpired) return { text: meta.badgeText, tone: 'danger' }
  if (!meta.hasDeadline) return { text: '不限时', tone: 'neutral' }
  if (meta.remainingMs <= 24 * 3600 * 1000) return { text: '24小时内截止', tone: 'warn' }
  return { text: `截止 ${formatCompactTime(t.deadline)}`, tone: 'info' }
}

function taskCompletionScore(t) {
  const cases = t.cases || []
  const scores = cases
    .map(c => c.score)
    .filter(score => score !== null && score !== undefined && score !== '')
    .map(Number)
  if (!scores.length) return t.latest?.totalScore ?? null
  if (scores.length === cases.length) return Math.round(scores.reduce((sum, score) => sum + score, 0) / scores.length)
  return t.latest?.totalScore ?? null
}
function completedTaskChip(t) {
  const score = taskCompletionScore(t)
  return { text: score != null ? `已完成 · ${score} 分` : '已完成', tone: 'green' }
}
function messageStatusChip(m) {
  const task = taskOf(m)
  if (!task) return null
  if (taskIsDone(task)) return completedTaskChip(task)
  return deadlineBadge(task)
}
function messageContext(m) {
  const task = taskOf(m)
  if (!task) return ''
  return [task.className, modeName(task.mode)].filter(Boolean).join(' · ')
}
const messageBadges = {
  TEACHING_REMINDER: { text: '截止提醒', tone: 'amber' },
  TEACHING_COMMENT: { text: '教师评语', tone: 'blue' },
  TEACHING_TASK: { text: '新任务', tone: 'green' },
  SUBMISSION: { text: '科研提交', tone: 'amber' },
  COMPLETION: { text: '科研完成', tone: 'green' }
}
const statusTones = { danger: 'red', warn: 'amber', info: 'blue', neutral: 'neutral', green: 'green' }
const quotedCases = list => list.filter(c => c.title).map(c => `《${c.title}》`).join('')
function messageBadge(m) {
  const type = String(m.type || '')
  if (messageBadges[type]) return messageBadges[type]
  const title = String(m.title || '')
  if (type === 'ARBITRATION') {
    return /不予采纳|撤销/.test(title)
      ? { text: '裁定退回', tone: 'red' }
      : { text: '裁定通知', tone: 'purple' }
  }
  if (type === 'TASK') {
    return title.includes('截止')
      ? { text: '科研提醒', tone: 'amber' }
      : { text: '标注任务', tone: 'blue' }
  }
  return null
}
function messageTitle(m) {
  const task = taskOf(m)
  if (task?.title) return task.title
  return String(m.title || '').replace(/^(新任务|任务即将截止|收到教师评语)：/, '')
}
function messageSummary(m) {
  if (teacher) return { head: String(m.content || '').trim(), tail: '' }
  const task = taskOf(m)
  const type = String(m.type || '')
  const cases = task?.cases || []
  if (type === 'TEACHING_COMMENT') {
    const graded = cases.find(c => String(c.submissionId) === String(m.dataId))
    if (graded) {
      const version = graded.version ? ` (V${graded.version})` : ''
      const score = graded.score === null || graded.score === undefined || graded.score === '' ? '' : `· ${graded.score} 分`
      return { head: `案例《${graded.title}》${version}`, tail: score }
    }
  }
  if ((type === 'TEACHING_REMINDER' || type === 'TEACHING_TASK') && cases.length) {
    const pending = cases.filter(needsAnswer)
    if (!pending.length) return { head: `案例${quotedCases(cases)}`, tail: '已全部提交' }
    return {
      head: `案例${quotedCases(pending)}`,
      tail: `尚有 ${pending.length} 个${type === 'TEACHING_REMINDER' ? '未提交' : '待作答'}`
    }
  }
  return { head: String(m.content || '').trim(), tail: '' }
}
function messageSummaryText(m) {
  const { head, tail } = messageSummary(m)
  return [head, tail].filter(Boolean).join(' ')
}
function messageStatus(m) {
  if (String(m.type || '') === 'TEACHING_COMMENT') return null
  const task = taskOf(m)
  if (!task) return null
  const chip = teacher ? deadlineBadge(task) : messageStatusChip(m)
  return chip ? { text: chip.text, tone: statusTones[chip.tone] || 'neutral' } : null
}
function hasMessageFoot(m) {
  return Boolean(isUnread(m) || taskOf(m) || m.taskId || messageAction(m))
}

const noticeSource = ref('all')
const noticeFilter = ref('all')
function toggleUnreadFilter() {
  selectSource('all')
  nextTick(() => messageBoard.value?.scrollIntoView?.({ block:'start', behavior:'smooth' }))
  noticeFilter.value = noticeFilter.value === 'unread' ? 'all' : 'unread'
}
const visibleMessages = computed(() => {
  const threads = notices.threads.filter(t => noticeSource.value === 'all' || t.source === noticeSource.value)
  if (noticeFilter.value !== 'unread') return threads
  return threads.filter(t => t.unread).map(t => ({ ...t, messages: t.messages.filter(isUnread) }))
})

const boards = [
  { key: 'research', title: '科研待办', link: '/tasks', action: '全部科研任务' },
  { key: 'teaching', title: '教学待办', link: teacher ? '/teaching/tasks' : '/learning/tasks', action: '全部教学任务' }
]
const kpis = computed(() => [
  teacher ? { key: 'todo', label: '班级学生', icon: Users, value: data.value.totalStudents || 0, action: () => router.push('/teaching/classes') }
  : { key: 'todo', label: '教学待办', icon: ClipboardList, value: pendingTasks.value.length, active: false, action: () => { leftTab.value = 'todo' } },
  { key: 'rate', label: '任务完成率', icon: CheckCircle2, value: `${data.value.completionRate || 0}%`, active: false, action: teacher ? () => router.push('/teaching/tasks') : null },
  teacher ? { key: 'learned', label: '最新答卷均分', icon: ChartNoAxesColumn, value: data.value.avgScore ?? '—' }
  : { key: 'learned', label: '已学习案例', icon: BookOpen, value: data.value.learnedCases || 0, active: false, action: () => router.push('/learning/cases') },
  { key: 'unread', label: '未读提醒', icon: Bell, value: unreadCount.value, active: noticeFilter.value === 'unread', action: unreadCount.value || noticeFilter.value === 'unread' ? toggleUnreadFilter : null }
])

function studentTaskRoute(t) {
  const nextCase = t.cases?.find(needsAnswer)
  if (nextCase) {
    return {
      path: `/learn/assignment/${t.id}/cases/${nextCase.id}`,
      query: { mode: trainModeMap[t.mode] || 'FULL_GRAPH' }
    }
  }
  return `/learning/tasks/${t.id}`
}
function openPendingTask(t) {
  router.push(deadlineState(t).isExpired ? `/learning/tasks/${t.id}` : studentTaskRoute(t))
}

async function load() {
  await run(async () => {
    const userId = auth.user?.id
    const d = await client.get('/teaching/dashboard')
    if (auth.user?.id !== userId) return
    data.value = d
    notices.tasks = d.tasks || []
    loaded.value = true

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

async function openMessage(m) {
  const task = taskOf(m)
  if (isUnread(m)) {
    await markRead(() => notices.read(m.id))
  }
  let target = messageRoute(m)
  if (!teacher) {
    if (m.type === 'TEACHING_COMMENT' && m.dataId) {
      target = `/learning/submissions/${m.dataId}?focus=comment`
    } else if (task) {
      if (taskIsDone(task)) {
        target = task.latest?.id ? `/learning/submissions/${task.latest.id}?from=home` : `/learning/tasks/${task.id}`
      } else {
        target = deadlineState(task).isExpired ? `/learning/tasks/${task.id}` : studentTaskRoute(task)
      }
    } else if (m.taskId && String(m.type || '').startsWith('TEACHING_')) {
      target = `/learning/tasks/${m.taskId}`
    }
  }
  if (target) router.push(target)
  else await notices.load()
}
async function markAllRead() {
  await markRead(() => notices.readAll(noticeSource.value))
}
function messageAction(m) {
  if (teacher) {
    if (m.type === 'TEACHING_COMMENT' && m.dataId) return '查看评语'
    if (m.type === 'SUBMISSION' && m.taskId) return '去裁定'
    if (m.taskId) return isUnread(m) ? '去处理' : '查看任务'
    return isUnread(m) ? '标为已读' : ''
  }
  const task = taskOf(m)
  if (m.type === 'TEACHING_COMMENT' && m.dataId) return '查看评语'
  if (task) {
    if (taskIsDone(task)) return '查看答卷'
    if (deadlineState(task).isExpired) return '查看详情'
    return taskHasStarted(task) ? '继续作答' : '去作答'
  }
  if (m.taskId && String(m.type || '').startsWith('TEACHING_')) return '查看详情'
  if (m.taskId) return isUnread(m) ? '去处理' : '查看'
  return isUnread(m) ? '标为已读' : ''
}
function refreshInbox() { notices.load() }
onMounted(() => {
  notices.load()
  load()
  window.addEventListener('focus', refreshInbox)
})
onBeforeUnmount(() => window.removeEventListener('focus', refreshInbox))
</script>

<template>
  <div class="teaching-page home-page">
    <header class="student-welcome">
      <div class="student-welcome-copy">
        <h1>{{ auth.user?.realName }}，欢迎回来</h1>
      </div>
      <div v-if="teacher" class="student-welcome-actions">
        <RouterLink v-if="pendingComments.length" class="resume-cta" :to="'/learning/submissions/' + pendingComments[0].id + '?from=comments&focus=write'">开始点评（{{ pendingComments.length }}） →</RouterLink>
        <RouterLink v-else class="resume-cta" to="/teaching/tasks">管理教学任务 →</RouterLink>
      </div>
      <div v-else class="student-welcome-actions">
        <button v-if="resumeTask" type="button" class="resume-cta" @click="openPendingTask(resumeTask)">
          <span class="resume-cta-label">{{ resumeStarted ? '继续上次' : '开始作答' }}：</span>
          <span class="resume-cta-title">{{ resumeTask.title }}</span>
          <span class="resume-cta-arrow" aria-hidden="true">→</span>
        </button>
        <el-button v-if="hasClasses" class="join-outline-btn" @click="joinDialog = true">加入新班级</el-button>
      </div>
    </header>

    <div class="student-kpi-strip" role="group" :aria-label="teacher ? '教学概览' : '学习概览'">
      <component
        :is="kpi.action ? 'button' : 'div'"
        v-for="kpi in kpis"
        :key="kpi.key"
        :type="kpi.action ? 'button' : undefined"
        class="student-kpi"
        :class="[{ 'is-clickable': kpi.action, 'is-active': kpi.active }, `kpi-${kpi.key}`]"
        @click="kpi.action && kpi.action()"
      >
        <span class="student-kpi-label">
          <component :is="kpi.icon" class="student-kpi-icon" :size="16" :stroke-width="1.9" aria-hidden="true" />
          <span class="student-kpi-label-text">{{ kpi.label }}</span>
        </span>
        <strong>{{ !loaded && kpi.key !== 'unread' ? '—' : kpi.value }}</strong>
      </component>
    </div>


    <!-- 新学生未加入任何班级时的首页直接引导条 -->
    <section v-if="!teacher && loaded && !hasClasses" class="join-onboarding-bar">
      <div class="join-ob-copy">
        <strong>还没有加入课堂班级</strong>
        <span>输入教师提供的班级加入码，即可接收课堂任务并同步学习进度。</span>
      </div>
      <form class="join-ob-form" @submit.prevent="joinClass">
        <el-input v-model="joinCode" aria-label="班级加入码" @input="joinError = ''" placeholder="输入班级加入码" maxlength="32" clearable style="width: 220px" />
        <el-button type="primary" native-type="submit" :loading="joinBusy" :disabled="!joinCode.trim()">加入班级</el-button>
      </form>
      <span v-if="joinError" role="alert" class="join-error">{{ joinError }}</span>
    </section>

    <div class="teaching-two">
      <section v-for="board in boards" :key="board.key" class="teaching-card todo-board"
        :class="board.key === 'research' ? 'research-board' : 'recent-board'" :aria-label="board.title">
        <div class="teaching-heading">
          <h2>{{ board.key === 'teaching' && leftTab === 'recent' ? recentTitle : board.title }}</h2>
          <div class="board-heading-actions">
            <button v-if="board.key === 'teaching'" type="button" class="msg-filter-btn" @click="leftTab = leftTab === 'recent' ? (teacher ? 'comments' : 'todo') : 'recent'">
              {{ leftTab === 'recent' ? '返回待办' : recentTitle }}
            </button>
            <RouterLink :to="board.link" class="home-all-link">{{ board.action }} →</RouterLink>
          </div>
        </div>
        <div class="panel-scroll" :key="board.key === 'research' ? board.key : leftTab">
          <ResearchSummary v-if="board.key === 'research'" />
          <div v-else-if="error" class="teaching-error" role="alert">{{ error }} <el-button link type="primary" @click="load">重新加载教学任务</el-button></div>
          <span v-else-if="busy" class="muted" role="status">正在加载教学任务…</span>
          <template v-else-if="!teacher && leftTab === 'todo'">
            <div v-if="!pendingTasks.length" class="home-empty">
              <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
                <rect x="32" y="16" width="56" height="64" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
                <rect x="48" y="9" width="24" height="14" rx="7" fill="#e8f0fe" stroke="#c6dafc" stroke-width="2" />
                <path d="m48 50 8 8 16-18" stroke="#1a73e8" stroke-width="3" stroke-linecap="round" stroke-linejoin="round" />
              </svg>
              <p class="home-empty-text">{{ hasClasses ? '暂无待完成的教学任务' : '加入班级后可查看教学任务' }}</p>
              <RouterLink to="/learning/cases" class="home-empty-cta">前往案例库自选练习 <span aria-hidden="true">→</span></RouterLink>
            </div>
            <article v-for="t in pendingTasks" :key="t.id" class="student-task-row">
              <div class="student-task-main">
                <div class="student-task-head">
                  <h3 class="student-task-title" :title="t.title">{{ t.title }}</h3>
                  <span class="due-pill" :class="deadlineBadge(t).tone">{{ deadlineBadge(t).text }}</span>
                </div>
                <div class="student-task-meta">
                  <span class="student-task-context">{{ t.className }} · {{ modeName(t.mode) }}</span>
                  <span class="student-progress">
                    <span class="student-progress-track" aria-hidden="true">
                      <i class="student-progress-fill" :style="{ width: `${taskProgressPct(t)}%` }" />
                    </span>
                    <span class="student-progress-text">{{ completedCaseCount(t) }} / {{ taskCaseTotal(t) }}</span>
                  </span>
                </div>
              </div>
              <button type="button" class="home-row-cta student-row-cta" @click="openPendingTask(t)">
                {{ taskHasStarted(t) ? '继续作答' : '去作答' }}
              </button>
            </article>
          </template>

          <template v-else-if="teacher && leftTab === 'comments'">
            <p v-if="!pendingComments.length" class="home-empty muted">暂无待点评答卷。</p>
            <div v-for="a in pendingComments" :key="a.id" class="teaching-row comment-row">
              <div><RouterLink :to="`/learning/submissions/${a.id}?from=comments`">{{ a.title }} · {{ a.realName }}</RouterLink>
                <p class="muted">{{ a.context }} · V{{ a.version }} · {{ a.totalScore }} 分</p>
              </div>
              <RouterLink class="home-all-link" :to="`/learning/submissions/${a.id}?from=comments&focus=write`">写评语</RouterLink>
            </div>
          </template>
          <template v-else>
            <div v-if="!recentRows.length" class="home-empty">
              <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
                <rect x="26" y="16" width="68" height="60" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
                <path d="M42 36h36M42 48h36M42 60h22" stroke="#dadce0" stroke-width="2.4" stroke-linecap="round" />
              </svg>
              <p class="home-empty-text">{{ teacher ? '暂无学生提交记录' : '暂无提交记录' }}</p>
            </div>
            <article v-for="a in recentRows" :key="a.id" class="student-recent-row">
              <div class="student-recent-main">
                <RouterLink :to="'/learning/submissions/' + a.id + '?from=home'" class="student-recent-title">{{ a.title }}</RouterLink>
                <p v-if="a.context" class="student-recent-meta">{{ a.context }}</p>
                <p class="student-recent-meta">{{ a.realName || (teacher ? '学生' : '我的作答') }} · V{{ a.version }} · {{ formatTime(a.submittedAt) }}</p>
              </div>
              <strong class="student-recent-score">{{ a.totalScore }} 分</strong>
            </article>
          </template>
        </div>
      </section>

      <section ref="messageBoard" v-loading="reading" class="teaching-card message-board" aria-label="消息提醒">
        <div class="teaching-heading">
          <div class="board-title-wrap">
            <h2>消息提醒</h2>
            <span v-if="notices.unreadCounts[noticeSource]" class="board-unread-count" title="同一任务的同类提醒合并显示">{{ notices.unreadCounts[noticeSource] }} 组未读</span>
          </div>
          <div class="board-heading-actions">
            <button type="button" class="msg-filter-btn" :aria-pressed="noticeFilter === 'unread'"
              @click="noticeFilter = noticeFilter === 'unread' ? 'all' : 'unread'; resetInbox()">只看未读</button>
            <button type="button" class="student-readall" :disabled="!notices.unreadCounts[noticeSource]" @click="markAllRead">
              {{ noticeSource === 'all' ? '全部标为已读' : '本类全部已读' }}
            </button>
          </div>
        </div>

        <div class="notice-sources" role="group" aria-label="按消息来源筛选">
          <button v-for="(label,key) in sources" :key="key" v-show="key !== 'home' || cleanMessages.some(m => messageGroup(m) === 'home')"
            type="button" :aria-pressed="noticeSource===key" @click="selectSource(key)">
            {{ label }} <b v-if="notices.unreadCounts[key]">{{ notices.unreadCounts[key] }}</b>
          </button>
        </div>
        <p v-if="readError" class="teaching-error" role="alert">{{ readError }}</p>
        <button v-if="notices.error" type="button" @click="notices.load()">消息加载失败，点击重试</button>
        <div v-else-if="!visibleMessages.length" class="home-empty">
          <svg class="home-empty-art" viewBox="0 0 120 92" fill="none" aria-hidden="true">
            <rect x="24" y="22" width="72" height="50" rx="10" fill="#f8f9fa" stroke="#dadce0" stroke-width="2" />
            <path d="m27 25 33 23 33-23" stroke="#dadce0" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
            <circle cx="94" cy="24" r="10" fill="#e8f0fe" stroke="#c6dafc" stroke-width="2" />
            <path d="M94 19v10M89 24h10" stroke="#1a73e8" stroke-width="2.2" stroke-linecap="round" />
          </svg>
          <p class="home-empty-text">{{ noticeFilter === 'unread' ? (noticeSource === 'all' ? '暂无未读消息' : '此分类暂无未读消息') : '暂无消息' }}</p>
        </div>
        <div v-else class="message-scroll-wrap">
          <div ref="messageList" class="panel-scroll">
            <div v-for="thread in visibleMessages" :key="thread.key" class="message-thread">
            <article v-for="m in expanded.has(thread.key) ? thread.messages : thread.messages.slice(0,1)" :key="m.id" class="student-notice" :class="{ unread: isUnread(m) }">
              <div class="student-notice-top">
                <span v-if="isUnread(m)" class="student-notice-dot" aria-label="未读" />
                <span class="notice-source" :class="messageGroup(m)">{{ sources[messageGroup(m)] }}</span>
                <span v-if="messageBadge(m)" class="student-notice-badge" :class="`tone-${messageBadge(m).tone}`">{{ messageBadge(m).text }}</span>
                <strong :title="messageTitle(m)">{{ messageTitle(m) }}</strong>
                <time>{{ formatCompactTime(m.createdAt) }}</time>
              </div>
              <p class="student-notice-copy" :title="messageSummaryText(m)"><span class="student-notice-copy-head">{{ messageSummary(m).head }}</span><span v-if="messageSummary(m).tail" class="student-notice-copy-tail">{{ messageSummary(m).tail }}</span></p>
              <div v-if="hasMessageFoot(m)" class="student-notice-foot">
                <span class="student-notice-meta">
                  <template v-if="taskOf(m)">
                    <span class="student-notice-context">{{ messageContext(m) }}</span>
                    <span v-if="messageStatus(m)" class="student-notice-status" :class="`tone-${messageStatus(m).tone}`">{{ messageStatus(m).text }}</span>
                  </template>
                  <span v-else-if="m.taskId && String(m.type || '').startsWith('TEACHING_')" class="student-notice-context">关联任务 #{{ m.taskId }}</span>
                  <span v-else-if="m.taskId" class="student-notice-context">科研任务 #{{ m.taskId }}</span>
                </span>
                <button v-if="isUnread(m)" class="read-one" type="button" @click="markRead(() => notices.readOne(m.id))">标为已读</button>
                <button v-if="messageAction(m) && messageAction(m) !== '标为已读'" type="button" class="msg-jump" @click="openMessage(m)">{{ messageAction(m) }}<span aria-hidden="true">→</span></button>
              </div>
            </article>
            <button v-if="thread.messages.length > 1" class="thread-toggle" type="button"
              :aria-expanded="expanded.has(thread.key)" @click="toggleThread(thread.key)">
              {{ expanded.has(thread.key) ? '收起' : '展开 ' + thread.messages.length + ' 条同类提醒' }}
              <span v-if="thread.unread"> · {{ thread.unread }} 条未读</span>
            </button>
            </div>
          </div>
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
      <p v-if="!topErrorBars.length && loaded" class="muted" style="margin: 0">{{ data.recent?.length ? '最新答卷中没有错误记录。' : '暂无学生提交记录。' }}</p>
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

.home-page {
  min-height: calc(100vh - 112px);
}

.home-page > .teaching-card {
  flex: none;
  min-height: 0;
  overflow-y: auto;
}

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
  border-radius: var(--g-radius-control);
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
  border-radius: var(--g-radius-control);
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

.home-all-link {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 14px;
  border: 1px solid #dadce0;
  border-radius: var(--g-radius-control);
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

.home-page .recent-board .teaching-row > div { flex:0 1 auto; min-width: 0; overflow-wrap: anywhere; }
.home-page .recent-board .teaching-row p { margin: 4px 0 0; }
.home-page .recent-board .teaching-row .home-all-link { flex: none; }



.home-page .msg-jump {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 16px;
  border: 0;
  border-radius: var(--g-radius-control);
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
    height: auto;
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
.err-cat.tone-blue { background: #e8f0fe; color: #1967d2; }
.err-cat.tone-purple { background: #f3e8fd; color: #7627bb; }
.err-cat.tone-amber { background: #fef7e0; color: #b06000; }
.err-cat.tone-teal { background: #e0f2f1; color: #00695c; }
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

/* ── 师生首页：Material 3 / Workspace 中性工作台 ── */
.home-page {
  --home-surface: #ffffff;
  --home-tonal: #f0f4f9;
  --home-border: #e2e8f0;
  --home-text: #1f2937;
  --home-text-secondary: #5f6368;
  --home-accent: #0b57d0;
  --home-accent-hover: #0842a0;
  gap: 12px;
}

.home-page > .student-welcome,
.home-page > .student-kpi-strip,
.home-page > .join-onboarding-bar {
  flex: none;
}

.student-welcome {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.student-welcome h1 {
  margin: 0;
  color: var(--home-text);
  font-size: 24px;
  line-height: 1.35;
  font-weight: 650;
  letter-spacing: -0.01em;
}

.student-welcome-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  flex-wrap: wrap;
  min-width: 0;
}

.resume-cta {
  text-decoration: none;
  display: inline-flex;
  align-items: center;
  max-width: min(420px, 56vw);
  height: 40px;
  padding: 0 16px;
  border: 0;
  border-radius: var(--g-radius-control);
  background: var(--home-accent);
  color: #ffffff;
  font-family: inherit;
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: 0 1px 2px rgba(11, 87, 208, 0.24);
  transition: background 0.15s ease, box-shadow 0.15s ease;
  white-space: nowrap;
}

.resume-cta:hover {
  background: var(--home-accent-hover);
  box-shadow: 0 2px 6px rgba(11, 87, 208, 0.24);
}

.resume-cta-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
}

.resume-cta-arrow {
  flex: none;
  margin-left: 6px;
}

.join-outline-btn.el-button {
  height: 40px;
  padding: 0 18px;
  border-radius: var(--g-radius-control);
  border-color: #dadce0;
  background: #ffffff;
  color: #3c4043;
  font-family: inherit;
  font-size: 13.5px;
  font-weight: 500;
}

.join-outline-btn.el-button:hover,
.join-outline-btn.el-button:focus {
  border-color: #c4c7c5;
  background: #f8fafc;
  color: var(--home-text);
}

.student-kpi-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  overflow: hidden;
  border: 1px solid var(--home-border);
  border-radius: 14px;
  background: var(--home-surface);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03);
}

.student-kpi {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
  padding: 14px 20px;
  border: 0;
  background: transparent;
  color: var(--home-text-secondary);
  font-family: inherit;
  text-align: left;
}

.student-kpi::after {
  content: "";
  position: absolute;
  inset: 4px;
  border-radius: 10px;
  background: transparent;
  pointer-events: none;
  transition: background 0.15s ease;
}

.student-kpi > * {
  position: relative;
  z-index: 1;
}

.student-kpi + .student-kpi::before {
  content: "";
  position: absolute;
  left: 0;
  top: 14px;
  bottom: 14px;
  width: 1px;
  background: var(--home-border);
}

.student-kpi-label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  color: var(--home-text-secondary);
  font-size: 13px;
  font-weight: 500;
}

.student-kpi-label-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.student-kpi-icon {
  flex: none;
  width: 28px;
  height: 28px;
  padding: 6px;
  border-radius: 9px;
  box-sizing: border-box;
  background: var(--home-tonal);
}

.student-kpi.kpi-todo .student-kpi-icon { color: #0b57d0; background: #e8f0fe; }
.student-kpi.kpi-rate .student-kpi-icon { color: #137333; background: #e6f4ea; }
.student-kpi.kpi-learned .student-kpi-icon { color: #b06000; background: #fef7e0; }
.student-kpi.kpi-unread .student-kpi-icon { color: #b3261e; background: #fce8e6; }

.student-kpi strong {
  flex: none;
  color: var(--home-text);
  font-size: 22px;
  line-height: 1.1;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.student-kpi.is-clickable {
  cursor: pointer;
}

.student-kpi.is-clickable:hover::after {
  background: var(--home-tonal);
}

.student-kpi.is-active::after,
.student-kpi.is-active:hover::after {
  background: #eef4ff;
}

.student-kpi.is-active .student-kpi-label,
.student-kpi.is-active .student-kpi-icon,
.student-kpi.is-active strong {
  color: var(--home-accent);
}

.student-kpi.is-active .student-kpi-icon {
  background: #dbe7ff;
}

.home-page .join-onboarding-bar {
  border-color: var(--home-border);
  border-radius: 14px;
  background: var(--home-surface);
}

.home-page .join-ob-copy strong {
  color: var(--home-text);
}

.home-page .teaching-two {
  flex: none;
  min-height: 0;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  align-items: stretch;
}

.home-page .teaching-two > .teaching-card {
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 20px;
  border: 1px solid var(--home-border);
  border-radius: 14px;
  background: var(--home-surface);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03);
}

.home-page .teaching-two > .teaching-card > .teaching-heading {
  flex: none;
  box-sizing: border-box;
  min-height: 52px;
  margin: -20px -20px 12px;
  padding: 0 20px;
  align-items: center;
  border-bottom: 1px solid var(--home-border);
  background: transparent;
}

.home-page .teaching-two > .teaching-card > .teaching-heading h2 {
  margin: 0;
  color: var(--home-text);
  font-size: 16px;
  font-weight: 600;
}

.home-page .home-all-link {
  height: 30px;
  padding: 0 12px;
  border-color: var(--home-border);
  color: var(--home-accent);
  font-size: 12.5px;
}

.home-page .home-all-link:hover {
  background: var(--home-tonal);
  color: var(--home-accent);
}

.home-page .todo-board > .panel-scroll {
  max-height: 248px;
  min-height: 160px;
  gap: 0;
  padding-right: 2px;
}

.student-task-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 13px 14px;
  border: 1px solid var(--home-border);
  border-radius: 12px;
  background: #ffffff;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.student-task-row:hover {
  border-color: #cbd5e1;
  background: #fcfdff;
}

.student-task-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.student-task-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-width: 0;
}

.student-task-title {
  flex: 1;
  min-width: 0;
  margin: 0;
  color: var(--home-text);
  font-size: 15px;
  font-weight: 600;
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
}

.student-task-head .due-pill {
  flex: none;
  margin-top: 1px;
  white-space: nowrap;
}

.student-task-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
}

.student-task-context {
  min-width: 0;
  overflow: hidden;
  color: var(--home-text-secondary);
  font-size: 12.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.student-progress {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.student-progress-track {
  width: 72px;
  height: 4px;
  overflow: hidden;
  border-radius: 999px;
  background: #e8edf3;
}

.student-progress-fill {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--home-accent);
  transition: width 0.25s ease;
}

.student-progress-text {
  min-width: 32px;
  color: var(--home-text-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  text-align: right;
  white-space: nowrap;
}

.home-page .student-row-cta {
  flex: none;
  min-width: 84px;
  height: 34px;
  padding: 0 14px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--g-radius-control);
  background: #e8f0fe;
  color: var(--home-accent);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}

.home-page .student-row-cta:hover {
  background: #d3e3fd;
}

.student-recent-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 14px;
  border: 1px solid var(--home-border);
  border-radius: 12px;
  background: #ffffff;
}

.student-recent-main {
  flex: 1;
  min-width: 0;
}

.student-recent-title {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  color: var(--home-text);
  font-size: 15px;
  font-weight: 600;
  line-height: 1.45;
  overflow-wrap: anywhere;
  text-decoration: none;
}

.student-recent-title:hover {
  color: var(--home-accent);
}

.student-recent-meta {
  overflow-wrap: anywhere;
  margin: 4px 0 0;
  color: var(--home-text-secondary);
  font-size: 12.5px;
  line-height: 1.4;
}

.student-recent-score {
  flex: none;
  color: var(--home-text);
  font-size: 15px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.board-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.board-unread-count {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: var(--home-accent);
  font-size: 11.5px;
  font-weight: 600;
  white-space: nowrap;
}

.board-heading-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.msg-filter-btn {
  height: 28px;
  padding: 0 10px;
  border: 0;
  border-radius: var(--g-radius-control);
  background: var(--home-tonal);
  color: var(--home-text-secondary);
  font-family: inherit;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.msg-filter-btn:hover {
  background: #e2e8f0;
  color: var(--home-text);
}

.student-readall {
  height: 28px;
  padding: 0 11px;
  border: 1px solid var(--home-border);
  border-radius: var(--g-radius-control);
  background: #ffffff;
  color: var(--home-text-secondary);
  font-family: inherit;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
}

.student-readall:hover {
  background: var(--home-tonal);
  color: var(--home-text);
}

.message-scroll-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.home-page .message-scroll-wrap > .panel-scroll {
  flex: 1;
  min-height: 0;
  gap: 10px;
  padding-right: 2px;
  padding-bottom: 28px;
}



.home-page .message-board > .home-empty {
  flex: 1;
}

.student-notice {
  padding: 12px 14px;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  background: #ffffff;
}

.student-notice.unread {
  border-color: #d2e3fc;
  background: #f8fbff;
}

.student-notice-top {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.student-notice-dot {
  flex: none;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #0b57d0;
}

.student-notice-badge {
  flex: none;
  height: 20px;
  padding: 0 7px;
  border-radius: 6px;
  background: var(--tone-bg, #e8f0fe);
  color: var(--tone-fg, #1967d2);
  font-size: 11.5px;
  font-weight: 600;
  line-height: 20px;
  white-space: nowrap;
}

.student-notice-top strong {
  flex: 1;
  min-width: 0;
  color: #1f2937;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.student-notice-top time {
  flex: none;
  color: #80868b;
  font-size: 11.5px;
  white-space: nowrap;
}

.student-notice-copy {
  display: flex;
  align-items: baseline;
  gap: 5px;
  min-width: 0;
  margin: 6px 0 0;
  color: #3c4043;
  font-size: 13px;
  line-height: 1.5;
}

.student-notice-copy-head {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.student-notice-copy-tail {
  flex: none;
  white-space: nowrap;
}

.student-notice-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 8px;
}

.student-notice-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  overflow: hidden;
}

.student-notice-context {
  min-width: 0;
  overflow: hidden;
  color: #5f6368;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.student-notice-status {
  flex: none;
  color: var(--tone-fg, #5f6368);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
}

.student-notice-status::before {
  content: "·";
  margin-right: 6px;
  color: #9aa0a6;
}

.student-notice .msg-jump {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 26px;
  padding: 0 10px;
  border: 0;
  border-radius: var(--g-radius-control);
  background: #e8f0fe;
  color: #0b57d0;
  font-family: inherit;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease;
}

.student-notice .msg-jump:hover {
  background: #d3e3fd;
}

@media (max-width: 900px) {
  .home-page .teaching-two {
    grid-template-columns: minmax(0,1fr);
  }

  .home-page .teaching-two > .teaching-card {
    padding: 18px;
  }

  .home-page .teaching-two > .teaching-card > .teaching-heading {
    min-height: 56px;
    margin: -18px -18px 12px;
    padding: 0 18px;
  }

  .student-welcome {
    align-items: flex-start;
  }
}

@media (max-width: 1100px) {
  .student-kpi { flex-direction: column; align-items: flex-start; padding: 10px 14px; gap: 6px; }
}
@media (max-width: 700px) {
  .home-page .teaching-two > .teaching-card > .teaching-heading {
    height: auto;
    min-height: 52px;
    padding-block: 8px;
    gap: 6px;
  }
  .student-kpi-strip {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .student-kpi:nth-child(3)::before {
    display: none;
  }

  .student-kpi:nth-child(n+3) {
    border-top: 1px solid var(--home-border);
  }

  .student-welcome {
    flex-direction: column;
    align-items: stretch;
  }

  .student-welcome-actions {
    justify-content: flex-start;
  }

  .resume-cta {
    flex: 1;
    min-width: 0;
    max-width: none;
  }
}
.home-page .teaching-two > .teaching-card {border-radius:7px}
.home-page .recent-board .comment-row {justify-content:flex-start;gap:12px;margin:0}
.home-page .err-bar-grid {grid-template-columns:1fr}
.home-page .teaching-two > .teaching-card { min-width:0 }
.home-page .teaching-two > .teaching-card > .teaching-heading { flex-wrap:wrap; gap:8px; padding-block:8px; justify-content:space-between }
.home-page .recent-board .student-task-row,
.home-page .recent-board .student-recent-row,
.home-page .recent-board .comment-row { flex:none; padding:10px 4px; min-height:76px; border:0; border-radius:0; border-bottom:1px solid #edf0f4; box-sizing:border-box }
.home-page .recent-board .panel-scroll > :last-child { border-bottom:0 }
.home-page .research-board > .panel-scroll { min-height:0 }
.home-page .message-board { grid-column:1 / -1; scroll-margin-top:16px }
.home-page .message-scroll-wrap { max-height: min(60vh,620px); flex:auto }
.home-page .message-scroll-wrap > .panel-scroll { flex:auto; gap:0; padding:0 }
.notice-sources { display:flex; gap:6px; border-bottom:1px solid #dee5ef; margin:0; flex-wrap:wrap }
.notice-sources button { color:#536580; background:transparent; border:0; cursor:pointer; font:inherit; font-size:13px; display:flex; align-items:center; gap:6px; padding:8px 10px; border-bottom:2px solid transparent }
.notice-sources button[aria-pressed=true] { border-color:var(--home-accent); background:transparent; color:var(--home-accent) }
.notice-sources b { font-size:12px; background:#e7f0ff; color:#1555aa; padding:0 6px; border-radius:10px }
.msg-filter-btn[aria-pressed=true] { color:#0b57d0; background:#dceaff; font-weight:600 }
.student-readall:disabled { color:#858d9b; cursor:default; background:white }
.message-thread { border-bottom:1px solid var(--home-border) }
.message-thread:last-child { border-bottom:0 }
.student-notice { border:0; border-radius:0; padding:12px 10px }
.student-notice:not(.unread) .student-notice-top strong { font-weight:400; color:#536174 }
.student-notice:hover { background:#f3f7fc }
.notice-source { font-size:12px; font-weight:600; color:#536174; white-space:nowrap }
.notice-source.research { color:#1054a3 }
.notice-source.teaching { color:#006956 }
.student-notice-foot .student-notice-meta { margin-right:auto }
.read-one, .thread-toggle { font:inherit; font-size:13px; color:#1859a6; background:none; border:0; cursor:pointer; white-space:nowrap }
.thread-toggle { padding:6px 12px 10px }
.read-one:hover,.thread-toggle:hover { text-decoration:underline }
@media(min-width:901px) {
  .student-notice { display:grid; grid-template-columns:minmax(0,1fr) auto; gap:4px 16px; align-items:center }
  .student-notice-top { grid-column:1 / -1 }
  .student-notice-foot, .student-notice-copy { margin:0 }
  .student-notice-meta { max-width:260px }
}
@media(max-width:600px) {
  .student-notice-top { flex-wrap:wrap }
  .student-notice-top strong { order:1; flex-basis:100%; white-space:normal }
  .student-notice-top time { margin-left:auto }
  .student-notice-foot { flex-wrap:wrap }
  .notice-sources button { padding:8px 6px }
  .board-heading-actions { flex-wrap:wrap }
}
@media(min-width:901px){

  .home-page .err-bar-item {display:grid;grid-template-columns:minmax(0,1fr) minmax(0,1fr) 130px;align-items:center;gap:16px}
}

</style>
