<script setup>
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElDatePicker } from 'element-plus'
import { Check } from 'lucide-vue-next'
import client from '../api/client'
import { usePendingChanges } from './usePendingChanges'
import { taskContext } from './reportNavigation'
import { saveBlobAs } from '../utils/saveFile'
import { compareByDeadlineUrgency } from '../utils/taskDeadline'
import { isTeacher, useRequest, modeLabels } from './shared'
const route = useRoute()
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const tasks = ref([])
const classes = ref([])
const materials = ref([])
const legacyTasks = ref([])
const guideVersions = ref([])

const quickLock = ref(resolveInitialLock())
const sortBy = ref(['idAsc', 'idDesc', 'deadlineUrgent'].includes(route.query.sort) ? route.query.sort : (teacher ? 'idDesc' : 'deadlineUrgent'))
const query = ref(String(route.query.q || ''))
const visible = ref(false)
const preview = ref(null)
const page = ref(Math.max(1, parseInt(route.query.page, 10) || 1))
const loadFailed = ref(false)
const previewId = ref(null)
const activeClasses = computed(() => classes.value.filter(c => !c.archived))
const availableMaterials = computed(() => materials.value.filter(m => !m.archived))
const selectedMaterials = computed(() => form.materialIds.map(id => availableMaterials.value.find(m => m.id === id)).filter(Boolean))
const selectedClass = computed(() => activeClasses.value.find(c => c.id === form.classId))
const publicCount = computed(() => selectedMaterials.value.filter(m => m.published).length)
function materialProblem(m) {
  if (!m.propCount) return '缺少标准命题，请先在案例素材库标注'
  if (['RELATION', 'FULL_GRAPH'].includes(form.mode) && !m.relCount) {
    return '缺少标准关系，可改为文本切割或要素定性'
  }
  return ''
}
function materialLabel(m) {
  const problem = materialProblem(m)
  return m.title + (problem ? '（' + problem.split('，')[0] + '）' : m.published ? '（答案已公开）' : '')
}
const publishHint = computed(() => {
  if (!form.title.trim()) return '请填写任务名称'
  if (form.id) return ''
  if (!form.guideVersionId) return guideVersions.value.length ? '请选择标注指南' : '暂无指南，请联系管理员添加'
  if (!selectedClass.value) return '请选择班级'
  if (!form.materialIds.length) return '请至少选择一篇案例'
  if (selectedMaterials.value.length !== form.materialIds.length) return '请移除已归档或不可用的案例'
  const invalid = selectedMaterials.value.find(materialProblem)
  if (invalid) return '《' + invalid.title + '》' + materialProblem(invalid)
  return ''
})
const pageSize = 10

const form = reactive({
  title: '',
  description: '',
  classId: null,
  materialId: null,
  materialIds: [],
  guideVersionId: null,
  mode: 'FULL_GRAPH',
  deadline: '',
  allowRetry: true,
  id: null
})

const initialForm = ref('')
const formState = () => JSON.stringify([form.title, form.description, form.classId, form.materialIds, form.guideVersionId, form.mode, form.deadline, form.allowRetry])
const confirmDiscard = usePendingChanges(
  computed(() => visible.value && initialForm.value !== formState()),
  computed(() => visible.value && busy.value),
  '关闭后，本次填写的任务内容将丢失。'
)
async function closeEditor() {
  if (await confirmDiscard()) visible.value = false
}

import { trainModeMap as trainMode, taskState } from './taskPresentation'

function resolveInitialLock() {
  const s = String(route.query.status || '')
  if (teacher) {
    if (['active', 'expired', 'archived'].includes(s)) return s
    return 'all'
  }
  if (s === 'completed' || s === 'done') return 'done'
  if (s === 'pending' || s === 'todo') return 'todo'
  if (s === 'urgent') return 'todo'
  if (s === 'ended' || s === 'archived') return s
  return 'all'
}

