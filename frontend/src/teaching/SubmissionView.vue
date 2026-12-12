<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  FileText,
  GitBranch,
  MapPin,
  MessageSquareText,
  RotateCcw,
  Sparkles
} from 'lucide-vue-next'
import client from '../api/client'
import GraphCanvas from '../components/GraphCanvas.vue'
import { isTeacher, useRequest, formatTime, modeLabels, tagLabels } from './shared'

const route = useRoute()
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const data = ref(null)
const comment = ref('')
const activeTab = ref('issues')
const graphLayout = ref('split')
const issueFilter = ref('ALL')
const selectedIssueKey = ref('')
const focusStudentRelId = ref('')
const focusGoldRelId = ref('')

const paperDrawer = ref(false)
const paperSource = ref('standard')
const paperBodyRef = ref(null)
const highlightedPropId = ref('')
const commentDrawer = ref(false)
const commentExpanded = ref(false)

const trainModeMap = {
  LABEL: 'ELEMENT_QUIZ',
  RELATION: 'RELATION_PUZZLE',
  SEGMENTATION: 'SEGMENTATION',
  FULL_GRAPH: 'FULL_GRAPH'
}

async function load() {
  focusStudentRelId.value = ''
  focusGoldRelId.value = ''
  highlightedPropId.value = ''
  issueFilter.value = 'ALL'
  await run(async () => {
    data.value = await client.get(`/teaching/submissions/${route.params.id}`)
    comment.value = data.value.teacherComment || ''
    const firstIssue = (data.value.report?.issues || [])[0]
    selectedIssueKey.value = firstIssue ? issueUid(firstIssue, 0) : ''
    activeTab.value = 'issues'
  })
}

async function saveComment() {
  await run(async () => {
    await client.post(`/teaching/submissions/${data.value.id}/comment`, { comment: comment.value })
    data.value.teacherComment = comment.value
    commentDrawer.value = false
    ElMessage.success('评语已保存并通知学生')
  })
}

function issueUid(issue, idx) {
  return String(issue?.key || `issue-${idx}`)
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
  if (mode === 'SEGMENTATION') return [{ label: '切割分', score: data.value.segmentScore }]
  if (mode === 'LABEL') return [{ label: '标签分', score: data.value.labelScore }]
  if (mode === 'RELATION') return [{ label: '关系分', score: data.value.relationScore }]
  return [
    { label: '切割', score: data.value.segmentScore },
    { label: '标签', score: data.value.labelScore },
    { label: '关系', score: data.value.relationScore }
  ]
})

const issues = computed(() =>
  (data.value?.report?.issues || []).map((item, idx) => ({
    ...item,
    _uid: issueUid(item, idx),
    _index: idx + 1
  }))
)

const issueTypes = computed(() => {
  const counts = new Map()
  for (const item of issues.value) {
    const t = item.type || '其他'
    counts.set(t, (counts.get(t) || 0) + 1)
  }
  return [...counts.entries()].map(([type, count]) => ({ type, count }))
})

const filteredIssues = computed(() =>
  issueFilter.value === 'ALL' ? issues.value : issues.value.filter((i) => i.type === issueFilter.value)
)

const relationIssues = computed(() =>
  issues.value.filter((i) => String(i.key || '').startsWith('REL-'))
)

const selectedIssueIndex = computed(() => {
  const idx = filteredIssues.value.findIndex((i) => i._uid === selectedIssueKey.value)
  return idx >= 0 ? idx : 0
})

const selectedIssue = computed(() => filteredIssues.value[selectedIssueIndex.value] || null)

watch(filteredIssues, (list) => {
  if (!list.length) {
    selectedIssueKey.value = ''
    return
  }
  if (!list.some((i) => i._uid === selectedIssueKey.value)) {
    selectedIssueKey.value = list[0]._uid
  }
})

function stepIssue(delta) {
  const list = filteredIssues.value
  if (!list.length) return
  const next = (selectedIssueIndex.value + delta + list.length) % list.length
  selectedIssueKey.value = list[next]._uid
}

