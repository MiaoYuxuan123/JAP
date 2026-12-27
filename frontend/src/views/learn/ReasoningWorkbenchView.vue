<template>
  <div class="wb-root" v-loading="loading">
    <!-- 顶部：与协同标注 AnnotateView / SegmentView 统一 M3 顶栏规范 -->
    <header class="wb-header">
      <div class="wb-header-row">
        <div class="wb-header-left">
          <button type="button" class="wb-back-btn" @click="goBack">
            <ArrowLeft :size="15" /> {{ route.params.assignmentId ? '返回任务' : '返回案例库' }}
          </button>
          <span class="mf-wb-badge">
            {{ caseData.difficulty || (modes.find(m => m.key === currentMode)?.label) || '法学实训' }}
          </span>
          <div class="wb-title-block">
            <h1 :title="caseData.title">{{ caseData.title }}</h1>
            <span v-if="route.params.assignmentId && caseData.deadline" class="wb-deadline-chip">
              截止 {{ formatTime(caseData.deadline) }}
            </span>
          </div>
        </div>

        <!-- 练习题型单选下拉（明确每次专注一个 Level 独立计分） -->
        <div v-if="!route.params.assignmentId" class="wb-mode-picker">
          <span class="wb-mode-label">练习题型</span>
          <el-select
            :model-value="currentMode"
            class="wb-mode-select"
            popper-class="wb-mode-select-popper"
            aria-label="选择练习题型"
            @change="switchMode"
          >
            <el-option
              v-for="m in modes"
              :key="m.key"
              :value="m.key"
              :label="m.label"
            >
              <div class="wb-mode-option">
                <strong>{{ m.label }}</strong>
                <small>{{ m.desc }}</small>
              </div>
            </el-option>
          </el-select>
        </div>

        <div class="wb-actions">
          <button
            v-if="!sharedEditor && route.params.assignmentId && !isReadonly && saveStatusText"
            type="button"
            class="wb-save-pill"
            :class="draftSaveState"
            :title="draftSaveState === 'error' ? '点击重试保存草稿' : saveStatusText"
            @click="draftSaveState === 'error' && flushPendingDraft()"
          >
            {{ saveStatusText }}
          </button>
          <WorkbenchGuide :mode="currentMode" :assignment="!!route.params.assignmentId" :relation-quiz="isAssignmentRelationQuiz" />
          <TaskGuideDialog kind="teaching" :id="route.params.assignmentId"
            :config="route.params.assignmentId ? undefined : caseData.guideConfig"
            :overview="!route.params.assignmentId && !caseData.guideConfig" />
          <button
            v-if="isReadonly && caseData.latestSubmissionId"
            type="button"
            class="wb-submit-btn"
            @click="router.push(`/learning/submissions/${caseData.latestSubmissionId}`)"
          >
            查看批改结果 →
          </button>
          <button v-else type="button" class="wb-submit-btn" :disabled="submitting || isReadonly" @click="openSubmitModal">
            提交作答
          </button>
        </div>
      </div>
      <div v-if="isReadonly" class="wb-readonly-bar" role="status">
        <span>当前为只读状态：{{ caseData.readonlyReason || '不可修改当前作答' }}</span>
        <button
          v-if="caseData.latestSubmissionId"
          type="button"
          class="wb-readonly-link"
          @click="router.push(`/learning/submissions/${caseData.latestSubmissionId}`)"
        >
          查看最近一次批改报告 →
        </button>
      </div>
    </header>

    <!-- 主体三栏：左侧要素/关系列表 · 中间原文与当前模式操作区 · 右侧论证逻辑图谱（对齐标注工作台） -->
    <AnnotationWorkbench v-if="sharedEditor && !loading" v-model="answer" :body="caseData.cleanText || ''"
      :locked="freeRelation" :relations-only="freeRelation" :guide="caseData.guideConfig" :readonly="isReadonly" :segmentation="isSegmentationOnly" :can-save="!!route.params.assignmentId"
      :saving="draftSaveState === 'saving'" :save-status="saveStatusText" @save="flushPendingDraft" />
    <WorkbenchLayout v-else-if="!loading" :readonly="isReadonly" :legend="quizLegend"
      :exercise-title="currentMode === 'ELEMENT_QUIZ' ? '要素定性练习' : '关系题卡'"
      :can-undo="!!undoStack.length" :can-redo="!!redoStack.length" @undo="undo" @redo="redo">
      <template #elements="panel">
        <ElementList v-bind="panel" readonly :propositions="propositions" :relations="relations"
          :body="caseData.cleanText || ''" :legend="quizLabels" :types="caseData.guideConfig?.relationTypes"
          :selected-id="quizSelection" :member-ids="quizMembers" @select="selectQuizItem" />
      </template>
      <template #document="{ visible, canUndo, canRedo }">
        <div v-show="visible.source" class="paper-header">
          <strong>原文</strong><span>{{ caseData.caseNo }}</span><span class="paper-header-spacer" />
          <div v-if="!isReadonly" class="paper-history-actions">
            <button type="button" :disabled="!canUndo" @click="undo">撤销</button>
            <button type="button" :disabled="!canRedo" @click="redo">重做</button>
          </div>
          <PanelActions panel="source" />
        </div>
        <SourceText v-show="visible.source" readonly :body="caseData.cleanText || ''" :propositions="propositions"
          :selected-id="quizSelection" :member-ids="quizMembers" :legend="quizLabels" @select="selectQuizItem" />
        <!-- Lv.1 要素定性快筛 -->
        <div v-if="currentMode === 'ELEMENT_QUIZ'" v-show="visible.builder" class="wb-panel quiz-panel" :class="{expanded:!visible.source}">
          <div class="quiz-head">
            <div class="quiz-head-title">
              <strong>要素定性练习</strong>
              <span class="tonal-tag tone-neutral">{{ labeledCount }} / {{ propositions.length }}</span>
            </div>
            <PanelActions panel="builder" />
          </div>
          <div class="quiz-progress-track">
            <i :style="{ width: `${propositions.length ? (labeledCount / propositions.length) * 100 : 0}%` }" />
          </div>

          <div v-if="activeProp" class="quiz-body">
            <div class="active-prop-focus">
              <div class="ap-head">
                <span class="ap-id">{{ activeProp.propId }}</span>
                <span class="tonal-tag" :class="tagTone(activeProp.tag)" :style="tagStyle(activeProp.tag)">
                  {{ activeProp.tag ? formatTagFull(activeProp.tag) : '请选择性质标签' }}
                </span>
              </div>
              <p class="ap-text">“{{ activeProp.text }}”</p>

              <div class="tag-groups">
                <div v-for="grp in tagGroups" :key="grp.groupTitle" class="tag-group-block">
                  <span class="grp-title">{{ grp.groupTitle }}</span>
                  <div class="grp-options">
                    <button
                      v-for="opt in grp.options"
                      :key="opt.code"
                      type="button"
                      class="tag-choice-btn"
                      :style="tagStyle(opt.code)" :class="[tagTone(opt.code), { selected: activeProp.tag === opt.code }]"
                      :disabled="isReadonly"
                      @click="assignTagToActive(opt.code, true)"
                    >
                      <strong>{{ opt.code }}</strong>
                      <span>{{ opt.name }}</span>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </div>
          <div class="quiz-footer">
            <div class="quiz-nav-btns">
              <button type="button" class="wb-ghost-btn" @click="stepActiveProp(-1)">← 上一句</button>
              <button type="button" class="wb-ghost-btn" @click="stepActiveProp(1)">下一句 →</button>
            </div>
          </div>
        </div>

        <div v-else v-show="visible.builder" class="wb-panel tool-card" :class="{expanded:!visible.source}">
          <div class="tool-head">
            <strong>关系题卡</strong>
            <span class="tonal-tag tone-neutral">{{ answeredRelationCount }}/{{ relations.length }}</span>
            <PanelActions panel="builder" />
          </div>
            <div class="builder-body">
              <div class="rel-quiz-list">
                <div
                  v-for="r in relations"
                  :key="r.relId"
                  class="rel-quiz-card"
                  :class="{ active: activeRelationId === r.relId, answered: Boolean(r.type) }"
                  @click="activeRelationId = r.relId"
                >
                  <div class="rel-quiz-head">
                    <span class="r-seq">{{ r.relId }}</span>
                    <div class="rel-quiz-members">
                      <span v-for="(m, idx) in r.members || []" :key="`${r.relId}-${m}-${idx}`" class="rel-quiz-member-chip" :style="tagStyle(propositions.find(p => p.propId === m)?.tag)">
                        <em v-if="idx > 0" class="rel-quiz-arrow">→</em>
                        <b>{{ m }}</b>
                        <small>{{ memberSummary(m) }}</small>
                      </span>
                    </div>
                    <span class="tonal-tag rel-quiz-status" :class="relationTone(r.type)">
                      {{ r.type ? relationTypeShort(r.type) : '待判别' }}
                    </span>
                  </div>
                  <div class="rel-quiz-choices">
                    <button
                      v-for="rt in relationTypes"
                      :key="rt.code"
                      type="button"
                      class="rel-quiz-choice-btn"
                      :class="[relationTone(rt.code), { selected: r.type === rt.code }]"
                      :disabled="isReadonly"
                      @click.stop="setQuizRelationType(r, rt.code)"
                    >
                      <b>{{ rt.label }} ({{ rt.code }})</b>
                    </button>
                  </div>
                </div>
                <div v-if="!relations.length" class="builder-preview-line" style="text-align: center">暂无待判别的关系题</div>
              </div>
            </div>
        </div>
      </template>
      <template #graph>
        <GraphPanel readonly :propositions="propositions" :relations="graphRelations" :legend="quizLabels"
          :selected-id="quizSelection" @select="selectQuizItem" />
      </template>
    </WorkbenchLayout>

    <!-- 提交确认 -->
    <el-dialog v-model="submitModalVisible" title="提交作答" width="500px">
      <p style="margin-top: 0; color: #475569; font-size: 13.5px; line-height: 1.6">
        <template v-if="isSegmentationOnly">
          已切分 <b>{{ propositions.length }}</b> 个命题。
        </template>
        <template v-else-if="isAssignmentRelationQuiz">
          已完成 <b>{{ answeredRelationCount }} / {{ relations.length }}</b> 道关系题。
        </template>
        <template v-else-if="freeRelation">
          已添加 <b>{{ answeredRelationCount }}</b> 条关系。
        </template>
        <template v-else-if="currentMode === 'ELEMENT_QUIZ'">
          已标注 <b>{{ labeledCount }} / {{ propositions.length }}</b> 个命题。
        </template>
        <template v-else>
          已标注 <b>{{ labeledCount }}</b> 个命题，添加 <b>{{ graphRelations.length }}</b> 条关系。
        </template>
        提交后将自动批改并生成报告。
      </p>
      <el-form label-position="top">
        <el-form-item label="存疑的问题（选填）">
          <el-input
            v-model="reflectionNote"
            type="textarea"
            :rows="3"
            :placeholder="route.params.assignmentId ? '提交后教师可见' : '请输入问题'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitModalVisible = false">继续作答</el-button>
        <el-button type="primary" :loading="submitting" @click="submitAttemptNow">确认提交</el-button>
      </template>
    </el-dialog>

    <!-- 案例库自选练习即时批改结果弹窗 -->
    <el-dialog v-model="practiceResultVisible" title="批改结果" width="600px">
      <template v-if="practiceResult">
        <div class="practice-res-hero">
          <div class="practice-res-score" :class="{ high: practiceResult.totalScore >= 85 }">
            <strong>{{ practiceResult.totalScore }}</strong>
            <span>/ 100 分</span>
          </div>
          <div class="practice-res-meta">
            <div class="practice-res-dims">
              <span v-if="currentMode === 'SEGMENTATION' || currentMode === 'FULL_GRAPH'">切分 {{ practiceResult.segmentScore }}</span>
              <span v-if="currentMode === 'ELEMENT_QUIZ' || currentMode === 'FULL_GRAPH'">标签 {{ practiceResult.labelScore }}</span>
              <span v-if="currentMode === 'RELATION_PUZZLE' || (currentMode === 'FULL_GRAPH' && !(practiceResult.rule || '').includes('无标准关系'))">关系 {{ practiceResult.relationScore }}</span>
            </div>
            <p>{{ practiceResult.rule }}</p>
          </div>
        </div>
        <div v-if="!(practiceResult.issues || []).length" class="practice-res-perfect">
          全部正确
        </div>
        <div v-else class="practice-res-issues">
          <div v-for="(it, idx) in practiceResult.issues" :key="it.key || idx" class="practice-issue-row">
            <div class="practice-issue-top">
              <span class="tonal-tag tone-amber">{{ it.type }}</span>
              <span>作答：<b>{{ it.studentAnswer }}</b> → 标准：<b>{{ it.expectedAnswer }}</b></span>
            </div>
            <p class="practice-issue-prompt">“{{ it.prompt }}”</p>
            <p class="practice-issue-reason">{{ it.reason }}</p>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button v-if="practiceResult?.issues?.length && practiceResult.totalScore < 100" @click="practiceResultVisible = false">订正错题</el-button>
        <el-button v-else @click="router.push('/learning/cases')">练习其他案例</el-button>
        <el-button :type="nextPracticeMode ? '' : 'primary'" @click="openStandardDemo">查看示范标注</el-button>
        <el-button v-if="nextPracticeMode" type="primary" @click="startNextPracticeMode">
          下一题型 · {{ nextPracticeMode.label }}
        </el-button>
      </template>
    </el-dialog>

  </div>
