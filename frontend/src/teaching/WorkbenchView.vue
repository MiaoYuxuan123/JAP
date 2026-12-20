<script setup>
import { ElTable, ElTableColumn } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { isFullScore, taskContext } from './reportNavigation'
import { useRoute, useRouter } from 'vue-router'
import client from '../api/client'
import GraphCanvas from '../components/GraphCanvas.vue'
import { formatShortDeadline, resolveTaskDeadlineMeta } from '../utils/taskDeadline'
import { isTeacher, useRequest, modeLabels, formatTime, tagLabels, relationLabels } from './shared'

const route = useRoute()
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const task = ref(null)

// 学生端案例筛选
const caseQuickFilter = ref('all')
const caseKeyword = ref('')

// 教师端筛选与多案例标准图谱切换
const rosterCaseFilter = ref('ALL')
const rosterStatusFilter = ref('all')
const rosterQuery = ref('')
const selectedCaseId = ref(null)
const activeStdPropId = ref('')
const activeStdRelId = ref('')

const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

const allCases = computed(() => task.value?.cases || [])
const indexedCases = computed(() =>
  allCases.value.map((c, idx) => ({
    ...c,
    displayNo: c.sortOrder != null && Number.isFinite(Number(c.sortOrder)) ? Number(c.sortOrder) + 1 : idx + 1
  }))
)
const pendingCaseCount = computed(() => allCases.value.filter((c) => c.status !== '已完成').length)
const doneCaseCount = computed(() => allCases.value.filter((c) => c.status === '已完成').length)
const allCasesSubmitted = computed(() => allCases.value.length > 0 && allCases.value.every((c) => c.status === '已完成'))
const allFullScore = computed(() => allCasesSubmitted.value && allCases.value.every(c => isFullScore(c.score)))
const someCaseSubmitted = computed(() => allCases.value.some((c) => c.status === '已完成'))

const taskListPath = computed(() => {
  if (['status', 'sort', 'q', 'page', 'classId'].some(key => route.query[key])) {
    return { path: teacher ? '/teaching/tasks' : '/learning/tasks', query: route.query }
  }
  if (teacher) return '/teaching/tasks'
  const t = task.value
  if (!t) return '/learning/tasks'
  if (t.status === '已完成' || allCasesSubmitted.value) return '/learning/tasks?status=completed'
  if (t.archived) return '/learning/tasks?status=archived'
  if (t.overdue) return '/learning/tasks?status=ended'
  return '/learning/tasks?status=pending'
})

const studentNoticeText = computed(() => {
  const t = task.value
  if (!t || teacher) return ''
  if (t.archived) return '所属班级已归档，当前仅可查看历史答卷'
  if (t.overdue) return '任务已截止，当前仅可查看历史答卷'
  if (allFullScore.value) return ''
  if (!t.allowRetry && allCasesSubmitted.value) return '本任务不允许重复作答，可查看已提交的批改报告'
  if (!t.allowRetry && someCaseSubmitted.value) return '本任务不允许重复作答：已提交的文书仅可查看批改，未提交文书仍可作答'
  return ''
})

const studentPolicyHint = computed(() => {
  const t = task.value
  if (!t || teacher) return ''
  if (t.archived || t.overdue) return '仅可查看历史记录'
  if (allFullScore.value) return '全部案例已获满分'
  if (t.allowRetry) return '允许多次提交'
  return allCasesSubmitted.value ? '已提交且不可重复作答' : '每份文书限提交一次'
})

const deadlineMeta = computed(() => {
  const t = task.value
  if (!t) {
    return { urgency: 'none', badgeText: '加载中', dateLabel: '' }
  }
  if (!teacher && t.status === '已完成') {
    return {
      urgency: 'completed',
      badgeText: '任务已完成',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '全部案例已完成'
    }
  }
  if (t.archived) {
    return {
      urgency: 'expired',
      badgeText: '班级已归档',
      dateLabel: t.deadline ? `原截止 ${formatShortDeadline(t.deadline)}` : '历史记录已保留'
    }
  }
  const meta = resolveTaskDeadlineMeta({ deadline: t.deadline, status: '进行中' })
  if (t.overdue && !meta.isExpired) {
    return { ...meta, urgency: 'expired', badgeText: '已截止' }
  }
  return meta
})

