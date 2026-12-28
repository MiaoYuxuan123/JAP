<script setup>
import { decodeDocumentBreaks, documentParagraphs } from '../utils/documentParagraphs'
import { usesDecodedReviewOffsets } from './reviewOffsets'
import { annotationStyle, annotationLabels } from '../utils/annotationColors'
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { isFullScore, reportContext, reportOrigin, reportState, taskContext } from './reportNavigation'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  GitBranch,
  History,
  Link2,
  MessageSquareText,
  RotateCcw,
  Sparkles
} from 'lucide-vue-next'
import client from '../api/client'
import { relationSemanticKey } from '../utils/reviewHelpers'
import GraphCanvas from '../components/GraphCanvas.vue'
import CommentEditor from './CommentEditor.vue'
import MiniRelationGraph from './MiniRelationGraph.vue'
import { isTeacher, useRequest } from './shared'
import {
  buildSmartDiagnostics,
  spanIoU
} from './diagnosticEngine'

const route = useRoute()
const origin = computed(() => reportOrigin(route, teacher))
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const data = ref(null)
const activeTab = ref('props') // 'props' | 'relations' | 'graph'
const selectedUid = ref('')
const focusStudentRelId = ref('')
const focusGoldRelId = ref('')

const commentExpanded = ref(false)
const commentBanner = ref(null)
watch(commentBanner, (banner, _, cleanup) => {
  if (!banner || teacher || !isClassroomSubmission.value) return
  const { assignmentId, id } = data.value
  const seen = () => notices.viewComment(assignmentId, id)
  if (route.query.focus === 'comment' || typeof IntersectionObserver === 'undefined') {
    seen()
    return
  }
  const observer = new IntersectionObserver(entries => {
    if (!entries.some(entry => entry.isIntersecting)) return
    observer.disconnect()
    seen()
  })
  observer.observe(banner)
  cleanup(() => observer.disconnect())
}, { flush: 'post' })

import { trainModeMap, labelFor, modeName } from './taskPresentation'

const formatTagName = code => labelFor(code, data.value?.guideConfig)
const graphLegend = computed(() => annotationLabels(data.value?.guideConfig))
const studentProps = computed(() => data.value?.answer?.propositions || [])
const studentRels = computed(() => (data.value?.answer?.relations || []).filter((r) => Boolean(r.type)))
const standardProps = computed(() => data.value?.standard?.propositions || [])
const standardRels = computed(() => (data.value?.standard?.relations || []).filter((r) => Boolean(r.type)))

const showGraphTab = computed(() => {
  const mode = data.value?.mode || 'FULL_GRAPH'
  return mode !== 'LABEL' && mode !== 'SEGMENTATION' && (studentRels.value.length > 0 || standardRels.value.length > 0)
})

const sortedVersions = computed(() =>
  [...(data.value?.versionHistory || [])]
    .sort((a, b) => Number(a.version || 0) - Number(b.version || 0))
)

const versionMenuItems = computed(() => [...sortedVersions.value].reverse())

const reportKind = computed(() => {
  if (route.path.startsWith('/learning/practice-reports/')) return 'materialPractice'
  if (route.path.startsWith('/learn/report/')) return 'trainingPractice'
  return 'submission'
})
const isClassroomSubmission = computed(() => reportKind.value === 'submission')
const isPracticeReport = computed(() => !isClassroomSubmission.value)
const reportApiPrefix = computed(() => {
  if (reportKind.value === 'materialPractice') return '/teaching/practice/attempts/'
  if (reportKind.value === 'trainingPractice') return '/teaching/practice/training-attempts/'
  return '/teaching/submissions/'
})
const reportRoutePrefix = computed(() => {
  if (reportKind.value === 'materialPractice') return '/learning/practice-reports/'
  if (reportKind.value === 'trainingPractice') return '/learn/report/'
  return '/learning/submissions/'
})
const reportId = computed(() => route.params.id || route.params.attemptId)

function switchVersion(subId) {
  if (!subId || String(subId) === String(data.value?.id)) return
  router.push({ path: `${reportRoutePrefix.value}${subId}`, query: reportContext(route.query) })
}

// 统一诊断归并引擎（与「错题复习」共用，保证错题口径与数量 100% 一致）
const smartIssues = computed(() => {
  if (!data.value?.answer || data.value.totalScore == null || isFullScore(data.value.totalScore)) return []
  return buildSmartDiagnostics({
    guideConfig: data.value.guideConfig,
    issues: data.value.report?.issues || [],
    body: data.value.body || '',
    standard: data.value.standard || {},
    answer: data.value.answer || {},
    mode: data.value.mode || 'FULL_GRAPH'
  })
})

const propIssues = computed(() => smartIssues.value.filter((i) => !i.isRel))
const relIssues = computed(() => smartIssues.value.filter((i) => i.isRel))

const showPropsTab = computed(() => (data.value?.mode || 'FULL_GRAPH') !== 'RELATION' || propIssues.value.length > 0)
const showRelTab = computed(() => relIssues.value.length > 0 || ((data.value?.mode || 'FULL_GRAPH') === 'RELATION' && !propIssues.value.length))

const activeTabIssues = computed(() => (activeTab.value === 'relations' ? relIssues.value : propIssues.value))

const selectedIndex = computed(() => {
  const list = activeTabIssues.value
  if (!list.length) return 0
  const idx = list.findIndex((i) => i.uid === selectedUid.value)
  return idx >= 0 ? idx : 0
})

const selectedItem = computed(() => activeTabIssues.value[selectedIndex.value] || null)

watch(smartIssues, (list) => {
  if (!list.length) {
    selectedUid.value = ''
    return
  }
  if (!list.some((i) => i.uid === selectedUid.value)) {
    selectedUid.value = list[0].uid
  }
})

function stepIssue(delta) {
  const list = activeTabIssues.value
  if (!list.length) return
  const next = (selectedIndex.value + delta + list.length) % list.length
  selectedUid.value = list[next].uid
}

async function switchTab(tab) {
  activeTab.value = tab
  if (tab === 'props' && propIssues.value.length && !propIssues.value.some((i) => i.uid === selectedUid.value)) {
    selectedUid.value = propIssues.value[0].uid
  } else if (tab === 'relations' && relIssues.value.length && !relIssues.value.some((i) => i.uid === selectedUid.value)) {
    selectedUid.value = relIssues.value[0].uid
  }
  if (tab === 'props') {
    await nextTick()
    centerDiagPaperHighlight()
  }
}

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