</template>

<script setup>
import { useNoticesStore } from '../../stores/notices'
const notices = useNoticesStore()
import WorkbenchGuide from './WorkbenchGuide.vue'
import TaskGuideDialog from '../../components/task/TaskGuideDialog.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft } from 'lucide-vue-next'
import client from '../../api/client'
import AnnotationWorkbench from '../../components/annotation/AnnotationWorkbench.vue'
import WorkbenchLayout from '../../components/WorkbenchLayout.vue'
import PanelActions from '../../components/annotation/PanelActions.vue'
import ElementList from '../../components/annotation/ElementList.vue'
import SourceText from '../../components/annotation/SourceText.vue'
import GraphPanel from '../../components/annotation/GraphPanel.vue'
import { formatTime, generateRequestKey, isTeacher, relationTone, tagTone } from '../../teaching/shared'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const submitting = ref(false)
const submitModalVisible = ref(false)
const cleanPracticeSnapshot = ref('')
const reflectionNote = ref('')
const practiceResultVisible = ref(false)
const practiceResult = ref(null)

const caseData = ref({})
const propositions = ref([])
const relations = ref([])
const activePropId = ref('')
const activeRelationId = ref('')

const undoStack = ref([])
const redoStack = ref([])

import { selectedPropositionIds } from '../../utils/reviewHelpers'
import { annotationLabels, annotationStyle } from '../../utils/annotationColors'
import { labelFor, modeName } from '../../teaching/taskPresentation'