const canRevise = computed(() =>
  Boolean(data.value && !teacher && data.value.allowRetry && !data.value.overdue && !data.value.archived)
)

function goRevise() {
  if (!data.value) return
  if (data.value.assignmentCaseId) {
    router.push({
      path: `/learn/assignment/${data.value.assignmentId}/cases/${data.value.assignmentCaseId}`,
      query: { mode: trainModeMap[data.value.mode] || 'FULL_GRAPH' }
    })
  } else {
    router.push(`/learning/tasks/${data.value.assignmentId}`)
  }
}

function goBack() {
  if (!data.value) {
    router.back()
    return
  }
  router.push(teacher ? `/teaching/tasks/${data.value.assignmentId}` : '/learning/tasks?status=completed')
}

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

// 解析当前选中错题涉及的命题节点、关系 ID 与原文偏移位置（适配 8-10 页长文书局部上下文截取）
const selectedContext = computed(() => {
  const issue = selectedIssue.value
  const body = data.value?.body || ''
  if (!issue || !body) return null

  const key = String(issue.key || '')
  const isExtra = key.includes('-EXTRA-')
  const isRel = key.startsWith('REL-')
  let targetProp = null
  let sourceKind = isExtra ? 'answer' : 'standard'
  let memberProps = []
  let targetRelId = ''

  if (isRel) {
    const relId = key.replace(/^REL-(?:EXTRA-)?/, '')
    targetRelId = relId
    const relPool = isExtra ? studentRels.value : standardRels.value
    const propPool = isExtra ? studentProps.value : standardProps.value
    const relObj = relPool.find((r) => r.relId === relId)
    if (relObj) {
      const visited = new Set()
      const collectMembers = (id) => {
        if (visited.has(id)) return
        visited.add(id)
        const p = propPool.find((x) => x.propId === id)
        if (p) {
          memberProps.push(p)
          return
        }
        const subRel = relPool.find((x) => x.relId === id)
        if (subRel) (subRel.members || []).forEach(collectMembers)
      }
      ;(relObj.members || []).forEach(collectMembers)
      targetProp = memberProps[0] || null
    }
  } else {
    const propId = key.replace(/^(?:LABEL|SEG)-(?:EXTRA-)?/, '')
    const pool = isExtra ? studentProps.value : standardProps.value
    targetProp = pool.find((p) => p.propId === propId) || null
  }

  let start = typeof targetProp?.startPos === 'number' ? targetProp.startPos : -1
  let end = typeof targetProp?.endPos === 'number' ? targetProp.endPos : -1

  if ((start < 0 || end <= start || end > body.length) && issue.prompt) {
    const idx = body.indexOf(String(issue.prompt))
    if (idx >= 0) {
      start = idx
      end = idx + String(issue.prompt).length
    }
  }

  if (start < 0 || end <= start || end > body.length) {
    return {
      hasExcerpt: false,
      isRel,
      targetRelId,
      isExtra,
      sourceKind,
      targetPropId: targetProp?.propId || '',
      memberProps
    }
  }

  const radius = 120
  const sliceStart = Math.max(0, start - radius)
  const sliceEnd = Math.min(body.length, end + radius)
  const paragraphNo = body.slice(0, start).split(/\n+/).length
  const percent = Math.max(1, Math.min(100, Math.round(((start + 1) / Math.max(1, body.length)) * 100)))

  return {
    hasExcerpt: true,
    isRel,
    targetRelId,
    isExtra,
    sourceKind,
    targetPropId: targetProp?.propId || '',
    memberProps,
    paragraphNo,
    percent,
    leadingEllipsis: sliceStart > 0,
    trailingEllipsis: sliceEnd < body.length,
    beforeText: body.slice(sliceStart, start),
    targetText: body.slice(start, end),
    afterText: body.slice(end, sliceEnd)
  }
})