const diagPaperRef = ref(null)
async function locateGraphProp(mode, prop) {
  if (!showPropsTab.value) return
  await switchTab('props')
  paperViewMode.value = mode
  await nextTick()
  const mark = [...(diagPaperRef.value?.querySelectorAll('mark') || [])].find(el => el.dataset.propId === prop.propId)
  mark?.scrollIntoView?.({ block: 'center' })
  mark?.focus({ preventScroll: true })
}
const paperViewMode = ref('answer') // 'standard' | 'answer'

function issueChipLabel(item) {
  if (!item) return { id: '', status: '', tone: 'warn' }
  if (item.isRel) {
    const status = item.isExtra
      ? '多余'
      : item.relationSubkind === 'wrong-direction'
        ? '方向反'
        : item.relationSubkind === 'wrong-type'
          ? '类型错'
          : '遗漏'
    const tone = item.relationSubkind === 'missed' ? 'warn' : 'danger'
    return { id: item.relId || '关系', status, tone }
  }
  const id = item.targetPropId || item.stdProp?.propId || item.stuProp?.propId || '要素'
  const statusMap = {
    boundary: '边界偏',
    missed: '遗漏',
    extra: '多余',
    label: item.topic === 'source' ? '法源错' : '标签错'
  }
  const tone = item.category === 'missed' || item.category === 'extra' ? 'danger' : 'warn'
  return { id, status: statusMap[item.category] || item.categoryLabel || '差异', tone }
}

function formatCompactRel(rel, fallback = '') {
  if (rel?.type && Array.isArray(rel.members) && rel.members.length) {
    return `${rel.type}(${rel.members.join(', ')})`
  }
  const raw = String(fallback || '').trim()
  if (!raw || raw === '遗漏' || raw === '未作答') return ''
  return raw
}

function relationRowMeta(item) {
  const chip = issueChipLabel(item)
  const stuFormula = formatCompactRel(item.miniGraph?.studentRel, item.studentDisplay)
  const stdFormula = formatCompactRel(item.miniGraph?.expectedRel, item.expectedDisplay)
  const memberIds = (item.miniGraph?.members || []).map((m) => m.propId).filter(Boolean)
  return { ...chip, stuFormula, stdFormula, memberIds }
}

// 当前选中关系所包含的所有要素完整原文（自动展开嵌套子关系中的每一条要素）
const selectedRelMembers = computed(() => {
  const item = selectedItem.value
  if (!item?.isRel) return []
  const raw = item.miniGraph?.members?.length ? item.miniGraph.members : (item.memberProps || [])
  return raw.map((m) => ({
    propId: m.propId || '',
    tag: m.tag || '',
    tagName: m.tag ? formatTagName(m.tag) : (m.tagLabel || ''),
    text: m.text || ''
  })).filter((m) => m.propId || m.text)
})

// 将要素错题同时映射到「参考标准」与「我的标注」两套切分，避免跨句交错覆盖冲突
const propIssueLookup = computed(() => {
  const byStdId = new Map()
  const byStuId = new Map()
  const add = (map, id, item) => {
    if (!id) return
    if (!map.has(id)) map.set(id, [])
    map.get(id).push(item)
  }

  const mode = data.value?.mode || 'FULL_GRAPH'
  const fixed = mode === 'LABEL' || mode === 'RELATION'

  for (const item of propIssues.value) {
    if (item.category === 'extra') {
      add(byStuId, item.stuProp?.propId || item.targetPropId, item)
      continue
    }
    const stdId = item.stdProp?.propId || item.targetPropId
    add(byStdId, stdId, item)

    if (item.stuProp?.propId) {
      add(byStuId, item.stuProp.propId, item)
    } else if (item.category === 'label' && item.stdProp) {
      let matchedStu = fixed
        ? studentProps.value.find((p) => p.propId === stdId) || null
        : null
      if (!matchedStu) {
        let bestIou = 0
        for (const p of studentProps.value) {
          const iou = spanIoU(p, item.stdProp)
          if (iou > bestIou) {
            bestIou = iou
            matchedStu = p
          }
        }
        if (bestIou < 0.5) matchedStu = null
      }
      if (matchedStu) add(byStuId, matchedStu.propId, item)
    }
  }
  return { byStdId, byStuId }
})

// 左侧原文语境渲染分段：按「参考标准」或「我的标注」单一来源干净渲染（无交错覆盖），正确项弱化，错题醒目高亮
const diagPaperSegments = computed(() => {
  const original = data.value?.body || ''
  if (!original) return []

  const isAnswerView = paperViewMode.value === 'answer'
  const sourceProps = isAnswerView ? studentProps.value : standardProps.value
  const decoded = decodeDocumentBreaks(original)
  const text = usesDecodedReviewOffsets(original, decoded, standardProps.value, sourceProps)
    ? decoded : original
  const issueMap = isAnswerView ? propIssueLookup.value.byStuId : propIssueLookup.value.byStdId
  const currentUid = selectedItem.value?.uid || ''

  const items = []
  for (const p of sourceProps) {
    if (typeof p.startPos !== 'number' || typeof p.endPos !== 'number' || p.endPos <= p.startPos) continue
    const issues = issueMap.get(p.propId) || []
    const activeIssue = issues.find((i) => i.uid === currentUid) || null
    items.push({
      prop: p,
      issues,
      issue: activeIssue || issues[0] || null,
      isActive: Boolean(activeIssue)
    })
  }

  items.sort((a, b) => a.prop.startPos - b.prop.startPos)
  const out = []
  let cursor = 0
  for (const entry of items) {
    const start = Math.max(cursor, Math.min(text.length, entry.prop.startPos))
    const end = Math.max(start, Math.min(text.length, entry.prop.endPos))
    if (start > cursor) out.push({ type: 'plain', text: text.slice(cursor, start) })
    if (end > start) {
      out.push({
        type: 'mark',
        text: text.slice(start, end),
        prop: entry.prop,
        issues: entry.issues,
        issue: entry.issue,
        isActive: entry.isActive
      })
    }
    cursor = end
  }
  if (cursor < text.length) out.push({ type: 'plain', text: text.slice(cursor) })
  return documentParagraphs(out)
})