const modes = [
  { key: 'ELEMENT_QUIZ', label: modeName('ELEMENT_QUIZ'), desc: '给定命题片段，仅练习标注标签（独立计分）' },
  { key: 'RELATION_PUZZLE', label: modeName('RELATION_PUZZLE'), desc: '给定要素与标签，仅练习搭建关系（独立计分）' },
  { key: 'FULL_GRAPH', label: modeName('FULL_GRAPH'), desc: '空白原文，完整练习切分、标签与关系（综合计分）' }
]

const tagDefinitions = [
  {
    groupTitle: '一、大前提 · 一般规范基石（GM）',
    options: [
      { code: 'GM', hint: '未细分具体法源层级的一般规范判断大前提' },
      { code: 'GM-L', hint: '成文法条直接引用或复述' },
      { code: 'GM-I', hint: '司法解释或法官对条文的推演阐释' },
      { code: 'GM-C', hint: '双方合同条款约定或解释' },
      { code: 'GM-U', hint: '交易习惯、行业惯例或民间习俗规范' },
      { code: 'GM-M', hint: '诚实信用、公平原则等价值判断' },
      { code: 'GM-O', hint: '公司章程、政府批复、政策规章' }
    ]
  },
  {
    groupTitle: '二、小前提 · 案件事实与经验（SF / GF）',
    options: [
      { code: 'SF' },
      { code: 'GF' }
    ]
  },
  {
    groupTitle: '三、裁判结论 · 本案规范评价（SM）',
    options: [
      { code: 'SM' }
    ]
  }
]

const colorLabels = computed(() => annotationLabels(caseData.value.guideConfig))
const tagStyle = code => annotationStyle(code, colorLabels.value)
const tagGroups = computed(() => {
  if (!colorLabels.value.length) return tagDefinitions.map(group => ({
    ...group, options: group.options.map(item => ({ ...item, name: labelFor(item.code) }))
  }))
  const labels = colorLabels.value
  return labels.filter(t => !t.parentTag).map(primary => ({
    groupTitle: primary.name,
    options: [primary, ...labels.filter(t => t.parentTag === primary.code)]
  }))
})
const flatTagOptions = computed(() => tagGroups.value.flatMap(group => group.options))
const quizLabels = computed(() => colorLabels.value.length ? colorLabels.value : flatTagOptions.value)
const quizLegend = computed(() => quizLabels.value.filter(t => !t.parentTag && (colorLabels.value.length || !t.code.includes('-'))))
const relationTypes = computed(() => {
  const types = caseData.value.guideConfig?.relationTypes
  const codes = types?.length ? types.map(t => t.shortName || t.code) : ['S', 'J', 'M', 'A', 'I']
  return codes.map(code => ({ code, label: labelFor(code, caseData.value.guideConfig) }))
})
const assignmentMode = ref('')
const currentMode = computed(() => {
  if (route.params.assignmentId) return String(assignmentMode.value || route.query.mode || 'FULL_GRAPH').toUpperCase()
  const raw = String(route.query.mode || 'ELEMENT_QUIZ').toUpperCase()
  return raw === 'XRAY' ? 'ELEMENT_QUIZ' : raw
})
const nextPracticeMode = computed(() => {
  if (route.params.assignmentId) return null
  const idx = modes.findIndex((m) => m.key === currentMode.value)
  return idx >= 0 && idx < modes.length - 1 ? modes[idx + 1] : null
})
const isReadonly = computed(() => Boolean(route.params.assignmentId && caseData.value.readonly))
const isAssignmentRelationQuiz = computed(() => Boolean(route.params.assignmentId) && String(caseData.value.assignmentMode || '').toUpperCase() === 'RELATION')
const isSegmentationOnly = computed(() => currentMode.value === 'SEGMENTATION')
const freeRelation = computed(() => currentMode.value === 'RELATION_PUZZLE' && !isAssignmentRelationQuiz.value)
const sharedEditor = computed(()=>isSegmentationOnly.value || currentMode.value === 'FULL_GRAPH' || freeRelation.value)
const layout = ref(null)
const answer = computed({
  get:()=>({propositions:propositions.value,relations:relations.value,graphLayout:layout.value}),
  set:value=>{
    propositions.value = value.propositions
    relations.value = value.relations
    layout.value = value.graphLayout
  }
})
const graphRelations = computed(() => relations.value.filter((r) => Boolean(r.type)))
const answeredRelationCount = computed(() => relations.value.filter((r) => Boolean(r.type)).length)

