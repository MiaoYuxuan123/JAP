<template>
  <div class="report-shell" v-loading="loading">
    <div class="report-top-nav">
      <RouterLink class="mf-ghost-btn report-back-btn" :to="origin.to">← {{ origin.label }}</RouterLink>
    </div>

    <div v-if="loadError" role="alert" class="teaching-error">
      {{ loadError }} <el-button link type="primary" @click="loadReport">重新加载</el-button>
    </div>

    <template v-else-if="report.attemptId">
      <!-- 顶部成绩与版本摘要卡（对齐 SubmissionView 现代 M3 风格） -->
      <header class="hub-card report-hero">
        <div class="report-hero-main">
          <div class="rh-badges">
            <span class="ver-badge">V{{ report.attemptNo }}</span>
            <span class="mode-chip">{{ modeLabel(report.trainingMode) }}</span>
            <span v-if="report.submittedAt" class="time-text">{{ report.submittedAt }}</span>
          </div>
          <h1 class="report-title">{{ report.caseTitle }}</h1>
          <p v-if="report.subtitle" class="rh-sub">{{ report.subtitle }}</p>

          <div v-if="visibleDimensions.length" class="dim-pills">
            <span v-for="dim in visibleDimensions" :key="dim.key" class="dim-chip">
              {{ dim.label }} <b>{{ dim.score }} 分</b>
            </span>
          </div>

          <div v-if="versions.length > 1" class="version-switcher">
            <span class="ver-label">历史版本</span>
            <button
              v-for="v in versions"
              :key="v.attemptId"
              type="button"
              class="ver-btn"
              :class="{ active: v.attemptId === report.attemptId }"
              :aria-pressed="v.attemptId === report.attemptId"
              @click="switchVersion(v)"
            >
              V{{ v.attemptNo }}（{{ v.totalScore }}分）
            </button>
          </div>
        </div>

        <div class="report-hero-right">
          <span
            class="score-pill"
            :class="{ high: (report.totalScore ?? 0) >= 85, warn: (report.totalScore ?? 0) < 60 }"
          >
            <strong>{{ report.totalScore ?? 0 }}</strong><small>分</small>
          </span>
          <div class="report-hero-actions">
            <button v-if="state.history" type="button" class="p-cta-btn" @click="switchVersion(latest)">查看最新版本</button>
            <button v-else-if="state.canRevise" type="button" class="p-cta-btn" @click="reviseWithDraft">订正错题</button>
            <button v-else-if="!teacher && state.complete" type="button" class="p-cta-btn" @click="router.push('/learning/cases')">练习其他案例</button>
          </div>
        </div>
      </header>

      <p v-if="state.history" class="version-note" role="status">{{ state.notice }}</p>

      <!-- 智能诊断提示与教师评语 -->
      <section v-if="(diff.diagnosticCards || []).length || report.teacherComment" class="diag-cards-grid">
        <article
          v-for="(card, idx) in diff.diagnosticCards || []"
          :key="idx"
          class="hub-card diag-card"
          :class="card.level"
        >
          <span class="diag-cat" :class="card.level">{{ card.category }}</span>
          <h3>{{ card.title }}</h3>
          <p>{{ card.advice }}</p>
        </article>

        <article v-if="report.teacherComment" class="hub-card diag-card teacher">
          <span class="diag-cat teacher">教师批注</span>
          <h3>教师评语与修订指引</h3>
          <p>{{ report.teacherComment }}</p>
        </article>
      </section>

      <!-- 双论证图并排对比 -->
      <section v-if="report.trainingMode !== 'ELEMENT_QUIZ'" ref="graphPanel" tabindex="-1" class="hub-card graph-section">
        <div class="section-head">
          <h2>论证图对比</h2>
          <span class="section-hint">点击下方关系明细可高亮图中对应连线</span>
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

      <!-- 逐项差异明细 -->
      <section class="hub-card diff-section">
        <div class="diff-toolbar">
          <div class="mf-lock-pills" role="tablist" aria-label="批改明细切换">
            <button
              type="button"
              class="mf-lock-pill"
              :class="{ active: diffTab === 'props' }"
              @click="diffTab = 'props'"
            >
              命题要素 <span class="mf-lock-count">{{ (diff.propositionDiffs || []).length }}</span>
            </button>
            <button
              v-if="report.trainingMode !== 'ELEMENT_QUIZ'"
              type="button"
              class="mf-lock-pill"
              :class="{ active: diffTab === 'rels' }"
              @click="diffTab = 'rels'"
            >
              论证关系 <span class="mf-lock-count">{{ (diff.relationDiffs || []).length }}</span>
            </button>
          </div>

          <div class="four-color-legend">
            <button
              v-for="[key, label, tone] in statusOptions"
              :key="key"
              type="button"
              class="legend-chip"
              :class="[tone, { active: colorFilter === key }]"
              :aria-pressed="colorFilter === key"
              @click="toggleColor(key)"
            >
              {{ label }} {{ key === 'ALL' ? currentItems.length : currentStats[key] || 0 }}
            </button>
          </div>
        </div>

        <p v-if="!(diffTab === 'props' ? visiblePropDiffs : visibleRelDiffs).length" class="diff-empty" role="status">
          {{ currentItems.length ? '当前筛选条件下没有记录。' : '本次练习没有此类记录。' }}
          <el-button v-if="currentItems.length" link type="primary" @click="colorFilter = 'ALL'">查看全部</el-button>
        </p>

        <div v-else-if="diffTab === 'props'" class="diff-items-list">
          <article
            v-for="(item, i) in visiblePropDiffs"
            :key="i"
            class="diff-row"
            :class="item.status"
          >
            <div class="diff-row-top">
              <span class="status-badge" :class="item.status">{{ statusLabel(item.status) }}</span>
              <strong class="diff-prop-id">{{ item.goldPropId || item.studentPropId }}</strong>
              <div class="compare-tags">
                <span class="compare-tag-pair">
                  <small>你的判断</small>
                  <span class="tonal-tag" :class="tagTone(item.studentTag || item.studentTagName)">
                    {{ item.studentTag || item.studentTagName || '未标注' }}
                  </span>
                </span>
                <template v-if="item.goldTag || item.goldTagName">
                  <span class="compare-arrow">→</span>
                  <span class="compare-tag-pair">
                    <small>参考标签</small>
                    <span class="tonal-tag" :class="tagTone(item.goldTag || item.goldTagName)">
                      {{ item.goldTag || item.goldTagName }}
                    </span>
                  </span>
                </template>
              </div>
            </div>
            <p class="diff-quote">“{{ item.text }}”</p>
            <p v-if="item.reason" class="diff-reason">{{ item.reason }}</p>
          </article>
        </div>

        <div v-else class="diff-items-list">
          <article
            v-for="(item, i) in visibleRelDiffs"
            :key="i"
            class="diff-row is-clickable"
            :class="item.status"
            role="button"
            tabindex="0"
            @keydown.enter.prevent="focusRelRow(item)"
            @keydown.space.prevent="focusRelRow(item)"
            @click="focusRelRow(item)"
          >
            <div class="diff-row-top">
              <span class="status-badge" :class="item.status">{{ statusLabel(item.status) }}</span>
              <code v-if="item.studentFormula" class="diff-formula">我的连线：{{ item.studentRelId }} {{ item.studentFormula }}</code>
              <code v-if="item.goldFormula" class="diff-formula is-gold">参考连线：{{ item.goldRelId }} {{ item.goldFormula }}</code>
            </div>
            <p v-if="item.reason" class="diff-reason">{{ item.reason }}</p>
          </article>
        </div>
      </section>
    </template>
  </div>