const filteredStudentCases = computed(() => {
  const kw = caseKeyword.value.trim().toLowerCase()
  return indexedCases.value.filter((c) => {
    if (caseQuickFilter.value === 'todo' && c.status === '已完成') return false
    if (caseQuickFilter.value === 'done' && c.status !== '已完成') return false
    if (kw && !String(c.title || '').toLowerCase().includes(kw)) return false
    return true
  })
})

function resetCaseFilters() {
  caseQuickFilter.value = 'all'
  caseKeyword.value = ''
}

function goCaseWorkbench(c) {
  const t = task.value
  if (!t) return
  router.push({
    path: `/learn/assignment/${t.id}/cases/${c.id}`,
    query: { ...taskContext(route.query), mode: trainModeMap[t.mode] || 'FULL_GRAPH' }
  })
}

function reportLink(id) {
  return { path: `/learning/submissions/${id}`, query: taskContext(route.query) }
}

function goCaseReport(c) {
  if (c.submissionId) {
    router.push(reportLink(c.submissionId))
    return
  }
  goCaseWorkbench(c)
}

function caseStateMeta(c) {
  const t = task.value || {}
  const submitted = c.status === '已完成'
  const hasScore = submitted && c.score != null
  const score = hasScore ? Math.max(0, Math.min(100, Number(c.score))) : 0
  const open = !t.archived && !t.overdue
  const perfect = hasScore && isFullScore(score)
  const canRetry = open && Boolean(t.allowRetry) && !perfect

  if (!submitted) {
    return {
      statusLabel: open ? '待作答' : (t.archived ? '已归档' : '已截止'),
      statusClass: open ? 'status-progress' : 'status-wait',
      scoreSubmitted: false,
      score: 0,
      pct: 0,
      tone: 'empty',
      hint: '未提交',
      primaryLabel: open ? '开始作答' : '查看文书',
      primaryKind: 'work',
      primaryExport: false,
      secondaryLabel: '',
      secondaryKind: ''
    }
  }

  if (hasScore && score >= 85) {
    return {
      statusLabel: perfect ? '已完成' : '已达标',
      statusClass: 'status-done',
      scoreSubmitted: true,
      score,
      pct: score,
      tone: 'high',
      hint: perfect ? '已满分' : '已达标',
      primaryLabel: c.submissionId ? '查看批改' : '查看文书',
      primaryKind: c.submissionId ? 'report' : 'work',
      primaryExport: true,
      secondaryLabel: canRetry ? '再次作答' : '',
      secondaryKind: 'work'
    }
  }

  if (canRetry) {
    return {
      statusLabel: '建议订正',
      statusClass: 'status-warn',
      scoreSubmitted: hasScore,
      score,
      pct: hasScore ? score : 0,
      tone: hasScore ? (score >= 60 ? 'warn' : 'low') : 'empty',
      hint: hasScore ? '建议目标 85 分' : '已提交',
      primaryLabel: '继续订正',
      primaryKind: 'work',
      primaryExport: false,
      secondaryLabel: c.submissionId ? '查看批改' : '',
      secondaryKind: 'report'
    }
  }

  return {
    statusLabel: '已提交',
    statusClass: 'status-wait',
    scoreSubmitted: hasScore,
    score,
    pct: hasScore ? score : 0,
    tone: hasScore ? (score >= 60 ? 'mid' : 'low') : 'empty',
    hint: '已提交',
    primaryLabel: c.submissionId ? '查看批改' : '查看文书',
    primaryKind: c.submissionId ? 'report' : 'work',
    primaryExport: true,
    secondaryLabel: '',
    secondaryKind: ''
  }
}