watch(() => route.query, params => {
  quickLock.value = resolveInitialLock()
  if (query.value.trim() !== (params.q || '')) query.value = String(params.q || '')
  sortBy.value = ['idAsc', 'idDesc', 'deadlineUrgent'].includes(params.sort) ? params.sort : (teacher ? 'idDesc' : 'deadlineUrgent')
})

function setQuickLock(nextLock) {
  quickLock.value = nextLock
}

const enrichedTasks = computed(() =>
  tasks.value.map((t) => {
    const deadlineMeta = taskState(t, teacher ? 'teacher' : 'student')
    const cases = t.cases || []
    const caseCount = t.caseCount || cases.length || 1
    const doneCaseCount = cases.filter((c) => c.status === '已完成').length
    const nextCase = cases.find(c => c.status !== '已完成')
    const matchedCase = query.value.trim() && cases.find(c => c.title?.toLowerCase().includes(query.value.trim().toLowerCase()))
    const targetCase = matchedCase || nextCase || (cases.length === 1 ? cases[0] : null)
    const isCompleted = !teacher && t.status === '已完成'
    const isArchived = Boolean(t.archived && (teacher || !isCompleted))
    const isEnded = !teacher && !isCompleted && !isArchived && deadlineMeta.isExpired
    const isActionableTodo = !teacher && !isCompleted && !isArchived && !isEnded
    const isExpired = teacher && !t.archived && deadlineMeta.isExpired
    const totalStudents = Number(t.totalStudents || 0)
    const completedStudents = Number(t.completedStudents || 0)
    return {
      ...t,
      cases,
      caseCount,
      doneCaseCount,
      matchedCase,
      targetCase,
      deadlineMeta,
      isCompleted,
      isEnded,
      isArchived,
      isActionableTodo,
      isExpired,
      totalStudents,
      completedStudents
    }
  })
)

const classId = computed(() => teacher ? String(route.query.classId || '') : '')
const classTasks = computed(() => classId.value
  ? enrichedTasks.value.filter(t => String(t.classId) === classId.value)
  : enrichedTasks.value)

const todoCount = computed(() => enrichedTasks.value.filter((t) => t.isActionableTodo).length)
const doneCount = computed(() => enrichedTasks.value.filter((t) => t.isCompleted).length)
const endedCount = computed(() => enrichedTasks.value.filter((t) => t.isEnded).length)

const teacherActiveCount = computed(() => classTasks.value.filter((t) => !t.archived && !t.deadlineMeta.isExpired).length)
const teacherExpiredCount = computed(() => classTasks.value.filter((t) => t.isExpired).length)
const archivedCount = computed(() => classTasks.value.filter((t) => t.isArchived).length)

const filtered = computed(() => {
  let rows = classTasks.value
  if (teacher) {
    if (quickLock.value === 'active') rows = rows.filter((t) => !t.archived && !t.deadlineMeta.isExpired)
    else if (quickLock.value === 'expired') rows = rows.filter((t) => t.isExpired)
    else if (quickLock.value === 'archived') rows = rows.filter((t) => t.archived)
  } else {
    if (quickLock.value === 'archived') rows = rows.filter(t => t.isArchived)
    else if (quickLock.value === 'todo') rows = rows.filter((t) => t.isActionableTodo)
    else if (quickLock.value === 'done') rows = rows.filter((t) => t.isCompleted)
    else if (quickLock.value === 'ended') rows = rows.filter((t) => t.isEnded)
  }

  const kw = query.value.trim().toLowerCase()
  if (kw) {
    rows = rows.filter((t) => t.matchedCase || `${t.title || ''} ${t.className || ''}`.toLowerCase().includes(kw))
  }

  const sorted = [...rows].sort((a, b) => {
    if (sortBy.value === 'deadlineUrgent') {
      return compareByDeadlineUrgency(a.deadlineMeta, b.deadlineMeta, a.createdAt || a.id, b.createdAt || b.id)
    }
    return sortBy.value === 'idAsc' ? Number(a.id) - Number(b.id) : Number(b.id) - Number(a.id)
  })
  if (teacher) return sorted
  const byClass = new Map()
  for (const task of sorted) {
    if (!byClass.has(task.classId)) byClass.set(task.classId, [])
    byClass.get(task.classId).push(task)
  }
  return [...byClass.values()].flat()
})