</template>

<script setup>
import { reportOrigin, reportContext, reportState } from '../../teaching/reportNavigation'
import { isTeacher, tagTone } from '../../teaching/shared'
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

// 按当前练习模式只展示实际参与评分的维度，避免 Lv.1 显示无意义的 0 分项
const visibleDimensions = computed(() => {
  const mode = report.value.trainingMode
  if (mode === 'ELEMENT_QUIZ') {
    return [{ key: 'element', label: '要素定性', score: report.value.elementScore ?? 0 }]
  }
  if (mode === 'RELATION_PUZZLE') {
    return [
      { key: 'relation', label: '关系与涵摄', score: report.value.relationScore ?? 0 },
      { key: 'structure', label: '论证图结构', score: report.value.structureScore ?? 0 }
    ]
  }
  return [
    { key: 'element', label: '要素定性', score: report.value.elementScore ?? 0 },
    { key: 'relation', label: '关系与涵摄', score: report.value.relationScore ?? 0 },
    { key: 'structure', label: '论证图结构', score: report.value.structureScore ?? 0 }
  ]
})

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
    correct: '正确',
    wrong: '错误',
    missing: '遗漏',
    extra: '多余'
  }[st] || st
}

function modeLabel(mode) {
  return {
    ELEMENT_QUIZ: 'Lv.1 要素定性',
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
.report-shell {
  max-width: 1140px;
  margin: 0 auto;
  padding: 4px 0 36px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.report-top-nav {
  display: flex;
  align-items: center;
}

.report-back-btn {
  text-decoration: none;
}

.hub-card {
  background: #ffffff;
  border: 1px solid #dfe3e8;
  border-radius: 18px;
  padding: 20px 24px;
}

/* 顶部摘要卡（对齐 SubmissionView） */
.report-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
}

.report-hero-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rh-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.ver-badge {
  background: #1a73e8;
  color: #ffffff;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 700;
}

.mode-chip {
  background: #e8f0fe;
  color: #1967d2;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
}

.time-text {
  font-size: 12.5px;
  color: #5f6368;
}

.report-title {
  margin: 0;
  font-family: var(--g-font);
  font-size: 21px;
  font-weight: 600;
  color: #1f1f1f;
  line-height: 1.35;
}

.rh-sub {
  margin: 0;
  font-size: 13px;
  color: #5f6368;
  line-height: 1.5;
}

.dim-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 2px;
}

.dim-chip {
  font-size: 12.5px;
  color: #3c4043;
  background: #f8fafc;
  border: 1px solid #e8eaed;
  padding: 3px 10px;
  border-radius: 999px;
}

.dim-chip b {
  color: #1f1f1f;
  margin-left: 3px;
}

.version-switcher {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 2px;
}

.ver-label {
  font-size: 12px;
  color: #5f6368;
}

.ver-btn {
  border: 1px solid #dadce0;
  background: #ffffff;
  color: #3c4043;
  border-radius: 999px;
  padding: 3px 11px;
  font-size: 12px;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.ver-btn:hover {
  border-color: #aecbfa;
  color: #1967d2;
}

.ver-btn.active {
  background: #e8f0fe;
  border-color: #1a73e8;
  color: #1967d2;
  font-weight: 600;
}

.report-hero-right {
  flex: none;
  display: flex;
  align-items: center;
  gap: 14px;
}

.score-pill {
  display: inline-flex;
  align-items: baseline;
  gap: 2px;
  padding: 8px 16px;
  border-radius: 14px;
  background: #e8f0fe;
  color: #1967d2;
}

.score-pill strong {
  font-size: 28px;
  font-weight: 700;
  line-height: 1;
}

.score-pill small {
  font-size: 12.5px;
  font-weight: 600;
}

.score-pill.high {
  background: #e6f4ea;
  color: #137333;
}

.score-pill.warn {
  background: #fce8e6;
  color: #b3261e;
}

.report-hero-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.p-cta-btn {
  height: 36px;
  padding: 0 18px;
  border: 0;
  border-radius: 999px;
  background: #1a73e8;
  color: #ffffff;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.p-cta-btn:hover {
  background: #1557b0;
}

.version-note {
  margin: 0;
  padding: 10px 14px;
  background: #eef4fe;
  color: #174ea6;
  border-radius: 12px;
  font-size: 13px;
  line-height: 1.55;
}

/* 诊断卡片 */
.diag-cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
  gap: 14px;
}

.diag-card {
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.diag-cat {
  align-self: flex-start;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #1967d2;
}

.diag-cat.error { background: #fce8e6; color: #b3261e; }
.diag-cat.warning { background: #fef7e0; color: #b06000; }
.diag-cat.success { background: #e6f4ea; color: #137333; }
.diag-cat.teacher { background: #f3e8fd; color: #8430ce; }

.diag-card h3 {
  margin: 2px 0 0;
  font-size: 15px;
  font-weight: 600;
  color: #1f1f1f;
}

.diag-card p {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: #5f6368;
}

/* 图谱对比 */
.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.section-head h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #1f1f1f;
}

.section-hint {
  font-size: 12.5px;
  color: #5f6368;
}

.dual-graph-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

.graph-col {
  border: 1px solid #e8eaed;
  border-radius: 14px;
  overflow: hidden;
}

.graph-col-head {
  padding: 9px 14px;
  font-size: 13px;
  font-weight: 600;
}

.graph-col-head.student { background: #eef4fe; color: #1967d2; }
.graph-col-head.gold { background: #e6f4ea; color: #137333; }

.dual-canvas-wrap {
  height: 330px;
  background: #fafbfc;
}

/* 逐项明细 */
.diff-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.four-color-legend {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.legend-chip {
  border: 1px solid #e0e3e7;
  background: #ffffff;
  color: #3c4043;
  border-radius: 999px;
  padding: 4px 12px;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.legend-chip.active {
  background: #e8f0fe;
  border-color: #1a73e8;
  color: #1967d2;
  font-weight: 600;
}

.legend-chip.red.active { background: #fce8e6; border-color: #d93025; color: #b3261e; }
.legend-chip.yellow.active { background: #fef7e0; border-color: #e37400; color: #b06000; }
.legend-chip.green.active { background: #e6f4ea; border-color: #1e8e3e; color: #137333; }
.legend-chip.gray.active { background: #f1f5f9; border-color: #64748b; color: #475569; }

.diff-empty {
  margin: 0;
  padding: 20px 0;
  text-align: center;
  color: #5f6368;
  font-size: 13.5px;
}

.diff-items-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.diff-row {
  padding: 14px 16px;
  border-radius: 12px;
  background: #ffffff;
  border: 1px solid #e8eaed;
  border-left: 3.5px solid #dadce0;
  overflow-wrap: anywhere;
}

.diff-row.correct { border-left-color: #1e8e3e; }
.diff-row.wrong { border-left-color: #d93025; background: #fffcfc; }
.diff-row.missing { border-left-color: #e37400; background: #fffdf8; }
.diff-row.extra { border-left-color: #64748b; background: #fafbfc; }

.diff-row.is-clickable {
  cursor: pointer;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.diff-row.is-clickable:hover {
  box-shadow: 0 2px 10px rgba(15, 23, 42, 0.06);
}

.diff-row-top {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}

.status-badge {
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
}

.status-badge.correct { background: #e6f4ea; color: #137333; }
.status-badge.wrong { background: #fce8e6; color: #b3261e; }
.status-badge.missing { background: #fef7e0; color: #b06000; }
.status-badge.extra { background: #e2e8f0; color: #475569; }

.diff-prop-id {
  font-size: 13px;
  color: #1f1f1f;
}

.compare-tags {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.compare-tag-pair {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.compare-tag-pair small {
  font-size: 12px;
  color: #5f6368;
}

.compare-arrow {
  color: #9aa0a6;
  font-size: 12px;
}

.diff-formula {
  font-size: 12.5px;
  padding: 2px 8px;
  border-radius: 6px;
  background: #f1f5f9;
  color: #1e293b;
}

.diff-formula.is-gold {
  background: #e6f4ea;
  color: #137333;
}

.diff-quote {
  margin: 4px 0 0;
  font-size: 14px;
  font-weight: 500;
  color: #202124;
  line-height: 1.6;
}

.diff-reason {
  margin: 6px 0 0;
  font-size: 12.5px;
  color: #5f6368;
  line-height: 1.55;
}

@media (max-width: 900px) {
  .report-hero {
    flex-direction: column;
    align-items: flex-start;
  }
  .report-hero-right {
    width: 100%;
    justify-content: space-between;
  }
  .dual-graph-grid {
    grid-template-columns: 1fr;
  }
}
</style>