function runCaseAction(c, kind) {
  if (kind === 'report') {
    goCaseReport(c)
  } else {
    goCaseWorkbench(c)
  }
}

// 成绩和答卷链接来自同一条最新提交，历史版本单独展示。
const enrichedRoster = computed(() =>
  (task.value?.roster || []).map(row => ({ ...row, submitted: row.totalScore != null }))
)

const scopedRoster = computed(() => {
  const kw = rosterQuery.value.trim().toLowerCase()
  return enrichedRoster.value.filter((row) => {
    if (rosterCaseFilter.value !== 'ALL' && String(row.assignmentCaseId) !== String(rosterCaseFilter.value)) return false
    if (kw && !`${row.realName || ''} ${row.username || ''}`.toLowerCase().includes(kw)) return false
    return true
  })
})

const filteredRoster = computed(() =>
  scopedRoster.value.filter((row) => {
    if (rosterStatusFilter.value === 'pending' && row.submitted) return false
    if (rosterStatusFilter.value === 'submitted' && !row.submitted) return false
    return true
  })
)

const rosterStats = computed(() => {
  const scope = scopedRoster.value
  const total = scope.length
  const submitted = scope.filter((r) => r.submitted)
  const pendingRows = scope.filter((r) => !r.submitted)
  const pendingStudents = new Set(pendingRows.map((r) => r.id)).size
  const avg = submitted.length
    ? (submitted.reduce((acc, r) => acc + Number(r.totalScore || 0), 0) / submitted.length).toFixed(1)
    : '—'
  return { total, submitted: submitted.length, pending: pendingRows.length, pendingStudents, avg }
})

const filteredSubmissions = computed(() => {
  const subs = task.value?.submissions || []
  if (rosterCaseFilter.value === 'ALL') return subs
  return subs.filter((s) => String(s.assignmentCaseId) === String(rosterCaseFilter.value))
})

const activeStandardCase = computed(() => {
  const cases = task.value?.cases || []
  const hit = cases.find((c) => String(c.id) === String(selectedCaseId.value)) || cases[0]
  if (hit && hit.standard) {
    return {
      id: hit.id,
      title: hit.title,
      caseNo: hit.caseNo || '',
      body: hit.body || '',
      standard: hit.standard || { propositions: [], relations: [] }
    }
  }
  return {
    id: 0,
    title: task.value?.materialTitle || task.value?.title || '',
    caseNo: '',
    body: task.value?.body || '',
    standard: task.value?.standard || { propositions: [], relations: [] }
  }
})

const stdProps = computed(() => activeStandardCase.value.standard?.propositions || [])
const stdRels = computed(() => (activeStandardCase.value.standard?.relations || []).filter((r) => Boolean(r.type)))

const stdPaperSegments = computed(() => {
  const text = activeStandardCase.value.body || ''
  if (!text) return []
  const sorted = [...stdProps.value]
    .filter((p) => typeof p.startPos === 'number' && typeof p.endPos === 'number' && p.endPos > p.startPos)
    .sort((a, b) => a.startPos - b.startPos)
  const out = []
  let cursor = 0
  for (const p of sorted) {
    const start = Math.max(cursor, Math.min(text.length, p.startPos))
    const end = Math.max(start, Math.min(text.length, p.endPos))
    if (start > cursor) out.push({ type: 'plain', text: text.slice(cursor, start) })
    if (end > start) out.push({ type: 'prop', text: text.slice(start, end), prop: p })
    cursor = end
  }
  if (cursor < text.length) out.push({ type: 'plain', text: text.slice(cursor) })
  return out
})

function formatTagName(code) {
  if (!code) return '未定性'
  return tagLabels[code] ? `${code} · ${tagLabels[code]}` : code
}

