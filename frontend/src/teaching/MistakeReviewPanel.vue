<script setup>
import { annotationStyle, annotationLabels } from '../utils/annotationColors'
import ReviewWorkbench from './ReviewWorkbench.vue'
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { computed, nextTick, ref, watch } from 'vue'
import { usePendingChanges } from './usePendingChanges'
import { useRouter } from 'vue-router'
import {
  ArrowLeft,
  ArrowRight,
  BookOpenCheck,
  Check,
  CheckCircle2,
  ChevronDown,
  GitBranch,
  Layers,
  RotateCcw,
  Scissors,
  Scale,
  Search,
  Tag,
  X,
  XCircle
} from 'lucide-vue-next'
import client from '../api/client'
import MiniRelationGraph from './MiniRelationGraph.vue'
import { tagTone } from './shared'
import {
  ALL_RELATION_OPTIONS,
  buildReviewDeck,
  formatTagName as defaultTagName,
  isDirectedRelationType
} from './diagnosticEngine'

const props = defineProps({
  cases: { type: Array, default: () => [] },
  reviews: { type: Object, default: () => ({}) },
  initialAssignmentId: { type: [String, Number], default: '' },
  initialView: String,
  initialCase: String,
  source: String,
  initialTopic: { type: String, default: '' }
})

const emit = defineEmits(['review-recorded'])
const router = useRouter()

import { labelFor, trainModeMap } from './taskPresentation'

const topicIconMap = {
  label: Tag,
  source: Scale,
  relation: GitBranch,
  segment: Scissors
}

const hasInitialAssignment = (cases, id) => Boolean(id && id !== 'ALL' && cases.some(c => String(c.assignmentId) === String(id)))

const hubSubView = ref(
  props.initialView === 'cases' || hasInitialAssignment(props.cases || [], props.initialAssignmentId)
    ? 'cases'
    : 'topics'
) // 'topics' | 'cases'

// 「按案例」视图专属检索与筛选状态
const caseQuery = ref('')
const caseTypeFilter = ref('ALL')
const taskFilter = ref(hasInitialAssignment(props.cases || [], props.initialAssignmentId) ? String(props.initialAssignmentId) : '')

watch(() => props.initialAssignmentId, (assignmentId) => {
  taskFilter.value = hasInitialAssignment(props.cases || [], assignmentId) ? String(assignmentId) : ''
  if (taskFilter.value) hubSubView.value = 'cases'
})

const deck = computed(() => buildReviewDeck(props.cases || [], props.reviews || {}))

const allPendingGroups = computed(() => deck.value.caseGroups.filter(group => group.pendingCount > 0))
const allCorrectedGroups = computed(() => deck.value.caseGroups.filter(group => group.corrected))

const caseTypeOptions = computed(() => {
  const counts = new Map()
  for (const g of allPendingGroups.value) {
    for (const tg of g.tags || []) {
      counts.set(tg, (counts.get(tg) || 0) + 1)
    }
  }
  return [...counts.entries()]
    .sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0], 'zh-CN'))
    .map(([tag, count]) => ({ tag, count }))
})

const activeTaskLabel = computed(() => {
  if (!taskFilter.value) return ''
  const hit = (props.cases || []).find(c => String(c.assignmentId) === String(taskFilter.value))
  return hit?.assignmentTitle || hit?.caseTitle || ''
})

const hasCaseFilters = computed(() =>
  Boolean(caseQuery.value.trim() || caseTypeFilter.value !== 'ALL' || taskFilter.value)
)

function resetCaseFilters() {
  caseQuery.value = ''
  caseTypeFilter.value = 'ALL'
  taskFilter.value = ''
}

const filteredPendingGroups = computed(() => {
  const q = caseQuery.value.trim().toLowerCase()
  return allPendingGroups.value.filter((g) => {
    if (taskFilter.value && String(g.assignmentId) !== String(taskFilter.value)) return false
    if (caseTypeFilter.value !== 'ALL' && !(g.tags || []).includes(caseTypeFilter.value)) return false
    if (q) {
      const hay = [g.caseTitle, g.assignmentTitle, ...(g.tags || [])].join(' ').toLowerCase()
      if (!hay.includes(q)) return false
    }
    return true
  })
})

const showCorrected = ref(false)
watch([caseQuery, caseTypeFilter, taskFilter], () => { showCorrected.value = false })
const correctedGroups = computed(() => {
  if (hubSubView.value !== 'cases' || !hasCaseFilters.value) return allCorrectedGroups.value
  const q = caseQuery.value.trim().toLowerCase()
  return allCorrectedGroups.value.filter((g) => {
    if (taskFilter.value && String(g.assignmentId) !== String(taskFilter.value)) return false
    if (caseTypeFilter.value !== 'ALL' && !(g.tags || []).includes(caseTypeFilter.value)) return false
    if (q) {
      const hay = [g.caseTitle, g.assignmentTitle, ...(g.tags || [])].join(' ').toLowerCase()
      if (!hay.includes(q)) return false
    }
    return true
  })
})

// ==================== 主题卡片与单题重练会话状态 ====================
const availableTopics = computed(() => deck.value.topics.filter(topic => topic.totalCount > 0))
const priorityTopicKey = computed(() => {
  if (availableTopics.value.length <= 1) return ''
  const top = [...availableTopics.value]
    .filter((t) => t.unpassedCount > 0)
    .sort((a, b) => b.unpassedCount - a.unpassedCount)[0]
  return top?.key || ''
})
const sessionActive = ref(false)
const sessionTop = ref(null)
const unsaved = ref(new Map())
const retrying = ref(false)
const staleReview = ref(false)
async function retryReviews() {
  if (savingReview.value || retrying.value) return
  retrying.value = true
  try {
    for (const { item, passed } of [...unsaved.value.values()]) await persistReview(item, passed)
  } finally {
    retrying.value = false
  }
}
function focusSession() {
  nextTick(() => {
    sessionTop.value?.focus({ preventScroll: true })
    sessionTop.value?.scrollIntoView({ block: 'start' })
  })
}
const sessionTitle = ref('')
const sessionQueue = ref([])
const sessionIndex = ref(0)
const sessionResults = ref([]) // { item, passed }
const sessionDone = ref(false)
const savingReview = ref(false)
usePendingChanges(
  computed(() => unsaved.value.size > 0),
  computed(() => savingReview.value || retrying.value),
  '离开后，未保存的复习记录将丢失。'
)

// 当前题交互态
const selectedTagCode = ref('')
const selectedRelType = ref('')
const selectedRelDirection = ref('') // '' | 'firstToSecond' | 'secondToFirst'（不预选，须主动判断）
const displaySwapped = ref(false)
const segmentRevealed = ref(false)
const attemptText = ref('')
const submittedCurrent = ref(false)
const currentPassed = ref(false)

const labels = computed(() => annotationLabels(currentItem.value?.guideConfig))
const formatTagName = code => defaultTagName(code, currentItem.value?.guideConfig)
const relationOptions = computed(() => {
  const types = currentItem.value?.guideConfig?.relationTypes
  if (!types?.length) return ALL_RELATION_OPTIONS
  return types.map(t => {
    const code = t.shortName || t.code
    return { code, label: t.name || labelFor(code), desc: t.description || ALL_RELATION_OPTIONS.find(r => r.code === code)?.desc }
  })
})
const currentItem = computed(() => sessionQueue.value[sessionIndex.value] || null)

const currentOptionLetters = 'ABCDEFGHIJ'

const displayedRelationMembers = computed(() => {
  const members = currentItem.value?.drill?.members || []
  if (members.length === 2 && displaySwapped.value) {
    return [members[1], members[0]]
  }
  return members
})

