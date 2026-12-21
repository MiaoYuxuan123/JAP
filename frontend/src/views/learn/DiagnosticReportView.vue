<template>
  <div class="mf-page" v-loading="loading">
    <RouterLink class="mf-ghost-btn" :to="origin.to">← {{ origin.label }}</RouterLink>
    <div v-if="loadError" role="alert" class="teaching-error">
      {{ loadError }} <el-button link type="primary" @click="loadReport">重新加载</el-button>
    </div>
    <template v-else-if="report.attemptId">
    <!-- 顶部成绩与版本切换横幅 -->
    <section class="mf-card report-hero">
      <div class="score-ring-box">
        <div class="score-circle" :class="{ high: report.totalScore >= 85 }">
          <strong>{{ report.totalScore ?? 0 }}</strong>
          <span>综合得分</span>
        </div>
      </div>

      <div class="report-hero-info">
        <div class="rh-badges">
          <span class="ver-badge">V{{ report.attemptNo }}</span>
          <span class="mode-chip">{{ modeLabel(report.trainingMode) }}</span>
          <span class="time-text">{{ report.submittedAt }}</span>
        </div>
        <h1>{{ report.caseTitle }} · 练习报告</h1>
        <p class="rh-sub">{{ report.subtitle }}</p>

        <div class="dim-pills">
          <span>要素与法源定性：<b>{{ report.elementScore }} 分</b></span>
          <span>关系与涵摄判断：<b>{{ report.relationScore }} 分</b></span>
          <span>论证图结构完整度：<b>{{ report.structureScore }} 分</b></span>
        </div>

        <!-- 多版本切换条（直观体现初稿 V1 → 订正稿 V2 迭代提升！） -->
        <div v-if="versions.length > 1" class="version-switcher">
          <span>历史版本</span>
          <button
            v-for="v in versions"
            :key="v.attemptId"
            type="button"
            class="ver-btn"
            :class="{ active: v.attemptId === report.attemptId }" :aria-pressed="v.attemptId === report.attemptId"
            @click="switchVersion(v)"
          >
            V{{ v.attemptNo }}（{{ v.totalScore }}分）
          </button>
        </div>
      </div>

      <div class="report-hero-actions">
        <button type="button" class="mf-btn-outline" @click="router.push({ path: `/learn/workbench/${report.caseCode}`, query: { ...reportContext(route.query), mode: 'XRAY' } })">
          查看说理透视镜
        </button>
        <button v-if="state.history" type="button" class="mf-btn-primary" @click="switchVersion(latest)">查看最新版本</button>
        <button v-else-if="state.canRevise" type="button" class="mf-btn-primary" @click="reviseWithDraft">订正错题</button>
        <button v-else-if="!teacher && state.complete" type="button" class="mf-btn-primary" @click="router.push('/learning/cases')">练习其他案例</button>
      </div>
    </section>

    <p v-if="state.history" class="version-note" role="status">{{ state.notice }}</p>

    <!-- 法学方法论智能纠偏卡 + 教师人工指导评语 -->
    <section class="diag-cards-grid" style="margin-top: 20px">
      <article
        v-for="(card, idx) in diff.diagnosticCards || []"
        :key="idx"
        class="mf-card diag-card"
        :class="card.level"
      >
        <span class="diag-cat">{{ card.category }}</span>
        <h3>{{ card.title }}</h3>
        <p>{{ card.advice }}</p>
      </article>

      <article v-if="report.teacherComment" class="mf-card diag-card teacher">
        <span class="diag-cat">教师批注</span>
        <h3>教师评语与修订指引</h3>
        <p>{{ report.teacherComment }}</p>
      </article>
    </section>

    <!-- 双论证图并排对比（我的论证图 vs 法学院标准论证图） -->
    <section ref="graphPanel" tabindex="-1" v-if="report.trainingMode !== 'ELEMENT_QUIZ'" class="mf-card" style="margin-top: 22px">
      <div class="dual-graph-head">
        <div>
          <h3 style="margin: 0; color: var(--mf-navy)">论证图对比</h3>
          <span style="font-size: 12.5px; color: var(--mf-muted)">选择下方的关系差异，查看图中对应的连线。</span>
        </div>
      </div>
      <div class="dual-graph-grid">
        <div class="graph-col">
          <header class="graph-col-head student">我的论证图（{{ (report.studentRelations || []).length }} 条关系）</header>
          <div class="dual-canvas-wrap">
            <GraphCanvas
              :propositions="report.studentPropositions || []"
              :relations="report.studentRelations || []"
              :active-relation-id="focusStudentRelId"
            />
          </div>
        </div>
        <div class="graph-col">
          <header class="graph-col-head gold">参考论证图（{{ (report.goldRelations || []).length }} 条关系）</header>
          <div class="dual-canvas-wrap">
            <GraphCanvas
              :propositions="report.goldPropositions || []"
              :relations="report.goldRelations || []"
              :active-relation-id="focusGoldRelId"
            />
          </div>
        </div>
      </div>
    </section>

    <!-- 四色差异明细（严格遵循法学院需求：绿=正确、红=错误、黄=遗漏、灰=多余） -->
    <section class="mf-card" style="margin-top: 22px">
      <div class="diff-toolbar">
        <div class="diff-tabs">
          <button type="button" class="pill-tab" :class="{ active: diffTab === 'props' }" @click="diffTab = 'props'">
            命题要素（{{ (diff.propositionDiffs || []).length }}）
          </button>
          <button
            v-if="report.trainingMode !== 'ELEMENT_QUIZ'"
            type="button"
            class="pill-tab"
            :class="{ active: diffTab === 'rels' }"
            @click="diffTab = 'rels'"
          >
            论证关系（{{ (diff.relationDiffs || []).length }}）
          </button>
        </div>

        <div class="four-color-legend">
          <button v-for="[key, label, tone] in statusOptions" :key="key" type="button" class="legend-chip"
            :class="[tone, { active: colorFilter === key }]" :aria-pressed="colorFilter === key"
            @click="toggleColor(key)">{{ label }} {{ key === 'ALL' ? currentItems.length : currentStats[key] || 0 }}</button>
        </div>
      </div>

      <!-- 要素四色比对列表 -->
      <p v-if="!(diffTab === 'props' ? visiblePropDiffs : visibleRelDiffs).length" role="status">
        {{ currentItems.length ? '当前筛选条件下没有记录。' : '本次练习没有此类记录。' }}
        <el-button v-if="currentItems.length" link type="primary" @click="colorFilter = 'ALL'">查看全部</el-button>
      </p>
      <div v-else-if="diffTab === 'props'" class="diff-items-list">
        <div
          v-for="(item, i) in visiblePropDiffs"
          :key="i"
          class="diff-row"
          :class="item.status"
        >
          <div class="diff-row-top">
            <span class="status-badge" :class="item.status">{{ statusLabel(item.status) }}</span>
            <strong>{{ item.goldPropId || item.studentPropId }}</strong>
            <span class="compare-tags">
              你的判断：<b>{{ item.studentTagName || '未提取/未标' }}</b>
              <template v-if="item.goldTag"> &nbsp;｜&nbsp; 参考标签：<b>{{ item.goldTagName }}</b></template>
            </span>
          </div>
          <p class="diff-quote">“{{ item.text }}”</p>
          <p class="diff-reason">{{ item.reason }}</p>
        </div>
      </div>

      <!-- 关系四色比对列表 -->
      <div v-else class="diff-items-list">
        <div
          v-for="(item, i) in visibleRelDiffs"
          :key="i"
          class="diff-row"
          :class="item.status"
          role="button" tabindex="0" style="cursor: pointer"
          @keydown.enter.prevent="focusRelRow(item)"
          @keydown.space.prevent="focusRelRow(item)"
          @click="focusRelRow(item)"
        >
          <div class="diff-row-top">
            <span class="status-badge" :class="item.status">{{ statusLabel(item.status) }}</span>
            <code v-if="item.studentFormula">我的连线：{{ item.studentRelId }} {{ item.studentFormula }}</code>
            <code v-if="item.goldFormula">参考连线：{{ item.goldRelId }} {{ item.goldFormula }}</code>
          </div>
          <p class="diff-reason">{{ item.reason }}</p>
        </div>
      </div>
    </section>
    </template>
  </div>
