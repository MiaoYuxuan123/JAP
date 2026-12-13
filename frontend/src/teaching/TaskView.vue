<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../api/client'
import { saveBlobAs } from '../utils/saveFile'
import {
  compareByDeadlineUrgency,
  formatShortDeadline,
  resolveTaskDeadlineMeta
} from '../utils/taskDeadline'
import { isTeacher, useRequest, modeLabels } from './shared'
import { buildReviewDeck } from './diagnosticEngine'
import MistakeReviewPanel from './MistakeReviewPanel.vue'

const route = useRoute()
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const tasks = ref([])
const reviewCenterCases = ref([])
const reviewCenterRecords = ref({})
const classes = ref([])
const materials = ref([])
const legacyTasks = ref([])

const tab = ref(route.query.tab === 'mistakes' && !teacher ? 'mistakes' : 'tasks')
const quickLock = ref(resolveInitialLock())
const sortBy = ref('deadlineUrgent')
const query = ref('')
const visible = ref(false)
const preview = ref(null)
const page = ref(1)
const pageSize = 10

const form = reactive({
  title: '',
  description: '',
  classId: null,
  materialId: null,
  materialIds: [],
  mode: 'FULL_GRAPH',
  deadline: '',
  allowRetry: true,
  id: null
})

const trainMode = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

function resolveInitialLock() {
  const s = String(route.query.status || '')
  if (teacher) {
    if (['active', 'attention', 'archived'].includes(s)) return s
    return 'all'
  }
  if (s === 'completed' || s === 'done') return 'done'
  if (s === 'pending' || s === 'todo') return 'todo'
  if (s === 'urgent') return 'urgent'
  if (s === 'ended') return 'ended'
  return 'all'
}

watch(() => route.query.tab, (value) => {
  if (!teacher) tab.value = value === 'mistakes' ? 'mistakes' : 'tasks'
})

watch(() => route.query.status, () => {
  quickLock.value = resolveInitialLock()
})

function switchTab(nextTab) {
  tab.value = nextTab
  router.replace({
    query: {
      ...route.query,
      tab: nextTab === 'mistakes' ? 'mistakes' : undefined
    }
  })
}

function setQuickLock(nextLock) {
  quickLock.value = nextLock
  const statusMap = teacher
    ? { all: undefined, active: 'active', attention: 'attention', archived: 'archived' }
    : { all: undefined, todo: 'pending', urgent: 'urgent', done: 'completed', ended: 'ended' }
  const nextStatus = statusMap[nextLock]
  if (route.query.status !== nextStatus) {
    router.replace({ query: { ...route.query, status: nextStatus } })
  }
}

function resolveTeachingDeadlineMeta(t) {
  if (!teacher && t.status === '已完成') {
    return {
      urgency: 'completed',
      badgeText: '已完成',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '全部文书已完成',
      hasDeadline: Boolean(t.deadline),
      isExpired: false,
      isUrgentOrSoon: false,
      remainingMs: Number.POSITIVE_INFINITY,
      timestamp: t.deadline ? new Date(t.deadline).getTime() : Number.POSITIVE_INFINITY
    }
  }
  if (t.archived) {
    return {
      urgency: 'expired',
      badgeText: '班级已归档',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '历史记录已保留',
      hasDeadline: Boolean(t.deadline),
      isExpired: true,
      isUrgentOrSoon: false,
      remainingMs: Number.NEGATIVE_INFINITY,
      timestamp: t.deadline ? new Date(t.deadline).getTime() : 0
    }
  }
  const meta = resolveTaskDeadlineMeta({ deadline: t.deadline, status: '进行中' })
  if (t.overdue && !meta.isExpired) {
    return {
      ...meta,
      urgency: 'expired',
      badgeText: '已截止',
      isExpired: true,
      isUrgentOrSoon: false
    }
  }
  return meta
}