function resetQuestionInput() {
  selectedTagCode.value = ''
  selectedRelType.value = ''
  selectedRelDirection.value = ''
  displaySwapped.value = Math.random() < 0.5
  segmentRevealed.value = false
  attemptText.value = ''
  submittedCurrent.value = false
  currentPassed.value = false
}

watch(selectedRelType, (nextType) => {
  if (!isDirectedRelationType(nextType)) {
    selectedRelDirection.value = ''
  }
})

function startSession(title, rawItems, onlyUnpassed = false) {
  const pool = onlyUnpassed ? rawItems.filter((i) => !i.reviewPassed) : rawItems
  const list = pool.length ? pool : rawItems
  if (!list.length) return
  sessionTitle.value = title
  sessionQueue.value = list
  sessionIndex.value = 0
  sessionResults.value = []
  sessionDone.value = false
  sessionActive.value = true
  resetQuestionInput()
  focusSession()
}

function startTopicSession(topic, onlyUnpassed = true) {
  startSession(`${topic.title}专项复习`, topic.items, onlyUnpassed)
}

function startCaseSession(caseGroup) {
  startSession(`${caseGroup.caseTitle} · 错题复习`, caseGroup.items, false)
}

function exitSession() {
  sessionActive.value = false
  sessionDone.value = false
  resetQuestionInput()
}

async function persistReview(item, passed) {
  savingReview.value = true
  try {
    const res = await client.post(item.practice ? '/teaching/practice/review' : '/teaching/mistakes/review', {
      origin: item.practice?.origin,
      attemptId: item.latestSubmissionId,
      assignmentId: item.assignmentId,
      assignmentCaseId: item.assignmentCaseId || 0,
      diagnosticKey: item.diagnosticKey,
      topic: item.topic || 'label',
      passed
    })
    unsaved.value.delete(item.reviewKey)
    emit('review-recorded', {
      reviewKey: res.reviewKey || item.reviewKey,
      record: {
        topic: res.topic,
        submissionId: res.submissionId ?? item.latestSubmissionId ?? 0,
        attemptCount: res.attemptCount,
        passCount: res.passCount,
        lastPassed: res.lastPassed,
        lastReviewedAt: res.lastReviewedAt
      }
    })
  } catch (error) {
    if (error.response?.status === 409 || error.message?.includes('答卷版本已变化')) {
      staleReview.value = true
      unsaved.value.delete(item.reviewKey)
    } else {
      unsaved.value.set(item.reviewKey, { item, passed })
    }
  } finally {
    savingReview.value = false
  }
}

async function submitTagAnswer() {
  const item = currentItem.value
  if (!item || !selectedTagCode.value || submittedCurrent.value) return
  const passed = selectedTagCode.value === item.drill?.expectedCode
  currentPassed.value = passed
  submittedCurrent.value = true
  sessionResults.value.push({ item, passed })
  await persistReview(item, passed)
}

const isSelectedRelDirected = computed(() => {
  const item = currentItem.value
  if (!item || item.drill?.type !== 'relation') return false
  return isDirectedRelationType(selectedRelType.value) && (item.drill.members || []).length === 2
})

const canSubmitRelation = computed(() => {
  if (!selectedRelType.value || savingReview.value) return false
  if (isSelectedRelDirected.value && !selectedRelDirection.value) return false
  return true
})

async function submitRelationAnswer() {
  const item = currentItem.value
  if (!item || !canSubmitRelation.value || submittedCurrent.value) return
  const drill = item.drill
  const typeMatch = selectedRelType.value === drill.expectedType
  let dirMatch = true
  if (drill.directed && displayedRelationMembers.value.length === 2) {
    const chosenOrder = selectedRelDirection.value === 'firstToSecond'
      ? [displayedRelationMembers.value[0].propId, displayedRelationMembers.value[1].propId]
      : [displayedRelationMembers.value[1].propId, displayedRelationMembers.value[0].propId]
    dirMatch = chosenOrder[0] === drill.expectedMembers[0] && chosenOrder[1] === drill.expectedMembers[1]
  }
  const passed = typeMatch && dirMatch
  currentPassed.value = passed
  submittedCurrent.value = true
  sessionResults.value.push({ item, passed })
  await persistReview(item, passed)
}

async function submitSelfCheck(passed) {
  const item = currentItem.value
  if (!item || submittedCurrent.value) return
  currentPassed.value = passed
  submittedCurrent.value = true
  sessionResults.value.push({ item, passed })
  await persistReview(item, passed)
}

function nextQuestion() {
  if (savingReview.value) return
  focusSession()
  if (sessionIndex.value + 1 < sessionQueue.value.length) {
    sessionIndex.value += 1
    resetQuestionInput()
  } else {
    sessionDone.value = true
  }
}

const sessionStats = computed(() => {
  const total = sessionResults.value.length
  const passed = sessionResults.value.filter((r) => r.passed).length
  const missed = sessionResults.value.filter((r) => !r.passed).map((r) => r.item)
  return { total, passed, missedCount: missed.length, missed }
})

const missedTopics = computed(() => deck.value.topics.map(topic => ({
  key: topic.key,
  title: topic.title,
  items: sessionStats.value.missed.filter(item => item.topic === topic.key)
})).filter(group => group.items.length))

function retryMissedInSession() {
  if (!sessionStats.value.missed.length) return
  startSession(`${sessionTitle.value}（再练错题）`, sessionStats.value.missed, false)
}

function returnContext() {
  return {
    from: 'mistakes',
    source: 'all',
    view: hubSubView.value,
    reviewTask: taskFilter.value || 'ALL'
  }
}
function openOriginalCase(item) {
  if (!item.canRevise || staleReview.value) return
  const p = item.practice
  const path = !p ? `/learn/assignment/${item.assignmentId}/cases/${item.assignmentCaseId}`
    : p.origin === 'TRAINING' ? '/learn/workbench/' + p.caseCode : '/learn/material/' + p.materialId
  router.push({ path, query: {
    ...returnContext(), mode: p?.mode || trainModeMap[item.mode] || 'FULL_GRAPH',
    revise: p?.origin === 'TRAINING' ? item.latestSubmissionId : undefined
  } })
}

function openSubmissionReport(item) {
  const id = item.latestSubmissionId
  const path = item.practice?.origin === 'MATERIAL'
    ? '/learning/practice-reports/'
    : item.practice
      ? '/learn/report/'
      : '/learning/submissions/'
  router.push({ path: path + id, query: returnContext() })
}

// 若从外部（如素养画像）带 topic 参数进入，自动定位并展开对应主题
watch(
  () => [props.initialTopic, props.cases.length],
  ([topicKey]) => {
    if (!topicKey || sessionActive.value || !deck.value.items.length) return
    const target = deck.value.topics.find((t) => t.key === topicKey && t.totalCount > 0)
    if (target) {
      const items = target.items.filter(i => !i.reviewPassed &&
        (!props.initialCase || String(i.assignmentCaseId) === props.initialCase))
      if (items.length) startSession(target.title + '专项复习', items, true)
    }
  },
  { immediate: true }
)
</script>