function toneClass(tag) {
  if (!tag) return 'tone-empty'
  if (tag.startsWith('GM')) return 'tone-gm'
  if (tag === 'SF') return 'tone-sf'
  if (tag === 'GF') return 'tone-gf'
  return 'tone-sm'
}

function selectStdProp(prop) {
  activeStdPropId.value = prop.propId
  const hitRel = stdRels.value.find((r) => (r.members || []).includes(prop.propId))
  activeStdRelId.value = hitRel ? hitRel.relId : ''
}

async function load() {
  await run(async () => {
    const data = await client.get(`/teaching/assignments/${route.params.id}`)
    task.value = data
    if (data.cases?.length) {
      selectedCaseId.value = data.cases[0].id
    }
  })
}

watch(selectedCaseId, () => {
  activeStdPropId.value = ''
  activeStdRelId.value = ''
})

onMounted(load)
</script>

<template>
  <div class="mf-task-hub data-select-hub" v-loading="busy">
    <!-- 顶部横幅：与协同标注 DataSelectView 完全同款 mf-task-banner -->
    <section v-if="task" class="mf-task-banner">
      <div class="mf-task-banner-left">
        <button type="button" class="mf-ghost-btn back-pill" @click="router.push(taskListPath)">
          ← 返回教学任务
        </button>

        <div class="mf-task-head" style="margin-top: 4px">
          <span class="task-role-tag role-annotate">{{ modeLabels[task.mode] || task.mode }}</span>
          <span class="task-role-tag role-creator">{{ task.className }}</span>
          <span v-if="!teacher" class="task-status-tag" :class="task.status === '已完成' ? 'status-done' : 'status-progress'">
            {{ task.status || '待完成' }}
          </span>
          <h1 class="mf-hub-title banner-title">{{ task.title }}</h1>
        </div>

        <p v-if="task.description" class="banner-desc">{{ task.description }}</p>
        <p class="banner-meta">
          按题型与标准答案自动评分 · 共 {{ allCases.length || 1 }} 个案例
          <template v-if="!teacher && studentPolicyHint">
            · {{ studentPolicyHint }}
          </template>
        </p>
      </div>

      <div class="mf-deadline-box" :class="`urgency-${deadlineMeta.urgency}`">
        <span class="mf-urgency-badge">
          <i class="mf-urgency-dot" />
          {{ deadlineMeta.badgeText }}
        </span>
        <span class="mf-deadline-date">{{ deadlineMeta.dateLabel }}</span>
      </div>
    </section>

    <p v-if="error" class="teaching-error" role="alert">{{ error }} <el-button link type="primary" @click="load">重新加载</el-button></p>

    <el-alert
      v-if="studentNoticeText"
      :title="studentNoticeText"
      type="info"
      :closable="false"
    />

    <template v-if="task">
      <!-- ==================== 教师视角 ==================== -->
      <template v-if="teacher">
        <section class="hub-card">
          <div class="hub-card-head">
            <div>
              <h2>受派学生与提交统计</h2>
              <p class="muted">按案例或提交状态快速筛选，定位未交作业的学生或直达最新答卷批注</p>
            </div>
            <div class="roster-stats-strip">
              <span class="rs-chip">应交 <b>{{ rosterStats.total }}</b> 人次</span>
              <span class="rs-chip done">已交 <b>{{ rosterStats.submitted }}</b> 人次</span>
              <span class="rs-chip" :class="{ pending: rosterStats.pending > 0 }">
                未交 <b>{{ rosterStats.pendingStudents }}</b> 人<template v-if="rosterStats.pending !== rosterStats.pendingStudents">（{{ rosterStats.pending }} 人次）</template>
              </span>
              <span class="rs-chip avg">均分 <b>{{ rosterStats.avg }}</b></span>
            </div>
          </div>

          <div class="mf-quick-bar inline-quick-bar">
            <div class="mf-lock-pills" role="tablist" aria-label="按提交状态筛选">
              <button
                type="button"
                class="mf-lock-pill"
                :class="{ active: rosterStatusFilter === 'all' }"
                @click="rosterStatusFilter = 'all'"
              >
                全部
                <span class="mf-lock-count">{{ rosterStats.total }}</span>
              </button>
              <button
                type="button"
                class="mf-lock-pill is-urgent"
                :class="{ active: rosterStatusFilter === 'pending' }"
                @click="rosterStatusFilter = 'pending'"
              >
                仅看未提交
                <span class="mf-lock-count">{{ rosterStats.pending }}</span>
              </button>
              <button
                type="button"
                class="mf-lock-pill"
                :class="{ active: rosterStatusFilter === 'submitted' }"
                @click="rosterStatusFilter = 'submitted'"
              >
                仅看已提交
                <span class="mf-lock-count">{{ rosterStats.submitted }}</span>
              </button>
            </div>

            <div class="mf-quick-controls">
              <el-select v-if="allCases.length > 1" v-model="rosterCaseFilter" style="width: 220px" aria-label="按案例筛选">
                <el-option label="全部案例" value="ALL" />
                <el-option v-for="(c, idx) in allCases" :key="c.id" :label="`案例 ${idx + 1}：${c.title}`" :value="String(c.id)" />
              </el-select>
              <el-input v-model="rosterQuery" clearable placeholder="搜索学生姓名或账号..." style="width: 200px" />
            </div>
          </div>

          <el-table :data="filteredRoster" stripe style="margin-top: 14px">
            <el-table-column prop="realName" label="学生" min-width="110" />
            <el-table-column prop="username" label="账号" min-width="110" />
            <el-table-column label="案例" min-width="180">
              <template #default="{ row }">{{ row.caseTitle || task.materialTitle || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="96">
              <template #default="{ row }">
                <span class="task-status-tag" :class="row.submitted ? 'status-done' : 'status-wait'">
                  {{ row.submitted ? '已提交' : '未提交' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="最新成绩" width="115">
              <template #default="{ row }">{{ row.submitted ? `${row.totalScore} 分 (V${row.version})` : '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <RouterLink v-if="row.latestSubmissionId" class="hub-link" :to="reportLink(row.latestSubmissionId)">
                  查看答卷 / 评语 →
                </RouterLink>
                <span v-else class="muted">等待提交</span>
              </template>
            </el-table-column>
          </el-table>

          <details v-if="filteredSubmissions.length" class="sub-history-fold">
            <summary>全部提交版本记录（{{ filteredSubmissions.length }} 条）</summary>
            <div class="sub-history-list">
              <div v-for="s in filteredSubmissions" :key="s.id" class="sub-history-row">
                <div>
                  <strong>{{ s.realName }}</strong>
                  <span class="muted"> · {{ s.caseTitle }} · V{{ s.version }} · {{ formatTime(s.submittedAt) }}</span>
                </div>
                <div class="sub-history-right">
                  <strong class="score-num">{{ s.totalScore }} 分</strong>
                  <RouterLink class="hub-link" :to="reportLink(s.id)">查看答卷 →</RouterLink>
                </div>
              </div>
            </div>
          </details>
        </section>

        <!-- 多案例标准答案与 ELK 论证图谱预览 -->
        <section v-if="activeStandardCase.body" class="hub-card">
          <div class="hub-card-head">
            <div>
              <h2>任务参考标准与论证图谱</h2>
              <p class="muted">切换右侧案例胶囊，查看本任务各案例的标准标注与 ELK 论证图谱</p>
            </div>
            <div v-if="allCases.length > 1" class="mf-lock-pills">
              <button
                v-for="(c, idx) in allCases"
                :key="c.id"
                type="button"
                class="mf-lock-pill"
                :class="{ active: String(activeStandardCase.id) === String(c.id) }"
                @click="selectedCaseId = c.id"
              >
                案例 {{ idx + 1 }} · {{ c.title.slice(0, 12) }}
              </button>
            </div>
          </div>

          <div class="std-split-grid">
            <div class="std-col">
              <div class="std-col-head">
                <strong>{{ activeStandardCase.title }}</strong>
                <span class="mf-lock-count">{{ stdProps.length }} 命题</span>
              </div>
              <article class="std-paper">
                <template v-for="(seg, i) in stdPaperSegments" :key="i">
                  <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
                  <mark
                    v-else
                    class="std-mark"
                    :class="[toneClass(seg.prop.tag), { active: activeStdPropId === seg.prop.propId }]"
                    @click="selectStdProp(seg.prop)"
                  >
                    <sup class="std-mark-badge">{{ seg.prop.propId }} · {{ formatTagName(seg.prop.tag) }}</sup>{{ seg.text }}
                  </mark>
                </template>
              </article>
            </div>

            <div class="std-col">
              <div class="std-col-head">
                <strong>标准法律论证图谱</strong>
                <span class="mf-lock-count">{{ stdRels.length }} 关系</span>
              </div>
              <div class="std-graph-stage">
                <GraphCanvas
                  :propositions="stdProps"
                  :relations="stdRels"
                  :active-relation-id="activeStdRelId"
                />
              </div>
              <div v-if="stdRels.length" class="std-rel-chips">
                <button
                  v-for="r in stdRels"
                  :key="r.relId"
                  type="button"
                  class="std-rel-chip"
                  :class="{ active: activeStdRelId === r.relId }"
                  @click="activeStdRelId = activeStdRelId === r.relId ? '' : r.relId"
                >
                  <b>{{ r.relId }}</b> {{ r.type }}({{ (r.members || []).join(', ') }}) · {{ relationLabels[r.type] || r.type }}
                </button>
              </div>
            </div>
          </div>
        </section>
      </template>

      <!-- ==================== 学生视角（对齐 DataSelectView 文书进度页） ==================== -->
      <template v-else>
        <section class="mf-quick-bar">
          <div class="mf-lock-pills" role="tablist" aria-label="案例进度筛选">
            <button
              type="button"
              class="mf-lock-pill"
              :class="{ active: caseQuickFilter === 'all' }"
              @click="caseQuickFilter = 'all'"
            >
              全部案例
              <span class="mf-lock-count">{{ allCases.length }}</span>
            </button>
            <button
              type="button"
              class="mf-lock-pill"
              :class="{ active: caseQuickFilter === 'todo' }"
              @click="caseQuickFilter = 'todo'"
            >
              待完成
              <span class="mf-lock-count">{{ pendingCaseCount }}</span>
            </button>
            <button
              type="button"
              class="mf-lock-pill"
              :class="{ active: caseQuickFilter === 'done' }"
              @click="caseQuickFilter = 'done'"
            >
              已完成
              <span class="mf-lock-count">{{ doneCaseCount }}</span>
            </button>
          </div>

          <div class="mf-quick-controls">
            <el-input
              v-model="caseKeyword"
              placeholder="搜索案例名称..."
              clearable
              style="width: 220px"
            />
          </div>
        </section>

        <section v-if="filteredStudentCases.length" class="mf-task-list">
          <article
            v-for="c in filteredStudentCases"
            :key="c.id"
            class="mf-doc-card no-check"
          >
            <div class="mf-doc-info">
              <div class="mf-doc-meta">
                <span class="task-status-tag" :class="caseStateMeta(c).statusClass">
                  {{ caseStateMeta(c).statusLabel }}
                </span>
                <span class="case-index-pill">文书 {{ c.displayNo }}</span>
                <span v-if="c.version" class="case-ver-pill">V{{ c.version }}</span>
                <span v-if="c.hasComment" class="comment-pill">有教师评语</span>
              </div>
              <h3 class="mf-doc-title">{{ c.title }}</h3>
            </div>

            <!-- 真实得分进度条 + 建议目标线 -->
            <div class="score-progress-slot">
              <div class="sp-head">
                <span class="sp-score">
                  <template v-if="caseStateMeta(c).scoreSubmitted">
                    <strong>{{ caseStateMeta(c).score }}</strong>
                    <small>/ 100 分</small>
                  </template>
                  <span v-else class="sp-empty-label">—</span>
                </span>
                <span class="sp-hint" :class="`tone-${caseStateMeta(c).tone}`">
                  {{ caseStateMeta(c).hint }}
                </span>
              </div>
              <div class="sp-track" aria-hidden="true">
                <span v-if="!isFullScore(c.score)" class="sp-goal-line" title="建议目标 85 分" />
                <div
                  class="sp-fill"
                  :class="`tone-${caseStateMeta(c).tone}`"
                  :style="{ width: `${caseStateMeta(c).pct}%` }"
                />
              </div>
            </div>

            <div class="mf-task-actions">
              <button
                type="button"
                class="mf-cta-btn"
                :class="{ 'is-export': caseStateMeta(c).primaryExport }"
                @click="runCaseAction(c, caseStateMeta(c).primaryKind)"
              >
                {{ caseStateMeta(c).primaryLabel }} →
              </button>
              <button
                v-if="caseStateMeta(c).secondaryLabel"
                type="button"
                class="mf-ghost-btn"
                @click="runCaseAction(c, caseStateMeta(c).secondaryKind)"
              >
                {{ caseStateMeta(c).secondaryLabel }}
              </button>
            </div>
          </article>
        </section>

        <div v-else class="mf-empty-state">
          <strong>无匹配案例</strong>
          <button
            v-if="caseQuickFilter !== 'all' || caseKeyword"
            type="button"
            class="mf-ghost-btn empty-reset-btn"
            @click="resetCaseFilters"
          >
            清除筛选
          </button>
        </div>
      </template>
    </template>
  </div>
</template>

<style scoped>
.back-pill {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
  align-self: flex-start;
  margin-bottom: 6px;
}

.banner-title {
  padding-left: 0 !important;
  font-size: 22px !important;
}

.banner-title::before {
  display: none;
}

.banner-desc {
  margin: 6px 0 0;
  color: #3c4043;
  font-size: 13.5px;
  line-height: 1.55;
}

.banner-meta {
  margin: 6px 0 0;
  color: #5f6368;
  font-size: 12.5px;
}

.hub-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 20px 24px;
}

.hub-card.compact-card {
  padding: 16px 22px;
}

.hub-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.hub-card-head h2 {
  margin: 0 0 2px;
  font-size: 16.5px;
  font-weight: 700;
  color: #202124;
}

.hub-card-head p {
  margin: 0;
}

.inline-quick-bar {
  background: #f8fafd;
  border-color: #e8eaed;
}

.hub-link {
  color: #1a73e8;
  font-weight: 500;
  text-decoration: none;
}

.hub-link:hover {
  text-decoration: underline;
}

/* 学生案例行卡片（与 DataSelectView mf-doc-card 一致） */
.mf-doc-card.no-check {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 260px auto;
  align-items: center;
  gap: 20px;
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 18px 22px;
}

.mf-doc-info {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mf-doc-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.case-index-pill {
  font-size: 11.5px;
  font-weight: 600;
  color: #5f6368;
  background: #f1f3f4;
  padding: 2px 9px;
  border-radius: 999px;
}

.case-ver-pill {
  font-size: 11.5px;
  font-weight: 700;
  color: #174ea6;
  background: #e8f0fe;
  padding: 2px 8px;
  border-radius: 999px;
}

.comment-pill {
  font-size: 11.5px;
  font-weight: 700;
  color: #7627bb;
  background: #f3e8fd;
  padding: 2px 9px;
  border-radius: 999px;
}

.task-status-tag.status-warn {
  background: #fef7e0;
  color: #b06000;
}

.empty-reset-btn {
  margin-top: 4px;
  height: 34px;
  padding: 0 16px;
  font-size: 13px;
}

.mf-doc-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: #202124;
  line-height: 1.4;
}

/* 真实得分进度条 + 达标/待订正提示 */
.score-progress-slot {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.sp-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.sp-score strong {
  font-size: 18px;
  font-weight: 700;
  color: #202124;
}

.sp-score small {
  font-size: 12px;
  color: #5f6368;
  margin-left: 2px;
}

.sp-empty-label {
  font-size: 13px;
  font-weight: 600;
  color: #80868b;
}

.sp-hint {
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.sp-hint.tone-high { color: #137333; }
.sp-hint.tone-mid { color: #174ea6; }
.sp-hint.tone-warn { color: #b06000; }
.sp-hint.tone-low { color: #b3261e; }
.sp-hint.tone-empty { color: #80868b; font-weight: 500; }

.sp-track {
  position: relative;
  height: 8px;
  border-radius: 999px;
  background: #edf1f7;
  overflow: hidden;
}

.sp-goal-line {
  position: absolute;
  left: 85%;
  top: 0;
  bottom: 0;
  width: 2px;
  background: rgba(19, 115, 51, 0.35);
  z-index: 2;
}

.sp-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.3s ease;
}

.sp-fill.tone-high { background: #1e8e3e; }
.sp-fill.tone-mid { background: #1a73e8; }
.sp-fill.tone-warn { background: #f29900; }
.sp-fill.tone-low { background: #d93025; }
.sp-fill.tone-empty { background: transparent; }

/* 教师花名册统计与历史折叠 */
.roster-stats-strip {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.rs-chip {
  padding: 5px 12px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #3c4043;
  font-size: 13px;
}

.rs-chip.done { background: #e6f4ea; color: #137333; }
.rs-chip.pending { background: #fef7e0; color: #b06000; }
.rs-chip.avg { background: #e8f0fe; color: #174ea6; }

.sub-history-fold {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid #eef0f3;
}

.sub-history-fold summary {
  cursor: pointer;
  font-size: 14px;
  font-weight: 600;
  color: #3c4043;
}

.sub-history-list {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sub-history-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-radius: 10px;
  background: #f8fafd;
  font-size: 13.5px;
}

.sub-history-right {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}

.score-num {
  color: #174ea6;
}

/* 教师标准图谱对照 */
.std-split-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr);
  gap: 16px;
}

.std-col {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.std-col-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}

.std-paper {
  white-space: pre-wrap;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15px;
  line-height: 2.2;
  padding: 16px 18px;
  border-radius: 12px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  max-height: 440px;
  overflow-y: auto;
}

.std-mark {
  padding: 2px 4px;
  border-radius: 6px;
  cursor: pointer;
}

.std-mark.active {
  box-shadow: 0 0 0 2px #1a73e8;
}

.std-mark.tone-gm { background: #e8f0fe; color: #174ea6; }
.std-mark.tone-sf { background: #e6f4ea; color: #137333; }
.std-mark.tone-gf { background: #e4f7fb; color: #007b83; }
.std-mark.tone-sm { background: #fef7e0; color: #b06000; }
.std-mark.tone-empty { background: #f1f3f4; color: #3c4043; }

.std-mark-badge {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
}

.std-graph-stage {
  height: 360px;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  overflow: hidden;
}

.std-rel-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.std-rel-chip {
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
}

.std-rel-chip.active {
  background: #e8f0fe;
  border-color: #1a73e8;
  color: #174ea6;
}

@media (max-width: 960px) {
  .mf-doc-card.no-check {
    grid-template-columns: 1fr;
  }
  .doc-score-slot {
    justify-content: flex-start;
  }
  .std-split-grid {
    grid-template-columns: 1fr;
  }
}
</style>