const enrichedTasks = computed(() =>
  tasks.value.map((t) => {
    const deadlineMeta = resolveTeachingDeadlineMeta(t)
    const cases = t.cases || []
    const caseCount = t.caseCount || cases.length || 1
    const doneCaseCount = cases.filter((c) => c.status === '已完成').length
    const isCompleted = !teacher && t.status === '已完成'
    const isEnded = !teacher && !isCompleted && (t.archived || deadlineMeta.isExpired)
    const isActionableTodo = !teacher && !isCompleted && !isEnded
    const isAttention = !t.archived && (deadlineMeta.isUrgentOrSoon || deadlineMeta.isExpired)
    const studentPct = isCompleted ? 100 : Math.min(100, Math.round((doneCaseCount / Math.max(caseCount, 1)) * 100))
    const totalStudents = Number(t.totalStudents || 0)
    const completedStudents = Number(t.completedStudents || 0)
    const teacherPct = totalStudents > 0 ? Math.min(100, Math.round((completedStudents / totalStudents) * 100)) : 0
    return {
      ...t,
      cases,
      caseCount,
      doneCaseCount,
      deadlineMeta,
      isCompleted,
      isEnded,
      isActionableTodo,
      isAttention,
      studentPct,
      totalStudents,
      completedStudents,
      teacherPct
    }
  })
)

const todoCount = computed(() => enrichedTasks.value.filter((t) => t.isActionableTodo).length)
const urgentCount = computed(() => enrichedTasks.value.filter((t) => t.isActionableTodo && t.deadlineMeta.isUrgentOrSoon).length)
const doneCount = computed(() => enrichedTasks.value.filter((t) => t.isCompleted).length)
const endedCount = computed(() => enrichedTasks.value.filter((t) => t.isEnded).length)

const teacherActiveCount = computed(() => enrichedTasks.value.filter((t) => !t.archived && !t.deadlineMeta.isExpired).length)
const teacherAttentionCount = computed(() => enrichedTasks.value.filter((t) => t.isAttention).length)
const teacherArchivedCount = computed(() => enrichedTasks.value.filter((t) => t.archived).length)

const filtered = computed(() => {
  let rows = enrichedTasks.value
  if (teacher) {
    if (quickLock.value === 'active') rows = rows.filter((t) => !t.archived && !t.deadlineMeta.isExpired)
    else if (quickLock.value === 'attention') rows = rows.filter((t) => t.isAttention)
    else if (quickLock.value === 'archived') rows = rows.filter((t) => t.archived)
  } else {
    if (quickLock.value === 'todo') rows = rows.filter((t) => t.isActionableTodo)
    else if (quickLock.value === 'urgent') rows = rows.filter((t) => t.isActionableTodo && t.deadlineMeta.isUrgentOrSoon)
    else if (quickLock.value === 'done') rows = rows.filter((t) => t.isCompleted)
    else if (quickLock.value === 'ended') rows = rows.filter((t) => t.isEnded)
  }

  const kw = query.value.trim().toLowerCase()
  if (kw) {
    rows = rows.filter((t) => `${t.title || ''} ${t.className || ''}`.toLowerCase().includes(kw))
  }

  return [...rows].sort((a, b) => {
    if (sortBy.value === 'deadlineUrgent') {
      return compareByDeadlineUrgency(a.deadlineMeta, b.deadlineMeta, a.createdAt || a.id, b.createdAt || b.id)
    }
    return sortBy.value === 'idAsc' ? Number(a.id) - Number(b.id) : Number(b.id) - Number(a.id)
  })
})

const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))

watch([query, quickLock, sortBy, tab], () => {
  page.value = 1
})

watch(() => filtered.value.length, (len) => {
  const maxPage = Math.max(1, Math.ceil(len / pageSize))
  if (page.value > maxPage) page.value = maxPage
})

// 错题复习计数：与批改报告完全共用 buildReviewDeck 统一归并口径
const pendingReviewCount = computed(() =>
  buildReviewDeck(reviewCenterCases.value, reviewCenterRecords.value).summary.needReviewCount
)