<template>
  <div class="mr-root">
    <!-- ==================== 视图 B：专注单题重练工作台 ==================== -->
    <div v-if="unsaved.size" class="review-warning" role="alert">
      <span>{{ unsaved.size }} 条复习记录未保存，离开本页后会丢失。请检查网络后重试。</span>
      <el-button :loading="retrying" :disabled="savingReview" @click="retryReviews">重新保存</el-button>
    </div>
    <div v-if="staleReview" class="review-warning" role="alert">
      <span>答卷已有新版本，本次复习结果未写入新答卷。</span>
      <button class="mf-ghost-btn" type="button" :disabled="!!unsaved.size || savingReview" @click="router.go(0)">加载最新答卷</button>
    </div>
    <section v-else-if="sessionActive" ref="sessionTop" tabindex="-1" class="mr-session-shell">
      <div class="mr-session-top">
        <button type="button" class="mf-ghost-btn mr-exit-btn" :disabled="savingReview || retrying" @click="exitSession">
          <ArrowLeft :size="15" /> 返回错题复习
        </button>
        <div class="mr-session-meta">
          <strong>{{ sessionTitle }}</strong>
          <TaskGuideDialog v-if="!sessionDone && !currentItem?.practice" kind="teaching" :id="currentItem?.assignmentId" />
          <span v-if="!sessionDone" class="mr-step-counter">第 {{ sessionIndex + 1 }} / {{ sessionQueue.length }} 题</span>
        </div>
        <div v-if="!sessionDone && currentItem" class="mr-source-chip">
          {{ currentItem.caseTitle || currentItem.assignmentTitle }}
        </div>
      </div>

      <span v-if="submittedCurrent && !sessionDone" class="mr-save-state" role="status">
        {{ savingReview ? '正在保存复习记录…' : unsaved.has(currentItem?.reviewKey) ? '本题记录未保存' : '本题复习记录已保存' }}
      </span>
      <div v-if="!sessionDone" class="mr-progress-bar" aria-hidden="true">
        <div
          class="mr-progress-fill"
          :style="{ width: `${Math.round(((sessionIndex + (submittedCurrent ? 1 : 0)) / Math.max(1, sessionQueue.length)) * 100)}%` }"
        />
      </div>

      <!-- 结算页 -->
      <div v-if="sessionDone" class="mr-summary-card">
        <CheckCircle2 :size="44" color="#1e8e3e" />
        <h2>本轮复习完成</h2>
        <p class="mr-summary-note">本轮复习不改变原答卷成绩。</p>

        <div class="mr-summary-grid">
          <div class="mr-stat-box">
            <strong>{{ sessionStats.total }}</strong>
            <span>完成练习</span>
          </div>
          <div class="mr-stat-box is-good">
            <strong>{{ sessionStats.passed }}</strong>
            <span>本轮通过</span>
          </div>
          <div class="mr-stat-box" :class="{ 'is-warn': sessionStats.missedCount > 0 }">
            <strong>{{ sessionStats.missedCount }}</strong>
            <span>仍需复习</span>
          </div>
        </div>

        <div v-if="sessionStats.missedCount" class="review-breakdown">
          <strong>本轮待巩固</strong>
          <button v-for="topic in missedTopics"
            :key="topic.key" type="button" class="mf-ghost-btn mr-mini-btn"
            @click="startSession(topic.title + ' · 再练', topic.items)">
            {{ topic.title }} · 再练 {{ topic.items.length }} 题
          </button>
        </div>
        <div class="mr-summary-actions">
          <button
            v-if="missedTopics.length > 1"
            type="button"
            class="mf-cta-btn"
            @click="retryMissedInSession"
          >
            <RotateCcw :size="15" /> 继续复习剩余 {{ sessionStats.missedCount }} 题
          </button>
          <button type="button" class="mf-ghost-btn" @click="exitSession">
            返回复习主页
          </button>
        </div>
      </div>

      <!-- 单题卡片 -->
      <ReviewWorkbench v-else-if="currentItem" :key="currentItem.reviewKey + ':' + currentItem.latestSubmissionId"
        :item="currentItem" :answered="submittedCurrent || segmentRevealed" @capture="attemptText = $event.text">
      <article class="mr-question-card">
        <div class="mr-q-head">
          <span class="mr-topic-pill">{{ currentItem.categoryLabel }}</span>
          <span class="mr-q-source">来源：{{ currentItem.assignmentTitle }} · {{ currentItem.caseTitle }}</span>
          <button
            v-if="currentItem.latestSubmissionId"
            type="button"
            class="mr-link-btn"
            @click="openSubmissionReport(currentItem)"
          >
            查看原批改报告 ↗
          </button>
        </div>

        <!-- 题型 1：要素定性 / 法源辨析 单题重选 -->
        <template v-if="currentItem.drill?.type === 'tag'">
          <blockquote class="mr-quote-box">
            “{{ currentItem.drill.promptText }}”
          </blockquote>

          <details v-if="currentItem.drill.excerpt" class="mr-context-fold">
            <summary>查看原文上下文（第 {{ currentItem.drill.excerpt.paragraphNo }} 段）</summary>
            <p class="mr-context-paper">
              <span v-if="currentItem.drill.excerpt.leadingEllipsis">……</span>{{ currentItem.drill.excerpt.beforeText }}<mark class="annotation-highlight">{{ currentItem.drill.excerpt.targetText }}</mark>{{ currentItem.drill.excerpt.afterText }}<span v-if="currentItem.drill.excerpt.trailingEllipsis">……</span>
            </p>
          </details>

          <p class="mr-prompt-line">
            {{ currentItem.topic === 'source' ? '请选择该一般规范的准确法源类型：' : '请选择该命题的法律性质：' }}
          </p>

          <div class="mr-option-grid">
            <button
              v-for="(opt, oIdx) in currentItem.drill.options"
              :key="opt.code"
              type="button"
              class="mr-option-btn" :style="annotationStyle(opt.code, labels)"
              :class="{
                selected: selectedTagCode === opt.code,
                correct: submittedCurrent && opt.code === currentItem.drill.expectedCode,
                wrong: submittedCurrent && selectedTagCode === opt.code && opt.code !== currentItem.drill.expectedCode
              }"
              :disabled="submittedCurrent"
              @click="selectedTagCode = opt.code"
            >
              <span class="mr-opt-letter">{{ currentOptionLetters[oIdx] || oIdx + 1 }}</span>
              <span class="mr-opt-body">
                <strong>{{ opt.label }} <small>({{ opt.code }})</small></strong>
                <span>{{ opt.short }}</span>
              </span>
            </button>
          </div>

          <div v-if="!submittedCurrent" class="mr-q-footer">
            <button
              type="button"
              class="mf-cta-btn"
              :disabled="!selectedTagCode || savingReview"
              @click="submitTagAnswer"
            >
              确认作答
            </button>
          </div>

          <div v-else class="mr-feedback-box" :class="currentPassed ? 'is-pass' : 'is-fail'">
            <div class="mr-fb-head">
              <CheckCircle2 v-if="currentPassed" :size="20" color="#137333" />
              <XCircle v-else :size="20" color="#b3261e" />
              <strong>{{ currentPassed ? '本题判断正确' : '本次仍需巩固，对照下方解析再理清概念' }}</strong>
            </div>

            <div class="mr-fb-compare">
              <span>本次选择：<b>{{ formatTagName(selectedTagCode) }}</b></span>
              <span>上次作答：<b>{{ formatTagName(currentItem.drill.previousWrongCode) }}</b></span>
              <span class="is-gold">参考标准：<b>{{ formatTagName(currentItem.drill.expectedCode) }}</b></span>
            </div>

            <p class="mr-fb-reason">{{ currentItem.drill.explanation }}</p>

            <div class="mr-q-footer">
              <button
                v-if="currentItem.canRevise"
                type="button"
                class="mf-ghost-btn"
                @click="openOriginalCase(currentItem)"
              >
                去原案例订正
              </button>
              <button type="button" class="mf-cta-btn" :disabled="savingReview" @click="nextQuestion">
                {{ sessionIndex + 1 < sessionQueue.length ? '下一题' : '查看本轮结算' }} <ArrowRight :size="15" />
              </button>
            </div>
          </div>
        </template>

        <!-- 题型 2：逻辑关系 单题判断（选关系类型 + 有向关系选方向） -->
        <template v-else-if="currentItem.drill?.type === 'relation'">
          <p class="mr-prompt-line">请阅读下方命题，判断它们之间的逻辑推理关系：</p>

          <div class="mr-rel-members">
            <div
              v-for="m in displayedRelationMembers"
              :key="m.propId"
              class="mr-rel-member-card"
              :style="annotationStyle(m.tag, labels)"
            >
              <div class="mr-rm-head">
                <span class="mr-rm-id">{{ m.propId }}</span>
                <span class="mr-rm-tag">{{ m.tag ? labelFor(m.tag, currentItem.guideConfig) : m.tagLabel }}</span>
              </div>
              <p class="mr-rm-text">{{ m.text }}</p>
            </div>
          </div>

          <div class="mr-rel-types">
            <button
              v-for="rt in relationOptions"
              :key="rt.code"
              type="button"
              class="mr-rel-type-btn"
              :class="{
                selected: selectedRelType === rt.code,
                correct: submittedCurrent && rt.code === currentItem.drill.expectedType,
                wrong: submittedCurrent && selectedRelType === rt.code && rt.code !== currentItem.drill.expectedType
              }"
              :disabled="submittedCurrent"
              @click="selectedRelType = rt.code"
            >
              <strong>{{ rt.label }}（{{ rt.code }}）</strong>
              <span>{{ rt.desc }}</span>
            </button>
          </div>

          <div v-if="isSelectedRelDirected && !submittedCurrent" class="mr-dir-picker">
            <span class="mr-dir-label">
              {{ selectedRelType === 'M' ? '请选择匹配顺序（起始命题 → 目标命题，必选）：' : '请选择推理方向（依据 → 结论，必选）：' }}
            </span>
            <div class="mr-dir-btns">
              <button
                type="button"
                class="mr-dir-btn"
                :class="{ active: selectedRelDirection === 'firstToSecond' }"
                @click="selectedRelDirection = 'firstToSecond'"
              >
                {{ displayedRelationMembers[0].propId }} → {{ displayedRelationMembers[1].propId }}
              </button>
              <button
                type="button"
                class="mr-dir-btn"
                :class="{ active: selectedRelDirection === 'secondToFirst' }"
                @click="selectedRelDirection = 'secondToFirst'"
              >
                {{ displayedRelationMembers[1].propId }} → {{ displayedRelationMembers[0].propId }}
              </button>
            </div>
          </div>

          <div v-if="!submittedCurrent" class="mr-q-footer">
            <button
              type="button"
              class="mf-cta-btn"
              :disabled="!canSubmitRelation"
              @click="submitRelationAnswer"
            >
              确认作答
            </button>
          </div>

          <div v-else class="mr-feedback-box" :class="currentPassed ? 'is-pass' : 'is-fail'">
            <div class="mr-fb-head">
              <CheckCircle2 v-if="currentPassed" :size="20" color="#137333" />
              <XCircle v-else :size="20" color="#b3261e" />
              <strong>{{ currentPassed ? '推理关系判断正确' : '判断与标准图谱有差异，请核对下方微图谱' }}</strong>
            </div>

            <MiniRelationGraph :guide="currentItem.guideConfig" v-if="currentItem.miniGraph" :mini-graph="currentItem.miniGraph" />
            <p class="mr-fb-reason">{{ currentItem.drill.explanation }}</p>

            <div class="mr-q-footer">
              <button
                v-if="currentItem.canRevise"
                type="button"
                class="mf-ghost-btn"
                @click="openOriginalCase(currentItem)"
              >
                去原案例补齐连线
              </button>
              <button type="button" class="mf-cta-btn" :disabled="savingReview" @click="nextQuestion">
                {{ sessionIndex + 1 < sessionQueue.length ? '下一题' : '查看本轮结算' }} <ArrowRight :size="15" />
              </button>
            </div>
          </div>
        </template>

        <!-- 题型 3：命题切分 / 复杂关系 自测复盘（先回忆，再揭晓字级红绿 Diff） -->
        <template v-else>
          <p class="mr-prompt-line">{{ currentItem.headline }}</p>

          <div v-if="!segmentRevealed" class="mr-reveal-prompt">
            <blockquote v-if="currentItem.stuProp?.text" class="mr-quote-box">
              上次切分：“{{ currentItem.stuProp.text }}”
            </blockquote>
            <label class="mr-attempt">
              {{ currentItem.isRel ? '写下你判断的关系与方向' : '在原文中划选或输入你认为正确的片段' }}
              <textarea v-model="attemptText" rows="2" />
            </label>
            <button v-if="!currentItem.isRel" type="button" class="mr-tonal-btn" @click="attemptText = '无需此要素'">无需此要素</button>
            <button type="button" class="mf-cta-btn" :disabled="!attemptText.trim()" @click="segmentRevealed = true">
              对照参考标准
            </button>
          </div>

          <div v-else class="mr-segment-revealed">
            <p>本次作答：{{ attemptText }}</p>
            <p v-if="currentItem.diff">以下对比展示上次提交与参考标准的差异。</p>
            <div v-if="currentItem.diff" class="mr-diff-box">
              <div class="mr-diff-legend">
                <span class="lg-missed">绿底 = 漏划</span>
                <span class="lg-extra">红线 = 多划</span>
              </div>
              <p class="mr-diff-text">
                <template v-for="(run, rIdx) in currentItem.diff.runs" :key="rIdx">
                  <span v-if="run.kind === 'same'">{{ run.text }}</span>
                  <del v-else-if="run.kind === 'extra'" class="diff-extra annotation-highlight">{{ run.text }}</del>
                  <ins v-else class="diff-missed annotation-highlight">{{ run.text }}</ins>
                </template>
              </p>
              <p class="mr-diff-note">{{ currentItem.conciseReason }}</p>
            </div>

            <MiniRelationGraph :guide="currentItem.guideConfig" v-else-if="currentItem.miniGraph" :mini-graph="currentItem.miniGraph" />

            <blockquote v-else class="mr-quote-box">
              {{ currentItem.preview }}
            </blockquote>

            <p class="mr-fb-reason">{{ currentItem.advice }}</p>

            <div v-if="!submittedCurrent" class="mr-selfcheck-bar">
              <span>对照后，你是否已清楚这处问题的改法？</span>
              <div class="mr-selfcheck-btns">
                <button type="button" class="mf-ghost-btn" :disabled="savingReview" @click="submitSelfCheck(false)">
                  仍需再看
                </button>
                <button type="button" class="mf-cta-btn" :disabled="savingReview" @click="submitSelfCheck(true)">
                  自评通过
                </button>
              </div>
            </div>

            <div v-else class="mr-q-footer">
              <button
                v-if="currentItem.canRevise"
                type="button"
                class="mf-ghost-btn"
                @click="openOriginalCase(currentItem)"
              >
                去原案例订正
              </button>
              <button type="button" class="mf-cta-btn" :disabled="savingReview" @click="nextQuestion">
                {{ sessionIndex + 1 < sessionQueue.length ? '下一题' : '查看本轮结算' }} <ArrowRight :size="15" />
              </button>
            </div>
          </div>
        </template>
      </article>
      </ReviewWorkbench>
    </section>

    <!-- ==================== 视图 A：错题复习主页 ==================== -->
    <template v-else>
      <!-- 顶部统一页头（与案例库保持一致：左标题 ｜ 右视角切换） -->
      <header class="mr-page-header">
        <h1 class="mf-page-title">错题复习</h1>

        <div v-if="deck.items.length" class="mf-lock-pills" role="group" aria-label="错题分组">
          <button
            type="button"
            class="mf-lock-pill"
            :class="{ active: hubSubView === 'topics' }"
            :aria-pressed="hubSubView === 'topics'"
            @click="hubSubView = 'topics'"
          >
            按错题类型
          </button>
          <button
            type="button"
            class="mf-lock-pill"
            :class="{ active: hubSubView === 'cases' }"
            :aria-pressed="hubSubView === 'cases'"
            @click="hubSubView = 'cases'"
          >
            按案例
            <span class="mf-lock-count">{{ allPendingGroups.length }}</span>
          </button>
        </div>
      </header>

      <!-- 「按案例」专属搜索与类型筛选栏 -->
      <section v-if="deck.items.length && hubSubView === 'cases'" class="mr-case-filter-bar">
        <div class="mr-search-box">
          <Search :size="15" class="mr-search-icon" />
          <input
            v-model="caseQuery"
            type="text"
            class="mr-search-input"
            placeholder="搜索案例名称、案由标签或任务名称"
            aria-label="搜索案例"
          />
          <button
            v-if="caseQuery"
            type="button"
            class="mr-search-clear"
            aria-label="清空搜索"
            @click="caseQuery = ''"
          >
            <X :size="13" />
          </button>
        </div>

        <el-dropdown
          v-if="caseTypeOptions.length"
          trigger="click"
          placement="bottom-end"
          popper-class="mr-scope-popper"
          @command="(val) => { caseTypeFilter = String(val) }"
        >
          <button
            type="button"
            class="mr-scope-trigger"
            :class="{ 'is-filtered': caseTypeFilter !== 'ALL' }"
            aria-label="按案例类型筛选"
          >
            <Tag :size="13" class="mr-scope-icon" />
            <span class="mr-scope-text">{{ caseTypeFilter === 'ALL' ? '案例类型' : caseTypeFilter }}</span>
            <ChevronDown :size="14" class="mr-scope-caret" />
          </button>
          <template #dropdown>
            <el-dropdown-menu class="mr-scope-menu">
              <div class="mr-scope-group-label">按案例类型</div>
              <el-dropdown-item command="ALL" :class="{ 'is-current': caseTypeFilter === 'ALL' }">
                <div class="mr-scope-row">
                  <span class="mr-scope-name">全部类型</span>
                  <div class="mr-scope-right">
                    <span class="mr-scope-count">{{ allPendingGroups.length }} 案</span>
                    <Check v-if="caseTypeFilter === 'ALL'" :size="14" class="mr-scope-check" />
                    <span v-else class="mr-scope-check-spacer" />
                  </div>
                </div>
              </el-dropdown-item>
              <el-dropdown-item
                v-for="opt in caseTypeOptions"
                :key="opt.tag"
                :command="opt.tag"
                :class="{ 'is-current': caseTypeFilter === opt.tag }"
              >
                <div class="mr-scope-row">
                  <span class="mr-scope-name" :title="opt.tag">{{ opt.tag }}</span>
                  <div class="mr-scope-right">
                    <span class="mr-scope-count">{{ opt.count }} 案</span>
                    <Check v-if="caseTypeFilter === opt.tag" :size="14" class="mr-scope-check" />
                    <span v-else class="mr-scope-check-spacer" />
                  </div>
                </div>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <button
          v-if="taskFilter"
          type="button"
          class="mr-active-chip"
          @click="taskFilter = ''"
        >
          {{ activeTaskLabel || '指定任务' }} <X :size="12" />
        </button>
      </section>

      <div v-if="deck.items.length && !deck.summary.needReviewCount" class="review-plan is-cleared-banner">
        <strong>当前范围的错题都已复习通过。</strong>
        <span>复习记录与作业成绩分开保存。</span>
      </div>
      <!-- 空状态 -->
      <div v-if="!deck.items.length" class="mr-completion" :class="{ 'with-records': correctedGroups.length }">
        <div class="mr-status">
          <CheckCircle2 v-if="correctedGroups.length" :size="26" aria-hidden="true" />
          <BookOpenCheck v-else :size="26" aria-hidden="true" />
          <div>
            <h2>{{ correctedGroups.length ? '错题已全部订正' : '暂无待复习错题' }}</h2>
            <p>{{ correctedGroups.length ? `以下 ${correctedGroups.length} 个案例的最新作答均无错题。` : '暂无错题。' }}</p>
          </div>
        </div>
        <RouterLink class="mf-cta-btn" to="/learning/cases">
          前往案例学习
        </RouterLink>
      </div>

      <section v-else-if="hubSubView === 'topics'" class="mr-topic-grid">
        <article
          v-for="t in availableTopics"
          :key="t.key"
          class="mr-topic-card"
          :class="[`topic-${t.key}`, { 'is-cleared': t.unpassedCount === 0, 'is-priority': t.key === priorityTopicKey }]"
        >
          <div class="mr-tc-top">
            <div class="mr-tc-icon" :class="`icon-${t.key}`">
              <component :is="topicIconMap[t.key] || Layers" :size="20" />
            </div>
            <div class="mr-tc-title">
              <div class="mr-tc-title-row">
                <h3>{{ t.title }}</h3>
                <span v-if="t.key === priorityTopicKey" class="mr-priority-badge">建议优先</span>
              </div>
              <p>{{ t.subtitle }}</p>
            </div>
          </div>

          <div class="mr-tc-progress-wrap">
            <div class="mr-tc-metrics">
              <span v-if="t.unpassedCount > 0" class="mr-pending-text">
                待复习 <b>{{ t.unpassedCount }}</b> 题
                <span v-if="t.passedCount > 0" class="mr-passed-note">· 已通过 {{ t.passedCount }}</span>
              </span>
              <span v-else class="mr-cleared-text">全部 <b>{{ t.totalCount }}</b> 题已通过</span>
              <span class="mr-case-count-note">涉及 {{ t.caseCount }} 个案例</span>
            </div>

            <div class="mr-tc-bar" aria-hidden="true">
              <div class="mr-tc-bar-fill" :style="{ width: `${Math.round((t.passedCount / t.totalCount) * 100)}%` }" />
            </div>
          </div>

          <div class="mr-tc-footer">
            <div class="mr-tc-actions">
              <button
                v-if="t.passedCount > 0 && t.unpassedCount > 0"
                type="button"
                class="mf-ghost-btn mr-mini-btn"
                @click="startTopicSession(t, false)"
              >
                重练全部（{{ t.totalCount }}）
              </button>
              <button
                type="button"
                class="mr-tonal-btn mr-mini-btn"
                @click="startTopicSession(t, t.unpassedCount > 0)"
              >
                {{ t.unpassedCount > 0 ? '开始复习 →' : '再练一次 →' }}
              </button>
            </div>
          </div>
        </article>
      </section>

      <!-- 子视图 2：按案例查看（支持关键词检索与案例类型筛选） -->
      <section v-else class="mr-case-list">
        <div v-if="!filteredPendingGroups.length" class="mr-filter-empty">
          <p>没有找到匹配的案例</p>
          <button type="button" class="mf-ghost-btn mr-mini-btn" @click="resetCaseFilters">清空筛选条件</button>
        </div>
        <article v-for="cg in filteredPendingGroups" :key="cg.scopeKey" class="mr-case-card">
          <div class="mr-case-info">
            <div class="mr-case-meta">
              <span class="mr-case-task">{{ cg.assignmentTitle }}</span>
              <el-tag
                v-for="tg in (cg.tags || []).slice(0, 2)"
                :key="tg"
                size="small"
                class="case-tag"
                :class="tagTone(tg)"
              >
                {{ tg }}
              </el-tag>
              <span v-if="cg.latestScore != null" class="mr-score-chip">{{ cg.latestScore }} 分</span>
              <span v-if="cg.reviewPassedCount === cg.pendingCount" class="mr-pass-badge">已复习通过</span>
            </div>
            <h4>{{ cg.caseTitle }}</h4>
            <span class="mr-case-sub">{{ [...new Set(cg.items.map(i => i.categoryLabel))].join(' · ') }}</span>
            <p class="mr-case-sub">
              待复习 <b>{{ Math.max(0, cg.pendingCount - cg.reviewPassedCount) }}</b> 题 · 已通过 <b>{{ cg.reviewPassedCount }}</b> / {{ cg.pendingCount }}
            </p>
          </div>

          <div class="mr-case-actions">
            <button
              type="button"
              class="mr-tonal-btn mr-mini-btn"
              @click="startCaseSession(cg)"
            >
              逐题复习（{{ cg.pendingCount }}） →
            </button>
            <button
              v-if="cg.latestSubmissionId"
              type="button"
              class="mf-ghost-btn mr-mini-btn"
              @click="openSubmissionReport(cg)"
            >
              批改报告
            </button>
            <button
              v-if="cg.canRevise"
              type="button"
              class="mf-ghost-btn mr-mini-btn"
              @click="openOriginalCase(cg)"
            >
              {{ cg.practice ? '重新练习' : '去订正' }}
            </button>
          </div>
        </article>
      </section>

      <section v-if="correctedGroups.length" class="mr-corrected" :class="{ joined: !deck.items.length }" aria-label="已订正案例">
        <button v-if="deck.items.length" type="button" class="mr-disclosure"
          :aria-expanded="showCorrected" aria-controls="corrected-cases" @click="showCorrected = !showCorrected">
          <CheckCircle2 :size="20" aria-hidden="true" />
          已订正案例（{{ correctedGroups.length }}）
          <ChevronDown :size="18" aria-hidden="true" />
        </button>
        <ul v-show="!deck.items.length || showCorrected" id="corrected-cases">
          <li v-for="cg in correctedGroups" :key="cg.scopeKey">
            <div class="mr-record-name">
              <h3>{{ cg.caseTitle }}</h3>
              <p>{{ cg.assignmentTitle }}<span v-if="cg.latestVersion"> · 第 {{ cg.latestVersion }} 次提交</span></p>
            </div>
            <div v-if="cg.latestScore != null" class="mr-record-score"><b>{{ cg.latestScore }}</b> 分</div>
            <button type="button" class="mr-report-link" @click="openSubmissionReport(cg)"
              :aria-label="'查看最新批改报告，' + cg.caseTitle + '，' + cg.assignmentTitle">
              查看批改报告 <ArrowRight :size="16" aria-hidden="true" />
            </button>
          </li>
        </ul>
      </section>
    </template>
  </div>