const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))

watch([query, quickLock, sortBy, classId], () => {
  page.value = 1
})

watch(() => filtered.value.length, (len) => {
  const maxPage = Math.max(1, Math.ceil(len / pageSize))
  if (page.value > maxPage) page.value = maxPage
})

function clearTaskFilters() {
  query.value = ''
  setQuickLock('all')
}

function isRowDone(t) {
  return teacher ? Boolean(t.archived) : t.isCompleted
}

function isFinalBadge(t) {
  return !teacher && t.isCompleted
}

function stageLabel(t) {
  if (teacher) return t.archived ? '已归档' : t.deadlineMeta.isExpired ? '已截止' : '进行中'
  if (t.isCompleted) return '已完成'
  if (t.isArchived) return '已归档'
  if (t.isEnded) return '已截止'
  return '待完成'
}

function primaryButtonClass(t) {
  if (!teacher && t.isCompleted) return { 'is-final': true }
  if (!teacher && primaryAction(t).label === '进入作答') return {}
  return { 'is-tonal': true }
}

const scoreTask = ref(null)

function showDetailButton(t) {
  return primaryAction(t).to?.path !== detailLink(t).path
}

const statusKeys = { all: undefined, todo: 'pending', done: 'completed', ended: 'ended', active: 'active', expired: 'expired', archived: 'archived' }

function listQuery() {
  return { ...route.query, status: statusKeys[quickLock.value], q: query.value.trim() || undefined,
    sort: sortBy.value === (teacher ? 'idDesc' : 'deadlineUrgent') ? undefined : sortBy.value,
    page: page.value > 1 ? String(page.value) : undefined }
}

function detailLink(t) {
  return { path: `${teacher ? '/teaching' : '/learning'}/tasks/${t.id}`, query: listQuery() }
}

function primaryAction(t) {
  const c = t.targetCase
  if (teacher) return { label: '查看提交', to: detailLink(t) }
  if (c?.submissionId) return { label: '查看批改', to: { path: `/learning/submissions/${c.submissionId}`, query: taskContext(listQuery()) } }
  if (c && t.isActionableTodo && c.status !== '已完成') {
    return { label: '进入作答', to: { path: `/learn/assignment/${t.id}/cases/${c.id}`, query: { ...taskContext(listQuery()), mode: trainMode[t.mode] } } }
  }
  if (t.isCompleted && t.cases?.length > 1) return { label: '查看各篇成绩', showScores: true }
  return { label: '查看详情', to: detailLink(t) }
}

watch([query, sortBy, page, quickLock], () => {
  if (route.path === (teacher ? '/teaching/tasks' : '/learning/tasks')) {
    router.replace({ query: listQuery() })
  }
}, { flush: 'post' })

async function load() {
  loadFailed.value = false
  await run(async () => {
    tasks.value = await client.get('/teaching/assignments')
    if (!tasks.value.length) page.value = 1
    if (teacher) {
      [classes.value, materials.value, legacyTasks.value, guideVersions.value] = await Promise.all([
        client.get('/teaching/classes'),
        client.get('/teaching/materials'),
        client.get('/teaching/legacy-assignments'),
        client.get('/configs/versions')
      ])
    }
  })
  loadFailed.value = Boolean(error.value)
}

function create() {
  error.value = ''
  Object.assign(form, {
    title: '',
    description: '',
    classId: activeClasses.value.find(c => String(c.id) === classId.value)?.id ?? activeClasses.value.find(c => c.studentCount > 0)?.id ?? activeClasses.value[0]?.id,
    materialId: null,
    materialIds: [],
    guideVersionId: null,
    mode: 'FULL_GRAPH',
    deadline: '',
    allowRetry: true,
    id: null
  })
  preview.value = null
  initialForm.value = formState()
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
  initialForm.value = formState()
}