function handleReviewRecorded({ reviewKey, record }) {
  if (!reviewKey || !record) return
  reviewCenterRecords.value = {
    ...reviewCenterRecords.value,
    [reviewKey]: record
  }
}

function clearTaskFilters() {
  query.value = ''
  setQuickLock('all')
}

function statusPillClass(t) {
  if (t.archived || t.isEnded) return 'status-wait'
  if (teacher) return t.deadlineMeta.isExpired ? 'status-wait' : 'status-subtle'
  if (t.isCompleted) return 'status-done'
  return t.deadlineMeta.isUrgentOrSoon ? 'status-progress' : 'status-subtle'
}

function statusPillLabel(t) {
  if (t.archived) return '已归档'
  if (teacher) return t.deadlineMeta.isExpired ? '已截止' : '进行中'
  if (t.isEnded) return '已截止'
  return t.status || '待完成'
}

function openTaskDetail(t) {
  router.push(`${teacher ? '/teaching' : '/learning'}/tasks/${t.id}`)
}

async function load() {
  await run(async () => {
    tasks.value = await client.get('/teaching/assignments')
    if (teacher) {
      [classes.value, materials.value, legacyTasks.value] = await Promise.all([
        client.get('/teaching/classes'),
        client.get('/teaching/materials'),
        client.get('/teaching/legacy-assignments')
      ])
    } else {
      const center = await client.get('/teaching/mistakes/review-center')
      reviewCenterCases.value = center?.cases || []
      reviewCenterRecords.value = center?.reviews || {}
    }
  })
}

function create() {
  Object.assign(form, {
    title: '',
    description: '',
    classId: classes.value.find((c) => !c.archived)?.id,
    materialId: null,
    materialIds: [],
    mode: 'FULL_GRAPH',
    deadline: '',
    allowRetry: true,
    id: null
  })
  preview.value = null
  visible.value = true
}

function republish(t) {
  create()
  const ids = (t.cases || []).map((c) => c.materialId).filter(Boolean)
  Object.assign(form, {
    title: t.title,
    description: t.description || '',
    materialIds: ids.length ? ids : (t.materialId ? [t.materialId] : []),
    mode: ({ ELEMENT_QUIZ: 'LABEL', RELATION_PUZZLE: 'RELATION' })[t.trainingMode] || t.mode || 'FULL_GRAPH'
  })
}

function edit(t) {
  Object.assign(form, t, {
    deadline: t.deadline
      ? new Date(t.deadline).toLocaleString('sv-SE', { timeZone: 'Asia/Shanghai' }).replace(' ', 'T').slice(0, 16)
      : ''
  })
  preview.value = null
  visible.value = true
}

async function prepare() {
  await run(async () => {
    preview.value = await client.get(`/teaching/materials/${form.materialIds[0]}`)
    preview.value.selectedCount = form.materialIds.length
  })
}

async function save() {
  await run(async () => {
    if (form.id) await client.put(`/teaching/assignments/${form.id}`, form)
    else await client.post('/teaching/assignments', { ...form, materialIds: form.materialIds })
    visible.value = false
    ElMessage.success(form.id ? '任务已更新' : '任务已发布给当前班级成员')
  })
  await load()
}

async function supplement(t) {
  await run(async () => {
    await client.post(`/teaching/assignments/${t.id}/supplement`)
    ElMessage.success('已向新成员补发')
  })
  await load()
}

async function download(t) {
  await run(async () => {
    const blob = await client.get(`/teaching/assignments/${t.id}/export`, { responseType: 'blob', timeout: 60000 })
    if (blob.type?.includes('json')) {
      const result = JSON.parse(await blob.text())
      throw new Error(result.message || '导出失败')
    }
    await saveBlobAs(blob, `教学任务-${t.id}.zip`, { usePicker: false })
    ElMessage.success('导出文件已下载')
  })
}

function handleTeacherCommand(cmd, t) {
  if (cmd === 'edit') edit(t)
  else if (cmd === 'supplement') supplement(t)
  else if (cmd === 'download') download(t)
}