const draftSaveState = ref('idle')
const draftSavedAt = ref('')
const saveStatusText = computed(() => {
  if (draftSaveState.value === 'saving') return '正在自动保存…'
  if (draftSaveState.value === 'error') return '保存失败 · 点击重试'
  if (draftSaveState.value === 'restored') return '已恢复草稿'
  if (draftSaveState.value === 'saved' && draftSavedAt.value) return `已自动保存 ${draftSavedAt.value}`
  return ''
})

const activeProp = computed(() => propositions.value.find((p) => p.propId === activePropId.value) || propositions.value[0] || null)

const labeledCount = computed(() => propositions.value.filter((p) => Boolean(p.tag)).length)

function snapshotState() {
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  if (undoStack.value.length > 30) undoStack.value.shift()
  redoStack.value = []
}

function undo() {
  if (!undoStack.value.length) return
  redoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const prev = JSON.parse(undoStack.value.pop())
  propositions.value = prev.propositions
  relations.value = prev.relations
}

function redo() {
  if (!redoStack.value.length) return
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const next = JSON.parse(redoStack.value.pop())
  propositions.value = next.propositions
  relations.value = next.relations
}

function formatTagFull(code) {
  const found = flatTagOptions.value.find((o) => o.code === code)
  return found ? `${found.code} · ${found.name}` : code
}

const quizSelection = computed(() => activeRelationId.value || activePropId.value)
const quizMembers = computed(() => selectedPropositionIds(quizSelection.value, relations.value))
function selectQuizItem(id) {
  if (propositions.value.some(p => p.propId === id)) {
    activeRelationId.value = ''
    activePropId.value = id
  } else activeRelationId.value = id
}

function stepActiveProp(delta) {
  if (!propositions.value.length) return
  const idx = propositions.value.findIndex((p) => p.propId === activePropId.value)
  const next = (idx + delta + propositions.value.length) % propositions.value.length
  activeRelationId.value = ''
  activePropId.value = propositions.value[next].propId
}

function assignTagToActive(code, autoAdvance = false) {
  if (!activeProp.value || isReadonly.value) return
  snapshotState()
  activeProp.value.tag = code
  if (autoAdvance) {
    const nextUnlabeled = propositions.value.find((p) => !p.tag)
    if (nextUnlabeled) activePropId.value = nextUnlabeled.propId
  }
}

function relationTypeShort(code) {
  const found = relationTypes.value.find((rt) => rt.code === code)
  return found ? found.label : code
}

function memberSummary(memberId) {
  const prop = propositions.value.find((p) => p.propId === memberId)
  if (prop) {
    const txt = prop.text || ''
    return txt.length > 18 ? `${txt.slice(0, 18)}…` : txt
  }
  const rel = relations.value.find((r) => r.relId === memberId)
  if (rel) return rel.type ? `${rel.type}(${(rel.members || []).join(', ')})` : `子关系 (${(rel.members || []).join(', ')})`
  return ''
}

function setQuizRelationType(rel, code) {
  if (isReadonly.value) return
  snapshotState()
  rel.type = code
  rel.relationType = code
  rel.expression = `${code}(${(rel.members || []).join(', ')})`
  rel.formula = rel.expression
  activeRelationId.value = rel.relId
}

function normalizeRelationRow(r, idx) {
  const members = r.members?.length ? [...r.members] : [r.source,r.target].filter(Boolean)
  const type = String(r.type || r.relationType || '').trim()
  const expr = type ? `${type}(${members.join(', ')})` : ''
  return {
    ...r,
    relId: r.relId || `R${idx + 1}`,
    sequenceNo: r.sequenceNo || idx + 1,
    type,
    relationType: type,
    members,
    source: members[0],
    target: members[1],
    expression: expr,
    formula: expr
  }
}

function serializePracticeState() {
  return JSON.stringify({ propositions: propositions.value, relations: relations.value })
}

function markPracticeClean() {
  cleanPracticeSnapshot.value = serializePracticeState()
}

function hasUnsavedPractice() {
  if (route.params.assignmentId || !cleanPracticeSnapshot.value) return false
  return serializePracticeState() !== cleanPracticeSnapshot.value
}

async function switchMode(nextMode) {
  if (route.params.assignmentId || nextMode === currentMode.value) return
  if (route.params.materialId) {
    router.replace({ path: `/learn/material/${route.params.materialId}`, query: { ...route.query, mode: nextMode } })
    return
  }
  router.replace({ path: `/learn/workbench/${route.params.caseCode}`, query: { ...route.query, mode: nextMode } })
}

function goBack() {
  if (route.params.assignmentId) { router.push('/learning/tasks'); return }
  router.push(isTeacher() ? '/teaching/materials' : '/learning/cases')
}

function openStandardDemo() {
  practiceResultVisible.value = false
  const matId = route.params.materialId || caseData.value.id
  if (matId) {
    router.push(`${isTeacher() ? '/teaching/materials' : '/learning/cases'}/${matId}`)
    return
  }
  router.push(isTeacher() ? '/teaching/materials' : '/learning/cases')
}

