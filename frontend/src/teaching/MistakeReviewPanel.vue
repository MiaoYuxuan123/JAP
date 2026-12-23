<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useAuthStore } from '../stores/auth'
import { reviewCheckpoint } from './reviewCheckpoint'
import { usePendingChanges } from './usePendingChanges'
import { useRouter } from 'vue-router'
import {
  ArrowLeft,
  ArrowRight,
  BookOpenCheck,
  CheckCircle2,
  ChevronDown,
  GitBranch,
  Layers,
  RotateCcw,
  Scissors,
  Scale,
  Sparkles,
  Tag,
  XCircle
} from 'lucide-vue-next'
import client from '../api/client'
import PracticeMistakes from './PracticeMistakes.vue'
import MiniRelationGraph from './MiniRelationGraph.vue'
import {
  ALL_RELATION_OPTIONS,
  buildReviewDeck,
  formatTagName,
  isDirectedRelationType,
  toneClass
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

const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

const topicIconMap = {
  label: Tag,
  source: Scale,
  relation: GitBranch,
  segment: Scissors
}

const assignmentFilter = ref(props.cases.some(c => String(c.assignmentId) === String(props.initialAssignmentId))
  ? String(props.initialAssignmentId) : 'ALL')
const hubSubView = ref(props.initialView === 'cases' ? 'cases' : 'topics') // 'topics' | 'cases'

watch(() => props.initialAssignmentId, (val) => {
  assignmentFilter.value = val ? String(val) : 'ALL'
})

const assignmentOptions = computed(() => {
  const seen = new Map()
  for (const c of props.cases || []) {
    const id = String(c.assignmentId)
    if (!seen.has(id)) {
      seen.set(id, { id, title: c.practice ? c.caseTitle + ' · ' + c.assignmentTitle : c.assignmentTitle || `任务 #${id}` })
    }
  }
  return [...seen.values()]
})

const scopedCases = computed(() => {
  const list = props.cases || []
  if (assignmentFilter.value === 'ALL') return list
  return list.filter((c) => String(c.assignmentId) === String(assignmentFilter.value))
})

const deck = computed(() => buildReviewDeck(scopedCases.value, props.reviews || {}))

const pendingGroups = computed(() => deck.value.caseGroups.filter(group => group.pendingCount > 0))
const showCorrected = ref(false)
watch(assignmentFilter, () => { showCorrected.value = false })
const correctedGroups = computed(() => deck.value.caseGroups.filter(group => group.corrected))

// ==================== 单题重练会话状态 ====================
const recommended = computed(() => {
  const topic = deck.value.topics.filter(t => t.unpassedCount)
    .sort((a, b) => b.unpassedCount - a.unpassedCount)[0]
  if (!topic) return null
  const pending = topic.items.filter(i => !i.reviewPassed)
  // 优先未练过的题，再轮到最近一次复习较早的题。
  const reviewedAt = item => Date.parse(item.reviewRecord?.lastReviewedAt) || 0
  const items = pending.sort((a, b) => reviewedAt(a) - reviewedAt(b)).slice(0, 5)
  return { topic, items }
})
function startRecommended() {
  const plan = recommended.value
  if (plan) startSession(plan.topic.title + ' · 短练习', plan.items)
}

const availableTopics = computed(() => deck.value.topics.filter(topic => topic.totalCount > 0))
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
    if (sessionActive.value) rememberRound()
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
  '离开后，未保存的复习记录会丢失。你可以留在此页重新保存。'
)

// 当前题交互态
const selectedTagCode = ref('')
const selectedRelType = ref('')
const selectedRelDirection = ref('') // '' | 'firstToSecond' | 'secondToFirst'（不预选，须主动判断）
const displaySwapped = ref(false)
const segmentRevealed = ref(false)
const submittedCurrent = ref(false)
const currentPassed = ref(false)

const currentItem = computed(() => sessionQueue.value[sessionIndex.value] || null)

const checkpoint = reviewCheckpoint(useAuthStore().user?.id)
const previousRound = ref(checkpoint.read())
const resumable = computed(() => checkpoint.resolve(previousRound.value, deck.value.items))

function resumeRound() {
  const round = resumable.value
  if (!round) return
  startSession('继续上次复习', round.queue)
  sessionResults.value = round.completed.map(item => ({ item, passed: item.reviewPassed }))
  sessionIndex.value = round.completed.length
}
function dismissRound() {
  checkpoint.clear()
  previousRound.value = null
}
function rememberRound() {
  if (unsaved.value.size || staleReview.value) return
  checkpoint.save(sessionQueue.value, sessionResults.value.length)
  previousRound.value = checkpoint.read()
}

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

function startAllSession() {
  const unpassed = deck.value.items.filter((i) => !i.reviewPassed)
  startSession('综合错题复习', unpassed.length ? unpassed : deck.value.items, false)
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
  rememberRound()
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
  rememberRound()
}