function edit(t) {
  error.value = ''
  Object.assign(form, {
    id: t.id, title: t.title, description: t.description || '', mode: t.mode,
    classId: t.classId, materialIds: [], allowRetry: !!t.allowRetry,
    deadline: t.deadline
      ? new Date(t.deadline).toLocaleString('sv-SE', { timeZone: 'Asia/Shanghai' }).replace(' ', 'T').slice(0, 16)
      : ''
  })
  preview.value = null
  initialForm.value = formState()
  visible.value = true
}

watch(() => form.materialIds.slice(), ids => {
  preview.value = null
  previewId.value = ids[0] ?? null
})

async function prepare() {
  const id = previewId.value
  preview.value = null
  await run(async () => {
    const material = await client.get(`/teaching/materials/${id}`)
    if (previewId.value === id && visible.value) preview.value = material
  })
}

async function save() {
  if (busy.value || publishHint.value) return
  if (!form.id && form.deadline && Date.parse(form.deadline + ':00+08:00') <= Date.now()) {
    error.value = '截止时间已过，请重新选择或清空时间'
    return
  }
  await run(async () => {
    if (form.id) {
      const { title, description, deadline, allowRetry } = form
      await client.put(`/teaching/assignments/${form.id}`, { title, description, deadline, allowRetry })
    }
    else await client.post('/teaching/assignments', { ...form, materialIds: form.materialIds })
    visible.value = false
    ElMessage.success(form.id ? '任务已更新' : Number(selectedClass.value?.studentCount) ? '任务已发布给当前班级成员' : '任务已创建，添加学生后请补发任务')
  })
  if (!error.value) await load()
}