function startNextPracticeMode() {
  if (!nextPracticeMode.value) return
  practiceResultVisible.value = false
  switchMode(nextPracticeMode.value.key)
}


const hydrating = ref(false)
const activeDraftScope = ref(null)
let draftTimer = null
let pendingDraft = null
let inFlightSave = null
let loadSeq = 0

async function flushPendingDraft() {
  clearTimeout(draftTimer)
  draftTimer = null
  let ok = true
  while (inFlightSave || pendingDraft) {
    if (inFlightSave) {
      const prevOk = await inFlightSave
      if (!prevOk) ok = false
      continue
    }
    const task = pendingDraft
    pendingDraft = null
    if (!task) break
    const isSameScope = () =>
      activeDraftScope.value?.assignmentId === task.assignmentId &&
      activeDraftScope.value?.caseId === task.caseId
    if (isSameScope()) draftSaveState.value = 'saving'
    inFlightSave = (async () => {
      try {
        await client.put(`/teaching/assignments/${task.assignmentId}/cases/${task.caseId}/draft`, task.payload)
        if (isSameScope() && !pendingDraft) {
          draftSaveState.value = 'saved'
          draftSavedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
        }
        return true
      } catch {
        if (!pendingDraft) pendingDraft = task
        if (isSameScope()) draftSaveState.value = 'error'
        return false
      } finally {
        inFlightSave = null
      }
    })()
    const savedOk = await inFlightSave
    if (!savedOk) {
      ok = false
      break
    }
  }
  return ok
}

async function loadCase() {
  if (pendingDraft || inFlightSave) {
    await flushPendingDraft()
  }
  const seq = ++loadSeq
  submitModalVisible.value = false
  reflectionNote.value = ''
  loading.value = true
  layout.value = null
  hydrating.value = true
  activeDraftScope.value = null
  activeRelationId.value = ''
  undoStack.value = []
  redoStack.value = []
  try {
    if (route.params.assignmentId) {
      const targetAssignmentId = String(route.params.assignmentId)
      const targetCaseId = String(route.params.caseId)
      draftSaveState.value = 'idle'
      draftSavedAt.value = ''
      const data = await client.get(`/teaching/assignments/${targetAssignmentId}/cases/${targetCaseId}`)
      if (seq !== loadSeq) return
      assignmentMode.value = data.lockedMode || 'FULL_GRAPH'
      caseData.value = data
      notices.viewTask('teaching', targetAssignmentId)
      const saved = data.draft || data.lastAnswer || null
      layout.value = saved?.graphLayout || null
      const baseProps = (data.propositions || []).map((p) => ({ ...p }))
      const baseRels = (data.relations || []).map((r, i) => normalizeRelationRow(r, i))
      if (saved) {
        if (data.assignmentMode === 'LABEL' || data.assignmentMode === 'RELATION') {
          const savedPropMap = new Map((saved.propositions || []).map((p) => [p.propId, p]))
          propositions.value = baseProps.map((p) => ({ ...p, tag: data.assignmentMode === 'RELATION' ? p.tag : (savedPropMap.get(p.propId)?.tag || p.tag || '') }))
        } else {
          propositions.value = (saved.propositions || []).map((p) => ({ ...p }))
        }
        if (data.assignmentMode === 'RELATION') {
          const savedRelMap = new Map((saved.relations || []).map((r) => [r.relId, r]))
          relations.value = baseRels.map((r, i) => {
            const hit = savedRelMap.get(r.relId)
            return normalizeRelationRow({ ...r, type: hit?.type || '', relationType: hit?.type || '' }, i)
          })
        } else {
          relations.value = (saved.relations || []).map((r, i) => normalizeRelationRow(r, i))
        }
        if (data.draft?.propositions?.length || data.draft?.relations?.length) {
          draftSaveState.value = 'restored'
        }
      } else {
        propositions.value = baseProps
        relations.value = baseRels
      }
      activeDraftScope.value = { assignmentId: targetAssignmentId, caseId: targetCaseId }
      activePropId.value = propositions.value[0]?.propId || ''
      return
    }
    if (route.params.materialId) {
      const matId = String(route.params.materialId)
      const mat = await client.get(`/teaching/materials/${matId}`)
      if (seq !== loadSeq) return
      const stdProps = (mat.standard?.propositions || []).map((p) => ({ ...p }))
      const stdRels = (mat.standard?.relations || []).map((r, i) => normalizeRelationRow(r, i))
      caseData.value = {
        id: mat.id,
        title: mat.title,
        caseCode: mat.seedCode || `CASE-${mat.id}`,
        caseNo: mat.caseNo || '',
        difficulty: (mat.tags || [])[0] || '示范案例',
        cleanText: mat.body || '',
        disputeFocus: (mat.tags || []).join(' · ')
      }
      if (currentMode.value === 'ELEMENT_QUIZ') {
        propositions.value = stdProps.map((p) => ({ ...p, tag: '' }))
        relations.value = []
      } else if (currentMode.value === 'RELATION_PUZZLE') {
        propositions.value = stdProps
        relations.value = []
      } else {
        propositions.value = []
        relations.value = []
      }
      activePropId.value = propositions.value[0]?.propId || ''
      markPracticeClean()
      return
    }
    const code = route.params.caseCode
    const res = await client.get(`/training/cases/${code}`, { params: { mode: currentMode.value } })
    if (seq !== loadSeq) return
    const data = res?.caseCode ? res : (res?.data?.data || res?.data || {})
    caseData.value = data

    // 检查是否是从诊断报告页点击「带草稿二次订正」跳转过来的
    const reviseCache = sessionStorage.getItem(`mingfa-revise-${code}`)
    if (reviseCache) {
      const parsed = JSON.parse(reviseCache)
      sessionStorage.removeItem(`mingfa-revise-${code}`)
      propositions.value = parsed.propositions || []
      relations.value = parsed.relations || []
      ElMessage.success('已载入上次作答，可继续订正')
    } else {
      propositions.value = (data.propositions || []).map((p) => ({ ...p }))
      relations.value = (data.relations || []).map((r) => ({ ...r }))
    }

    activePropId.value = propositions.value[0]?.propId || ''
    markPracticeClean()
  } finally {
    if (seq === loadSeq) {
      loading.value = false
      await nextTick()
      if (seq === loadSeq) hydrating.value = false
    }
  }
}

