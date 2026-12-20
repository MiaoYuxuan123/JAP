<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { isFullScore, reportContext, reportOrigin, reportState, taskContext } from './reportNavigation'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  FileText,
  GitBranch,
  ListChecks,
  MapPin,
  MessageSquareText,
  RotateCcw,
  Sparkles
} from 'lucide-vue-next'
import client from '../api/client'
import GraphCanvas from '../components/GraphCanvas.vue'
import CommentEditor from './CommentEditor.vue'
import VersionChanges from './VersionChanges.vue'
import MiniRelationGraph from './MiniRelationGraph.vue'
import { isTeacher, useRequest, formatTime, modeLabels } from './shared'
import {
  buildSmartDiagnostics,
  formatTagName,
  formatTagShort,
  toneClass,
  spanIoU
} from './diagnosticEngine'

const route = useRoute()
const origin = computed(() => reportOrigin(route, teacher))
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const data = ref(null)
const activeTab = ref('issues') // 'issues' | 'standard' | 'graph'
const graphLayout = ref('split')
const categoryFilter = ref('ALL')
const selectedUid = ref('')
const focusStudentRelId = ref('')
const focusGoldRelId = ref('')

const paperDrawer = ref(false)
const paperSource = ref('standard')
const paperBodyRef = ref(null)
const highlightedPropId = ref('')
const commentExpanded = ref(false)
const commentBanner = ref(null)
const previousVersion = computed(() => {
  const list = sortedVersions.value
  return list[list.findIndex(v => String(v.id) === String(data.value?.id)) - 1]
})
async function locateChange(item) {
  categoryFilter.value = 'ALL'
  activeTab.value = 'issues'
  selectedUid.value = item.uid
  await nextTick()
  detailPane.value?.scrollIntoView({ block: 'nearest' })
}

const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

const studentProps = computed(() => data.value?.answer?.propositions || [])
const studentRels = computed(() => (data.value?.answer?.relations || []).filter((r) => Boolean(r.type)))
const standardProps = computed(() => data.value?.standard?.propositions || [])
const standardRels = computed(() => (data.value?.standard?.relations || []).filter((r) => Boolean(r.type)))

const showGraphTab = computed(() => {
  const mode = data.value?.mode || 'FULL_GRAPH'
  return mode !== 'LABEL' && mode !== 'SEGMENTATION' && (studentRels.value.length > 0 || standardRels.value.length > 0)
})

const activeDimPills = computed(() => {
  if (!data.value) return []
  const mode = data.value.mode || 'FULL_GRAPH'
  if (mode === 'SEGMENTATION') return [{ label: '切割', score: data.value.segmentScore }]
  if (mode === 'LABEL') return [{ label: '标签', score: data.value.labelScore }]
  if (mode === 'RELATION') return [{ label: '关系', score: data.value.relationScore }]
  const dims = [
    { label: '切割', score: data.value.segmentScore },
    { label: '标签', score: data.value.labelScore }
  ]
  if (standardRels.value.length > 0 || studentRels.value.length > 0) {
    dims.push({ label: '关系', score: data.value.relationScore })
  }
  return dims
})

const sortedVersions = computed(() =>
  [...(data.value?.versionHistory || [])]
    .sort((a, b) => Number(a.version || 0) - Number(b.version || 0))
    .map((v, idx, arr) => {
      const prev = idx > 0 ? arr[idx - 1] : null
      const delta = prev ? Number(v.totalScore || 0) - Number(prev.totalScore || 0) : null
      return { ...v, delta, prevVersion: prev?.version ?? null }
    })
)

const currentVersionDelta = computed(() => {
  const cur = data.value
  if (!cur) return null
  const hit = sortedVersions.value.find((v) => String(v.id) === String(cur.id))
  if (!hit || hit.delta === null) return null
  return { prevVersion: hit.prevVersion, delta: hit.delta }
})

function switchVersion(subId) {
  if (!subId || String(subId) === String(data.value?.id)) return
  router.push({ path: `/learning/submissions/${subId}`, query: reportContext(route.query) })
}

// 统一诊断归并引擎（与「错题复习」共用，保证错题口径与数量 100% 一致）
const smartIssues = computed(() => {
  if (!data.value || isFullScore(data.value.totalScore)) return []
  return buildSmartDiagnostics({
    issues: data.value.report?.issues || [],
    body: data.value.body || '',
    standard: data.value.standard || {},
    answer: data.value.answer || {},
    mode: data.value.mode || 'FULL_GRAPH'
  })
})

const categoryTabs = computed(() => {
  const counts = new Map()
  for (const item of smartIssues.value) {
    counts.set(item.category, (counts.get(item.category) || 0) + 1)
  }
  const labels = {
    boundary: '边界划偏',
    missed: '遗漏命题',
    extra: '多余切割',
    label: '标签偏差',
    relation: '关系偏差',
    other: '其他'
  }
  return [...counts.entries()].map(([key, count]) => ({
    key,
    label: labels[key] || key,
    count
  }))
})

const filteredSmartIssues = computed(() =>
  categoryFilter.value === 'ALL'
    ? smartIssues.value
    : smartIssues.value.filter((i) => i.category === categoryFilter.value)
)

const selectedIndex = computed(() => {
  const idx = filteredSmartIssues.value.findIndex((i) => i.uid === selectedUid.value)
  return idx >= 0 ? idx : 0
})

const selectedItem = computed(() => filteredSmartIssues.value[selectedIndex.value] || null)

watch(filteredSmartIssues, (list) => {
  if (!list.length) {
    selectedUid.value = ''
    return
  }
  if (!list.some((i) => i.uid === selectedUid.value)) {
    selectedUid.value = list[0].uid
  }
})

function stepIssue(delta) {
  const list = filteredSmartIssues.value
  if (!list.length) return
  const next = (selectedIndex.value + delta + list.length) % list.length
  selectedUid.value = list[next].uid
}