async function supplement(t) {
  try {
    await ElMessageBox.confirm(`向“${t.className}”中尚未收到此任务的学生补发“${t.title}”？`,
      '补发任务', { confirmButtonText: '确认补发', cancelButtonText: '取消' })
  } catch { return }
  await run(async () => {
    await client.post(`/teaching/assignments/${t.id}/supplement`)
    ElMessage.success('补发操作已完成')
  })
  if (!error.value) await load()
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
      <h1 class="mf-page-title">教学任务</h1>

      <div v-if="teacher" class="hub-header-right">
        <button type="button" class="mf-cta-btn" @click="create">
          ＋ 发布教学任务
        </button>
      </div>
    </header>

    <div v-if="error && !visible" class="teaching-error" role="alert">
      {{ error }} <el-button v-if="loadFailed" link type="primary" @click="load">重新加载</el-button>
    </div>

    <div v-if="classId" class="class-filter">
      <span>当前班级 · {{ classes.find(c => String(c.id) === classId)?.name || classTasks[0]?.className || classId }}</span>
      <RouterLink :to="{ query: { ...route.query, classId: undefined, page: undefined } }">显示所有班级</RouterLink>
    </div>
    <section class="mf-quick-bar">
      <div v-if="teacher" class="mf-lock-pills" role="group" aria-label="按任务状态筛选">
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'all' }" :aria-pressed="quickLock === 'all'" @click="setQuickLock('all')">
          全部任务 <span class="mf-lock-count">{{ classTasks.length }}</span>
        </button>
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'active' }" :aria-pressed="quickLock === 'active'" @click="setQuickLock('active')">
          进行中 <span class="mf-lock-count">{{ teacherActiveCount }}</span>
        </button>
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'expired' }" :aria-pressed="quickLock === 'expired'" @click="setQuickLock('expired')">
          已截止 <span class="mf-lock-count">{{ teacherExpiredCount }}</span>
        </button>
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'archived' }" :aria-pressed="quickLock === 'archived'" @click="setQuickLock('archived')">
          已归档 <span class="mf-lock-count">{{ archivedCount }}</span>
        </button>
      </div>

      <div v-else class="mf-lock-pills" role="group" aria-label="按任务状态筛选">
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'all' }" :aria-pressed="quickLock === 'all'" @click="setQuickLock('all')">
          全部任务 <span class="mf-lock-count">{{ classTasks.length }}</span>
        </button>
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'todo' }" :aria-pressed="quickLock === 'todo'" @click="setQuickLock('todo')">
          待完成 <span class="mf-lock-count">{{ todoCount }}</span>
        </button>
        <button type="button" class="mf-lock-pill" :class="{ active: quickLock === 'done' }" :aria-pressed="quickLock === 'done'" @click="setQuickLock('done')">
          已完成 <span class="mf-lock-count">{{ doneCount }}</span>
        </button>
        <button
          type="button"
          class="mf-lock-pill"
          :class="{ active: quickLock === 'ended' }"
          :aria-pressed="quickLock === 'ended'" @click="setQuickLock('ended')"
        >
          已截止 <span class="mf-lock-count">{{ endedCount }}</span>
        </button>
        <button v-if="archivedCount || quickLock === 'archived'" type="button" class="mf-lock-pill"
          :class="{ active: quickLock === 'archived' }" :aria-pressed="quickLock === 'archived'" @click="setQuickLock('archived')">
          已归档 <span class="mf-lock-count">{{ archivedCount }}</span>
        </button>
      </div>

      <div class="mf-quick-controls">
        <el-input
          v-model="query"
          clearable
          placeholder="搜索任务、班级或文书"
          aria-label="搜索任务、班级或文书"
          style="width: 220px"
        />
        <el-select v-model="sortBy" style="width: 164px" aria-label="排序方式">
          <el-option label="按截止时间优先" value="deadlineUrgent" />
          <el-option label="最新发布优先" value="idDesc" />
          <el-option label="最早发布优先" value="idAsc" />
        </el-select>
      </div>
    </section>

    <section v-if="paged.length" class="task-rows">
      <template v-for="(t,i) in paged" :key="t.id">
      <h2 v-if="!teacher && (!i || paged[i-1].classId !== t.classId)" class="class-title">{{ t.className }}</h2>
      <article
        class="task-row"
        :class="{ 'is-done': isRowDone(t) }"
      >
        <span class="task-row-stage" :class="{ 'is-final': isFinalBadge(t) }">
          <Check v-if="isFinalBadge(t)" :size="12" />{{ stageLabel(t) }}
        </span>

        <div class="task-row-main">
          <h2 class="task-row-title">
            <RouterLink :to="detailLink(t)">{{ t.title }}</RouterLink>
          </h2>
          <p class="task-row-meta">
            <template v-if="teacher"><span>{{ t.className }}</span>
            <span class="task-meta-sep" aria-hidden="true">·</span></template>
            <span>{{ modeLabels[t.mode] || t.mode }}</span>
            <span class="task-meta-sep" aria-hidden="true">·</span>
            <template v-if="teacher">
              <span>已完成 {{ t.completedStudents }}/{{ t.totalStudents }} 人</span>
              <span class="task-meta-sep" aria-hidden="true">·</span>
              <span>最新均分 {{ Number(t.avgScore || 0).toFixed(1) }}</span>
            </template>
            <template v-else>
              <span>已完成 {{ t.doneCaseCount }}/{{ t.caseCount }}</span>
            </template>
          </p>
        </div>

        <div class="task-row-deadline">
          <span
            v-if="!isRowDone(t)"
            class="task-row-countdown"
            :class="`is-${t.deadlineMeta.urgency}`"
          >
            <i class="task-row-dot" aria-hidden="true" />
            {{ t.deadlineMeta.badgeText }}
          </span>
          <span class="task-row-date">{{ t.deadlineMeta.dateLabel }}</span>
        </div>

        <div class="task-row-actions">
          <button v-if="primaryAction(t).showScores" type="button" class="task-row-primary"
            :class="primaryButtonClass(t)" aria-haspopup="dialog" @click="scoreTask = t">
            {{ primaryAction(t).label }}<span aria-hidden="true">→</span>
          </button>
          <RouterLink v-else
            class="task-row-primary"
            :class="primaryButtonClass(t)"
            :to="primaryAction(t).to"
          >
            {{ primaryAction(t).label }}<span aria-hidden="true">→</span>
          </RouterLink>
          <RouterLink v-if="showDetailButton(t)" class="task-row-secondary" :to="detailLink(t)">
            详情
          </RouterLink>
          <span v-else-if="!teacher" class="task-row-secondary is-hidden" aria-hidden="true">详情</span>

          <el-dropdown v-if="teacher" trigger="click" @command="(cmd) => handleTeacherCommand(cmd, t)">
            <button type="button" class="task-row-secondary" aria-label="更多操作">
              管理 ▾
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="edit" :disabled="t.archived">编辑任务</el-dropdown-item>
                <el-dropdown-item command="supplement" :disabled="t.archived || t.overdue">
                  补发给新成员
                </el-dropdown-item>
                <el-dropdown-item command="download">导出成绩与标注 ZIP</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </article>
      </template>
    </section>

    <div v-else-if="!busy && !loadFailed" class="mf-empty-state" role="status">
      <strong v-if="query || quickLock !== 'all'">没有符合条件的任务</strong>
      <strong v-else-if="classId">该班级尚未发布任务</strong>
      <template v-else-if="teacher">
        <strong>还没有发布教学任务</strong>
        <RouterLink v-if="!activeClasses.length" to="/teaching/classes">先创建班级并添加学生 →</RouterLink>
        <RouterLink v-else-if="!availableMaterials.length" to="/teaching/materials">前往案例素材库准备案例 →</RouterLink>
        <span v-else>点击右上角的「发布教学任务」，为班级选择练习案例。</span>
      </template>
      <template v-else>
        <strong>还没有收到教学任务</strong>
        <RouterLink to="/learning/cases">前往案例学习 →</RouterLink>
      </template>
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
    <!-- 教师端：旧版实训任务折叠区 -->
    <section v-if="teacher && legacyTasks.length" class="legacy-box">
      <details>
        <summary class="legacy-summary">历史实训记录（{{ legacyTasks.length }}）</summary>
        <RouterLink to="/teach/history">查看历史实训答卷与讲评 →</RouterLink>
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
    <el-dialog :model-value="!!scoreTask" title="各篇成绩" width="min(560px, 94vw)" @close="scoreTask = null">
      <template v-if="scoreTask">
        <h3 class="score-title">{{ scoreTask.title }}</h3>
        <div class="score-list">
          <div v-for="c in scoreTask.cases" :key="c.id" class="score-case">
            <span>{{ c.title }}</span>
            <strong>{{ c.score != null && c.score !== '' ? c.score + ' 分' : '暂无成绩' }}</strong>
            <RouterLink v-if="c.submissionId" :to="{ path: '/learning/submissions/' + c.submissionId, query: taskContext(listQuery()) }">查看批改</RouterLink>
          </div>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="visible" :before-close="closeEditor" :title="form.id ? '编辑任务' : '发布教学任务'" width="min(680px, 94vw)" top="5vh" :show-close="!busy" :close-on-click-modal="false" :close-on-press-escape="!busy" @closed="error = ''">
      <el-form label-position="top" :disabled="busy" class="publish-form">
        <p v-if="!form.id && !activeClasses.length"><RouterLink to="/teaching/classes">先创建班级并添加学生 →</RouterLink></p>
        <p v-if="!form.id && !availableMaterials.length"><RouterLink to="/teaching/materials">前往素材库添加案例 →</RouterLink></p>
        <el-form-item label="任务名称" required>
          <el-input v-model="form.title" maxlength="255" placeholder="例如：第 3 周 · 劳务合同纠纷论证分析" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <template v-if="!form.id">
          <el-form-item label="班级" required>
            <el-select v-model="form.classId" filterable placeholder="选择接收任务的班级" style="width: 100%">
              <el-option
                v-for="c in activeClasses"
                :key="c.id"
                :label="`${c.name}（${c.studentCount}人）`"
                :value="c.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="案例（可多选）" required>
            <el-select v-model="form.materialIds" multiple filterable placeholder="输入文书名称查找案例" style="width: 100%" @change="preview = null">
              <el-option
                v-for="m in availableMaterials"
                :key="m.id"
                :label="materialLabel(m)"
                :disabled="m.propCount === 0"
                :value="m.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="标注指南（发布后固定，所有案例共用）" required>
            <el-select v-model="form.guideVersionId" filterable placeholder="选择指南版本" style="flex: 1; margin-right: 10px">
              <el-option v-for="guide in guideVersions" :key="guide.id" :label="guide.versionName" :value="guide.id" />
            </el-select>
            <TaskGuideDialog kind="preview" :id="form.guideVersionId" />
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
          <div v-if="selectedMaterials.length" class="preview-controls">
            <el-select v-model="previewId" aria-label="选择要预览的案例" @change="preview = null">
              <el-option v-for="m in selectedMaterials" :key="m.id" :label="m.title" :value="m.id" />
            </el-select>
            <el-button :disabled="!previewId" @click="prepare">预览标准答案</el-button>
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
      <div role="status" class="publish-summary">
        <strong v-if="publishHint">{{ publishHint }}</strong>
        <strong v-else-if="!form.id">{{ selectedClass.name }} · {{ selectedClass.studentCount }} 人 · {{ selectedMaterials.length }} 篇 · {{ modeLabels[form.mode] }}</strong>
        <span v-if="!form.id && selectedClass && !Number(selectedClass.studentCount)">班级暂无学生，添加学生后需从「管理」中补发任务。</span>
        <span v-if="!form.id && publicCount">{{ publicCount }} 篇案例的示范答案已公开，请确认适合本次练习。</span>
        <span v-if="!form.allowRetry">每篇文书只能提交一次。</span>
      </div>
      <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
      <template #footer>
        <el-button :disabled="busy" @click="closeEditor">取消</el-button>
        <el-button
          type="primary"
          :loading="busy"
          :disabled="Boolean(publishHint)"
          @click="save"
        >
          {{ form.id ? '保存修改' : '确认发布' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.class-title {margin:0;padding:12px 18px;font-size:15px;color:#274a72;background:#f1f5fa}
.class-filter { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; font-size: 14px; color: #334155; }
.class-filter a { color: #174ea6; }
.hub-header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.mf-quick-bar {
  border-color: #e2e8f0;
  border-radius: 12px;
}

.mf-lock-pill.active {
  color: #1a73e8;
}

.mf-lock-count {
  background: #f1f3f4;
  color: #5f6368;
}

.mf-lock-pill.active .mf-lock-count {
  background: #e8f0fe;
  color: #1967d2;
}

.task-rows {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  overflow: hidden;
}

.task-row {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr) 200px auto;
  align-items: center;
  gap: 14px;
  padding: 12px 16px;
  background: #fff;
  transition: background-color 0.15s ease;
}

.task-row + .task-row {
  border-top: 1px solid #eef1f5;
}

.task-row:hover {
  background: #f7f8fa;
}

.task-row.is-done {
  background: #fafbfd;
}

.task-row.is-done:hover {
  background: #f3f5f8;
}

.task-row-stage {
  display: inline-flex;
  align-items: center;
  justify-self: start;
  gap: 4px;
  height: 22px;
  padding: 0 10px;
  border-radius: 6px;
  background: #f1f3f4;
  color: #3c4043;
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
}

.task-row-stage.is-final {
  padding: 0 10px 0 8px;
  background: #e6f4ea;
  color: #137333;
}

.task-row-main {
  min-width: 0;
}

.task-row-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-row-title a {
  color: #111827;
  text-decoration: none;
}

.task-row-title a:hover {
  color: #1a73e8;
}

.task-row.is-done .task-row-title a {
  color: #4b5563;
}

.task-row.is-done .task-row-title a:hover {
  color: #374151;
}

.task-row-meta {
  margin: 2px 0 0;
  display: flex;
  align-items: center;
  gap: 6px;
  color: #5f6368;
  font-size: 12.5px;
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
}

.task-row-meta > span {
  flex: none;
}

.task-row-meta > span:last-child {
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.task-meta-sep {
  color: #9aa0a6;
  flex: none;
}

.task-row-deadline {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.task-row-countdown {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #374151;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.5;
}

.task-row-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #1a73e8;
  flex: none;
}

.task-row-countdown.is-urgent .task-row-dot {
  background: #d93025;
}

.task-row-countdown.is-soon .task-row-dot {
  background: #f9ab00;
}

.task-row-countdown.is-expired {
  color: #6b7280;
}

.task-row-countdown.is-expired .task-row-dot {
  background: #9ca3af;
}

.task-row-date {
  color: #9ca3af;
  font-size: 12px;
  line-height: 1.5;
  font-variant-numeric: tabular-nums;
}

.task-row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.score-title { margin: 0 0 12px; overflow-wrap: anywhere; }
.score-list { max-height: 55vh; overflow-y: auto; }
.score-case {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 12px;
  padding: 14px 0;
  border-top: 1px solid #e2e8f0;
  overflow-wrap: anywhere;
}
.score-case a { color: #0b57d0; }
.task-row-primary {
  font-family: inherit;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 160px;
  height: 36px;
  padding: 0 20px;
  border: 1px solid transparent;
  border-radius: 9999px;
  background: #1a73e8;
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  text-decoration: none;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.task-row-primary:hover {
  background: #1557b0;
}

.task-row-primary.is-tonal {
  background: #e8f0fe;
  color: #1967d2;
}

.task-row-primary.is-tonal:hover {
  background: #d2e3fc;
}

.task-row-primary.is-final {
  background: #1e8e3e;
  color: #fff;
}

.task-row-primary.is-final:hover {
  background: #188038;
}

.task-row-secondary {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 72px;
  height: 36px;
  padding: 0 16px;
  border: 1px solid #dadce0;
  border-radius: 9999px;
  background: #fff;
  color: #3c4043;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  text-decoration: none;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.task-row-secondary:hover {
  background: #f1f3f4;
}

.task-row-secondary.is-hidden {
  visibility: hidden;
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

.mf-task-hub :is(button, a):focus-visible { outline: 2px solid #0b57d0; outline-offset: 2px; }
.publish-form { max-height: 54vh; overflow-y: auto; padding: 2px 10px 2px 2px; }
.preview-controls { display: flex; gap: 8px; margin-top: 12px; }
.preview-controls .el-select { min-width: 0; }
.publish-summary { display: grid; gap: 4px; color: #174ea6; margin-top: 12px; overflow-wrap: anywhere; }
.publish-summary span { color: #904600; }
.mf-task-hub { container-type: inline-size; }
@container (max-width: 820px) {
  .task-row {
    grid-template-columns: 96px minmax(0, 1fr);
    gap: 10px 16px;
  }

  .task-row-deadline,
  .task-row-actions {
    grid-column: 1 / -1;
  }

  .task-row-actions {
    justify-content: flex-start;
  }

  .task-row-secondary.is-hidden {
    display: none;
  }
}
@container (max-width: 600px) {
  .mf-lock-pills { border-radius: 16px; }
  .mf-lock-pill { padding: 8px; }
  .mf-quick-controls, .mf-quick-controls > * { width: 100% !important; }
  .task-row { padding: 14px 16px; }
  .task-row-actions { flex-wrap: wrap; }
  .teaching-pager { max-width: 100%; overflow-x: auto; justify-content: flex-start; }
}
</style>