onMounted(load)
</script>

<template>
  <div class="mf-task-hub" v-loading="busy">
    <header class="mf-hub-header">
      <h1 class="mf-page-title">{{ teacher ? '任务管理' : '我的任务' }}</h1>

      <div class="hub-header-right">
        <div v-if="!teacher" class="mf-lock-pills" role="tablist" aria-label="栏目切换">
          <button
            type="button"
            role="tab"
            class="mf-lock-pill"
            :class="{ active: tab === 'tasks' }"
            :aria-selected="tab === 'tasks'"
            @click="switchTab('tasks')"
          >
            实训任务
            <span class="mf-lock-count">{{ enrichedTasks.length }}</span>
          </button>
          <button
            type="button"
            role="tab"
            class="mf-lock-pill"
            :class="{ active: tab === 'mistakes', 'is-urgent': pendingReviewCount > 0 }"
            :aria-selected="tab === 'mistakes'"
            @click="switchTab('mistakes')"
          >
            错题复习
            <span class="mf-lock-count">{{ pendingReviewCount }}</span>
          </button>
        </div>

        <button v-if="teacher" type="button" class="mf-cta-btn" @click="create">
          ＋ 发布教学任务
        </button>
      </div>
    </header>

    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>

    <!-- 视图一：教学任务列表 -->
    <template v-if="teacher || tab === 'tasks'">
      <section class="mf-quick-bar">
        <div v-if="teacher" class="mf-lock-pills" role="tablist" aria-label="任务状态快速锁定">
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'all' }" @click="setQuickLock('all')">
            全部任务 <span class="mf-lock-count">{{ enrichedTasks.length }}</span>
          </button>
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'active' }" @click="setQuickLock('active')">
            进行中 <span class="mf-lock-count">{{ teacherActiveCount }}</span>
          </button>
          <button type="button" class="mf-lock-pill is-urgent" :class="{ active: quickLock === 'attention' }" @click="setQuickLock('attention')">
            临期 / 已截止 <span class="mf-lock-count">{{ teacherAttentionCount }}</span>
          </button>
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'archived' }" @click="setQuickLock('archived')">
            已归档 <span class="mf-lock-count">{{ teacherArchivedCount }}</span>
          </button>
        </div>

        <div v-else class="mf-lock-pills" role="tablist" aria-label="任务快速锁定">
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'all' }" @click="setQuickLock('all')">
            全部任务 <span class="mf-lock-count">{{ enrichedTasks.length }}</span>
          </button>
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'todo' }" @click="setQuickLock('todo')">
            待完成 <span class="mf-lock-count">{{ todoCount }}</span>
          </button>
          <button type="button" class="mf-lock-pill is-urgent" :class="{ active: quickLock === 'urgent' }" @click="setQuickLock('urgent')">
            即将截止 <span class="mf-lock-count">{{ urgentCount }}</span>
          </button>
          <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'done' }" @click="setQuickLock('done')">
            已完成 <span class="mf-lock-count">{{ doneCount }}</span>
          </button>
          <button
            v-if="endedCount > 0 || quickLock === 'ended'"
            type="button"
            class="mf-lock-pill"
            :class="{ active: quickLock === 'ended' }"
            @click="setQuickLock('ended')"
          >
            已结束 <span class="mf-lock-count">{{ endedCount }}</span>
          </button>
        </div>

        <div class="mf-quick-controls">
          <el-input
            v-model="query"
            clearable
            placeholder="搜索任务名称或班级..."
            aria-label="搜索任务名称或班级"
            style="width: 220px"
          />
          <el-select v-model="sortBy" style="width: 164px" aria-label="排序方式">
            <el-option label="按截止时间优先" value="deadlineUrgent" />
            <el-option label="最新发布优先" value="idDesc" />
            <el-option label="最早发布优先" value="idAsc" />
          </el-select>
        </div>
      </section>

      <section v-if="paged.length" class="mf-task-list">
        <article
          v-for="t in paged"
          :key="t.id"
          class="mf-task-card"
          :class="[`urgency-${t.deadlineMeta.urgency}`, { 'is-student-card': !teacher }]"
        >
          <div class="mf-task-main">
            <div class="mf-task-head">
              <span class="task-mode-tag">{{ modeLabels[t.mode] || t.mode }}</span>
              <span class="task-status-tag" :class="statusPillClass(t)">
                {{ statusPillLabel(t) }}
              </span>
              <h3 class="mf-task-title task-card-title" @click="openTaskDetail(t)">
                {{ t.title }}
              </h3>
            </div>

            <div class="task-meta-row">
              <span class="task-class-label">{{ t.className }}</span>
              <span class="task-meta-sep" aria-hidden="true">·</span>
              <span class="task-case-count">共 <b>{{ t.caseCount }}</b> 篇裁判文书</span>
              <template v-if="teacher">
                <span class="task-meta-sep" aria-hidden="true">·</span>
                <span class="task-avg-score">最新均分 <b>{{ Number(t.avgScore || 0).toFixed(1) }}</b></span>
              </template>
            </div>

            <div class="task-progress-row">
              <div class="task-progress-track" aria-hidden="true">
                <div
                  class="task-progress-fill"
                  :class="{ done: teacher ? (t.totalStudents > 0 && t.completedStudents >= t.totalStudents) : t.isCompleted }"
                  :style="{ width: `${teacher ? t.teacherPct : t.studentPct}%` }"
                />
              </div>
              <span class="task-progress-text">
                <template v-if="teacher">
                  全员完成 <strong>{{ t.completedStudents }} / {{ t.totalStudents }}</strong> 人
                </template>
                <template v-else>
                  已完成 <strong>{{ t.doneCaseCount }} / {{ t.caseCount }}</strong> 篇
                </template>
              </span>
            </div>
          </div>

          <div class="mf-deadline-box" :class="`urgency-${t.deadlineMeta.urgency}`">
            <span class="mf-urgency-badge">
              <i class="mf-urgency-dot" />
              {{ t.deadlineMeta.badgeText }}
            </span>
            <span class="mf-deadline-date">{{ t.deadlineMeta.dateLabel }}</span>
          </div>

          <div class="mf-task-actions">
            <button
              type="button"
              class="mf-cta-btn"
              :class="{
                'is-export': !teacher && t.isCompleted,
                'is-subtle': teacher || (!teacher && t.isEnded)
              }"
              @click="openTaskDetail(t)"
            >
              查看任务详情 →
            </button>

            <el-dropdown v-if="teacher" trigger="click" @command="(cmd) => handleTeacherCommand(cmd, t)">
              <button type="button" class="mf-ghost-btn" aria-label="更多操作">
                管理 ▾
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit">编辑任务</el-dropdown-item>
                  <el-dropdown-item command="supplement" :disabled="t.archived || t.overdue">
                    补发给新成员
                  </el-dropdown-item>
                  <el-dropdown-item command="download">导出成绩与标注 ZIP</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </article>
      </section>

      <div v-else class="mf-empty-state">
        <strong>{{ teacher ? '当前筛选下暂无教学任务' : '当前筛选下暂无实训任务' }}</strong>
        <button
          v-if="query || quickLock !== 'all'"
          type="button"
          class="mf-ghost-btn"
          style="margin-top: 8px; height: 34px"
          @click="clearTaskFilters"
        >
          清除筛选条件
        </button>
      </div>

      <el-pagination
        v-if="filtered.length"
        v-model:current-page="page"
        :page-size="pageSize"
        :total="filtered.length"
        layout="prev, pager, next, jumper"
        background
        class="teaching-pager"
      />
    </template>

    <!-- 视图二：全新「错题复习」工作台（按能力主题聚合 + 独立单题重练） -->
    <template v-else>
      <MistakeReviewPanel
        :cases="reviewCenterCases"
        :reviews="reviewCenterRecords"
        :initial-assignment-id="route.query.assignmentId || ''"
        :initial-topic="route.query.topic ? String(route.query.topic) : ''"
        @review-recorded="handleReviewRecorded"
      />
    </template>

    <!-- 教师端：旧版实训任务折叠区 -->
    <section v-if="teacher && legacyTasks.length" class="legacy-box">
      <details>
        <summary class="legacy-summary">旧版实训任务（{{ legacyTasks.length }}）</summary>
        <div class="legacy-list">
          <div v-for="t in legacyTasks" :key="t.id" class="legacy-row">
            <div>
              <strong>{{ t.title }}</strong>
              <p class="muted" style="margin: 2px 0 0">{{ t.courseClass }}</p>
            </div>
            <button type="button" class="mf-ghost-btn" @click="republish(t)">选择班级重新发布</button>
          </div>
        </div>
      </details>
    </section>

    <!-- 发布 / 编辑任务弹窗 -->
    <el-dialog v-model="visible" :title="form.id ? '编辑任务' : '发布教学任务'" width="min(680px, 94vw)">
      <el-form label-position="top">
        <el-form-item label="任务名称">
          <el-input v-model="form.title" maxlength="255" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <template v-if="!form.id">
          <el-form-item label="班级">
            <el-select v-model="form.classId" style="width: 100%">
              <el-option
                v-for="c in classes.filter((c) => !c.archived)"
                :key="c.id"
                :label="`${c.name}（${c.studentCount}人）`"
                :value="c.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="案例（可多选）">
            <el-select v-model="form.materialIds" multiple style="width: 100%" @change="preview = null">
              <el-option
                v-for="m in materials.filter((m) => !m.archived)"
                :key="m.id"
                :label="m.title"
                :value="m.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="训练类型">
            <el-select v-model="form.mode" style="width: 100%">
              <el-option v-for="(label, value) in modeLabels" :key="value" :label="label" :value="value" />
            </el-select>
          </el-form-item>
        </template>
        <el-form-item label="截止时间（北京时间，留空则不限时）">
          <el-date-picker
            v-model="form.deadline"
            type="datetime"
            placeholder="请选择截止时间"
            format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DD[T]HH:mm"
            aria-label="任务截止时间"
            clearable
            style="width: 100%"
          />
        </el-form-item>
        <el-checkbox v-model="form.allowRetry">允许重做与订正</el-checkbox>
        <template v-if="!form.id">
          <div style="margin-top: 10px">
            <el-button :disabled="!form.materialIds.length" @click="prepare">预览所选案例</el-button>
          </div>
          <div v-if="preview" class="teaching-card" style="margin-top: 12px">
            <h3>{{ preview.title }} · V{{ preview.revision }}</h3>
            <p>{{ preview.standard.propositions?.length || 0 }} 个标准命题，{{ preview.standard.relations?.length || 0 }} 条关系。</p>
            <p v-if="preview.published" class="muted">此案例已公开示范答案；如用于独立考核，请先复制并取消公开。</p>
            <p v-else class="muted">此案例标准答案未向学生公开。</p>
            <details>
              <summary>查看标准答案</summary>
              <p v-for="p in preview.standard.propositions" :key="p.propId">{{ p.propId }} [{{ p.tag }}] {{ p.text }}</p>
              <p v-for="r in preview.standard.relations" :key="r.relId">{{ r.relId }} {{ r.type }}（{{ r.members?.join('，') }}）</p>
            </details>
          </div>
        </template>
      </el-form>
      <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="busy"
          :disabled="!form.title.trim() || (!form.id && (!form.classId || !form.materialIds.length))"
          @click="save"
        >
          {{ form.id ? '保存修改' : '确认发布' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.hub-header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.mf-task-card {
  grid-template-columns: minmax(0, 1fr) 220px 256px;
}

.mf-task-card.is-student-card {
  grid-template-columns: minmax(0, 1fr) 220px 176px;
}

.mf-task-actions .mf-cta-btn {
  width: 168px;
  justify-content: center;
}

.mf-task-actions .mf-ghost-btn {
  min-width: 74px;
  padding: 0 12px;
  justify-content: center;
}

/* 降噪普通状态与模式标签，突出紧急任务的视觉优先级 */
.task-mode-tag {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  background: #f1f3f4;
  color: #3c4043;
}

.task-status-tag.status-subtle {
  background: #f4f6f9;
  color: #5f6368;
}

.task-card-title {
  font-size: 17.5px;
  line-height: 1.38;
}

.task-meta-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 13.5px;
  color: #3c4043;
}

.task-class-label {
  font-weight: 600;
  color: #202124;
}

.task-meta-sep {
  color: #9aa0a6;
}

.task-case-count b,
.task-avg-score b {
  color: #174ea6;
  font-weight: 700;
}

.task-progress-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 2px;
}