// Tab 2：标准标注全览对照（两阶段全局最优匹配：优先 IoU>=0.8，再匹配剩余边界偏差，与后端评分器一致）
const standardComparisonRows = computed(() => {
  const mode = data.value?.mode || 'FULL_GRAPH'
  const fixed = mode === 'LABEL' || mode === 'RELATION'
  const matchedByStdIdx = new Map()
  const usedStuIds = new Set()

  if (fixed) {
    standardProps.value.forEach((std, stdIdx) => {
      const stu = studentProps.value.find((p) => p.propId === std.propId) || null
      if (stu) {
        matchedByStdIdx.set(stdIdx, { stu, iou: 1 })
        usedStuIds.add(stu.propId)
      }
    })
  } else {
    const candidates = []
    standardProps.value.forEach((std, stdIdx) => {
      studentProps.value.forEach((stu, stuIdx) => {
        const iou = spanIoU(stu, std)
        if (iou > 0) candidates.push({ stdIdx, stuIdx, stu, iou })
      })
    })
    const sortByIou = (a, b) => (b.iou - a.iou) || (a.stdIdx - b.stdIdx) || (a.stuIdx - b.stuIdx)

    // 第一阶段：优先完成达到评分阈值（IoU >= 0.8）的全局最优匹配
    const strongPairs = candidates.filter((c) => c.iou >= 0.8).sort(sortByIou)
    for (const pair of strongPairs) {
      if (matchedByStdIdx.has(pair.stdIdx) || usedStuIds.has(pair.stu.propId)) continue
      matchedByStdIdx.set(pair.stdIdx, { stu: pair.stu, iou: pair.iou })
      usedStuIds.add(pair.stu.propId)
    }

    // 第二阶段：仅在剩余未匹配命题中寻找边界偏差对照
    const weakPairs = candidates.filter((c) => c.iou < 0.8).sort(sortByIou)
    for (const pair of weakPairs) {
      if (matchedByStdIdx.has(pair.stdIdx) || usedStuIds.has(pair.stu.propId)) continue
      matchedByStdIdx.set(pair.stdIdx, { stu: pair.stu, iou: pair.iou })
      usedStuIds.add(pair.stu.propId)
    }
  }

  const rows = standardProps.value.map((std, stdIdx) => {
    const hit = matchedByStdIdx.get(stdIdx)
    const matchedStu = hit?.stu || null
    const bestIou = hit?.iou || 0

    let status = 'missed'
    let statusText = '未划出（遗漏）'
    if (matchedStu && bestIou >= 0.8) {
      if (mode === 'SEGMENTATION' || mode === 'RELATION') {
        status = 'ok'
        statusText = '切割正确 ✓'
      } else if (matchedStu.tag === std.tag) {
        status = 'ok'
        statusText = '切分与定性均正确 ✓'
      } else {
        status = 'label-wrong'
        statusText = `标签选为：${formatTagName(matchedStu.tag)}`
      }
    } else if (matchedStu && bestIou > 0) {
      status = 'boundary'
      statusText = `边界划偏（重合 ${Math.round(bestIou * 100)}%）`
    }

    return {
      std,
      stu: matchedStu,
      iouPct: Math.round(bestIou * 100),
      status,
      statusText
    }
  })

  const extraStu = fixed ? [] : studentProps.value.filter((p) => !usedStuIds.has(p.propId))
  return { rows, extraStu }
})

const relationIssues = computed(() =>
  smartIssues.value.filter((i) => i.isRel)
)

const latest = computed(() => sortedVersions.value.at(-1))
const state = computed(() => reportState({
  version: data.value?.version, latestVersion: latest.value?.version,
  score: data.value?.totalScore, latestScore: latest.value?.totalScore,
  hasIssues: smartIssues.value.length > 0,
  canRetry: Boolean(!teacher && data.value?.allowRetry && !data.value.overdue && !data.value.archived)
}))
const isHistory = computed(() => state.value.history)
const revisionReason = computed(() => {
  if (data.value?.archived) return '班级已归档，可查看历史答卷。'
  if (data.value?.overdue) return '任务已截止，可继续复习错题。'
  if (!data.value?.allowRetry) return '本任务不允许重交，可在错题复习中练习。'
  return ''
})

const detailPane = ref(null)
const issueList = ref(null)
watch(selectedItem, async () => {
  await nextTick()
  if (detailPane.value) detailPane.value.scrollTop = 0
  const list = issueList.value
  const row = list?.querySelector('.active')
  if (!row) return
  const top = row.getBoundingClientRect().top - list.getBoundingClientRect().top
  if (top < 0 || top + row.offsetHeight > list.clientHeight) list.scrollTop += top
})

function selectIssue(item) {
  selectedUid.value = item.uid
  if (window.matchMedia('(max-width: 980px)').matches) {
    nextTick(() => detailPane.value?.scrollIntoView({ block: 'start' }))
  }
}

function goRevise(item = null) {
  if (!state.value.canRevise) return
  if (data.value.assignmentCaseId) {
    const props = item?.sourceKind === 'answer' ? studentProps.value : standardProps.value
    const anchor = props.find(p => p.propId === item?.targetPropId)
    const query = { ...reportContext(route.query), mode: trainModeMap[data.value.mode] || 'FULL_GRAPH', report: data.value.id }
    if (item) {
      query.issue = item.category
      query.index = smartIssues.value.indexOf(item) + 1
      if (anchor) {
        query.start = anchor.startPos
        query.end = anchor.endPos
      }
      if (data.value.mode === 'RELATION') query.rel = item.relId
    }
    router.push({
      path: `/learn/assignment/${data.value.assignmentId}/cases/${data.value.assignmentCaseId}`,
      query
    })
  } else {
    router.push({ path: `/learning/tasks/${data.value.assignmentId}`, query: taskContext(route.query) })
  }
}

function goBack() {
  if (origin.value.to) return router.push(origin.value.to)
  if (!data.value) {
    router.back()
    return
  }
  router.push({
    path: teacher ? `/teaching/tasks/${data.value.assignmentId}` : `/learning/tasks/${data.value.assignmentId}`,
    query: taskContext(route.query)
  })
}

const focusRequest = ref(0)
function jumpToGraphForIssue(item) {
  graphLayout.value = 'split'
  focusRequest.value++
  if (item?.relId) {
    if (item.isExtra) {
      focusStudentRelId.value = item.relId
      focusGoldRelId.value = ''
    } else {
      focusGoldRelId.value = item.relId
      focusStudentRelId.value =
        data.value?.mode === 'RELATION' && studentRels.value.some((r) => r.relId === item.relId) ? item.relId : ''
    }
  }
  activeTab.value = 'graph'
}

const paperAnchor = ref(null)
function locateInFullPaper(propId, source = 'standard') {
  paperSource.value = source
  highlightedPropId.value = propId || ''
  paperAnchor.value = activePaperProps.value.find(p => p.propId === propId)
  paperDrawer.value = true
}

function scrollPaper() {
  const body = paperBodyRef.value
  if (!body) return
  const target = body.querySelector('.is-focused')
  if (target) target.scrollIntoView({ block: 'center' })
  else if (!paperAnchor.value) body.scrollTop = 0
}

async function switchPaper(source) {
  if (source === paperSource.value) return
  paperSource.value = source
  const anchor = paperAnchor.value
  if (!anchor) return
  // 两份标注的编号可能不同，按原文重叠范围定位。
  let overlap = 0
  highlightedPropId.value = ''
  for (const p of activePaperProps.value) {
    const size = Math.min(p.endPos, anchor.endPos) - Math.max(p.startPos, anchor.startPos)
    if (size > overlap) {
      overlap = size
      highlightedPropId.value = p.propId
    }
  }
  await nextTick()
  scrollPaper()
}

const activePaperProps = computed(() => (paperSource.value === 'answer' ? studentProps.value : standardProps.value))