function jumpToGraphForIssue(issue) {
  const key = String(issue?.key || '')
  const relMatch = key.match(/^REL-(?:EXTRA-)?(.+)$/)
  if (relMatch) {
    const id = relMatch[1]
    if (key.startsWith('REL-EXTRA-')) {
      focusStudentRelId.value = id
      focusGoldRelId.value = ''
    } else {
      focusGoldRelId.value = id
      focusStudentRelId.value =
        data.value?.mode === 'RELATION' && studentRels.value.some((r) => r.relId === id) ? id : ''
    }
  }
  activeTab.value = 'graph'
}

async function locateInFullPaper(propId, preferredSource = 'standard') {
  paperSource.value = preferredSource
  highlightedPropId.value = propId || ''
  paperDrawer.value = true
  await nextTick()
  setTimeout(() => {
    if (!paperBodyRef.value || !propId) return
    const el = paperBodyRef.value.querySelector(`[data-prop-id="${propId}"]`)
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }, 160)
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

onMounted(load)
watch(() => route.params.id, load)
</script>

<template>
  <div class="teaching-page sub-shell" v-loading="busy">
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>

    <template v-if="data">
      <!-- 1. 顶部紧凑成绩与操作横栏 -->
      <header class="teaching-card sub-header-card">
        <div class="sub-header-left">
          <button type="button" class="sub-back-btn" @click="goBack">
            <ArrowLeft :size="15" /> {{ teacher ? '返回答卷' : '返回任务' }}
          </button>
          <div class="sub-title-area">
            <div class="sub-title-meta">
              <el-tag size="small" effect="dark">V{{ data.version }}</el-tag>
              <el-tag v-if="data.mode" size="small" type="info">{{ modeLabels[data.mode] || data.mode }}</el-tag>
              <span class="sub-time">{{ formatTime(data.submittedAt) }}</span>
              <template v-if="(data.versionHistory || []).length > 1">
                <span class="meta-dot">·</span>
                <div class="ver-inline-list">
                  <button
                    v-for="v in data.versionHistory"
                    :key="v.id"
                    type="button"
                    class="ver-mini-btn"
                    :class="{ active: String(v.id) === String(data.id) }"
                    @click="router.push(`/learning/submissions/${v.id}`)"
                  >
                    V{{ v.version }}({{ v.totalScore }})
                  </button>
                </div>
              </template>
            </div>
            <h1>{{ data.title || '批改报告' }}</h1>
          </div>
        </div>

        <div class="sub-header-right">
          <div class="score-summary-box">
            <span class="score-pill" :class="{ high: data.totalScore >= 85, warn: data.totalScore < 60 }">
              <strong>{{ data.totalScore }}</strong><small>分</small>
            </span>
            <div class="dim-inline-list">
              <span v-for="d in activeDimPills" :key="d.label" class="dim-mini">{{ d.label }} <b>{{ d.score }}</b></span>
            </div>
          </div>

          <el-button v-if="teacher" type="primary" plain @click="commentDrawer = true">
            <MessageSquareText :size="15" style="margin-right: 5px" /> {{ data.teacherComment ? '编辑评语' : '写评语' }}
          </el-button>
          <el-button v-if="canRevise" type="primary" @click="goRevise">
            <RotateCcw :size="15" style="margin-right: 5px" /> 立即订正
          </el-button>
        </div>
      </header>

      <!-- 有教师评语时才展示的紧凑提示横幅（学生端无评语不占位） -->
      <div v-if="data.teacherComment" class="teacher-banner">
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

      <!-- 2. 统一视角切换栏（错题诊断 / 论证图谱对比 + 完整文书抽屉入口） -->
      <div class="sub-nav-bar">
        <div class="sub-tabs" role="tablist">
          <button
            type="button"
            class="sub-tab-btn"
            :class="{ active: activeTab === 'issues' }"
            @click="activeTab = 'issues'"
          >
            <Sparkles :size="15" /> 错题诊断 <em>{{ issues.length }}</em>
          </button>
          <button
            v-if="showGraphTab"
            type="button"
            class="sub-tab-btn"
            :class="{ active: activeTab === 'graph' }"
            @click="activeTab = 'graph'"
          >
            <GitBranch :size="15" /> 论证图谱对比
          </button>
        </div>

        <div class="sub-nav-right">
          <el-button v-if="!teacher" text size="small" @click="router.push(`/learning/tasks?tab=mistakes&assignmentId=${data.assignmentId}`)">
            查看任务错题本
          </el-button>
          <el-button size="small" plain @click="locateInFullPaper('', 'standard')">
            <FileText :size="14" style="margin-right: 5px" /> 查看完整文书
          </el-button>
        </div>
      </div>

      <!-- 3A. Tab 1：错题诊断（左清单 + 右上下文显微镜，一屏内部滚动） -->
      <section v-if="activeTab === 'issues'" class="sub-workspace">
        <div v-if="!issues.length" class="teaching-card perfect-state">
          <CheckCircle2 :size="44" color="#1e8e3e" />
          <h2>本次作答全部正确！</h2>
          <p class="muted">{{ data.report?.rule }}</p>
          <div class="teaching-actions" style="margin-top: 8px">
            <el-button v-if="showGraphTab" type="primary" plain @click="activeTab = 'graph'">查看标准论证图谱</el-button>
            <el-button plain @click="locateInFullPaper('', 'standard')">通读标注卷宗</el-button>
          </div>
        </div>

        <div v-else class="diag-split">
          <!-- 左栏：紧凑错题清单 -->
          <aside class="teaching-card diag-list-pane">
            <div class="diag-list-head">
              <strong>待改进项（{{ filteredIssues.length }}）</strong>
              <div v-if="issueTypes.length > 1" class="diag-filter-pills">
                <button type="button" class="mini-pill" :class="{ active: issueFilter === 'ALL' }" @click="issueFilter = 'ALL'">
                  全部
                </button>
                <button
                  v-for="it in issueTypes"
                  :key="it.type"
                  type="button"
                  class="mini-pill"
                  :class="{ active: issueFilter === it.type }"
                  @click="issueFilter = it.type"
                >
                  {{ it.type }} {{ it.count }}
                </button>
              </div>
            </div>

            <div class="diag-list-scroll">
              <button
                v-for="item in filteredIssues"
                :key="item._uid"
                type="button"
                class="diag-list-item"
                :class="{ active: selectedIssue && selectedIssue._uid === item._uid }"
                @click="selectedIssueKey = item._uid"
              >
                <div class="dli-top">
                  <span class="dli-num">#{{ item._index }}</span>
                  <el-tag size="small" type="warning">{{ item.type }}</el-tag>
                  <span class="dli-diff">
                    <i class="diff-bad">{{ item.studentAnswer }}</i> → <i class="diff-good">{{ item.expectedAnswer }}</i>
                  </span>
                </div>
                <p class="dli-prompt">{{ item.prompt }}</p>
              </button>
            </div>
          </aside>

          <!-- 右栏：当前错题的上下文显微镜 -->
          <article v-if="selectedIssue" class="teaching-card diag-detail-pane">
            <div class="detail-scroll">
              <div class="detail-head">
                <div class="detail-head-left">
                  <span class="detail-index">第 {{ selectedIssue._index }} 项</span>
                  <el-tag type="warning">{{ selectedIssue.type }}</el-tag>
                </div>
                <div class="detail-nav">
                  <el-button size="small" plain :disabled="filteredIssues.length <= 1" @click="stepIssue(-1)">
                    <ChevronLeft :size="14" /> 上一项
                  </el-button>
                  <span class="detail-counter">{{ selectedIssueIndex + 1 }} / {{ filteredIssues.length }}</span>
                  <el-button size="small" plain :disabled="filteredIssues.length <= 1" @click="stepIssue(1)">
                    下一项 <ChevronRight :size="14" />
                  </el-button>
                </div>
              </div>

              <!-- 作答 vs 标准答案直觉对比卡 -->
              <div class="compare-grid">
                <div class="compare-box wrong">
                  <span>{{ teacher ? '学生作答' : '我的作答' }}</span>
                  <strong>{{ selectedIssue.studentAnswer }}</strong>
                </div>
                <div class="compare-box gold">
                  <span>参考标准</span>
                  <strong>{{ selectedIssue.expectedAnswer }}</strong>
                </div>
              </div>

              <!-- 诊断建议 -->
              <div class="advice-box">
                <span class="advice-title"><Sparkles :size="14" /> 诊断说明</span>
                <p>{{ selectedIssue.reason }}</p>
              </div>

              <!-- 关系题：展示关联命题原文摘要 + 跳图谱按钮 -->
              <div v-if="selectedContext?.isRel" class="rel-members-box">
                <div class="excerpt-head">
                  <strong>关联命题原文</strong>
                  <el-button v-if="showGraphTab" size="small" type="primary" link @click="jumpToGraphForIssue(selectedIssue)">
                    <GitBranch :size="14" style="margin-right: 4px" /> 在图谱中高亮查看 →
                  </el-button>
                </div>
                <div v-if="selectedContext.memberProps.length" class="member-cards">
                  <div v-for="mp in selectedContext.memberProps" :key="mp.propId" class="member-card-row">
                    <span class="member-id">{{ mp.propId }}</span>
                    <span class="member-tag" :class="toneClass(mp.tag)">{{ formatTagName(mp.tag) }}</span>
                    <span class="member-text">{{ mp.text }}</span>
                  </div>
                </div>
                <p v-else class="muted" style="margin: 0">涉及节点：{{ selectedIssue.prompt }}</p>
              </div>

              <!-- 局部原文语境切片（避免摊开 8-10 页全文！） -->
              <div class="excerpt-box">
                <div class="excerpt-head">
                  <strong>
                    <MapPin :size="14" style="vertical-align: -2px; margin-right: 4px" />
                    原文局部语境
                    <span v-if="selectedContext?.hasExcerpt" class="excerpt-loc">
                      第 {{ selectedContext.paragraphNo }} 段 · 约全文 {{ selectedContext.percent }}% 处
                    </span>
                  </strong>
                  <el-button
                    size="small"
                    type="primary"
                    link
                    @click="locateInFullPaper(selectedContext?.targetPropId, selectedContext?.sourceKind || 'standard')"
                  >
                    在完整文书中定位 ↗
                  </el-button>
                </div>
                <p v-if="selectedContext?.hasExcerpt" class="excerpt-paper">
                  <span v-if="selectedContext.leadingEllipsis" class="ellipsis">……</span>{{ selectedContext.beforeText }}<mark class="excerpt-mark">{{ selectedContext.targetText }}</mark>{{ selectedContext.afterText }}<span v-if="selectedContext.trailingEllipsis" class="ellipsis">……</span>
                </p>
                <p v-else class="excerpt-paper">
                  <mark class="excerpt-mark">{{ selectedIssue.prompt }}</mark>
                </p>
              </div>
            </div>
          </article>
        </div>
      </section>

      <!-- 3B. Tab 2：论证图谱对比（满屏留白，适合长文书复杂图谱缩放） -->
      <section v-else class="teaching-card graph-workspace">
        <div class="graph-toolbar">
          <div class="graph-toolbar-left">
            <el-radio-group v-model="graphLayout" size="small">
              <el-radio-button value="split">双图并排</el-radio-button>
              <el-radio-button value="answer">仅看作答</el-radio-button>
              <el-radio-button value="standard">仅看标准</el-radio-button>
            </el-radio-group>
            <div v-if="relationIssues.length" class="rel-quick-jump">
              <span>关系差异定位：</span>
              <button
                v-for="ri in relationIssues"
                :key="ri._uid"
                type="button"
                class="mini-pill"
                :class="{ active: focusGoldRelId === String(ri.key).replace(/^REL-(?:EXTRA-)?/, '') || focusStudentRelId === String(ri.key).replace(/^REL-(?:EXTRA-)?/, '') }"
                @click="jumpToGraphForIssue(ri)"
              >
                {{ String(ri.key).replace(/^REL-(?:EXTRA-)?/, '') }}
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
              />
            </div>
          </div>
        </div>
      </section>

      <!-- 按需滑出抽屉 1：完整裁判文书标注卷宗（平时 0 占位，点击定位自动滚动高亮） -->
      <el-drawer v-model="paperDrawer" title="完整裁判文书标注卷宗" size="min(740px, 92vw)">
        <div class="drawer-paper-top">
          <el-radio-group v-model="paperSource" size="small">
            <el-radio-button value="standard">标准标注 ({{ standardProps.length }})</el-radio-button>
            <el-radio-button value="answer">{{ teacher ? '学生标注' : '我的标注' }} ({{ studentProps.length }})</el-radio-button>
          </el-radio-group>
          <span class="muted">共 {{ (data.body || '').length }} 字</span>
        </div>
        <article ref="paperBodyRef" class="drawer-paper-body">
          <template v-for="(seg, i) in paperSegments" :key="i">
            <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
            <mark
              v-else
              :data-prop-id="seg.prop.propId"
              class="sub-mark"
              :class="[toneClass(seg.prop.tag), { active: highlightedPropId === seg.prop.propId }]"
              @click="highlightedPropId = seg.prop.propId"
            >
              <sup class="sub-mark-badge">{{ seg.prop.propId }} · {{ formatTagName(seg.prop.tag) }}</sup>{{ seg.text }}
            </mark>
          </template>
        </article>
      </el-drawer>

      <!-- 按需滑出抽屉 2：教师评语抽屉（边看错题/图谱边写评语） -->
      <el-drawer v-if="teacher" v-model="commentDrawer" title="教师评语与修订指引" size="440px">
        <p class="muted" style="margin-top: 0">评语保存后将自动发送站内通知给学生。</p>
        <el-input
          v-model="comment"
          type="textarea"
          :rows="8"
          maxlength="5000"
          show-word-limit
          placeholder="结合本案具体错题、事实与规范边界给出针对性建议…"
        />
        <div style="margin-top: 16px; display: flex; justify-content: flex-end; gap: 10px">
          <el-button @click="commentDrawer = false">取消</el-button>
          <el-button type="primary" :loading="busy" :disabled="!comment.trim()" @click="saveComment">保存并通知学生</el-button>
        </div>
      </el-drawer>
    </template>
  </div>
</template>

<style scoped>
/* 一屏聚焦布局：避免 8-10 页长文书把页面拉成无底洞 */
.sub-shell {
  height: calc(100vh - 112px);
  min-height: 580px;
  gap: 12px;
  overflow: hidden;
}
.sub-header-card {
  flex: none;
  padding: 14px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.sub-header-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
  flex: 1;
}
.sub-back-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 34px;
  padding: 0 13px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #0b57d0;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}
.sub-back-btn:hover {
  background: #f1f3f4;
}
.sub-title-area {
  min-width: 0;
  flex: 1;
}
.sub-title-area h1 {
  margin: 4px 0 0;
  font-size: 18px;
  line-height: 1.35;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.sub-title-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.sub-time {
  font-size: 12px;
  color: #5f6368;
}
.meta-dot {
  color: #9aa0a6;
}
.ver-inline-list {
  display: inline-flex;
  gap: 4px;
  flex-wrap: wrap;
}
.ver-mini-btn {
  padding: 1px 8px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 11.5px;
  cursor: pointer;
}
.ver-mini-btn.active {
  background: #1a73e8;
  border-color: #1a73e8;
  color: #fff;
}

.sub-header-right {
  flex: none;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.score-summary-box {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 12px 4px 6px;
  border-radius: 999px;
  background: #f8f9fa;
  border: 1px solid #e8eaed;
}
.score-pill {
  display: inline-flex;
  align-items: baseline;
  padding: 4px 12px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
}
.score-pill.high {
  background: #e6f4ea;
  color: #137333;
}
.score-pill.warn {
  background: #fef7e0;
  color: #b06000;
}
.score-pill strong {
  font-size: 20px;
  line-height: 1;
}
.score-pill small {
  font-size: 11px;
  margin-left: 2px;
}
.dim-inline-list {
  display: flex;
  gap: 8px;
  font-size: 12.5px;
  color: #5f6368;
}
.dim-mini b {
  color: #1f1f1f;
}

.teacher-banner {
  flex: none;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  border-radius: 12px;
  background: #f0f6ff;
  border: 1px solid #c2d7fa;
}
.tb-main {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
  flex: 1;
}
.tb-label {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  font-weight: 600;
  color: #174ea6;
}
.tb-text {
  margin: 0;
  font-size: 13.5px;
  color: #1f1f1f;
  line-height: 1.55;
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
  color: #0b57d0;
  font-size: 12.5px;
  cursor: pointer;
}

.sub-nav-bar {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.sub-tabs {
  display: inline-flex;
  gap: 6px;
  padding: 4px;
  border-radius: 999px;
  background: #eef2f6;
}
.sub-tab-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: 999px;
  border: 0;
  background: transparent;
  color: #5f6368;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
}
.sub-tab-btn em {
  font-style: normal;
  font-size: 11.5px;
  padding: 1px 7px;
  border-radius: 999px;
  background: rgba(95, 99, 104, 0.14);
}
.sub-tab-btn.active {
  background: #fff;
  color: #0b57d0;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
}
.sub-tab-btn.active em {
  background: #e8f0fe;
  color: #0b57d0;
}
.sub-nav-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* Tab 1: 错题主从分栏 */
.sub-workspace {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.perfect-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  text-align: center;
}
.perfect-state h2 {
  margin: 6px 0 0;
}

.diag-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(280px, 38%) minmax(0, 62%);
  gap: 14px;
}
.diag-list-pane,
.diag-detail-pane {
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 16px;
  overflow: hidden;
}
.diag-list-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f3;
}
.diag-filter-pills {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
}
.mini-pill {
  padding: 3px 9px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #5f6368;
  font-size: 12px;
  cursor: pointer;
}
.mini-pill.active {
  background: #1a73e8;
  border-color: #1a73e8;
  color: #fff;
}
.diag-list-scroll,
.detail-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding-right: 4px;
}
.diag-list-scroll {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 10px;
}
.diag-list-item {
  width: 100%;
  text-align: left;
  padding: 10px 12px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  background: #fff;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}
.diag-list-item:hover {
  border-color: #a8c7fa;
  background: #fafcff;
}
.diag-list-item.active {
  border-color: #1a73e8;
  background: #f0f6ff;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.1);
}
.dli-top {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 5px;
}
.dli-num {
  font-size: 12px;
  font-weight: 700;
  color: #5f6368;
}
.dli-diff {
  margin-left: auto;
  font-size: 12px;
  color: #5f6368;
}
.diff-bad {
  font-style: normal;
  color: #b3261e;
  font-weight: 600;
}
.diff-good {
  font-style: normal;
  color: #137333;
  font-weight: 600;
}
.dli-prompt {
  margin: 0;
  font-size: 13px;
  color: #1f1f1f;
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 右侧显微镜面板 */
.detail-scroll {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.detail-head-left {
  display: flex;
  align-items: center;
  gap: 8px;
}
.detail-index {
  font-size: 16px;
  font-weight: 700;
  color: #1f1f1f;
}
.detail-nav {
  display: flex;
  align-items: center;
  gap: 8px;
}
.detail-counter {
  font-size: 12.5px;
  color: #5f6368;
}

.compare-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.compare-box {
  padding: 12px 14px;
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.compare-box span {
  font-size: 12px;
  opacity: 0.85;
}
.compare-box strong {
  font-size: 15px;
  word-break: break-word;
}
.compare-box.wrong {
  background: #fce8e6;
  color: #b3261e;
}
.compare-box.gold {
  background: #e6f4ea;
  color: #137333;
}

.advice-box {
  padding: 12px 14px;
  border-radius: 12px;
  background: #f8f9fa;
  border-left: 3px solid #1a73e8;
}
.advice-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  font-weight: 600;
  color: #0b57d0;
  margin-bottom: 4px;
}
.advice-box p {
  margin: 0;
  font-size: 13.5px;
  color: #3c4043;
  line-height: 1.6;
}

.excerpt-box,
.rel-members-box {
  padding: 14px 16px;
  border-radius: 14px;
  border: 1px solid #e8eaed;
  background: #fff;
}
.excerpt-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
  font-size: 13.5px;
  color: #1f1f1f;
}
.excerpt-loc {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 500;
  color: #5f6368;
}
.excerpt-paper {
  margin: 0;
  padding: 14px 16px;
  border-radius: 10px;
  background: #fafbfc;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15px;
  line-height: 2;
  color: #3c4043;
  white-space: pre-wrap;
}
.excerpt-mark {
  background: #fef0c7;
  color: #1f1f1f;
  padding: 2px 5px;
  border-radius: 6px;
  font-weight: 600;
  box-shadow: inset 0 -2px 0 #f59e0b;
}
.ellipsis {
  color: #9aa0a6;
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
  padding: 8px 10px;
  border-radius: 8px;
  background: #f8f9fa;
  font-size: 13px;
}
.member-id {
  font-weight: 700;
  color: #0b57d0;
}
.member-tag {
  flex: none;
  font-size: 11.5px;
  padding: 1px 7px;
  border-radius: 999px;
  font-weight: 600;
}
.member-text {
  color: #1f1f1f;
  line-height: 1.5;
}

/* Tab 2: 满屏论证图谱工作区 */
.graph-workspace {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 14px 16px;
  gap: 12px;
}
.graph-toolbar {
  flex: none;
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
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: #5f6368;
}
.dual-graph-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}
.dual-graph-grid.single {
  grid-template-columns: 1fr;
}
.graph-col {
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e0e3e7;
  border-radius: 12px;
  overflow: hidden;
  background: #fff;
}
.graph-col-head {
  flex: none;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 14px;
  font-size: 13px;
  font-weight: 600;
}
.graph-col-head.student {
  background: #e8f0fe;
  color: #174ea6;
}
.graph-col-head.standard {
  background: #e6f4ea;
  color: #137333;
}
.graph-stage {
  flex: 1;
  min-height: 0;
}

/* 完整文书抽屉 */
.drawer-paper-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.drawer-paper-body {
  white-space: pre-wrap;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15.5px;
  line-height: 2.25;
  padding: 18px 20px;
  border-radius: 12px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
}
.sub-mark {
  padding: 2px 4px;
  border-radius: 6px;
  cursor: pointer;
}
.sub-mark.active {
  box-shadow: 0 0 0 2px #1a73e8;
  animation: pulseMark 1.2s ease-out 1;
}
@keyframes pulseMark {
  0% { box-shadow: 0 0 0 6px rgba(26, 115, 232, 0.35); }
  100% { box-shadow: 0 0 0 2px #1a73e8; }
}
.tone-gm { background: #e8f0fe; color: #174ea6; }
.tone-sf { background: #e6f4ea; color: #137333; }
.tone-gf { background: #e4f7fb; color: #007b83; }
.tone-sm { background: #fef7e0; color: #b06000; }
.tone-empty { background: #f1f3f4; color: #3c4043; }
.sub-mark-badge {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
}

@media (max-width: 960px) {
  .sub-shell {
    height: auto;
    overflow: visible;
  }
  .diag-split,
  .dual-graph-grid,
  .compare-grid {
    grid-template-columns: 1fr;
  }
  .graph-stage {
    height: 360px;
  }
}
</style>