function openSubmitModal() {
  if (isReadonly.value) {
    ElMessage.warning(caseData.value.readonlyReason || '当前不可提交')
    return
  }
  if (isAssignmentRelationQuiz.value) {
    if (!answeredRelationCount.value) {
      ElMessage.warning('请至少完成 1 道关系题')
      return
    }
    submitModalVisible.value = true
    return
  }
  if (currentMode.value === 'RELATION_PUZZLE' && !answeredRelationCount.value) {
    ElMessage.warning('请至少添加 1 条关系')
    return
  }
  if (currentMode.value === 'ELEMENT_QUIZ' && !labeledCount.value) {
    ElMessage.warning('请至少为 1 个命题选择标签')
    return
  }
  if (!propositions.value.length) {
    ElMessage.warning('请至少标注 1 个命题')
    return
  }
  submitModalVisible.value = true
}

async function submitAttemptNow() {
  if (isReadonly.value) return
  submitting.value = true
  try {
    if (route.params.assignmentId) {
      const targetAssignmentId = activeDraftScope.value?.assignmentId || String(route.params.assignmentId)
      const targetCaseId = activeDraftScope.value?.caseId || String(route.params.caseId)
      clearTimeout(draftTimer)
      draftTimer = null
      pendingDraft = null
      if (inFlightSave) await inFlightSave
      const res = await client.post(`/teaching/assignments/${targetAssignmentId}/cases/${targetCaseId}/submissions`, {
        requestKey: generateRequestKey(),
        propositions: propositions.value,
        relations: relations.value,
        graphLayout: layout.value,
        ...(reflectionNote.value.trim() && { reflectionNote: reflectionNote.value.trim() })
      })
      submitModalVisible.value = false
      ElMessage.success('作答已提交')
      router.push(`/learning/submissions/${res.id}`)
      return
    }
    if (route.params.materialId) {
      const res = await client.post(`/teaching/materials/${route.params.materialId}/practice`, {
        trainingMode: currentMode.value,
        propositions: propositions.value,
        relations: relations.value,
        graphLayout: layout.value,
        ...(reflectionNote.value.trim() && { reflectionNote: reflectionNote.value.trim() })
      })
      submitModalVisible.value = false
      markPracticeClean()
      ElMessage.success('批改完成')
      if (res?.practiceId) {
        router.push(`/learning/practice-reports/${res.practiceId}`)
        return
      }
      practiceResult.value = res
      practiceResultVisible.value = true
      return
    }
    const payload = {
      caseCode: caseData.value.caseCode,
      taskId: route.query.taskId ? Number(route.query.taskId) : null,
      trainingMode: currentMode.value,
      propositions: propositions.value,
      relations: relations.value,
      graphLayout: layout.value,
      reflectionNote: reflectionNote.value
    }
    const res = await client.post('/training/attempts', payload)
    const report = res?.attemptId ? res : (res?.data?.data || res?.data)
    submitModalVisible.value = false
    markPracticeClean()
    ElMessage.success('批改完成')
    router.push(`/learn/report/${report.attemptId}`)
  } finally {
    submitting.value = false
  }
}

watch([propositions, relations, layout], () => {
  const scope = activeDraftScope.value
  if (!scope || hydrating.value || loading.value || isReadonly.value) return
  pendingDraft = {
    assignmentId: scope.assignmentId,
    caseId: scope.caseId,
    payload: JSON.parse(JSON.stringify({
      propositions: propositions.value,
      relations: relations.value,
      graphLayout: layout.value
    }))
  }
  draftSaveState.value = 'saving'
  clearTimeout(draftTimer)
  draftTimer = setTimeout(() => { flushPendingDraft() }, 900)
}, { deep: true })

async function confirmLeave() {
  if ((pendingDraft || inFlightSave) && !(await flushPendingDraft())) {
    ElMessage.warning('保存失败，请重试后再离开')
    return false
  }
  if (hasUnsavedPractice()) {
    try { await ElMessageBox.confirm('当前练习尚未提交，确定离开？','未保存的作答') }
    catch { return false }
  }
  return true
}
onBeforeRouteUpdate(confirmLeave)
onBeforeRouteLeave(confirmLeave)

function handleBeforeUnload(event) {
  if (hasUnsavedPractice() || pendingDraft || inFlightSave) {
    event.preventDefault()
    event.returnValue = ''
  }
}

onMounted(() => window.addEventListener('beforeunload', handleBeforeUnload))
onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
  if (pendingDraft) flushPendingDraft()
})
watch(() => [route.params.caseCode, route.params.materialId, route.params.assignmentId, route.params.caseId, route.query.mode], loadCase, { immediate: true })
</script>

<style scoped>
/* ===== 工作台整体：对齐协同标注 M3 全屏顶栏 + 双栏工作区 ===== */
.wb-root {
  height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 0;
  padding: 0;
  background: #f0f4f9;
  color: #202124;
  overflow: hidden;
}