async function submitSelfCheck(passed) {
  const item = currentItem.value
  if (!item || submittedCurrent.value) return
  currentPassed.value = passed
  submittedCurrent.value = true
  sessionResults.value.push({ item, passed })
  await persistReview(item, passed)
  rememberRound()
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

const practiceReport = ref(null)
function returnContext() {
  return { from: 'mistakes', source: props.source, view: hubSubView.value, reviewTask: assignmentFilter.value }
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
  if (item.practice?.origin === 'MATERIAL') return practiceReport.value.open(id)
  const path = item.practice ? '/learn/report/' : '/learning/submissions/'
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
  <PracticeMistakes ref="practiceReport" />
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
      <article v-else-if="currentItem" class="mr-question-card">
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
              class="mr-option-btn"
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
              :class="toneClass(m.tag)"
            >
              <div class="mr-rm-head">
                <span class="mr-rm-id">{{ m.propId }}</span>
                <span class="mr-rm-tag">{{ m.tagLabel }}</span>
              </div>
              <p class="mr-rm-text">{{ m.text }}</p>
            </div>
          </div>

          <div class="mr-rel-types">
            <button
              v-for="rt in ALL_RELATION_OPTIONS"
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

            <MiniRelationGraph v-if="currentItem.miniGraph" :mini-graph="currentItem.miniGraph" />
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
            <p v-else class="mr-reveal-hint">请先在脑海中回想该段裁判说理应如何划分完整独立命题，再展开字级标准对照。</p>
            <button type="button" class="mf-cta-btn" @click="segmentRevealed = true">
              展开参考标准与字级差异
            </button>
          </div>

          <div v-else class="mr-segment-revealed">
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

            <MiniRelationGraph v-else-if="currentItem.miniGraph" :mini-graph="currentItem.miniGraph" />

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
    </section>

    <!-- ==================== 视图 A：错题复习主页 ==================== -->
    <template v-else>
      <section v-if="deck.items.length || assignmentFilter !== 'ALL'" class="mf-quick-bar mr-hub-bar">
        <div v-if="deck.items.length" class="mr-summary-pills">
          <span class="mr-kpi-pill is-primary">待巩固 <b>{{ deck.summary.needReviewCount }}</b> 题</span>
          <span class="mr-kpi-pill is-pass">复习已通过 <b>{{ deck.summary.totalReviewPassed }}</b> 题</span>
        </div>

        <div class="mf-quick-controls">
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
              <span class="mf-lock-count">{{ pendingGroups.length }}</span>
            </button>
          </div>

          <el-select
            v-if="assignmentOptions.length > 1 || assignmentFilter !== 'ALL'"
            v-model="assignmentFilter"
            style="width: 220px"
            aria-label="按任务或练习筛选"
          >
            <el-option label="全部任务与练习" value="ALL" />
            <el-option v-for="a in assignmentOptions" :key="a.id" :label="a.title" :value="a.id" />
          </el-select>

          <button
            v-if="deck.items.length > 0"
            type="button"
            class="mf-cta-btn mr-start-all-btn"
            @click="startAllSession"
          >
            <Sparkles :size="14" /> 开始综合复习（{{ deck.summary.needReviewCount || deck.items.length }}）
          </button>
        </div>
      </section>

      <section v-if="resumable" class="review-plan" aria-label="继续上次复习">
        <div>
          <h3>上次练到第 {{ resumable.completed.length }} 题，共 {{ resumable.queue.length }} 题</h3>
          <p>下一题 · {{ resumable.queue[resumable.completed.length].caseTitle }}</p>
        </div>
        <div class="resume-actions">
          <button type="button" class="mf-ghost-btn" @click="dismissRound">结束本轮</button>
          <button type="button" class="mf-cta-btn" @click="resumeRound">继续复习 <ArrowRight :size="15" /></button>
        </div>
      </section>
      <section v-else-if="recommended && hubSubView === 'topics'" class="review-plan" aria-label="推荐练习">
        <div>
          <h3>建议先练 · {{ recommended.topic.title }}</h3>
          <p>当前范围内，这个主题待巩固的题最多，共 {{ recommended.topic.unpassedCount }} 题。优先安排未练过的题。</p>
        </div>
        <button type="button" class="mf-cta-btn" @click="startRecommended">
          先练 {{ recommended.items.length }} 题 <ArrowRight :size="15" />
        </button>
      </section>
      <div v-else-if="deck.items.length && !deck.summary.needReviewCount" class="review-plan">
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
            <p>{{ correctedGroups.length ? `以下 ${correctedGroups.length} 个案例的最新作答均无错题。` : '提交后有错题时，会自动收录到这里。' }}</p>
          </div>
        </div>
        <RouterLink class="mf-cta-btn" :to="source === 'teaching' ? '/learning/tasks' : '/learning/cases'">
          {{ source === 'teaching' ? '查看教学任务' : '前往案例学习' }}
        </RouterLink>
      </div>

      <section v-else-if="hubSubView === 'topics'" class="mr-topic-grid">
        <article
          v-for="t in availableTopics"
          :key="t.key"
          class="mr-topic-card"
          :class="{ 'is-cleared': t.unpassedCount === 0 }"
        >
          <div class="mr-tc-top">
            <div class="mr-tc-icon" :class="`icon-${t.key}`">
              <component :is="topicIconMap[t.key] || Layers" :size="20" />
            </div>
            <div class="mr-tc-title">
              <h3>{{ t.title }}</h3>
              <p>{{ t.subtitle }}</p>
            </div>
          </div>

          <div class="mr-tc-metrics">
            <template v-if="t.totalCount > 0">
              <span>涉及 <b>{{ t.caseCount }}</b> 个案例</span>
              <span>·</span>
              <span v-if="t.unpassedCount > 0" class="mr-pending-text">待复习 <b>{{ t.unpassedCount }}</b> 题</span>
              <span v-else class="mr-cleared-text">全部 <b>{{ t.totalCount }}</b> 题已复习通过</span>
              <span v-if="t.passedCount > 0 && t.unpassedCount > 0" class="mr-passed-note">（已通过 {{ t.passedCount }}）</span>
            </template>
            <span v-else class="mr-empty-note">当前无此类错题</span>
          </div>

          <div v-if="t.totalCount > 0" class="mr-tc-bar" aria-hidden="true">
            <div class="mr-tc-bar-fill" :style="{ width: `${Math.round((t.passedCount / t.totalCount) * 100)}%` }" />
          </div>

          <div class="mr-tc-footer">
            <span class="mr-practice-chip">{{ t.practiceLabel }}</span>
            <div class="mr-tc-actions">
              <button
                v-if="t.passedCount > 0 && t.unpassedCount > 0"
                type="button"
                class="mf-ghost-btn mr-mini-btn"
                @click="startTopicSession(t, false)"
              >
                全部 {{ t.totalCount }} 题
              </button>
              <button
                type="button"
                class="mf-cta-btn mr-mini-btn"
                @click="startTopicSession(t, t.unpassedCount > 0)"
              >
                {{ t.unpassedCount > 0 ? '开始复习 →' : '再练一次 →' }}
              </button>
            </div>
          </div>
        </article>
      </section>

      <!-- 子视图 2：按案例查看（数量与批改报告完全一致） -->
      <section v-else class="mr-case-list">
        <article v-for="cg in pendingGroups" :key="cg.scopeKey" class="mr-case-card">
          <div class="mr-case-info">
            <div class="mr-case-meta">
              <span class="mr-case-task">{{ cg.assignmentTitle }}</span>
              <span v-if="cg.latestVersion" class="mr-ver-pill">V{{ cg.latestVersion }}</span>
              <span v-if="cg.latestScore != null" class="mr-score-chip">{{ cg.latestScore }} 分</span>
              <span v-if="cg.reviewPassedCount === cg.pendingCount" class="mr-pass-badge">本案复习已通过</span>
            </div>
            <h4>{{ cg.caseTitle }}</h4>
            <p class="mr-case-sub">
              最新作答有 <b>{{ cg.pendingCount }}</b> 项错题 · 复习已通过 <b>{{ cg.reviewPassedCount }}</b> / {{ cg.pendingCount }}
            </p>
          </div>

          <div class="mr-case-actions">
            <button
              type="button"
              class="mf-cta-btn mr-mini-btn"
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
              {{ cg.practice ? '重新练习' : '原案例订正' }}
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
.mr-report-link { grid-column: 3; min-height: 44px; padding: 0 10px; border-radius: 10px; color: #1558bd; font-size: 14px; }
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

.mr-hub-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.mr-summary-pills {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.mr-kpi-pill {
  padding: 6px 13px;
  border-radius: 999px;
  font-size: 13px;
  background: #f1f3f4;
  color: #3c4043;
}

.mr-kpi-pill.is-primary { background: #e8f0fe; color: #174ea6; }
.mr-kpi-pill.is-pass { background: #e6f4ea; color: #137333; }
.mr-kpi-pill.is-fixed { background: #f3e8fd; color: #7627bb; }

.mr-start-all-btn {
  height: 36px;
  padding: 0 16px;
  font-size: 13px;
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
  border-color: #aecbfa;
  box-shadow: 0 4px 14px rgba(26, 115, 232, 0.08);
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

.mr-tc-metrics {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 13.5px;
  color: #3c4043;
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
  justify-content: space-between;
  gap: 10px;
  margin-top: auto;
  padding-top: 6px;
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
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mr-case-card {
  background: #ffffff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  padding: 18px 22px;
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
.mr-session-shell {
  max-width: 880px;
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
  border-radius: 14px;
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

.mr-option-btn.selected .mr-opt-letter { background: #1a73e8; color: #fff; }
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

.mr-rel-member-card.tone-sf { border-left-color: #1e8e3e; background: #f5fbf6; }
.mr-rel-member-card.tone-sm { border-left-color: #b06000; background: #fffaf0; }
.mr-rel-member-card.tone-gf { border-left-color: #8430ce; background: #faf6fe; }

.mr-rm-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 5px;
}

.mr-rm-id {
  padding: 1px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  font-size: 12px;
  font-weight: 700;
}

.mr-rm-tag {
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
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
  border-radius: 12px;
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
  border-radius: 999px;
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