function selectPaperSegment(seg) {
  if (!seg?.issues?.length) return
  if (seg.issues.length > 1 && seg.isActive) {
    const idx = seg.issues.findIndex((i) => i.uid === selectedItem.value?.uid)
    selectIssue(seg.issues[(idx + 1) % seg.issues.length])
    return
  }
  selectIssue(seg.issue || seg.issues[0])
}

function centerDiagPaperHighlight() {
  const container = diagPaperRef.value
  if (!container) return
  const target = container.querySelector('.diag-paper-mark.is-active')
  if (!target) return
  const cRect = container.getBoundingClientRect()
  const tRect = target.getBoundingClientRect()
  const centerOffset = tRect.top - cRect.top + tRect.height / 2
  const desired = container.scrollTop + centerOffset - container.clientHeight / 2
  const maxTop = Math.max(0, container.scrollHeight - container.clientHeight)
  const clamped = Math.max(0, Math.min(desired, maxTop))
  if (typeof container.scrollTo === 'function') {
    container.scrollTo({ top: clamped, behavior: 'smooth' })
  } else {
    container.scrollTop = clamped
  }
}

const detailPane = ref(null)
const commentActions = ref(null)
const detailScroll = ref(null)
const issueList = ref(null)
watch(selectedItem, async (nextItem) => {
  if (activeTab.value === 'props' && nextItem && !nextItem.isRel) {
    if (nextItem.category === 'extra') paperViewMode.value = 'answer'
    else if (nextItem.category === 'missed') paperViewMode.value = 'standard'
  }
  await nextTick()
  if (detailScroll.value) detailScroll.value.scrollTop = 0
  if (activeTab.value === 'props') {
    centerDiagPaperHighlight()
  }
  const list = issueList.value
  const row = list?.querySelector('.active')
  if (!row) return
  const top = row.getBoundingClientRect().top - list.getBoundingClientRect().top
  if (top < 0 || top + row.offsetHeight > list.clientHeight) list.scrollTop += top
})

watch(paperViewMode, async () => {
  if (activeTab.value !== 'props') return
  await nextTick()
  centerDiagPaperHighlight()
})

function selectIssue(item) {
  selectedUid.value = item.uid
  if (window.matchMedia('(max-width: 980px)').matches) {
    nextTick(() => detailPane.value?.scrollIntoView({ block: 'start' }))
  }
}

const selectedActions = computed(() => {
  const item = selectedItem.value
  if (!item) return []
  const actions = []
  if (state.value.canRevise) {
    actions.push({
      key: 'revise',
      label: '去订正',
      icon: RotateCcw,
      primary: true,
      run: () => goRevise(item)
    })
  }
  return actions
})