/* ===== 顶部通栏白色工作条（对齐 AnnotateView / SegmentView） ===== */
.wb-header {
  flex: none;
  background: #fff;
  border-bottom: 1px solid #dadce0;
}
.wb-header-row {
  min-height: 60px;
  padding: 10px 20px;
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.wb-header-left {
  flex: 1 1 300px;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 240px;
}
.wb-back-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 36px;
  padding: 0 16px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #1a73e8;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.wb-back-btn:hover {
  background: #f8f9fa;
  color: #174ea6;
}
.wb-title-block {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.wb-title-block h1 {
  margin: 0;
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

/* 练习题型下拉选择器 */
.wb-mode-picker {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.wb-mode-label {
  font-size: 12.5px;
  font-weight: 600;
  color: #5f6368;
  white-space: nowrap;
}
.wb-mode-select {
  width: 176px;
}
.wb-mode-select :deep(.el-select__wrapper) {
  height: 36px;
  min-height: 36px;
  border-radius: 999px;
  background: #f8f9fa;
  box-shadow: 0 0 0 1px #dadce0 inset;
}
.wb-mode-select :deep(.el-select__selected-item) {
  font-size: 13px;
  font-weight: 600;
  color: #0b57d0;
}
:global(.wb-mode-select-popper .el-select-dropdown__item) {
  height: auto;
  padding: 8px 14px;
  line-height: 1.4;
}
:global(.wb-mode-select-popper .wb-mode-option) {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
:global(.wb-mode-select-popper .wb-mode-option strong) {
  font-size: 13px;
  font-weight: 600;
  color: #202124;
}
:global(.wb-mode-select-popper .el-select-dropdown__item.is-selected .wb-mode-option strong) {
  color: #0b57d0;
}
:global(.wb-mode-select-popper .wb-mode-option small) {
  font-size: 11.5px;
  color: #5f6368;
  font-weight: 400;
}

.wb-actions {
  margin-left: auto;
  flex: 0 1 auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
.wb-tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.wb-tool-btn:hover {
  background: #f8f9fa;
  color: #174ea6;
}
.wb-submit-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 20px;
  border: 0;
  border-radius: 999px;
  background: #1a73e8;
  color: #fff;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
  transition: background 0.15s ease;
}
.wb-submit-btn:hover:not(:disabled) {
  background: #1765cc;
}
.wb-submit-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* ===== 主体三栏（对齐标注工作台） ===== */
.paper-header {
  display:flex;
  align-items:center;
  gap:10px;
  min-height:44px;
  padding:4px 12px;
  color:#24364e;
  font-size:14px;
  border-bottom:1px solid #dce3ec;
}
.paper-header-spacer { flex:1; }
.paper-history-actions { display:flex; align-items:center; gap:6px; }
.paper-history-actions button { min-width:68px; height:32px; padding:0 12px; border:1px solid #d6dee8; border-radius:999px; background:#fff; color:#315274; font:500 13px/1 var(--g-font,inherit); cursor:pointer; transition:background .15s ease,border-color .15s ease; }
.paper-history-actions button:hover:not(:disabled) { background:#f1f6fb; border-color:#b7c8da; }
.paper-history-actions button:disabled { opacity:.45; cursor:default; }
.wb-panel { border-top:1px solid #dadce0; background:white; }
.wb-panel.expanded { flex:1; max-height:none; }
.tool-card {
  flex: 0 1 auto;
  min-height: 0;
  max-height: 54%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.tool-head {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  border-bottom: 1px solid #eceef0;
}
.tool-head strong {
  font-size: 14px;
  color: #202124;
}

/* 关系搭建（与 AnnotateView 对齐） */
.builder-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 16px 14px;
}
.wb-ghost-btn {
  height: 32px;
  padding: 0 14px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #0b57d0;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
}
.wb-ghost-btn:hover {
  background: #f1f3f4;
}
.wb-primary-btn {
  height: 32px;
  padding: 0 16px;
  border: 0;
  border-radius: 999px;
  background: #1a73e8;
  color: #fff;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}
.wb-primary-btn:hover {
  background: #1765cc;
}
.quick-retag {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 6px 2px;
  font-size: 12.5px;
  color: #5f6368;
}
.quick-retag b {
  color: #0b57d0;
}
/* ===== Lv.1 定性面板 ===== */
.quiz-panel {
  flex: 0 1 auto;
  min-height: 0;
  max-height: 54%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.quiz-head {
  flex-wrap:wrap;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 14px 18px 10px;
}
.quiz-head-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.quiz-head :deep(.panel-actions) { margin-left:auto; }
.quiz-head-title strong {
  font-size: 14.5px;
  color: #202124;
}
.quiz-nav-btns {
  display: flex;
  gap: 6px;
}
.quiz-footer { flex:none;display:flex;justify-content:flex-end;padding:10px 18px;border-top:1px solid #eceef0;background:#fff; }
.quiz-progress-track {
  flex: none;
  height: 5px;
  margin: 0 18px;
  border-radius: 999px;
  background: #f1f3f4;
  overflow: hidden;
}
.quiz-progress-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: #1a73e8;
  transition: width 0.2s ease;
}
.quiz-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px 18px 16px;
}
.active-prop-focus {
  padding: 12px 14px;
  border-radius: 12px;
  background: #f8f9fa;
}
.ap-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.ap-id {
  padding: 1px 9px;
  border-radius: 6px;
  background: #1a73e8;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
}
.ap-text {
  margin: 0 0 12px;
  font-size: 14px;
  line-height: 1.7;
  color: #202124;
  font-weight: 500;
}
.tag-groups {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.grp-title {
  display: block;
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
}
.grp-options {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(112px, 1fr));
  gap: 8px;
}
.tag-choice-btn {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  text-align: left;
  padding: 8px 11px;
  border-radius: 12px;
  border: 1px solid #dadce0;
  background: #fff;
  cursor: pointer;
  transition: all 0.14s ease;
}
.tag-choice-btn:hover {
  border-color: #1a73e8;
  background: #f8f9fa;
}
.tag-choice-btn.selected,
.tag-choice-btn.selected:hover {
  border-color: var(--tone-fg);
  background: var(--tone-bg, #e8f0fe);
}
.tag-choice-btn strong {
  display: block;
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 600;
  color: #202124;
}
.tag-choice-btn span {
  display: block;
  font-size: 11.5px;
  color: #5f6368;
}
.tag-choice-btn.selected strong,
.tag-choice-btn.selected span {
  color: var(--tone-fg, #0b57d0);
}

/* ===== 划词菜单 ===== */
.selection-popover {
  position: fixed;
  width: 320px;
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 14px;
  box-shadow: 0 8px 28px rgba(32, 33, 36, 0.18);
  padding: 12px;
  z-index: 99;
}
.pop-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  font-size: 12.5px;
  font-weight: 600;
  color: #202124;
}
.pop-head button {
  border: 0;
  background: none;
  cursor: pointer;
  font-size: 16px;
  color: #80868b;
  line-height: 1;
}
.pop-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
}
.pop-tag-btn {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 8px 10px;
  border-radius: 12px;
  border: 1px solid #dadce0;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: all 0.14s ease;
}
.pop-tag-btn strong {
  font-size: 12.5px;
  font-weight: 600;
  color: #202124;
}
.pop-tag-btn span {
  font-size: 11.5px;
  color: #5f6368;
}
.pop-tag-btn:hover {
  background: #f8f9fa;
  border-color: #1a73e8;
}
.pop-tag-btn:hover strong {
  color: #0b57d0;
}

/* 细滚动条 */
.builder-body::-webkit-scrollbar,
.quiz-body::-webkit-scrollbar,
.pick-tokens::-webkit-scrollbar {
  width: 8px;
}
.builder-body::-webkit-scrollbar-thumb,
.quiz-body::-webkit-scrollbar-thumb,
.pick-tokens::-webkit-scrollbar-thumb {
  background: #dadce0;
  border-radius: 999px;
}
.builder-body::-webkit-scrollbar-track,
.quiz-body::-webkit-scrollbar-track,
.pick-tokens::-webkit-scrollbar-track {
  background: transparent;
}

@media (max-width: 1280px) {
  .wb-header-row {
    gap: 10px 14px;
    padding: 10px 16px;
  }
  .wb-header-left {
    flex: 1 1 100%;
    min-width: 0;
  }
  .wb-actions {
    flex: 1 1 auto;
    width: 100%;
    margin-left: 0;
    padding-top: 8px;
    border-top: 1px solid #f1f3f4;
    justify-content: flex-end;
  }
}

@media (max-width: 1100px) {
  .wb-header-row {
    flex-wrap: wrap;
  }
  .wb-actions {
    margin-left: 0;
  }
}

@media (max-width: 640px) {
  .wb-header-row {
    padding: 10px 12px;
    gap: 8px;
  }
  .wb-header-left {
    flex-wrap: wrap;
    gap: 8px;
  }
  .wb-title-block {
    flex: 1 1 100%;
    flex-wrap: wrap;
    gap: 6px;
  }
  .wb-title-block h1 {
    white-space: normal;
    line-height: 1.35;
  }
  .wb-mode-switcher {
    max-width: 100%;
    overflow-x: auto;
  }
  .wb-actions {
    justify-content: flex-start;
    gap: 6px;
  }
  .wb-tool-btn,
  .wb-submit-btn,
  .wb-back-btn {
    height: 32px;
    padding: 0 12px;
    font-size: 12.5px;
  }
  .wb-submit-btn {
    margin-left: auto;
  }
}

.wb-deadline-chip {
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  white-space: nowrap;
  flex-shrink: 0;
}
.wb-save-pill {
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #f8f9fa;
  color: #5f6368;
  font-size: 12px;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: default;
}
.wb-save-pill.saved {
  color: #137333;
  border-color: #ceead6;
  background: #e6f4ea;
}
.wb-save-pill.error {
  color: #b3261e;
  border-color: #f6aea9;
  background: #fce8e6;
  cursor: pointer;
}
.wb-readonly-bar {
  margin-top: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 20px;
  border-top: 1px solid #fde293;
  border-radius: 0;
  background: #fef7e0;
  border: 1px solid #fde293;
  color: #8f4e00;
  font-size: 13px;
}
.wb-readonly-link {
  border: 0;
  background: none;
  color: #0b57d0;
  font-weight: 600;
  cursor: pointer;
}
.rel-quiz-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.rel-quiz-card {
  border: 1px solid #e0e3e7;
  border-radius: 12px;
  padding: 10px 12px;
  background: #fff;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.rel-quiz-card.active {
  border-color: #1a73e8;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.12);
}
.rel-quiz-card.answered {
  background: #f8fbff;
}
.rel-quiz-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.rel-quiz-members {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  flex: 1;
  min-width: 0;
}
.rel-quiz-member-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: #1f1f1f;
}
.rel-quiz-member-chip b { color:white; background:var(--tone-fg); padding:2px 5px; border-radius:4px }
.rel-quiz-member-chip small {
  color: #5f6368;
}
.rel-quiz-arrow {
  font-style: normal;
  color: #1a73e8;
  font-weight: 700;
  margin-right: 2px;
}
.rel-quiz-status {
  flex: none;
}
.rel-quiz-choices {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.rel-quiz-choice-btn {
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
}
.rel-quiz-choice-btn:hover:not(:disabled) {
  border-color: #1a73e8;
  color: #0b57d0;
}
.rel-quiz-choice-btn.selected {
  background: var(--tone-fg, #1967d2);
  border-color: var(--tone-fg, #1967d2);
  color: #fff;
}
.pop-seg-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.pop-seg-quote {
  margin: 0;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f8f9fa;
  border: 1px solid #e0e3e7;
  font-size: 12.5px;
  color: #1f1f1f;
  line-height: 1.5;
}
.pop-seg-btn {
  width: 100%;
  justify-content: center;
}
.practice-res-hero {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  background: #f5f9ff;
  border: 1px solid #d2e3fc;
  margin-bottom: 14px;
}
.practice-res-score {
  flex: none;
  width: 78px;
  height: 78px;
  border-radius: 50%;
  background: #e8f0fe;
  border: 3px solid #1a73e8;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #0b57d0;
}
.practice-res-score.high {
  background: #e6f4ea;
  border-color: #1e8e3e;
  color: #137333;
}
.practice-res-score strong {
  font-size: 26px;
  line-height: 1;
}
.practice-res-score span {
  font-size: 11px;
  margin-top: 2px;
}
.practice-res-dims {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}
.practice-res-dims span {
  font-size: 12.5px;
  padding: 2px 10px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid #dadce0;
  color: #3c4043;
}
.practice-res-meta p {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
}
.practice-res-perfect {
  padding: 14px 16px;
  border-radius: 10px;
  background: #e6f4ea;
  color: #137333;
  font-weight: 500;
}
.practice-res-issues {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 320px;
  overflow-y: auto;
}
.practice-issue-row {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #e0e3e7;
  background: #fffdf7;
}
.practice-issue-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12.5px;
  margin-bottom: 6px;
}
.practice-issue-prompt {
  margin: 0 0 4px;
  font-size: 13px;
  color: #1f1f1f;
}
.practice-issue-reason {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
}
</style>