.task-progress-track {
  flex: 1;
  max-width: 240px;
  height: 7px;
  border-radius: 999px;
  background: #edf1f7;
  overflow: hidden;
}

.task-progress-fill {
  height: 100%;
  border-radius: 999px;
  background: #4285f4;
  transition: width 0.25s ease;
}

.task-progress-fill.done {
  background: #1e8e3e;
}

.task-progress-text {
  font-size: 13px;
  color: #5f6368;
  white-space: nowrap;
}

.task-progress-text strong {
  color: #202124;
  font-weight: 700;
}

/* 错题本三级结构（任务 → 案例可折叠 → 错题） */
.mistake-group-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 18px 22px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.mistake-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.mistake-group-title {
  margin: 0 0 2px;
  font-size: 16.5px;
  font-weight: 700;
  color: #202124;
}

.mistake-group-sub {
  margin: 0;
  font-size: 12.5px;
  color: #5f6368;
}

.readonly-hint {
  color: #80868b;
}

.mgh-btn {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
}

.mistake-case-blocks {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mistake-case-block {
  border: 1px solid #e4e8ee;
  border-radius: 12px;
  background: #fafbfd;
  overflow: hidden;
}

.mcb-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 11px 14px;
  background: #f4f7fc;
  border-bottom: 1px solid #e8edf5;
}