function goRevise(item = null) {
  if (!state.value.canRevise) return
  if (reportKind.value === 'trainingPractice' && data.value?.caseCode) {
    router.push({
      path: `/learn/workbench/${data.value.caseCode}`,
      query: {
        ...reportContext(route.query),
        revise: data.value.id,
        mode: data.value.rawMode || trainModeMap[data.value.mode] || 'FULL_GRAPH'
      }
    })
    return
  }
  if (reportKind.value === 'materialPractice' && data.value?.materialId) {
    router.push({
      path: `/learn/material/${data.value.materialId}`,
      query: {
        ...reportContext(route.query),
        mode: data.value.rawMode || trainModeMap[data.value.mode] || 'FULL_GRAPH'
      }
    })
    return
  }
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

const returnTarget = computed(() => {
  if (origin.value.to) return origin.value.to
  const path = teacher ? '/teaching/tasks' : '/learning/tasks'
  const id = data.value?.assignmentId
  return { path: id ? path + '/' + id : path, query: taskContext(route.query) }
})

const focusRequest = ref(0)
function jumpToGraphForIssue(item) {
  focusRequest.value++
  focusStudentRelId.value = item.miniGraph?.studentRel?.relId || (item.isExtra ? item.relId : '')
  focusGoldRelId.value = item.miniGraph?.expectedRel?.relId || (item.isExtra ? '' : item.relId)
  activeTab.value = 'graph'
}

async function locateGraphRelation(student, key) {
  const rows = student ? studentRels.value : standardRels.value
  const props = student ? studentProps.value : standardProps.value
  const row = rows.find(r => r.relId === key || relationSemanticKey(r, rows, props) === key)
  if (!row) return
  const focus = student ? focusStudentRelId : focusGoldRelId
  focus.value = row.relId
  const side = student ? 'studentRel' : 'expectedRel'
  const issue = relIssues.value.find(item => item.miniGraph?.[side]?.relId === row.relId)
  if (issue) {
    await switchTab('relations')
    selectIssue(issue)
  }
}

async function load() {
  focusStudentRelId.value = ''
  focusGoldRelId.value = ''
  await run(async () => {
    data.value = await client.get(`${reportApiPrefix.value}${reportId.value}`)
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
    const target = match || merged || smartIssues.value[Number(route.query.index) - 1] || smartIssues.value[0]
    activeTab.value = target?.isRel ? 'relations' : 'props'
    paperViewMode.value = target?.category === 'missed' ? 'standard' : 'answer'
    selectedUid.value = target.uid
    if (key && !match && !merged) ElMessage.info('该记录没有单独的诊断项，已打开完整报告。')
    await nextTick()
    if (!target?.isRel) centerDiagPaperHighlight()
  } else {
    activeTab.value = data.value?.mode === 'RELATION' ? 'relations' : 'props'
    paperViewMode.value = 'answer'
  }
}

onMounted(load)
</script>

<template>
  <div class="sub-fullscreen-shell" v-loading="busy">
    <p v-if="error" class="teaching-error sub-error-bar" role="alert">
      {{ error }}
      <el-button v-if="!data" link type="primary" @click="load">重新加载</el-button>
    </p>

    <template v-if="data">
      <!-- 1. 全屏极简单行顶栏：左（返回 + 标题 + 模式） | 右（版本下拉 + 得分 + 主操作） -->
      <header class="sub-topbar">
        <div class="sub-topbar-left">
          <RouterLink class="mf-ghost-btn sub-back-pill" :to="returnTarget">
            <ArrowLeft :size="15" /> {{ origin.label }}
          </RouterLink>
          <RouterLink v-if="teacher && !origin.to && route.query.issueKey" to="/teaching" class="report-home">返回教学概览</RouterLink>
          <h1 class="sub-case-title" :title="data.title || '批改报告'">{{ data.title || '批改报告' }}</h1>
          <TaskGuideDialog v-if="!teacher && isClassroomSubmission" kind="teaching" :id="data.assignmentId" />
          <span v-if="data.mode" class="task-role-tag role-annotate">{{ modeName(data.mode) }}</span>
          <span v-if="teacher && (data.studentName || data.className)" class="sub-student-chip">
            {{ data.studentName || '学生 #' + data.userId }}<template v-if="data.className"> · {{ data.className }}</template>
          </span>
        </div>

        <div class="sub-topbar-right">
          <el-dropdown
            v-if="sortedVersions.length > 1"
            trigger="click"
            placement="bottom-end"
            popper-class="sub-ver-popper"
            @command="switchVersion"
          >
            <button type="button" class="ver-dropdown-trigger" aria-label="切换历史版本">
              <History :size="14" class="ver-trigger-icon" />
              <span class="ver-trigger-label">第 {{ data.version }} 版</span>
              <span v-if="latest && String(latest.id) === String(data.id)" class="ver-latest-dot">最新</span>
              <ChevronDown :size="14" class="ver-trigger-caret" />
            </button>
            <template #dropdown>
              <el-dropdown-menu class="ver-dropdown-menu">
                <el-dropdown-item
                  v-for="v in versionMenuItems"
                  :key="v.id"
                  :command="v.id"
                  :class="{ 'is-current': String(v.id) === String(data.id) }"
                >
                  <div class="ver-option-row">
                    <div class="ver-option-left">
                      <span class="ver-option-tag">V{{ v.version }}</span>
                      <span v-if="latest && String(latest.id) === String(v.id)" class="ver-option-latest">最新</span>
                    </div>
                    <div class="ver-option-right">
                      <span class="ver-option-score" :class="{ high: v.totalScore >= 85, warn: v.totalScore < 60 }">
                        {{ v.totalScore }}分
                      </span>
                      <Check v-if="String(v.id) === String(data.id)" :size="14" class="ver-option-check" />
                      <span v-else class="ver-option-check-spacer" />
                    </div>
                  </div>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <span class="score-readout" :class="{ high: data.totalScore >= 85, warn: data.totalScore < 60 }" aria-label="本次得分">
            <strong :class="{ 'is-graded': data.totalScore != null }">{{ data.totalScore ?? '尚未评分' }}</strong><small v-if="data.totalScore != null">分</small>
          </span>

          <button v-if="isHistory && !(teacher && isClassroomSubmission)" type="button" class="mf-cta-btn sub-action-pill" @click="switchVersion(latest.id)">查看最新版本</button>
          <button v-else-if="!teacher && isPracticeReport && state.canRevise" type="button" class="mf-cta-btn sub-action-pill" @click="goRevise()">订正错题</button>
          <button v-else-if="!teacher && state.complete" type="button" class="mf-cta-btn sub-action-pill" @click="router.push('/learning/cases')">练习其他案例</button>
        </div>
      </header>

      <div class="sub-main-area">
        <div v-if="isHistory" class="report-notice" role="status">
          {{ state.notice }}
          <el-button v-if="teacher" link type="primary" @click="switchVersion(latest.id)">查看最新版本</el-button>
        </div>
        <div v-else-if="!teacher && !state.complete && revisionReason" class="report-notice">{{ revisionReason }}</div>

        <!-- 2. 主视角切换栏（要素诊断 / 关系诊断 / 图谱对比） -->
        <div class="sub-view-bar">
          <div class="mf-lock-pills" role="group" aria-label="报告视图">
            <button
              v-if="showPropsTab"
              type="button"
              class="mf-lock-pill"
              :class="{ active: activeTab === 'props', 'is-urgent': propIssues.length > 0 }"
              :aria-pressed="activeTab === 'props'"
              @click="switchTab('props')"
            >
              <Sparkles :size="14" /> 要素诊断
              <span class="mf-lock-count">{{ propIssues.length }}</span>
            </button>
            <button
              v-if="showRelTab"
              type="button"
              class="mf-lock-pill"
              :class="{ active: activeTab === 'relations', 'is-urgent': relIssues.length > 0 }"
              :aria-pressed="activeTab === 'relations'"
              @click="switchTab('relations')"
            >
              <Link2 :size="14" /> 关系诊断
              <span class="mf-lock-count">{{ relIssues.length }}</span>
            </button>
            <button
              v-if="showGraphTab"
              type="button"
              class="mf-lock-pill"
              :class="{ active: activeTab === 'graph' }"
              :aria-pressed="activeTab === 'graph'"
              @click="switchTab('graph')"
            >
              <GitBranch :size="14" /> 图谱对比
            </button>
          </div>
        </div>

        <!-- ==================== Tab 1 & 2：要素诊断 / 关系诊断 ==================== -->
        <section v-if="activeTab === 'props' || activeTab === 'relations'" class="sub-workspace">
          <div class="diag-split" :class="{ 'is-rel-layout': activeTab === 'relations' }">
            <!-- 左栏：要素诊断展示完整原文错题定位；关系诊断展示专注的关系错题列表 -->
            <aside v-if="activeTab === 'props' || activeTabIssues.length"
              class="hub-card diag-context-pane"
              :aria-label="activeTab === 'relations' ? '关系错题列表' : '原文错题定位'"
            >
              <!-- 视图 A：要素诊断 → 原文「参考标准 / 我的标注」双视角切换，避免交错覆盖冲突 -->
              <template v-if="activeTab === 'props'">
                <div class="context-pane-head">
                  <div class="context-head-left">
                    <strong>原文错题定位</strong>
                    <span v-if="paperViewMode === 'answer' && !studentProps.length" class="context-empty-hint">未划出任何要素</span>
                  </div>
                  <div class="context-switch" role="group" aria-label="切换原文标注视角">
                    <button
                      type="button"
                      class="context-switch-btn"
                      :class="{ active: paperViewMode === 'standard' }"
                      @click="paperViewMode = 'standard'"
                    >
                      参考标准
                    </button>
                    <button
                      type="button"
                      class="context-switch-btn"
                      :class="{ active: paperViewMode === 'answer' }"
                      @click="paperViewMode = 'answer'"
                    >
                      {{ teacher ? '学生标注' : '我的标注' }}
                    </button>
                  </div>
                </div>
                <div v-if="propIssues.length" class="diag-legend">
                  <span><i class="legend-error" aria-hidden="true" />遗漏或多余</span>
                  <span><i class="legend-warning" aria-hidden="true" />边界或定性</span>
                  <span><i class="legend-current" aria-hidden="true" />当前项</span>
                </div>
                <article ref="diagPaperRef" class="diag-paper-body">
                  <span v-if="!data.body">缺少原文</span>
                  <div v-for="(paragraph, pIdx) in diagPaperSegments" :key="pIdx" class="document-paragraph">
                  <template v-for="(seg, sIdx) in paragraph" :key="sIdx">
                    <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
                    <mark
                      v-else
                      class="diag-paper-mark annotation-highlight"
                      :class="[
                        seg.issue ? `issue-${issueChipLabel(seg.issue).tone}` : 'is-ok',
                        {
                          'is-issue': Boolean(seg.issue),
                          'is-active': seg.isActive
                        }
                      ]"
                      :role="seg.issue ? 'button' : undefined"
                      :tabindex="seg.issue ? 0 : -1"
                      :data-prop-id="seg.prop.propId"
                      @click="seg.issue && selectPaperSegment(seg)"
                      @keydown.enter.prevent="seg.issue && selectPaperSegment(seg)"
                    >
                      <span v-if="!seg.continued" class="diag-paper-badge annotation-mark">
                        <span>{{ seg.prop.propId }}</span>
                      </span>{{ seg.text }}
                    </mark>
                  </template>
                  </div>
                </article>
              </template>

              <!-- 视图 B：关系诊断 → 专注关系错题列表（点击右侧组合展示全部涉及要素原文与连线对照） -->
              <template v-else>
                <div class="context-pane-head">
                  <strong>关系错题列表（{{ relIssues.length }}）</strong>
                </div>
                <div ref="issueList" class="rel-issue-list">
                  <button
                    v-for="item in relIssues"
                    :key="item.uid"
                    type="button"
                    class="rel-issue-row"
                    :class="{ active: selectedItem && selectedItem.uid === item.uid }"
                    :aria-current="selectedItem?.uid === item.uid ? 'step' : undefined"
                    @click="selectIssue(item)"
                  >
                    <div class="rel-issue-top">
                      <span class="rel-issue-id">{{ relationRowMeta(item).id }}</span>
                      <span class="rel-issue-status" :class="`tone-${relationRowMeta(item).tone}`">
                        {{ relationRowMeta(item).status }}
                      </span>
                      <span v-if="relationRowMeta(item).memberIds.length" class="rel-issue-members">
                        {{ relationRowMeta(item).memberIds.join(' · ') }}
                      </span>
                    </div>
                    <div class="rel-issue-formulas">
                      <template v-if="item.isExtra">
                        <span class="rf-label">多余</span>
                        <code class="rf-code is-wrong">{{ relationRowMeta(item).stuFormula }}</code>
                      </template>
                      <template v-else-if="item.relationSubkind === 'missed'">
                        <span class="rf-label">标准</span>
                        <code class="rf-code is-gold">{{ relationRowMeta(item).stdFormula }}</code>
                      </template>
                      <template v-else>
                        <code class="rf-code is-wrong">{{ relationRowMeta(item).stuFormula || '未作答' }}</code>
                        <span class="rf-arrow">→</span>
                        <code class="rf-code is-gold">{{ relationRowMeta(item).stdFormula }}</code>
                      </template>
                    </div>
                  </button>
                </div>
              </template>
            </aside>

            <!-- 右栏：所见即所得阅卷显微镜 -->
          <article v-if="selectedItem" ref="detailPane" class="hub-card diag-detail-pane">
            <div ref="detailScroll" :key="selectedItem.uid" class="detail-scroll">
              <div class="detail-head">
                <div class="detail-head-left">
                  <span class="cat-badge" :class="`cat-${selectedItem.tagType}`">{{ selectedItem.categoryLabel }}</span>
                  <h2 class="detail-headline" aria-live="polite">{{ selectedItem.headline }}</h2>
                </div>
                <div v-if="teacher && isClassroomSubmission" ref="commentActions" class="report-comment-actions"></div>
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
                      <span v-if="run.kind === 'same'" class="diff-run-same annotation-highlight">{{ run.text }}</span>
                      <del v-else-if="run.kind === 'extra'" class="diff-run-extra annotation-highlight">{{ run.text }}</del>
                      <ins v-else class="diff-run-missed annotation-highlight">{{ run.text }}</ins>
                    </template>
                  </p>
                  <p class="diff-summary-line">{{ selectedItem.conciseReason }}</p>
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
                        <span v-if="selectedItem.excerpt.leadingEllipsis" class="ellipsis">……</span>{{ decodeDocumentBreaks(selectedItem.excerpt.beforeText) }}<mark class="excerpt-mark annotation-highlight">{{ decodeDocumentBreaks(selectedItem.excerpt.targetText) }}</mark>{{ decodeDocumentBreaks(selectedItem.excerpt.afterText) }}<span v-if="selectedItem.excerpt.trailingEllipsis" class="ellipsis">……</span>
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
                  <span class="advice-title">遗漏原因</span>
                  <p>{{ selectedItem.advice }}</p>
                </div>
              </template>

              <!-- 情形 C：多余切割 -->
              <template v-else-if="selectedItem.category === 'extra'">
                <div class="compare-box wrong single-box">
                  <span>{{ teacher ? '学生多余切分' : '多余划出的片段' }}</span>
                  <p class="compare-quote">{{ selectedItem.preview }}</p>
                </div>
                <div class="advice-box">
                  <span class="advice-title">原因说明</span>
                  <p>{{ selectedItem.advice }}</p>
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
              </template>

              <!-- 情形 E：逻辑关系错误 → 先逐条组合展示涉及要素完整原文，再呈现精简连线对照与判断依据 -->
              <template v-else-if="selectedItem.isRel">
                <div v-if="selectedRelMembers.length" class="rel-members-box">
                  <div class="rel-members-head">
                    <strong>涉及要素原文</strong>
                    <span>共 {{ selectedRelMembers.length }} 条</span>
                  </div>
                  <div class="rel-members-stack">
                    <div
                      v-for="m in selectedRelMembers"
                      :key="m.propId"
                      class="rel-member-card"
                      :style="annotationStyle(m.tag, graphLegend)"
                    >
                      <div class="rel-member-meta">
                        <span class="rel-member-id">{{ m.propId }}</span>
                        <span v-if="m.tagName" class="member-tag">{{ m.tagName }}</span>
                      </div>
                      <p class="rel-member-text">{{ m.text }}</p>
                    </div>
                  </div>
                </div>

                <MiniRelationGraph
                  v-if="selectedItem.miniGraph"
                  :mini-graph="selectedItem.miniGraph"
                  :guide="data.guideConfig"
                  :teacher="teacher"
                  :compact-nodes="selectedRelMembers.length > 0"
                />

                <div class="advice-box">
                  <span class="advice-title">判断依据</span>
                  <p>{{ selectedItem.advice }}</p>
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

            <div class="detail-foot">
              <div v-if="selectedActions.length" class="diag-action-strip">
                <button
                  v-for="action in selectedActions"
                  :key="action.key"
                  type="button"
                  :class="[action.primary ? 'mf-cta-btn' : 'mf-ghost-btn', 'diag-inline-btn']"
                  @click="action.run()"
                >
                  <component :is="action.icon" :size="14" /> {{ action.label }}
                </button>
              </div>
              <div class="detail-nav">
                <button type="button" class="mf-ghost-btn step-btn" :disabled="activeTabIssues.length <= 1" @click="stepIssue(-1)">
                  <ChevronLeft :size="14" /> 上一项
                </button>
                <span class="detail-counter">{{ selectedIndex + 1 }} / {{ activeTabIssues.length }}</span>
                <button type="button" class="mf-ghost-btn step-btn" :disabled="activeTabIssues.length <= 1" @click="stepIssue(1)">
                  下一项 <ChevronRight :size="14" />
                </button>
              </div>
            </div>
          </article>
          <div v-else class="hub-card perfect-state">
            <CheckCircle2 v-if="data.answer && data.body && isFullScore(data.totalScore)" :size="46" color="#1e8e3e" />
            <h2 v-if="data.totalScore == null">尚未评分</h2>
            <h2 v-else-if="!data.body">缺少原文</h2>
            <h2 v-else-if="!data.answer">缺少原始答卷</h2>
            <h2 v-else-if="isFullScore(data.totalScore)">全部正确</h2>
            <h2 v-else-if="!smartIssues.length">暂无可显示的诊断明细</h2>
            <h2 v-else-if="activeTab === 'props'">要素定性全部正确</h2>
            <h2 v-else>本次论证关系标注未发现错漏</h2>
            <p class="muted">{{ data.report?.rule }}</p>
            <div class="perfect-actions">
              <button
                v-if="activeTab === 'props' && relIssues.length"
                type="button"
                class="mf-cta-btn"
                @click="switchTab('relations')"
              >
                查看关系诊断（{{ relIssues.length }} 项） →
              </button>
              <button
                v-else-if="showGraphTab"
                type="button"
                class="mf-cta-btn"
                @click="switchTab('graph')"
              >
                查看标准论证图谱 →
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- ==================== Tab 3：论证图谱对比 ==================== -->
      <section v-else class="hub-card graph-workspace">
        <div class="dual-graph-grid">
          <div class="graph-col">
            <header class="graph-col-head student">
              <span>{{ teacher ? '学生作答论证图' : '我的作答论证图' }}</span>
              <small>{{ studentProps.length }} 要素 · {{ studentRels.length }} 关系</small>
            </header>
            <div class="graph-stage">
              <GraphCanvas
                :legend="graphLegend"
                :layout-override="data.answer?.graphLayout"
                @select-prop="locateGraphProp('answer', $event)"
                :propositions="studentProps"
                :relations="studentRels"
                @select-relation="locateGraphRelation(true, $event)"
                :active-relation-id="focusStudentRelId"
                :focus-relation-request="focusStudentRelId ? focusRequest : 0"
              />
            </div>
          </div>
          <div class="graph-col">
            <header class="graph-col-head standard">
              <span>参考标准论证图</span>
              <small>{{ standardProps.length }} 要素 · {{ standardRels.length }} 关系</small>
            </header>
            <div class="graph-stage">
              <GraphCanvas
                :legend="graphLegend"
                :layout-override="data.standard?.graphLayout"
                @select-prop="locateGraphProp('standard', $event)"
                :propositions="standardProps"
                :relations="standardRels"
                @select-relation="locateGraphRelation(false, $event)"
                :active-relation-id="focusGoldRelId"
                :focus-relation-request="focusGoldRelId ? focusRequest : 0"
              />
            </div>
          </div>
        </div>
      </section>

        <div v-if="data.answer?.reflectionNote || data.reflectionNote" class="submission-question">
          <strong>存疑的问题</strong>
          <p>{{ data.answer?.reflectionNote || data.reflectionNote }}</p>
        </div>
        <div v-if="teacher && isClassroomSubmission" v-show="!commentActions" class="report-comment-actions">
          <Teleport :to="commentActions || undefined" :disabled="!commentActions">
            <CommentEditor :key="data.id" :submission="data" :history="isHistory" @saved="data.teacherComment = $event" />
          </Teleport>
        </div>
        <!-- 教师评语（有评语才展示，置于报告最下方） -->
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
      </div>
    </template>
  </div>
</template>

<style scoped>
.sub-fullscreen-shell {
  display: flex;
  flex-direction: column;
  height: 100vh;
  height: 100dvh;
  min-height: 0;
  background: #f0f4f9;
  overflow: hidden;
}

.sub-error-bar {
  margin: 12px 20px 0;
}

.hub-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
}