</template>

<style scoped>
.mr-root {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 订正完成时，状态和记录共用一块内容区。 */
.mr-root { container-type: inline-size; }
.mr-completion, .mr-corrected {
  background: #fff;
  border: 1px solid #dce3ec;
  border-radius: 16px;
}
.mr-completion {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 22px 24px;
}
.mr-completion.with-records { border-radius: 16px 16px 0 0; background: #f4fbf7; }
.mr-corrected.joined { margin-top: -16px; border-radius: 0 0 16px 16px; border-top: 0; }
.mr-status { display: flex; align-items: center; gap: 14px; }
.mr-status svg, .mr-disclosure svg:first-child { color: #147444; flex-shrink: 0; }
.mr-status h2, .mr-record-name h3 { margin: 0; color: var(--ink-900, #142844); line-height: 1.5; font-size: 17px; }
.mr-status p, .mr-record-name p { margin: 4px 0 0; color: #526378; font-size: 14px; line-height: 1.6; }
.mr-completion a { flex-shrink: 0; }
.mr-corrected ul { list-style: none; margin: 0; padding: 0 24px; }
.mr-corrected li {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  gap: 10px 32px;
  align-items: center;
  padding: 20px 0;
}
.mr-corrected li + li, .mr-disclosure + ul { border-top: 1px solid #e5eaf0; }
.mr-record-name { overflow-wrap: anywhere; }
.mr-record-name h3 { font-size: 16px; }
.mr-record-score { color: #334863; font-size: 14px; font-variant-numeric: tabular-nums; }
.mr-record-score b { color: var(--ink-900, #142844); font-size: 20px; }
.mr-disclosure, .mr-report-link {
  display: flex;
  align-items: center;
  gap: 8px;
  border: 0;
  background: transparent;
  cursor: pointer;
  font: inherit;
  font-weight: 600;
}
.mr-disclosure { width: 100%; padding: 18px 24px; border-radius: 16px; color: #203750; }
.mr-disclosure svg:last-child { margin-left: auto; }
.mr-disclosure[aria-expanded="true"] svg:last-child { transform: rotate(180deg); }
.mr-report-link { grid-column: 3; min-height: 44px; padding: 0 10px; border-radius: var(--g-radius-control); color: #1558bd; font-size: 14px; }
.mr-disclosure:hover, .mr-report-link:hover { background: #f0f5fe; }
.mr-disclosure:active, .mr-report-link:active { background: #e3edfe; }
.mr-root .mr-disclosure:focus-visible { outline-offset: -3px; }
@container (max-width: 620px) {
  .mr-completion { flex-direction: column; align-items: stretch; padding: 16px; }
  .mr-completion a { justify-content: center; }
  .mr-status { align-items: flex-start; gap: 10px; }
  .mr-corrected ul { padding: 0 16px; }
  .mr-disclosure { padding: 16px; }
  .mr-corrected li { grid-template-columns: 1fr auto; gap: 6px 12px; padding: 16px 0 10px; }
  .mr-record-name { grid-column: 1 / -1; }
  .mr-report-link { grid-column: 2; grid-row: 2; }
}

.mr-page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.mr-case-filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-radius: 16px;
  background: #ffffff;
  border: 1px solid #dadce0;
}

.mr-search-box {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  flex: 1 1 260px;
  max-width: 420px;
  padding: 0 13px;
  border-radius: var(--g-radius-control);
  border: 1px solid #dadce0;
  background: #fafbfc;
  transition: border-color 0.14s ease, background-color 0.14s ease, box-shadow 0.14s ease;
}

.mr-search-box:focus-within {
  background: #ffffff;
  border-color: #1a73e8;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.14);
}

.mr-search-icon {
  color: #80868b;
  flex-shrink: 0;
}

.mr-search-input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  font-size: 13px;
  color: #202124;
}

.mr-search-input::placeholder {
  color: #80868b;
}

.mr-search-clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: 0;
  border-radius: 50%;
  background: #f1f3f4;
  color: #5f6368;
  cursor: pointer;
  flex-shrink: 0;
}

.mr-search-clear:hover {
  background: #e2e8f0;
  color: #202124;
}

.mr-active-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 32px;
  padding: 0 10px;
  border-radius: var(--g-radius-control);
  border: 1px solid #aecbfa;
  background: #eef4fe;
  color: #174ea6;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.mr-filter-empty {
  background: #ffffff;
  border: 1px dashed #dadce0;
  border-radius: 16px;
  padding: 36px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  color: #5f6368;
  font-size: 14px;
}

.mr-filter-empty p {
  margin: 0;
}

.mr-scope-trigger {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 36px;
  max-width: 240px;
  padding: 0 13px;
  border-radius: var(--g-radius-control);
  border: 1px solid #dadce0;
  background: #ffffff;
  color: #3c4043;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.14s ease, border-color 0.14s ease, color 0.14s ease;
}

.mr-scope-trigger:hover {
  background: #f8fafd;
  border-color: #aecbfa;
  color: #1967d2;
}

.mr-scope-trigger.is-filtered {
  background: #eef4fe;
  border-color: #aecbfa;
  color: #174ea6;
  font-weight: 600;
}

.mr-scope-icon {
  color: #5f6368;
  flex-shrink: 0;
}

.mr-scope-trigger:hover .mr-scope-icon,
.mr-scope-trigger.is-filtered .mr-scope-icon {
  color: #1967d2;
}

.mr-scope-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mr-scope-caret {
  color: #80868b;
  flex-shrink: 0;
}

.mr-tc-title {
  flex: 1;
  min-width: 0;
}

.mr-tc-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mr-priority-badge {
  flex-shrink: 0;
  padding: 2px 9px;
  border-radius: 999px;
  background: #fef7e0;
  color: #b06000;
  font-size: 11.5px;
  font-weight: 700;
}

.mr-topic-card.is-priority {
  border-color: #d2e3fc;
}

.mr-tc-progress-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mr-tc-metrics {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 13.5px;
  color: #3c4043;
}

.mr-case-count-note {
  font-size: 12px;
  color: #80868b;
}

.mr-tonal-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  border: 0;
  border-radius: var(--g-radius-control);
  background: #e8f0fe;
  color: #1967d2;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.14s ease, color 0.14s ease;
}

.mr-tonal-btn:hover {
  background: #d2e3fc;
  color: #174ea6;
}

/* 4 大能力主题卡片 */
.mr-topic-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.mr-topic-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.mr-topic-card:hover:not(.is-empty) {
  border-color: #c2d7fa;
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.05);
}

.mr-topic-card.is-empty {
  opacity: 0.65;
}

.mr-topic-card.is-cleared {
  border-color: #b7dfc0;
  background: linear-gradient(180deg, #f8fdf9 0%, #ffffff 42%);
}

.mr-tc-top {
  display: flex;
  align-items: flex-start;
  gap: 14px;
}

.mr-tc-icon {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.mr-tc-icon.icon-label { background: #fef7e0; color: #b06000; }
.mr-tc-icon.icon-source { background: #e8f0fe; color: #174ea6; }
.mr-tc-icon.icon-relation { background: #f3e8fd; color: #7627bb; }
.mr-tc-icon.icon-segment { background: #e6f4ea; color: #137333; }

.mr-tc-title h3 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: #202124;
}

.mr-tc-title p {
  margin: 4px 0 0;
  font-size: 13px;
  color: #5f6368;
  line-height: 1.5;
}

.mr-pending-text { color: #174ea6; }
.mr-cleared-text { color: #137333; }
.mr-passed-note,
.mr-empty-note { color: #80868b; font-size: 12.5px; }

.mr-tc-bar {
  height: 6px;
  border-radius: 999px;
  background: #edf1f7;
  overflow: hidden;
}

.mr-tc-bar-fill {
  height: 100%;
  border-radius: 999px;
  background: #1e8e3e;
  transition: width 0.3s ease;
}

.mr-tc-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  margin-top: auto;
  padding-top: 10px;
  border-top: 1px solid #f1f3f4;
}

.mr-practice-chip {
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
  background: #f1f3f4;
  padding: 3px 10px;
  border-radius: 999px;
}

.mr-tc-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mr-mini-btn {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
}

/* 按案例列表 */
.mr-case-list {
  border-top: 1px solid #dadce0;
}
.mr-case-card {
  background: #fff;
  border-bottom: 1px solid #dadce0;
  padding: 10px 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.mr-case-info {
  min-width: 0;
  flex: 1 1 320px;
}

.mr-case-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}

.mr-case-task {
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
  background: #f1f3f4;
  padding: 2px 9px;
  border-radius: 999px;
}

.mr-ver-pill {
  font-size: 11.5px;
  font-weight: 700;
  color: #174ea6;
  background: #e8f0fe;
  padding: 2px 8px;
  border-radius: 999px;
}

.mr-score-chip {
  font-size: 12px;
  font-weight: 700;
  color: #3c4043;
}

.mr-fixed-badge {
  font-size: 11.5px;
  font-weight: 700;
  color: #7627bb;
  background: #f3e8fd;
  padding: 2px 9px;
  border-radius: 999px;
}

.mr-pass-badge {
  font-size: 11.5px;
  font-weight: 700;
  color: #137333;
  background: #e6f4ea;
  padding: 2px 9px;
  border-radius: 999px;
}

.mr-case-info h4 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: #202124;
}

.mr-case-sub {
  margin: 5px 0 0;
  font-size: 13px;
  color: #5f6368;
}

.mr-case-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

/* ==================== 单题重练工作台 ==================== */
.mr-attempt { display:grid; gap:8px; margin:12px 0; }
.mr-attempt textarea { padding:10px; font:inherit; border:1px solid #aebacc; resize:vertical; }
.mr-session-shell {
  max-width: 100%;
  width: 100%;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.mr-session-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.mr-exit-btn {
  height: 36px;
  padding: 0 14px;
  font-size: 13px;
}

.mr-session-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15px;
  color: #202124;
}

.mr-step-counter {
  padding: 3px 10px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  font-size: 12.5px;
  font-weight: 700;
}

.mr-source-chip {
  font-size: 12.5px;
  color: #5f6368;
  background: #f1f3f4;
  padding: 4px 12px;
  border-radius: 999px;
}

.mr-progress-bar {
  height: 6px;
  border-radius: 999px;
  background: #e8eaed;
  overflow: hidden;
}

.mr-progress-fill {
  height: 100%;
  border-radius: 999px;
  background: #1a73e8;
  transition: width 0.25s ease;
}

.mr-question-card,
.mr-summary-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 18px;
  padding: 24px 26px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.mr-q-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.mr-topic-pill {
  padding: 3px 10px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  font-size: 12px;
  font-weight: 700;
}

.mr-q-source {
  font-size: 13px;
  color: #5f6368;
}

.mr-link-btn {
  margin-left: auto;
  border: 0;
  background: none;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.mr-link-btn:hover { text-decoration: underline; }

.mr-quote-box {
  margin: 0;
  padding: 18px 20px;
  border-radius: 14px;
  background: #f8fafd;
  border: 1px solid #dbe6f7;
  border-left: 4px solid #1a73e8;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 16px;
  line-height: 1.85;
  color: #202124;
}

.mr-context-fold {
  border: 1px solid #e8eaed;
  border-radius: 12px;
  padding: 10px 14px;
  background: #fafbfc;
}

.mr-context-fold summary {
  cursor: pointer;
  font-size: 13px;
  font-weight: 600;
  color: #5f6368;
}

.mr-context-paper {
  margin: 10px 0 0;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 14px;
  line-height: 1.8;
  color: #3c4043;
}

.mr-context-paper mark {
  background: #e8f0fe;
  color: #174ea6;
  padding: 1px 4px;
}

.mr-prompt-line {
  margin: 0;
  font-size: 14.5px;
  font-weight: 700;
  color: #202124;
}

.mr-option-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.mr-option-btn {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 13px 15px;
  border-radius: var(--g-radius-control);
  border: 1.5px solid #dadce0;
  background: #ffffff;
  text-align: left;
  cursor: pointer;
  transition: all 0.15s ease;
}

.mr-option-btn:hover:not(:disabled) {
  border-color: #1a73e8;
  background: #f8fbff;
}

.mr-option-btn.selected {
  border-color: #1a73e8;
  background: #e8f0fe;
}

.mr-option-btn.correct {
  border-color: #1e8e3e;
  background: #e6f4ea;
}

.mr-option-btn.wrong {
  border-color: #d93025;
  background: #fce8e6;
}

.mr-opt-letter {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: #f1f3f4;
  color: #3c4043;
  font-size: 12.5px;
  font-weight: 700;
  display: grid;
  place-items: center;
  flex-shrink: 0;
}

.mr-option-btn .mr-opt-letter { background:var(--tone-bg); color:var(--tone-fg); }
.mr-option-btn.selected .mr-opt-letter { background: var(--tone-fg); color: #fff; }
.mr-option-btn.correct .mr-opt-letter { background: #1e8e3e; color: #fff; }
.mr-option-btn.wrong .mr-opt-letter { background: #d93025; color: #fff; }

.mr-opt-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.mr-opt-body strong {
  font-size: 14px;
  color: #202124;
}

.mr-opt-body strong small {
  font-weight: 600;
  color: #5f6368;
}

.mr-opt-body span {
  font-size: 12px;
  color: #5f6368;
}

/* 关系题选项 */
.mr-rel-members {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 10px;
}

.mr-rel-member-card {
  border-radius: 12px;
  padding: 12px 14px;
  background: #f8fafd;
  border: 1px solid #dadce0;
  border-left: 4px solid #1a73e8;
}

.mr-rel-member-card { border-left-color:var(--tone-fg); background:var(--tone-bg); }

.mr-rm-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 5px;
}

.mr-rm-id {
  padding: 1px 8px;
  border-radius: 999px;
  background: var(--tone-fg);
  color: white;
  font-size: 12px;
  font-weight: 700;
}

.mr-rm-tag {
  font-size: 12px;
  font-weight: 600;
  color: var(--tone-fg);
}

.mr-rm-text {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: #202124;
}

.mr-rel-types {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 8px;
}

.mr-rel-type-btn {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 11px 13px;
  border-radius: var(--g-radius-control);
  border: 1.5px solid #dadce0;
  background: #fff;
  text-align: left;
  cursor: pointer;
}

.mr-rel-type-btn strong { font-size: 13.5px; color: #202124; }
.mr-rel-type-btn span { font-size: 11.5px; color: #5f6368; line-height: 1.4; }
.mr-rel-type-btn.selected { border-color: #1a73e8; background: #e8f0fe; }
.mr-rel-type-btn.correct { border-color: #1e8e3e; background: #e6f4ea; }
.mr-rel-type-btn.wrong { border-color: #d93025; background: #fce8e6; }

.mr-dir-picker {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 12px 14px;
  border-radius: 12px;
  background: #f8fafd;
  border: 1px solid #dbe6f7;
}

.mr-dir-label {
  font-size: 13px;
  font-weight: 600;
  color: #174ea6;
}

.mr-dir-btns {
  display: flex;
  gap: 8px;
}

.mr-dir-btn {
  padding: 6px 14px;
  border-radius: var(--g-radius-control);
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.mr-dir-btn.active {
  background: #1a73e8;
  border-color: #1a73e8;
  color: #fff;
}

/* 切割自测 */
.mr-reveal-prompt,
.mr-segment-revealed {
  display: flex;
  flex-direction: column;
  gap: 14px;
  align-items: flex-start;
}

.mr-reveal-hint {
  margin: 0;
  font-size: 14px;
  color: #5f6368;
}

.mr-diff-box {
  width: 100%;
  padding: 16px 18px;
  border-radius: 14px;
  background: #f8fafd;
  border: 1px solid #dbe6f7;
}

.mr-diff-legend {
  display: flex;
  gap: 10px;
  font-size: 12px;
  margin-bottom: 8px;
}

.lg-missed { color: #137333; font-weight: 600; }
.lg-extra { color: #b3261e; font-weight: 600; }

.mr-diff-text {
  margin: 0;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 16px;
  line-height: 1.9;
  color: #202124;
}

.diff-missed {
  text-decoration: none;
  background: #ceead6;
  color: #0d652d;
  padding: 1px 3px;
  font-weight: 600;
}

.diff-extra {
  background: #fad2cf;
  color: #a50e0e;
  padding: 1px 3px;
}

.mr-diff-note {
  margin: 10px 0 0;
  font-size: 13.5px;
  font-weight: 600;
  color: #3c4043;
}

.mr-selfcheck-bar {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-top: 12px;
  border-top: 1px solid #eef0f3;
  font-size: 13.5px;
  font-weight: 600;
  color: #202124;
}

.mr-selfcheck-btns {
  display: flex;
  gap: 8px;
}

/* 答题反馈框 */
.mr-feedback-box {
  border-radius: 14px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mr-feedback-box.is-pass {
  background: #f4fbf6;
  border: 1px solid #b7dfc0;
}

.mr-feedback-box.is-fail {
  background: #fff9f9;
  border: 1px solid #f4c7c3;
}

.mr-fb-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  color: #202124;
}

.mr-fb-compare {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  font-size: 13px;
  color: #3c4043;
}

.mr-fb-compare .is-gold b { color: #137333; }

.mr-fb-reason {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.65;
  color: #3c4043;
}

.mr-q-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 4px;
  width: 100%;
}

/* 结算页 */
.mr-summary-card {
  align-items: center;
  text-align: center;
  padding: 36px 28px;
}

.mr-summary-card h2 {
  margin: 0;
  font-size: 22px;
  color: #202124;
}

.mr-summary-note {
  margin: 0;
  font-size: 13.5px;
  color: #5f6368;
}

.mr-summary-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(120px, 1fr));
  gap: 14px;
  width: 100%;
  max-width: 480px;
  margin: 8px 0;
}

.mr-stat-box {
  padding: 16px 12px;
  border-radius: 14px;
  background: #f8fafd;
  border: 1px solid #e8eaed;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mr-stat-box strong { font-size: 26px; color: #202124; }
.mr-stat-box span { font-size: 12.5px; color: #5f6368; }
.mr-stat-box.is-good { background: #e6f4ea; border-color: #b7dfc0; }
.mr-stat-box.is-good strong { color: #137333; }
.mr-stat-box.is-warn { background: #fef7e0; border-color: #fde293; }
.mr-stat-box.is-warn strong { color: #b06000; }

.mr-summary-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
}

@media (max-width: 820px) {
  .mr-topic-grid,
  .mr-option-grid {
    grid-template-columns: 1fr;
  }
  .mr-summary-grid {
    grid-template-columns: 1fr;
  }
}
.mr-save-state { color: #475569; font-size: 13px; }
.mr-session-shell { scroll-margin-top: 80px; }
.review-plan, .review-warning, .review-breakdown {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px;
  flex-wrap: wrap;
  border-radius: 14px;
  background: #edf4ff;
  color: #174680;
  font-size: 14px;
}
.resume-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.review-plan > div { min-width: 0; overflow-wrap: anywhere; }
.review-plan h3 { margin: 0; font-size: 17px; }
.review-plan p { margin: 6px 0 0; line-height: 1.6; }
.review-warning { color: #804300; background: #fff4d8; }
.review-breakdown { justify-content: center; margin: 12px auto; }
.mr-root button:focus-visible { outline: 2px solid #0b57d0; outline-offset: 2px; }
</style>

<style>
.mr-scope-popper.el-popper {
  border-radius: 14px !important;
  border: 1px solid #dadce0 !important;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12) !important;
  overflow: hidden;
}

.mr-scope-popper .mr-scope-menu {
  padding: 6px !important;
  min-width: 224px;
  max-width: 300px;
  max-height: 320px;
  overflow-y: auto;
}

.mr-scope-popper .mr-scope-group-label {
  padding: 6px 10px 4px;
  font-size: 11.5px;
  font-weight: 600;
  color: #80868b;
  user-select: none;
}

.mr-scope-popper .mr-scope-divider {
  height: 1px;
  margin: 6px 6px 4px;
  background: #eef0f3;
}

.mr-scope-popper .el-dropdown-menu__item {
  border-radius: 10px;
  padding: 8px 10px !important;
  line-height: 1.4;
}

.mr-scope-popper .el-dropdown-menu__item.is-current {
  background: #eef4fe !important;
}

.mr-scope-popper .mr-scope-row {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.mr-scope-popper .mr-scope-name {
  font-size: 13px;
  font-weight: 500;
  color: #202124;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mr-scope-popper .el-dropdown-menu__item.is-current .mr-scope-name {
  color: #174ea6;
  font-weight: 600;
}

.mr-scope-popper .mr-scope-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.mr-scope-popper .mr-scope-count {
  font-size: 12px;
  color: #5f6368;
  font-variant-numeric: tabular-nums;
}

.mr-scope-popper .mr-scope-check {
  color: #1a73e8;
  flex-shrink: 0;
}

.mr-scope-popper .mr-scope-check-spacer {
  width: 14px;
  flex-shrink: 0;
}
</style>