.mcb-toggle {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  text-align: left;
  padding: 0;
}

.mcb-caret {
  color: #5f6368;
  font-size: 12px;
  transition: transform 0.15s ease;
}

.mcb-caret.collapsed {
  transform: rotate(-90deg);
}

.mcb-title {
  font-size: 14px;
  color: #202124;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mcb-action {
  flex-shrink: 0;
  border: 0;
  background: transparent;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  padding: 2px 6px;
}

.mcb-action:hover {
  text-decoration: underline;
}

.mcb-rows {
  display: flex;
  flex-direction: column;
}

.mistake-row {
  padding: 11px 14px;
  border-bottom: 1px solid #edf0f5;
  background: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mistake-row:last-child {
  border-bottom: 0;
}

.mistake-row-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.mistake-compare {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.ans-chip {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 6px;
}

.ans-wrong { background: #fce8e6; color: #b3261e; }
.ans-gold { background: #e6f4ea; color: #137333; }
.ans-arrow { color: #80868b; font-weight: 600; }

.mistake-prompt {
  margin: 0;
  font-size: 13.5px;
  color: #202124;
  line-height: 1.55;
}

.mistake-reason {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
  line-height: 1.5;
}

/* 旧版实训任务折叠区 */
.legacy-box {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 14px 18px;
}

.legacy-summary {
  cursor: pointer;
  font-size: 14px;
  font-weight: 600;
  color: #3c4043;
}

.legacy-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 12px;
}

.legacy-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding-top: 10px;
  border-top: 1px solid #eef0f3;
}

@media (max-width: 980px) {
  .mf-task-card,
  .mf-task-card.is-student-card {
    grid-template-columns: 1fr;
    gap: 14px;
  }

  .mf-task-actions {
    justify-content: flex-start;
  }

  .mf-task-actions .mf-cta-btn {
    width: auto;
    min-width: 152px;
  }
}
</style>