/* 全屏紧凑工作台顶栏 */
.sub-topbar {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  padding: 10px 20px;
  background: #ffffff;
  border-bottom: 1px solid #dadce0;
}

.sub-topbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1 1 320px;
  flex-wrap: nowrap;
}

.sub-topbar-right {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.sub-back-pill { text-decoration: none; }
.sub-back-pill,
.sub-action-pill {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
  flex-shrink: 0;
}

.sub-case-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: #202124;
  line-height: 1.35;
  min-width: 0;
  max-width: 460px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub-student-chip {
  font-size: 12.5px;
  font-weight: 600;
  color: #3c4043;
  background: #f1f3f4;
  padding: 2px 10px;
  border-radius: 999px;
  flex-shrink: 0;
}

.sub-main-area {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 20px 16px;
  overflow: hidden;
}

.sub-view-bar {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.sub-workspace {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

/* 历史版本切换与下拉列表 */
.ver-dropdown-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border-radius: var(--g-radius-control);
  border: 1px solid #dadce0;
  background: #ffffff;
  color: #3c4043;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.14s ease, border-color 0.14s ease, color 0.14s ease;
}

.ver-dropdown-trigger:hover {
  background: #f8fafd;
  border-color: #aecbfa;
  color: #1967d2;
}

.ver-trigger-icon {
  color: #5f6368;
  flex-shrink: 0;
}

.ver-dropdown-trigger:hover .ver-trigger-icon {
  color: #1967d2;
}

.ver-trigger-label {
  font-weight: 600;
  white-space: nowrap;
}

.ver-latest-dot {
  padding: 1px 6px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #1967d2;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
}

.ver-trigger-caret {
  color: #80868b;
  flex-shrink: 0;
}

.score-readout {
  display: inline-flex;
  align-items: baseline;
  gap: 2px;
  padding: 0 12px;
  margin: 0 2px;
  border-left: 1px solid #e0e3e7;
  color: #1967d2;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.score-readout.high { color: #137333; }
.score-readout.warn { color: #c5221f; }
.score-readout strong {
  font-size: 23px;
  font-weight: 700;
  line-height: 1;
  letter-spacing: -0.02em;
}
.score-readout strong.is-graded { font-size: 32px; }
.score-readout small {
  font-size: 12px;
  font-weight: 500;
  color: #5f6368;
}

/* 教师评语条 */
.submission-question {
  padding: 12px 16px;
  background: #fff;
  border-top: 1px solid #dce3ed;
  font-size: 14px;
}
.submission-question p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin: 4px 0 0;
}
.teacher-banner {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 18px;
  border-radius: 14px;
  background: #fce8e6;
  border: 1px solid #f5c2c0;
}

.tb-main {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.teacher-banner:focus { outline: 2px solid #b3261e; outline-offset: 3px; }
.tb-label {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  font-weight: 700;
  color: #b3261e;
}

.tb-text {
  margin: 0;
  font-size: 13.5px;
  color: #b3261e;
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
  color: #b3261e;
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
.diag-legend { display: flex; gap: 12px; flex-wrap: wrap; padding: 6px 14px; color: #475569; font-size: 13px; }
.diag-legend span { display: inline-flex; align-items: center; gap: 5px; }
.diag-legend i { width: 12px; height: 12px; border-radius: 2px; }
.legend-error { background: #d93025; }
.legend-warning { background: #e37400; }
.legend-current { background: #1a73e8; }
.report-comment-actions { display: flex; justify-content: flex-end; flex: none; }
.detail-head > .report-comment-actions { margin-inline-start: auto; }
.perfect-state:only-child { grid-column:1/-1; }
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

/* 左右双栏：要素诊断（左完整原文 | 右诊断详情）；关系诊断（左32%关系列表 | 右68%涉及要素原文+连线对照） */
.diag-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(0, 1fr);
  gap: 14px;
  align-items: stretch;
}

.diag-split.is-rel-layout {
  grid-template-columns: minmax(290px, 32%) minmax(0, 68%);
}

.diag-context-pane {
  display: flex;
  flex-direction: column;
  padding: 16px 18px;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  gap: 12px;
}

.context-pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex: none;
}

.context-pane-head strong {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f1f;
}

.context-head-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.context-empty-hint {
  font-size: 11.5px;
  color: #5f6368;
  background: #f1f3f4;
  padding: 2px 8px;
  border-radius: 999px;
}

.context-switch {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 2px;
  border-radius: var(--g-radius-control);
  background: #f1f5f9;
  border: 1px solid #e2e8f0;
}

.context-switch-btn {
  border: 0;
  background: transparent;
  color: #5f6368;
  font-size: 12px;
  font-weight: 500;
  padding: 3px 10px;
  border-radius: var(--g-radius-control);
  cursor: pointer;
  transition: background-color 0.14s ease, color 0.14s ease;
}

.context-switch-btn.active {
  background: #ffffff;
  color: #1967d2;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
}

/* 左栏原文错题定位视口 */
.diag-paper-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 16px 18px;
  border-radius: 12px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  font-family: var(--font-body);
  font-size: 15px;
  line-height: 1.95;
  color: #202124;
  white-space: pre-wrap;
  word-break: break-word;
}

.diag-paper-mark {
  --annotation-padding: 2px;
  padding: var(--annotation-padding) 4px var(--annotation-padding) 0;
  color: #202124;
  transition: box-shadow 0.14s ease, background-color 0.14s ease;
}

.diag-paper-mark.is-issue {
  cursor: pointer;
}

.diag-paper-mark.is-ok {
  background: #e6f4ea;
  color: #202124;
}

.diag-paper-mark.issue-danger {
  background: #fce8e6;
}

.diag-paper-mark.issue-warn {
  background: #fef7e0;
}

.diag-paper-mark.is-active {
  box-shadow: 0 0 0 2.5px #1a73e8;
}

.diag-paper-badge {
  background: #5f6368;
  color: white;
}
.diag-paper-mark.is-ok .diag-paper-badge {
  background: #1e8e3e;
  color: #ffffff;
}

.diag-paper-mark.issue-danger .diag-paper-badge { background: #d93025; }
.diag-paper-mark.issue-warn .diag-paper-badge { background: #e37400; }
.diag-paper-mark.is-active .diag-paper-badge { background: #1a73e8; }

/* 左栏关系错题列表 */
.rel-issue-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rel-issue-row {
  width: 100%;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  background: #fafbfc;
  text-align: left;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 7px;
  transition: border-color 0.14s ease, background-color 0.14s ease, box-shadow 0.14s ease;
}

.rel-issue-row:hover {
  border-color: #aecbfa;
  background: #f5f9ff;
}

.rel-issue-row.active {
  border-color: #1a73e8;
  background: #eef4fe;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.14);
}

.rel-issue-top {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rel-issue-id {
  font-size: 13px;
  font-weight: 700;
  color: #1f1f1f;
}

.rel-issue-status {
  font-size: 11px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 999px;
}

.rel-issue-status.tone-danger {
  background: #fce8e6;
  color: #b3261e;
}

.rel-issue-status.tone-warn {
  background: #fef7e0;
  color: #b06000;
}

.rel-issue-members {
  margin-left: auto;
  font-size: 11.5px;
  color: #5f6368;
}

.rel-issue-formulas {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12.5px;
}

.rf-label {
  font-size: 11.5px;
  color: #5f6368;
}

.rf-arrow {
  color: #9aa0a6;
  font-size: 12px;
}

.rf-code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12.5px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 6px;
}

.rf-code.is-wrong {
  background: #fce8e6;
  color: #b3261e;
}

.rf-code.is-gold {
  background: #e6f4ea;
  color: #137333;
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

.cat-badge {
  flex-shrink: 0;
  font-size: 11.5px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
}

.cat-warn { background: #fef7e0; color: #b06000; }
.cat-danger { background: #fce8e6; color: #b3261e; }

/* 右侧阅卷显微镜 */
.diag-detail-pane {
  display: flex;
  flex-direction: column;
  padding: 20px 24px;
  height: 100%;
  min-height: 0;
  overflow: hidden;
}

.detail-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f3;
}

.detail-head-left {
  min-width: 0;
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

.detail-foot {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid #eef0f3;
}

.detail-nav {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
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

.lg-same { color: #3c4043; background: #e8eaed; padding: 2px 7px; border-radius: var(--g-radius-pill); }
.lg-extra { color: #b3261e; background: #fce8e6; padding: 2px 7px; border-radius: var(--g-radius-pill); text-decoration: line-through; }
.lg-missed { color: #137333; background: #e6f4ea; padding: 2px 7px; border-radius: var(--g-radius-pill); font-weight: 600; }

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
}

.diff-run-extra {
  background: #fce8e6;
  color: #b3261e;
  text-decoration: line-through;
  text-decoration-thickness: 1.8px;
  padding: 2px 2px;
}

.diff-run-missed {
  background: #d7f3df;
  color: #0d652d;
  text-decoration: none;
  border-bottom: 2px solid #1e8e3e;
  padding: 2px 2px;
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

.rel-members-box {
  padding: 14px 16px;
  border-radius: 14px;
  border: 1px solid #e2e8f0;
  background: #f8fafd;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rel-members-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
  color: #1f1f1f;
}

.rel-members-head span {
  font-size: 12px;
  color: #5f6368;
}

.rel-members-stack {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rel-member-card {
  padding: 11px 14px;
  border-radius: 10px;
  background: #ffffff;
  border: 1px solid #e5e7eb;
  border-left: 3.5px solid #64748b;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.rel-member-card { border-left-color: var(--tone-fg); background:var(--tone-bg); }

.rel-member-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rel-member-id {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  background: #e2e8f0;
  color: #334155;
}

.rel-member-id { background: var(--tone-fg); color:white; }

.rel-member-text {
  margin: 0;
  font-family: var(--font-body);
  font-size: 14.5px;
  line-height: 1.75;
  color: #202124;
  white-space: pre-wrap;
  word-break: break-word;
}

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

.member-tag { background: white; color:var(--tone-fg); }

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
}

.ellipsis {
  color: #9aa0a6;
}

/* 论证图谱对比 */
.graph-workspace {
  flex: 1;
  min-height: 0;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
}

.dual-graph-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.graph-col {
  border: 1px solid #e8eaed;
  border-radius: 14px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  min-height: 0;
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
  flex: 1;
  min-height: 420px;
  background: #fff;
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

.report-home { white-space: nowrap; color: #174ea6; font-size: 13.5px; }
.report-notice { flex: none; background: #eef4ff; color: #174ea6; padding: 8px 14px; border-radius: 10px; font-size: 13.5px; line-height: 1.55; }
.sub-fullscreen-shell :is(button,a):focus-visible { outline: 2px solid #0b57d0; outline-offset: -2px; }
.diag-detail-pane, .diag-context-pane { min-width: 0; }
.diag-detail-pane { scroll-margin-top: 76px; overflow-wrap: anywhere; }
@media (max-width: 980px) {
  .sub-fullscreen-shell {
    height: auto;
    min-height: 100vh;
    overflow: visible;
  }
  .sub-main-area {
    overflow: visible;
    padding: 12px 14px 20px;
  }
  .sub-topbar {
    padding: 10px 14px;
  }
  .sub-case-title {
    max-width: none;
    white-space: normal;
  }
  .diag-context-pane {
    max-height: 46vh;
  }
  .detail-nav { flex-wrap: wrap; }
  .diag-split,
  .diag-split.is-rel-layout,
  .compare-grid,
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
  .diag-detail-pane {
    height: auto;
  }
}
</style>

<style>
.sub-ver-popper.el-popper {
  border-radius: 14px !important;
  border: 1px solid #dadce0 !important;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12) !important;
  overflow: hidden;
}

.sub-ver-popper .ver-dropdown-menu {
  padding: 6px !important;
  min-width: 196px;
  max-height: 300px;
  overflow-y: auto;
}

.sub-ver-popper .el-dropdown-menu__item {
  border-radius: 10px;
  padding: 8px 10px !important;
  line-height: 1.4;
}

.sub-ver-popper .el-dropdown-menu__item.is-current {
  background: #eef4fe !important;
}

.sub-ver-popper .ver-option-row {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.sub-ver-popper .ver-option-left {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.sub-ver-popper .ver-option-tag {
  font-size: 13px;
  font-weight: 700;
  color: #202124;
}

.sub-ver-popper .ver-option-latest {
  padding: 1px 6px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #1967d2;
  font-size: 11px;
  font-weight: 600;
}

.sub-ver-popper .ver-option-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.sub-ver-popper .ver-option-score {
  font-size: 12.5px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
}

.sub-ver-popper .ver-option-score.high {
  background: #e6f4ea;
  color: #137333;
}

.sub-ver-popper .ver-option-score.warn {
  background: #fce8e6;
  color: #b3261e;
}

.sub-ver-popper .ver-option-check {
  color: #1a73e8;
  flex-shrink: 0;
}

.sub-ver-popper .ver-option-check-spacer {
  width: 14px;
  flex-shrink: 0;
}
</style>