const paperSegments = computed(() => {
  const text = data.value?.body || ''
  if (!text) return []
  const sorted = [...activePaperProps.value]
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

async function load() {
  focusStudentRelId.value = ''
  focusGoldRelId.value = ''
  highlightedPropId.value = ''
  categoryFilter.value = 'ALL'
  await run(async () => {
    data.value = await client.get(`/teaching/submissions/${route.params.id}`)
    activeTab.value = 'issues'
  })
  if (data.value?.teacherComment && route.query.focus === 'comment') {
    commentExpanded.value = true
    await nextTick()
    commentBanner.value?.focus()
  }
  if (smartIssues.value.length) {
    const key = route.query.issueKey
    const match = key && smartIssues.value.find(item => item.rawKeys?.includes(key))
    // 标签问题有时合并到同一命题的切分诊断。
    const merged = typeof key === 'string' && key.startsWith('LABEL-')
      ? smartIssues.value.find(item => item.targetPropId === key.slice(6) && item.sourceKind === 'standard')
      : null
    selectedUid.value = (match || merged || smartIssues.value[Number(route.query.index) - 1] || smartIssues.value[0]).uid
    if (key && !match && !merged) ElMessage.info('该记录没有单独的诊断项，已打开完整报告。')
  }
}

onMounted(load)
</script>

<template>
  <div class="mf-task-hub sub-shell" v-loading="busy">
    <p v-if="error" class="teaching-error" role="alert">{{ error }} <el-button v-if="!data" link type="primary" @click="load">重新加载</el-button></p>

    <template v-if="data">
      <!-- 1. 顶部双行结构化成绩与版本进步栏 -->
      <header class="mf-task-banner sub-header-card">
        <div class="sub-header-row-top">
          <div class="sub-top-left">
            <button type="button" class="mf-ghost-btn sub-back-pill" @click="goBack">
              <ArrowLeft :size="15" /> {{ origin.label }}
            </button>
            <RouterLink v-if="teacher && !origin.to && route.query.issueKey" to="/teaching" class="report-home">返回教学概览</RouterLink>
            <h1 class="sub-case-title">{{ data.title || '批改报告' }}</h1>
          </div>

          <div class="sub-top-actions">
            <CommentEditor v-if="teacher" :submission="data" :history="isHistory" @saved="data.teacherComment = $event" />
            <button v-else-if="isHistory" type="button" class="mf-cta-btn sub-action-pill" @click="switchVersion(latest.id)">查看最新版本</button>
            <button v-else-if="state.complete" type="button" class="mf-cta-btn sub-action-pill" @click="router.push('/learning/cases')">练习其他案例</button>
            <button v-else-if="state.canRevise" type="button" class="mf-cta-btn sub-action-pill" @click="goRevise()">
              <RotateCcw :size="15" /> 订正错题
            </button>
          </div>
        </div>

        <div class="sub-header-row-meta">
          <div class="sub-meta-left">
            <strong v-if="teacher">{{ data.studentName || '学生 #' + data.userId }} · {{ data.className }}</strong>
            <span v-if="data.mode" class="task-role-tag role-annotate">{{ modeLabels[data.mode] || data.mode }}</span>
            <span class="mf-wb-badge">V{{ data.version }}</span>
            <span class="sub-time">{{ formatTime(data.submittedAt) }}</span>

            <template v-if="sortedVersions.length > 1">
              <span class="meta-dot">·</span>
              <div v-if="sortedVersions.length <= 3" class="ver-inline-list" role="group" aria-label="切换历史版本">
                <button
                  v-for="v in sortedVersions"
                  :key="v.id"
                  type="button"
                  class="ver-mini-btn"
                  :class="{ active: String(v.id) === String(data.id) }"
                  @click="switchVersion(v.id)"
                >
                  V{{ v.version }} · {{ v.totalScore }}分
                </button>
              </div>
              <el-select
                v-else
                :model-value="data.id"
                size="small"
                class="ver-select"
                aria-label="切换历史版本"
                @change="switchVersion"
              >
                <el-option
                  v-for="v in sortedVersions"
                  :key="v.id"
                  :value="v.id"
                  :label="`V${v.version} · ${v.totalScore}分${v.delta > 0 ? ` (↑${v.delta})` : v.delta < 0 ? ` (↓${Math.abs(v.delta)})` : ''}`"
                />
              </el-select>
            </template>
          </div>

          <div class="score-summary-box">
            <span class="score-pill" :class="{ high: data.totalScore >= 85, warn: data.totalScore < 60 }">
              <strong>{{ data.totalScore }}</strong><small>分</small>
            </span>
            <span
              v-if="currentVersionDelta"
              class="delta-pill"
              :class="{ up: currentVersionDelta.delta > 0, down: currentVersionDelta.delta < 0 }"
            >
              较 V{{ currentVersionDelta.prevVersion }}
              <template v-if="currentVersionDelta.delta > 0">↑ {{ currentVersionDelta.delta }} 分</template>
              <template v-else-if="currentVersionDelta.delta < 0">↓ {{ Math.abs(currentVersionDelta.delta) }} 分</template>
              <template v-else>持平</template>
            </span>
            <div class="dim-inline-list">
              <span v-for="d in activeDimPills" :key="d.label" class="dim-mini">{{ d.label }} <b>{{ d.score }}</b></span>
            </div>
          </div>
        </div>
      </header>

      <div v-if="isHistory" class="report-notice" role="status">
        {{ state.notice }}
        <el-button v-if="teacher" link type="primary" @click="switchVersion(latest.id)">查看最新版本</el-button>
      </div>
      <div v-else-if="!teacher && !state.complete && revisionReason" class="report-notice">{{ revisionReason }}</div>

      <!-- 教师评语横幅（有评语才展示） -->
      <div v-if="data.teacherComment" ref="commentBanner" tabindex="-1" class="teacher-banner">
        <div class="tb-main">
          <span class="tb-label"><MessageSquareText :size="14" /> 教师评语</span>
          <p class="tb-text" :class="{ clamped: !commentExpanded }">{{ data.teacherComment }}</p>
        </div>
        <button
          v-if="data.teacherComment.length > 75"
          type="button"
          class="tb-toggle"
          @click="commentExpanded = !commentExpanded"
        >
          {{ commentExpanded ? '收起' : '展开全文' }}
        </button>
      </div>

      <VersionChanges v-if="previousVersion" :previous="previousVersion" :current="data" :issues="smartIssues" @locate="locateChange" />

      <!-- 2. 三大清晰阅卷视角切换栏 -->
      <div class="mf-quick-bar sub-nav-bar">
        <div class="mf-lock-pills" role="group" aria-label="报告视图">
          <button
            type="button"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'issues', 'is-urgent': smartIssues.length > 0 }"
            :aria-pressed="activeTab === 'issues'" @click="activeTab = 'issues'"
          >
            <Sparkles :size="14" /> 错题诊断
            <span class="mf-lock-count">{{ smartIssues.length }}</span>
          </button>
          <button
            type="button"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'standard' }"
            :aria-pressed="activeTab === 'standard'" @click="activeTab = 'standard'"
          >
            <ListChecks :size="14" /> 标注对照
            <span class="mf-lock-count">{{ standardProps.length }}</span>
          </button>
          <button
            v-if="showGraphTab"
            type="button"
            class="mf-lock-pill"
            :class="{ active: activeTab === 'graph' }"
            :aria-pressed="activeTab === 'graph'" @click="activeTab = 'graph'"
          >
            <GitBranch :size="14" /> 图谱对比
          </button>
        </div>

        <div class="sub-nav-right">
          <button
            v-if="!teacher && !isHistory && !state.complete"
            type="button"
            class="mf-ghost-btn sub-nav-btn"
            @click="router.push(`/learning/mistakes?assignmentId=${data.assignmentId}`)"
          >
            错题复习
          </button>
          <button
            type="button"
            class="mf-ghost-btn sub-nav-btn"
            @click="locateInFullPaper('', 'standard')"
          >
            <FileText :size="14" /> 查看原文
          </button>
        </div>
      </div>

      <!-- ==================== Tab 1：错漏智能诊断（智能归并边界偏差 + 字级 Diff + 法学人话语义） ==================== -->
      <section v-if="activeTab === 'issues'" class="sub-workspace">
        <div v-if="!smartIssues.length" class="hub-card perfect-state">
          <CheckCircle2 :size="46" color="#1e8e3e" />
          <h2>本次批改未发现错漏</h2>
          <p class="muted">{{ data.report?.rule }}</p>
          <div class="perfect-actions">
            <button type="button" class="mf-ghost-btn" :aria-pressed="activeTab === 'standard'" @click="activeTab = 'standard'">查看标准标注对照</button>
            <button v-if="showGraphTab" type="button" class="mf-cta-btn" :aria-pressed="activeTab === 'graph'" @click="activeTab = 'graph'">查看标准论证图谱 →</button>
          </div>
        </div>

        <div v-else class="diag-split">
          <!-- 左栏：精简清晰、一眼扫懂的错漏清单 -->
          <aside class="hub-card diag-list-pane">
            <div class="diag-list-head">
              <strong>待改进项（{{ filteredSmartIssues.length }}）</strong>
              <div v-if="categoryTabs.length > 1" class="diag-filter-pills">
                <button type="button" class="mini-pill" :class="{ active: categoryFilter === 'ALL' }" @click="categoryFilter = 'ALL'">
                  全部
                </button>
                <button
                  v-for="ct in categoryTabs"
                  :key="ct.key"
                  type="button"
                  class="mini-pill"
                  :class="{ active: categoryFilter === ct.key }"
                  @click="categoryFilter = ct.key"
                >
                  {{ ct.label }} {{ ct.count }}
                </button>
              </div>
            </div>

            <div ref="issueList" class="diag-list-scroll">
              <button
                v-for="item in filteredSmartIssues"
                :key="item.uid"
                type="button"
                class="diag-list-item"
                :class="{ active: selectedItem && selectedItem.uid === item.uid }"
                :aria-current="selectedItem?.uid === item.uid ? 'step' : undefined"
                @click="selectIssue(item)"
              >
                <div class="dli-top">
                  <span class="cat-badge" :class="`cat-${item.tagType}`">{{ item.categoryLabel }}</span>
                  <span class="dli-summary">{{ item.shortBadge }}</span>
                </div>
                <p class="dli-preview">{{ item.preview }}</p>
              </button>
            </div>
          </aside>

          <!-- 右栏：所见即所得阅卷显微镜 -->
          <article v-if="selectedItem" ref="detailPane" class="hub-card diag-detail-pane">
            <div :key="selectedItem.uid" class="detail-scroll">
              <div class="detail-head">
                <div class="detail-head-left">
                  <span class="cat-badge" :class="`cat-${selectedItem.tagType}`">{{ selectedItem.categoryLabel }}</span>
                  <h2 class="detail-headline" aria-live="polite">{{ selectedItem.headline }}</h2>
                </div>
                <div class="detail-nav">
                  <button type="button" class="mf-ghost-btn step-btn" :disabled="filteredSmartIssues.length <= 1" @click="stepIssue(-1)">
                    <ChevronLeft :size="14" /> 上一项
                  </button>
                  <span class="detail-counter">{{ selectedIndex + 1 }} / {{ filteredSmartIssues.length }}</span>
                  <button type="button" class="mf-ghost-btn step-btn" :disabled="filteredSmartIssues.length <= 1" @click="stepIssue(1)">
                    下一项 <ChevronRight :size="14" />
                  </button>
                </div>
              </div>

              <!-- 情形 A：切割边界划偏 → 只保留清晰的一句文字差异 + 一句结论；原范围与评分阈值按需展开 -->
              <template v-if="selectedItem.category === 'boundary'">
                <div class="diff-card">
                  <div class="diff-card-head">
                    <strong>文字差异</strong>
                    <div class="diff-legend">
                      <span class="lg-missed">绿底 = 漏划</span>
                      <span class="lg-extra">红线 = 多划</span>
                    </div>
                  </div>
                  <p class="diff-sentence">
                    <template v-for="(run, rIdx) in selectedItem.diff.runs" :key="rIdx">
                      <span v-if="run.kind === 'same'" class="diff-run-same">{{ run.text }}</span>
                      <del v-else-if="run.kind === 'extra'" class="diff-run-extra">{{ run.text }}</del>
                      <ins v-else class="diff-run-missed">{{ run.text }}</ins>
                    </template>
                  </p>
                  <p class="diff-summary-line">{{ selectedItem.conciseReason }}</p>
                </div>

                <div class="diag-action-strip">
                  <button
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="locateInFullPaper(selectedItem.targetPropId, selectedItem.sourceKind)"
                  >
                    <MapPin :size="14" /> 定位原文
                  </button>
                  <button v-if="state.canRevise" type="button" class="mf-cta-btn diag-inline-btn" @click="goRevise(selectedItem)">
                    <RotateCcw :size="14" /> 订正这一项
                  </button>
                </div>

                <details class="extra-details">
                  <summary>查看评分依据与原文语境</summary>
                  <div class="extra-details-body">
                    <p class="basis-line">{{ selectedItem.scoringBasis }}</p>
                    <div class="compare-grid">
                      <div class="compare-box wrong">
                        <span>{{ teacher ? '学生切分' : '我划出的范围' }}（{{ selectedItem.stuProp.text.length }} 字）</span>
                        <p class="compare-quote">{{ selectedItem.stuProp.text }}</p>
                      </div>
                      <div class="compare-box gold">
                        <span>参考标准（{{ selectedItem.stdProp.text.length }} 字）<b v-if="selectedItem.stdProp.tag"> · {{ formatTagName(selectedItem.stdProp.tag) }}</b></span>
                        <p class="compare-quote">{{ selectedItem.stdProp.text }}</p>
                      </div>
                    </div>
                    <div v-if="selectedItem.excerpt" class="excerpt-box compact">
                      <div class="excerpt-head">
                        <span class="excerpt-loc">第 {{ selectedItem.excerpt.paragraphNo }} 段 · 约全文 {{ selectedItem.excerpt.percent }}% 处</span>
                      </div>
                      <p class="excerpt-paper">
                        <span v-if="selectedItem.excerpt.leadingEllipsis" class="ellipsis">……</span>{{ selectedItem.excerpt.beforeText }}<mark class="excerpt-mark">{{ selectedItem.excerpt.targetText }}</mark>{{ selectedItem.excerpt.afterText }}<span v-if="selectedItem.excerpt.trailingEllipsis" class="ellipsis">……</span>
                      </p>
                    </div>
                  </div>
                </details>
              </template>

              <!-- 情形 B：遗漏标准命题 -->
              <template v-else-if="selectedItem.category === 'missed'">
                <div class="compare-box gold single-box">
                  <span>遗漏的标准命题 {{ selectedItem.stdProp?.propId || '' }}<b v-if="selectedItem.stdProp?.tag"> · {{ formatTagName(selectedItem.stdProp.tag) }}</b></span>
                  <p class="compare-quote">{{ selectedItem.preview }}</p>
                </div>
                <div class="advice-box">
                  <span class="advice-title">说明</span>
                  <p>{{ selectedItem.conciseReason }} {{ selectedItem.advice }}</p>
                </div>
                <div class="diag-action-strip">
                  <button
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="locateInFullPaper(selectedItem.targetPropId, selectedItem.sourceKind)"
                  >
                    <MapPin :size="14" /> 定位原文
                  </button>
                  <button v-if="state.canRevise" type="button" class="mf-cta-btn diag-inline-btn" @click="goRevise(selectedItem)">
                    <RotateCcw :size="14" /> 订正这一项
                  </button>
                </div>
                <details v-if="selectedItem.excerpt" class="extra-details">
                  <summary>查看原文语境（第 {{ selectedItem.excerpt.paragraphNo }} 段）</summary>
                  <div class="extra-details-body">
                    <p class="excerpt-paper">
                      <span v-if="selectedItem.excerpt.leadingEllipsis" class="ellipsis">……</span>{{ selectedItem.excerpt.beforeText }}<mark class="excerpt-mark">{{ selectedItem.excerpt.targetText }}</mark>{{ selectedItem.excerpt.afterText }}<span v-if="selectedItem.excerpt.trailingEllipsis" class="ellipsis">……</span>
                    </p>
                  </div>
                </details>
              </template>

              <!-- 情形 C：多余切割 -->
              <template v-else-if="selectedItem.category === 'extra'">
                <div class="compare-box wrong single-box">
                  <span>{{ teacher ? '学生多余切分' : '多余划出的片段' }}</span>
                  <p class="compare-quote">{{ selectedItem.preview }}</p>
                </div>
                <div class="advice-box">
                  <span class="advice-title">判断依据</span>
                  <p>{{ selectedItem.conciseReason }} {{ selectedItem.advice }}</p>
                </div>
                <div class="diag-action-strip">
                  <button
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="locateInFullPaper(selectedItem.targetPropId, selectedItem.sourceKind)"
                  >
                    <MapPin :size="14" /> 定位原文
                  </button>
                  <button v-if="state.canRevise" type="button" class="mf-cta-btn diag-inline-btn" @click="goRevise(selectedItem)">
                    <RotateCcw :size="14" /> 订正这一项
                  </button>
                </div>
              </template>

              <!-- 情形 D：标签 / 法源定性错误 → 原句 + 简洁 A→B 对比 + 结合线索的判断依据 -->
              <template v-else-if="selectedItem.category === 'label'">
                <blockquote class="prop-quote-card">
                  “{{ selectedItem.preview }}”
                </blockquote>

                <div class="label-arrow-bar">
                  <div class="lab-chip wrong">
                    <small>{{ teacher ? '学生选择' : '我的选择' }}</small>
                    <strong>{{ selectedItem.studentDisplay }}</strong>
                  </div>
                  <span class="lab-arrow" aria-hidden="true">→</span>
                  <div class="lab-chip gold">
                    <small>参考标准</small>
                    <strong>{{ selectedItem.expectedDisplay }}</strong>
                  </div>
                </div>

                <div class="advice-box">
                  <span class="advice-title">判断依据</span>
                  <p>{{ selectedItem.advice }}</p>
                </div>

                <div class="diag-action-strip">
                  <button
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="locateInFullPaper(selectedItem.targetPropId, selectedItem.sourceKind)"
                  >
                    <MapPin :size="14" /> 定位原文
                  </button>
                  <button v-if="state.canRevise" type="button" class="mf-cta-btn diag-inline-btn" @click="goRevise(selectedItem)">
                    <RotateCcw :size="14" /> 订正这一项
                  </button>
                </div>

                <details v-if="selectedItem.excerpt" class="extra-details">
                  <summary>查看原文语境（第 {{ selectedItem.excerpt.paragraphNo }} 段 · 约全文 {{ selectedItem.excerpt.percent }}% 处）</summary>
                  <div class="extra-details-body">
                    <p class="excerpt-paper">
                      <span v-if="selectedItem.excerpt.leadingEllipsis" class="ellipsis">……</span>{{ selectedItem.excerpt.beforeText }}<mark class="excerpt-mark">{{ selectedItem.excerpt.targetText }}</mark>{{ selectedItem.excerpt.afterText }}<span v-if="selectedItem.excerpt.trailingEllipsis" class="ellipsis">……</span>
                    </p>
                  </div>
                </details>
              </template>

              <!-- 情形 E：逻辑关系错误 → 直接渲染局部论证微图谱 -->
              <template v-else-if="selectedItem.isRel">
                <MiniRelationGraph
                  v-if="selectedItem.miniGraph"
                  :mini-graph="selectedItem.miniGraph"
                  :teacher="teacher"
                />

                <div class="advice-box">
                  <span class="advice-title">判断依据</span>
                  <p>{{ selectedItem.advice }}</p>
                </div>

                <div class="diag-action-strip">
                  <button
                    v-if="showGraphTab"
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="jumpToGraphForIssue(selectedItem)"
                  >
                    <GitBranch :size="14" /> 在完整图谱中查看
                  </button>
                  <button
                    v-if="selectedItem.targetPropId"
                    type="button"
                    class="mf-ghost-btn diag-inline-btn"
                    @click="locateInFullPaper(selectedItem.targetPropId, selectedItem.sourceKind)"
                  >
                    <MapPin :size="14" /> 定位原文
                  </button>
                  <button v-if="state.canRevise" type="button" class="mf-cta-btn diag-inline-btn" @click="goRevise(selectedItem)">
                    <RotateCcw :size="14" /> 订正这一项
                  </button>
                </div>
              </template>

              <!-- 兜底其他类型 -->
              <template v-else>
                <div class="compare-grid">
                  <div class="compare-box wrong">
                    <span>{{ teacher ? '学生判断' : '我的判断' }}</span>
                    <strong>{{ selectedItem.studentDisplay }}</strong>
                  </div>
                  <div class="compare-box gold">
                    <span>参考标准答案</span>
                    <strong>{{ selectedItem.expectedDisplay }}</strong>
                  </div>
                </div>
                <div v-if="selectedItem.advice" class="advice-box">
                  <span class="advice-title">说明</span>
                  <p>{{ selectedItem.advice }}</p>
                </div>
              </template>
            </div>
          </article>
        </div>
      </section>

      <!-- ==================== Tab 2：标准标注全览对照（完整看清每一条标准答案 vs 自己标了什么） ==================== -->
      <section v-else-if="activeTab === 'standard'" class="hub-card standard-compare-wrap">
        <div class="std-compare-head">
          <div>
            <h2>标准命题标注全览（共 {{ standardComparisonRows.rows.length }} 条）</h2>
            <p class="muted">左侧为参考标准命题及法学定性，右侧为你对应的作答匹配情况，点击可定位原文。</p>
          </div>
          <button type="button" class="mf-ghost-btn sub-nav-btn" @click="locateInFullPaper('', 'standard')">
            <FileText :size="14" /> 在原文中高亮通读
          </button>
        </div>

        <div class="std-compare-list">
          <article
            v-for="row in standardComparisonRows.rows"
            :key="row.std.propId"
            class="std-compare-row"
            :class="`st-${row.status}`"
          >
            <div class="scr-left">
              <div class="scr-meta">
                <span class="member-id">{{ row.std.propId }}</span>
                <span class="member-tag" :class="toneClass(row.std.tag)">{{ formatTagName(row.std.tag) }}</span>
              </div>
              <p class="scr-text">{{ row.std.text }}</p>
            </div>

            <div class="scr-right">
              <span class="scr-status" :class="`st-${row.status}`">{{ row.statusText }}</span>
              <p v-if="row.status === 'boundary' && row.stu" class="scr-stu-text">
                我划出：{{ row.stu.text }}
              </p>
              <button
                type="button"
                class="link-action"
                @click="locateInFullPaper(row.std.propId, 'standard')"
              >
                定位原文 ↗
              </button>
            </div>
          </article>
        </div>

        <div v-if="standardComparisonRows.extraStu.length" class="extra-stu-block">
          <h3>你额外切分但不在标准中的片段（{{ standardComparisonRows.extraStu.length }} 条）</h3>
          <div v-for="p in standardComparisonRows.extraStu" :key="p.propId" class="extra-stu-row">
            <span class="member-id">{{ p.propId }}</span>
            <span>{{ p.text }}</span>
            <button type="button" class="link-action" @click="locateInFullPaper(p.propId, 'answer')">定位 ↗</button>
          </div>
        </div>
      </section>

      <!-- ==================== Tab 3：论证图谱对比 ==================== -->
      <section v-else class="hub-card graph-workspace">
        <div class="graph-toolbar">
          <div class="graph-toolbar-left">
            <div class="mf-lock-pills">
              <button type="button" class="mf-lock-pill" :class="{ active: graphLayout === 'split' }" @click="graphLayout = 'split'">双图并排</button>
              <button type="button" class="mf-lock-pill" :class="{ active: graphLayout === 'answer' }" @click="graphLayout = 'answer'">仅看作答</button>
              <button type="button" class="mf-lock-pill" :class="{ active: graphLayout === 'standard' }" @click="graphLayout = 'standard'">仅看标准</button>
            </div>
            <div v-if="relationIssues.length" class="rel-quick-jump">
              <span>差异定位：</span>
              <button
                v-for="ri in relationIssues"
                :key="ri.uid"
                type="button"
                class="mini-pill"
                :class="{ active: focusGoldRelId === ri.relId || focusStudentRelId === ri.relId }"
                @click="jumpToGraphForIssue(ri)"
              >
                {{ ri.relId }}
              </button>
            </div>
          </div>
          <span class="muted">支持滚轮缩放与拖拽平移</span>
        </div>

        <div class="dual-graph-grid" :class="{ single: graphLayout !== 'split' }">
          <div v-if="graphLayout !== 'standard'" class="graph-col">
            <header class="graph-col-head student">
              <span>{{ teacher ? '学生作答论证图' : '我的作答论证图' }}</span>
              <small>{{ studentProps.length }} 要素 · {{ studentRels.length }} 关系</small>
            </header>
            <div class="graph-stage">
              <GraphCanvas
                :propositions="studentProps"
                :relations="studentRels"
                :active-relation-id="focusStudentRelId"
                :focus-relation-request="focusStudentRelId ? focusRequest : 0"
              />
            </div>
          </div>
          <div v-if="graphLayout !== 'answer'" class="graph-col">
            <header class="graph-col-head standard">
              <span>参考标准论证图</span>
              <small>{{ standardProps.length }} 要素 · {{ standardRels.length }} 关系</small>
            </header>
            <div class="graph-stage">
              <GraphCanvas
                :propositions="standardProps"
                :relations="standardRels"
                :active-relation-id="focusGoldRelId"
                :focus-relation-request="focusGoldRelId ? focusRequest : 0"
              />
            </div>
          </div>
        </div>
      </section>

      <!-- 按需抽屉 1：完整裁判文书标注卷宗 -->
      <el-drawer v-model="paperDrawer" @opened="scrollPaper" title="完整裁判文书标注卷宗" size="min(740px, 92vw)">
        <div class="drawer-paper-top">
          <div class="mf-lock-pills">
            <button type="button" class="mf-lock-pill" :class="{ active: paperSource === 'standard' }" @click="switchPaper('standard')">
              标准标注 <span class="mf-lock-count">{{ standardProps.length }}</span>
            </button>
            <button type="button" class="mf-lock-pill" :class="{ active: paperSource === 'answer' }" @click="switchPaper('answer')">
              {{ teacher ? '学生标注' : '我的标注' }} <span class="mf-lock-count">{{ studentProps.length }}</span>
            </button>
          </div>
          <span class="muted">共 {{ (data.body || '').length }} 字</span>
        </div>
        <p v-if="paperAnchor && !highlightedPropId" class="report-notice" role="status">此处没有对应标注。原句为“{{ paperAnchor.text }}”</p>
        <article ref="paperBodyRef" class="drawer-paper-body">
          <template v-for="(seg, i) in paperSegments" :key="i">
            <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
            <mark
              v-else
              :data-prop-id="seg.prop.propId"
              class="paper-mark"
              :class="[toneClass(seg.prop.tag), { 'is-focused': highlightedPropId === seg.prop.propId }]"
            >
              <sup class="paper-mark-tag">{{ seg.prop.propId }} · {{ formatTagShort(seg.prop.tag) }}</sup>{{ seg.text }}
            </mark>
          </template>
        </article>
      </el-drawer>

      <!-- 按需抽屉 2：教师评语抽屉 -->
    </template>
  </div>