</template>

<script setup>
import { reportOrigin, reportContext, reportState } from '../../teaching/reportNavigation'
import { isTeacher } from '../../teaching/shared'
import { computed, ref, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import client from '../../api/client'
import GraphCanvas from '../../components/GraphCanvas.vue'

const route = useRoute()
const teacher = isTeacher()
const origin = computed(() => reportOrigin(route, teacher))
const router = useRouter()

const loading = ref(false)
const loadError = ref('')
const report = ref({})
const diffTab = ref('props')
const colorFilter = ref('ALL')
const focusStudentRelId = ref('')
const focusGoldRelId = ref('')

const diff = computed(() => report.value.diffReport || {})

const versions = computed(() => (report.value.versionHistory || [])
  .filter(v => v.trainingMode === report.value.trainingMode)
  .sort((a, b) => a.attemptNo - b.attemptNo))
const latest = computed(() => versions.value.at(-1) || report.value)
const state = computed(() => {
  const mode = report.value.trainingMode
  const hasErrors = rows => rows?.some(row => ['wrong', 'missing', 'extra'].includes(row.status))
  return reportState({
    version: report.value.attemptNo, latestVersion: latest.value.attemptNo,
    score: report.value.totalScore, latestScore: latest.value.totalScore, canRetry: !teacher,
    hasIssues: (mode !== 'RELATION_PUZZLE' && hasErrors(diff.value.propositionDiffs)) ||
      (mode !== 'ELEMENT_QUIZ' && hasErrors(diff.value.relationDiffs))
  })
})
function switchVersion(version) {
  router.push({ path: `/learn/report/${version.attemptId}`, query: reportContext(route.query) })
}

const statusOptions = [
  ['ALL', '全部', ''], ['wrong', '错误', 'red'], ['missing', '遗漏', 'yellow'],
  ['extra', '多余', 'gray'], ['correct', '正确', 'green']
]
const currentItems = computed(() => (diffTab.value === 'props' ? diff.value.propositionDiffs : diff.value.relationDiffs) || [])
const currentStats = computed(() =>
  diffTab.value === 'props' ? diff.value.propStats || {} : diff.value.relStats || {}
)

const visiblePropDiffs = computed(() => {
  const list = diff.value.propositionDiffs || []
  return colorFilter.value === 'ALL' ? list : list.filter((x) => x.status === colorFilter.value)
})

const visibleRelDiffs = computed(() => {
  const list = diff.value.relationDiffs || []
  return colorFilter.value === 'ALL' ? list : list.filter((x) => x.status === colorFilter.value)
})

function toggleColor(c) {
  colorFilter.value = colorFilter.value === c ? 'ALL' : c
}

function statusLabel(st) {
  return {
    correct: '正确项',
    wrong: '错误项',
    missing: '遗漏项',
    extra: '多余项'
  }[st] || st
}

function modeLabel(mode) {
  return {
    ELEMENT_QUIZ: 'Lv.1 要素定性快筛',
    RELATION_PUZZLE: 'Lv.2 论证逻辑拼图',
    FULL_GRAPH: 'Lv.3 全真独立解构'
  }[mode] || mode
}

const graphPanel = ref(null)
function focusRelRow(item) {
  graphPanel.value?.focus({ preventScroll: true })
  graphPanel.value?.scrollIntoView({ block: 'center' })
  focusStudentRelId.value = item.studentRelId || ''
  focusGoldRelId.value = item.goldRelId || ''
}

function reviseWithDraft() {
  if (!state.value.canRevise) return
  const code = report.value.caseCode
  router.push({
    path: `/learn/workbench/${code}`,
    query: { ...reportContext(route.query), revise: report.value.attemptId, mode: report.value.trainingMode || 'FULL_GRAPH' }
  })
}

async function loadReport() {
  loadError.value = ''
  loading.value = true
  try {
    const res = await client.get(`/training/attempts/${route.params.attemptId}`)
    report.value = res?.attemptId ? res : (res?.data?.data || res?.data || {})
    diffTab.value = report.value.trainingMode === 'RELATION_PUZZLE' ? 'rels' : 'props'
    colorFilter.value = 'ALL'
  } catch (e) {
    loadError.value = e.response?.data?.message || e.message || '加载报告失败'
  } finally {
    loading.value = false
  }
}

watch(diffTab, () => { colorFilter.value = 'ALL' })
onMounted(loadReport)
</script>

<style scoped>
.report-hero {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 26px;
  background: linear-gradient(125deg, #f0f6ff 0%, #ffffff 65%, #eef5ff 100%);
  border-color: #bdd5fb;
}
.score-circle {
  width: 108px;
  height: 108px;
  border-radius: 50%;
  border: 6px solid #f59e0b;
  background: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}
.score-circle.high {
  border-color: #10b981;
}
.score-circle strong {
  font-size: 32px;
  color: var(--mf-navy);
  line-height: 1;
}
.score-circle span {
  font-size: 11.5px;
  color: var(--mf-muted);
  margin-top: 4px;
}

.report-hero-info {
  flex: 1;
  min-width: 0;
}
.rh-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}
.ver-badge {
  background: #1769f5;
  color: #fff;
  padding: 2px 9px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 700;
}
.mode-chip {
  background: #e8f1ff;
  color: #175cd3;
  padding: 2px 9px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 700;
}
.time-text {
  font-size: 12px;
  color: var(--mf-muted);
}
.report-hero-info h1 {
  margin: 0 0 4px;
  font-family: "Mingfa Serif", "Songti SC", serif;
  font-size: 23px;
  color: var(--mf-navy);
}
.rh-sub {
  margin: 0 0 10px;
  font-size: 13.5px;
  color: #3b5378;
}
.dim-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  font-size: 13px;
  color: #334155;
}
.version-note { margin: 16px 0 0; padding: 12px 16px; background: #edf4ff; color: #214a80; border-radius: 12px; line-height: 1.6; }
.version-switcher {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: var(--mf-muted);
}
.ver-btn {
  border: 1px solid #cbd9ee;
  background: #fff;
  border-radius: 99px;
  padding: 3px 10px;
  font-size: 12px;
  cursor: pointer;
}
.ver-btn.active {
  background: var(--mf-navy);
  border-color: var(--mf-navy);
  color: #fff;
  font-weight: 700;
}
.report-hero-actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.diag-cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 16px;
}
.diag-card {
  border-left: 4px solid #3b82f6;
}
.diag-card.error { border-left-color: #ef4444; background: #fffafa; }
.diag-card.warning { border-left-color: #f59e0b; background: #fffdf7; }
.diag-card.success { border-left-color: #10b981; background: #f7fefa; }
.diag-card.teacher { border-left-color: #6366f1; background: #f8f9ff; }
.diag-cat {
  font-size: 11.5px;
  font-weight: 800;
  color: #475569;
  text-transform: uppercase;
}
.diag-card h3 {
  margin: 6px 0 8px;
  font-size: 16px;
  color: var(--mf-navy);
}
.diag-card p {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: #334155;
}

.dual-graph-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-top: 14px;
}
.graph-col {
  border: 1px solid var(--mf-border);
  border-radius: 12px;
  overflow: hidden;
}
.graph-col-head {
  padding: 9px 14px;
  font-size: 13px;
  font-weight: 700;
}
.graph-col-head.student { background: #eff6ff; color: #1d4ed8; }
.graph-col-head.gold { background: #ecfdf5; color: #047857; }
.dual-canvas-wrap {
  height: 330px;
  background: #fcfdff;
}

.diff-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 14px;
}
.diff-tabs {
  display: flex;
  gap: 6px;
  background: #edf3fc;
  padding: 4px;
  border-radius: 10px;
}
.pill-tab {
  border: 0;
  background: transparent;
  padding: 6px 14px;
  border-radius: 7px;
  font-size: 13px;
  font-weight: 700;
  color: #475569;
  cursor: pointer;
}
.pill-tab.active {
  background: #fff;
  color: var(--mf-primary-dark);
}
.four-color-legend {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.legend-chip {
  border: 1px solid #dbe4f0;
  background: #fff;
  border-radius: 99px;
  padding: 5px 12px;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
}
.legend-chip.active {
  box-shadow: 0 0 0 2px var(--mf-navy);
}

.diff-items-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.diff-row {
  padding: 12px 16px;
  border-radius: 11px;
  border: 1px solid transparent;
}
.diff-row.correct { background: var(--diff-correct-bg); border-color: var(--diff-correct-border); }
.diff-row.wrong { background: var(--diff-wrong-bg); border-color: var(--diff-wrong-border); }
.diff-row.missing { background: var(--diff-missing-bg); border-color: var(--diff-missing-border); }
.diff-row.extra { background: var(--diff-extra-bg); border-color: var(--diff-extra-border); }

.diff-row-top {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}
.status-badge {
  padding: 2px 8px;
  border-radius: 5px;
  font-size: 11.5px;
  font-weight: 800;
  color: #fff;
}
.status-badge.correct { background: #10b981; }
.status-badge.wrong { background: #ef4444; }
.status-badge.missing { background: #f59e0b; }
.status-badge.extra { background: #64748b; }

.compare-tags {
  font-size: 13px;
  color: #1e293b;
}
.diff-quote {
  margin: 4px 0;
  font-size: 13.5px;
  font-weight: 600;
  color: #0f172a;
}
.diff-reason {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: #334155;
}

@media (max-width: 980px) {
  .report-hero {
    flex-direction: column;
    align-items: flex-start;
  }
  .dual-graph-grid {
    grid-template-columns: 1fr;
  }
}
.diff-row, .rh-sub, .report-hero-info { overflow-wrap: anywhere; }
.legend-chip[aria-pressed="true"] { outline: 2px solid #1967d2; outline-offset: 1px; }
@media (max-width: 980px) {
  .report-hero { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: 12px; padding: 16px; }
  .report-hero-info { display: contents; }
  .score-circle { width: 74px; height: 74px; border-width: 4px; }
  .score-circle strong { font-size: 24px; }
  .rh-badges { gap: 6px; align-self: center; margin: 0; }
  .report-hero-info h1, .rh-sub, .dim-pills, .version-switcher, .report-hero-actions { grid-column: 1 / -1; margin: 0; }
  .report-hero-info h1 { font-size: 18px; line-height: 1.5; }
  .dim-pills { gap: 6px 16px; }
  .report-hero-actions, .diff-tabs, .four-color-legend { flex-direction: row; flex-wrap: wrap; gap: 8px; }
  .report-hero-actions button { flex: 1 1 auto; padding-inline: 8px; }
}
</style>