</template>

<style scoped>
.sub-shell {
  gap: 14px;
}

.hub-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
}

/* 顶部双行结构化横幅 */
.sub-header-card {
  flex-direction: column;
  align-items: stretch;
  padding: 16px 22px;
  gap: 12px;
}

.sub-header-row-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}

.sub-top-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
  flex: 1 1 320px;
}

.sub-back-pill,
.sub-action-pill {
  height: 36px;
  padding: 0 16px;
  font-size: 13.5px;
  flex-shrink: 0;
}

.sub-case-title {
  margin: 0;
  font-size: 19px;
  font-weight: 700;
  color: #202124;
  line-height: 1.35;
  min-width: 0;
}

.sub-top-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.sub-header-row-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-top: 10px;
  border-top: 1px solid #eef0f3;
}

.sub-meta-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.sub-time {
  font-size: 12.5px;
  color: #5f6368;
}

.meta-dot {
  color: #9aa0a6;
}

.ver-inline-list {
  display: inline-flex;
  gap: 5px;
  flex-wrap: wrap;
}

.ver-select {
  width: 165px;
}

.ver-mini-btn {
  padding: 2px 10px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.ver-mini-btn.active {
  background: #1a73e8;
  border-color: #1a73e8;
  color: #fff;
  font-weight: 600;
}

.score-summary-box {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 4px 14px 4px 6px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid #dadce0;
}

.delta-pill {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  background: #f1f3f4;
  color: #5f6368;
  white-space: nowrap;
}

.delta-pill.up {
  background: #e6f4ea;
  color: #137333;
}

.delta-pill.down {
  background: #fef7e0;
  color: #b06000;
}

.score-pill {
  display: inline-flex;
  align-items: baseline;
  padding: 5px 12px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
}

.score-pill.high { background: #e6f4ea; color: #137333; }
.score-pill.warn { background: #fce8e6; color: #b3261e; }
.score-pill strong { font-size: 20px; line-height: 1; }
.score-pill small { font-size: 11px; margin-left: 2px; }

.dim-inline-list {
  display: flex;
  gap: 10px;
  font-size: 12.5px;
  color: #5f6368;
}

.dim-mini b { color: #202124; }

/* 教师评语条 */
.teacher-banner {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 18px;
  border-radius: 14px;
  background: #eef4fe;
  border: 1px solid #c2d7fa;
}

.tb-main {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.teacher-banner:focus { outline: 2px solid #1558bd; outline-offset: 3px; }
.tb-label {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  font-weight: 700;
  color: #174ea6;
}

.tb-text {
  margin: 0;
  font-size: 13.5px;
  color: #202124;
  line-height: 1.6;
  white-space: pre-wrap;
}

.tb-text.clamped {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.tb-toggle {
  flex: none;
  border: 0;
  background: none;
  color: #1a73e8;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}

.sub-nav-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub-nav-btn {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
}

/* Tab 1：左右诊断台 */
.perfect-state {
  padding: 56px 24px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 10px;
}

.perfect-state h2 { margin: 4px 0 0; font-size: 20px; }
.perfect-actions { display: flex; gap: 10px; margin-top: 8px; }

.diag-split {
  display: grid;
  grid-template-columns: 330px minmax(0, 1fr);
  gap: 14px;
  align-items: start;
}

.diag-list-pane {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: calc(100vh - 260px);
}

.diag-list-head {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-bottom: 10px;
  border-bottom: 1px solid #eef0f3;
}

.diag-list-head strong {
  font-size: 14.5px;
  color: #202124;
}

.diag-filter-pills {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
}

.mini-pill {
  border: 1px solid #dadce0;
  background: #fff;
  color: #5f6368;
  border-radius: 999px;
  padding: 3px 10px;
  font-size: 12px;
  cursor: pointer;
}

.mini-pill.active {
  background: #e8f0fe;
  border-color: #1a73e8;
  color: #0b57d0;
  font-weight: 600;
}

.diag-list-scroll {
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-right: 2px;
}

.diag-list-item {
  width: 100%;
  text-align: left;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  padding: 11px 12px;
  background: #fff;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition: border-color 0.14s ease, background-color 0.14s ease;
}

.diag-list-item:hover {
  background: #f8fafd;
  border-color: #c2d7fa;
}

.diag-list-item.active {
  background: #eef4fe;
  border-color: #1a73e8;
}

.dli-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.cat-badge {
  flex-shrink: 0;
  font-size: 11.5px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
}

.cat-warn { background: #fef7e0; color: #b06000; }
.cat-danger { background: #fce8e6; color: #b3261e; }

.dli-summary {
  font-size: 11.5px;
  color: #5f6368;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dli-preview {
  margin: 0;
  font-size: 13px;
  color: #202124;
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 右侧阅卷显微镜 */
.diag-detail-pane {
  padding: 20px 24px;
  max-height: calc(100vh - 260px);
  overflow-y: auto;
}

.detail-scroll {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f3;
}

.detail-head-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.detail-headline {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: #202124;
}

.detail-nav {
  display: flex;
  align-items: center;
  gap: 8px;
}

.step-btn {
  height: 32px;
  padding: 0 12px;
  font-size: 12.5px;
}

.step-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.detail-counter {
  font-size: 12.5px;
  color: #5f6368;
  min-width: 44px;
  text-align: center;
}

/* 字级红绿 Diff 卡片 */
.diff-card {
  border: 1px solid #dce6f5;
  border-radius: 14px;
  padding: 14px 16px;
  background: #f8fbff;
}

.diff-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 13px;
  color: #202124;
}

.diff-legend {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 11.5px;
}

.lg-same { color: #3c4043; background: #e8eaed; padding: 2px 7px; border-radius: 6px; }
.lg-extra { color: #b3261e; background: #fce8e6; padding: 2px 7px; border-radius: 6px; text-decoration: line-through; }
.lg-missed { color: #137333; background: #e6f4ea; padding: 2px 7px; border-radius: 6px; font-weight: 600; }

.diff-sentence {
  margin: 0;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15.5px;
  line-height: 2;
  color: #202124;
  white-space: pre-wrap;
}

.diff-run-same {
  background: #edf1f7;
  padding: 2px 1px;
  border-radius: 3px;
}

.diff-run-extra {
  background: #fce8e6;
  color: #b3261e;
  text-decoration: line-through;
  text-decoration-thickness: 1.8px;
  padding: 2px 2px;
  border-radius: 3px;
}

.diff-run-missed {
  background: #d7f3df;
  color: #0d652d;
  text-decoration: none;
  border-bottom: 2px solid #1e8e3e;
  padding: 2px 2px;
  border-radius: 3px;
  font-weight: 600;
}

/* 对照卡片 */
.compare-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.compare-box {
  border-radius: 12px;
  padding: 13px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.compare-box.wrong {
  background: #fff5f5;
  border: 1px solid #f6c9c5;
}

.compare-box.gold {
  background: #f2fbf5;
  border: 1px solid #b7e4c7;
}

.compare-box span {
  font-size: 12px;
  color: #5f6368;
}

.compare-box strong {
  font-size: 15.5px;
  color: #202124;
}

.compare-box.wrong strong { color: #b3261e; }
.compare-box.gold strong { color: #137333; }

.compare-quote {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: #202124;
  white-space: pre-wrap;
}

.advice-box {
  padding: 12px 16px;
  border-radius: 12px;
  background: #fef9e7;
  border: 1px solid #fde293;
}

.advice-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  font-weight: 700;
  color: #b06000;
  margin-bottom: 4px;
}

.advice-box p {
  margin: 0;
  font-size: 13.5px;
  color: #3c4043;
  line-height: 1.65;
}

.rel-members-box,
.excerpt-box {
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  background: #fafbfd;
}

.excerpt-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 13.5px;
  color: #202124;
}

.excerpt-loc {
  font-weight: 500;
  font-size: 12px;
  color: #5f6368;
  margin-left: 6px;
}

.link-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: 0;
  background: transparent;
  color: #1a73e8;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  padding: 2px 4px;
}

.link-action:hover {
  text-decoration: underline;
}

.member-cards {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.member-card-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid #e8eaed;
  font-size: 13px;
}

.member-id {
  font-weight: 700;
  color: #174ea6;
  background: #e8f0fe;
  padding: 1px 7px;
  border-radius: 6px;
  font-size: 12px;
}

.member-tag {
  font-size: 11.5px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 999px;
}

.member-tag.tone-gm { background: #e8f0fe; color: #174ea6; }
.member-tag.tone-sf { background: #e6f4ea; color: #137333; }
.member-tag.tone-gf { background: #e4f7fb; color: #007b83; }
.member-tag.tone-sm { background: #fef7e0; color: #b06000; }
.member-tag.tone-empty { background: #f1f3f4; color: #5f6368; }

.member-text {
  color: #202124;
  line-height: 1.55;
  flex: 1;
}

.excerpt-paper {
  margin: 0;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 14.5px;
  line-height: 2;
  color: #3c4043;
  white-space: pre-wrap;
}

.excerpt-mark {
  background: #fff1b8;
  color: #202124;
  padding: 2px 3px;
  border-radius: 4px;
}

.ellipsis {
  color: #9aa0a6;
}

/* Tab 2：标准标注全览对照 */
.standard-compare-wrap {
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.std-compare-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.std-compare-head h2 {
  margin: 0 0 4px;
  font-size: 17px;
  color: #202124;
}

.std-compare-head p {
  margin: 0;
}

.std-compare-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.std-compare-row {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) minmax(240px, 0.85fr);
  gap: 16px;
  align-items: center;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  border-left: 4px solid #1e8e3e;
  background: #fff;
}

.std-compare-row.st-boundary,
.std-compare-row.st-label-wrong {
  border-left-color: #f9ab00;
  background: #fffdf7;
}

.std-compare-row.st-missed {
  border-left-color: #d93025;
  background: #fffafa;
}

.scr-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.scr-text {
  margin: 0;
  font-size: 14px;
  color: #202124;
  line-height: 1.65;
}

.scr-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  text-align: right;
}

.scr-status {
  font-size: 12.5px;
  font-weight: 700;
  padding: 3px 10px;
  border-radius: 999px;
}

.scr-status.st-ok { background: #e6f4ea; color: #137333; }
.scr-status.st-boundary,
.scr-status.st-label-wrong { background: #fef7e0; color: #b06000; }
.scr-status.st-missed { background: #fce8e6; color: #b3261e; }

.scr-stu-text {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
  max-width: 100%;
}

.extra-stu-block {
  border-top: 1px solid #eef0f3;
  padding-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.extra-stu-block h3 {
  margin: 0;
  font-size: 14.5px;
  color: #b06000;
}

.extra-stu-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 10px;
  background: #fff5f5;
  border: 1px solid #f6c9c5;
  font-size: 13px;
}

/* Tab 3：论证图谱对比 */
.graph-workspace {
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.graph-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.graph-toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.rel-quick-jump {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: #5f6368;
}

.dual-graph-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.dual-graph-grid.single {
  grid-template-columns: 1fr;
}

.graph-col {
  border: 1px solid #e8eaed;
  border-radius: 14px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.graph-col-head {
  padding: 10px 14px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13.5px;
  font-weight: 700;
  border-bottom: 1px solid #e8eaed;
}

.graph-col-head.student { background: #f8fafd; color: #174ea6; }
.graph-col-head.standard { background: #f2fbf5; color: #137333; }
.graph-col-head small { font-weight: 500; color: #5f6368; }

.graph-stage {
  display: flex;
  height: clamp(340px, 55vh, 620px);
  background: #fff;
}

/* 完整文书抽屉 */
.drawer-paper-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.drawer-paper-body {
  white-space: pre-wrap;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15.5px;
  line-height: 2.2;
  padding: 18px 20px;
  border-radius: 14px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  max-height: calc(100vh - 165px);
  overflow-y: auto;
}

.paper-mark {
  padding: 2px 4px;
  border-radius: 6px;
}

.paper-mark.tone-gm { background: #e8f0fe; color: #174ea6; }
.paper-mark.tone-sf { background: #e6f4ea; color: #137333; }
.paper-mark.tone-gf { background: #e4f7fb; color: #007b83; }
.paper-mark.tone-sm { background: #fef7e0; color: #b06000; }
.paper-mark.tone-empty { background: #f1f3f4; color: #3c4043; }

.paper-mark.is-focused {
  box-shadow: 0 0 0 2.5px #1a73e8;
}

.paper-mark-tag {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.88);
}

.diff-summary-line {
  margin: 10px 0 0;
  font-size: 13.5px;
  font-weight: 600;
  color: #3c4043;
}

.prop-quote-card {
  margin: 0;
  padding: 16px 18px;
  border-radius: 14px;
  background: #f8fafd;
  border: 1px solid #e1e9f6;
  border-left: 4px solid #1a73e8;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15.5px;
  line-height: 1.85;
  color: #202124;
}

.label-arrow-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.lab-chip {
  flex: 1 1 200px;
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 12px 16px;
  border-radius: 12px;
}

.lab-chip small {
  font-size: 11.5px;
  font-weight: 600;
  opacity: 0.78;
}

.lab-chip strong {
  font-size: 15px;
  font-weight: 700;
}

.lab-chip.wrong {
  background: #fce8e6;
  color: #b3261e;
  border: 1px solid #f4c7c3;
}

.lab-chip.gold {
  background: #e6f4ea;
  color: #137333;
  border: 1px solid #b7dfc0;
}

.lab-arrow {
  font-size: 20px;
  font-weight: 700;
  color: #5f6368;
  flex: none;
}

.diag-action-strip {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.diag-inline-btn {
  height: 36px;
  padding: 0 16px;
  font-size: 13px;
}

.extra-details {
  border: 1px solid #e8eaed;
  border-radius: 12px;
  background: #fafbfc;
  padding: 10px 14px;
}

.extra-details summary {
  cursor: pointer;
  font-size: 13px;
  font-weight: 600;
  color: #5f6368;
  user-select: none;
}

.extra-details-body {
  margin-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.basis-line {
  margin: 0;
  font-size: 13px;
  color: #3c4043;
}

.excerpt-box.compact {
  padding: 10px 12px;
}

.report-home { white-space: nowrap; color: #174ea6; font-size: 14px; }
.report-notice { background: #eef4ff; color: #174ea6; padding: 10px 16px; border-radius: 10px; font-size: 14px; line-height: 1.6; }
.sub-shell :is(button,a):focus-visible { outline: 2px solid #0b57d0; outline-offset: -2px; }
.diag-detail-pane, .diag-list-pane { min-width: 0; min-height: min(320px, 60vh); }
.diag-detail-pane { scroll-margin-top: 76px; overflow-wrap: anywhere; }
@media (max-width: 600px) {
  .sub-top-left { display: contents; }
  .sub-header-row-top { gap: 10px 6px; }
  .sub-case-title { order: 1; flex-basis: 100%; overflow-wrap: anywhere; font-size: 17px; }
  .sub-meta-left, .sub-header-row-meta { overflow-wrap: anywhere; }
  .sub-back-pill, .sub-top-actions :deep(.sub-action-pill) { padding: 0 10px; }
}
@media (max-width: 980px) {
  .diag-list-scroll { max-height: 26vh; }
  .diag-list-pane { min-height: 0; }
  .sub-nav-bar .mf-lock-pills { border-radius: 16px; }
  .detail-nav { flex-wrap: wrap; }
  .diag-split,
  .compare-grid,
  .std-compare-row,
  .dual-graph-grid {
    grid-template-columns: 1fr;
  }
  .label-arrow-bar {
    flex-direction: column;
    align-items: stretch;
  }
  .lab-arrow {
    text-align: center;
    transform: rotate(90deg);
  }
  .diag-list-pane,
  .diag-detail-pane {
    max-height: none;
  }
  .scr-right {
    align-items: flex-start;
    text-align: left;
  }
}
</style>
