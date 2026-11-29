<template>
  <main class="mf-page" v-loading="loading">
    <!-- 顶部成绩与版本切换横幅 -->
    <section class="mf-card report-hero">
      <div class="score-ring-box">
        <div class="score-circle" :class="{ high: report.totalScore >= 85 }">
          <strong>{{ report.totalScore ?? 0 }}</strong>
          <span>综合契合度</span>
        </div>
      </div>

      <div class="report-hero-info">
        <div class="rh-badges">
          <span class="ver-badge">第 V{{ report.attemptNo }} 次提交</span>
          <span class="mode-chip">{{ modeLabel(report.trainingMode) }}</span>
          <span class="time-text">提交时间：{{ report.submittedAt }}</span>
        </div>
        <h2>《{{ report.caseTitle }}》专家标准图谱四色诊断报告</h2>
        <p class="rh-sub">{{ report.subtitle }}</p>

        <div class="dim-pills">
          <span>要素与法源定性：<b>{{ report.elementScore }} 分</b></span>
          <span>关系与涵摄判断：<b>{{ report.relationScore }} 分</b></span>
          <span>论证图结构完整度：<b>{{ report.structureScore }} 分</b></span>
        </div>

        <!-- 多版本切换条（直观体现初稿 V1 → 订正稿 V2 迭代提升！） -->
        <div v-if="report.versionHistory?.length > 1" class="version-switcher">
          <span>回看历次演进版本：</span>
          <button
            v-for="v in report.versionHistory"
            :key="v.attemptId"
            type="button"
            class="ver-btn"
            :class="{ active: v.attemptId === report.attemptId }"
            @click="router.push(`/learn/report/${v.attemptId}`)"
          >
            V{{ v.attemptNo }}（{{ v.totalScore }}分）
          </button>
        </div>
      </div>

      <div class="report-hero-actions">
        <button type="button" class="mf-btn-outline" @click="router.push({ path: `/learn/workbench/${report.caseCode}`, query: { mode: 'XRAY' } })">
          进入说理透视镜精读
        </button>
        <button type="button" class="mf-btn-primary" @click="reviseWithDraft">
          带当前草稿二次订正 →
        </button>
      </div>
    </section>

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
        <span class="diag-cat">👩‍🏫 授课教师针对性批注</span>
        <h3>教师评语与修订指引</h3>
        <p>{{ report.teacherComment }}</p>
      </article>
    </section>

    <!-- 双论证图并排对比（我的论证图 vs 法学院标准论证图） -->
    <section v-if="report.trainingMode !== 'ELEMENT_QUIZ'" class="mf-card" style="margin-top: 22px">
      <div class="dual-graph-head">
        <div>
          <h3 style="margin: 0; color: var(--mf-navy)">双论证拓扑图并排直观对比</h3>
          <span style="font-size: 12.5px; color: var(--mf-muted)">左侧为你构建的推理结构，右侧为南京大学法学院标准基准图谱（点击下方关系差异项可联动聚光）</span>
        </div>
      </div>
      <div class="dual-graph-grid">
        <div class="graph-col">
          <header class="graph-col-head student">我的提交论证图（{{ (report.studentRelations || []).length }} 条关系）</header>
          <div class="dual-canvas-wrap">
            <GraphCanvas
              :propositions="report.studentPropositions || []"
              :relations="report.studentRelations || []"
              :active-relation-id="focusStudentRelId"
            />
          </div>
        </div>
        <div class="graph-col">
          <header class="graph-col-head gold">法学院专家标准论证图（{{ (report.goldRelations || []).length }} 条关系）</header>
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
            命题要素四色比对（{{ (diff.propositionDiffs || []).length }}）
          </button>
          <button
            v-if="report.trainingMode !== 'ELEMENT_QUIZ'"
            type="button"
            class="pill-tab"
            :class="{ active: diffTab === 'rels' }"
            @click="diffTab = 'rels'"
          >
            论证关系四色比对（{{ (diff.relationDiffs || []).length }}）
          </button>
        </div>

        <div class="four-color-legend">
          <button type="button" class="legend-chip green" :class="{ active: colorFilter === 'correct' }" @click="toggleColor('correct')">
            🟢 正确项 {{ currentStats.correct || 0 }}
          </button>
          <button type="button" class="legend-chip red" :class="{ active: colorFilter === 'wrong' }" @click="toggleColor('wrong')">
            🔴 错误项 {{ currentStats.wrong || 0 }}
          </button>
          <button type="button" class="legend-chip yellow" :class="{ active: colorFilter === 'missing' }" @click="toggleColor('missing')">
            🟡 遗漏项 {{ currentStats.missing || 0 }}
          </button>
          <button type="button" class="legend-chip gray" :class="{ active: colorFilter === 'extra' }" @click="toggleColor('extra')">
            ⚪ 多余项 {{ currentStats.extra || 0 }}
          </button>
        </div>
      </div>

      <!-- 要素四色比对列表 -->
      <div v-if="diffTab === 'props'" class="diff-items-list">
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
              <template v-if="item.goldTag"> &nbsp;｜&nbsp; 专家基准：<b>{{ item.goldTagName }}</b></template>
            </span>
          </div>
          <p class="diff-quote">“{{ item.text }}”</p>
          <p class="diff-reason">💡 诊断说明：{{ item.reason }}</p>
        </div>
      </div>

      <!-- 关系四色比对列表 -->
      <div v-else class="diff-items-list">
        <div
          v-for="(item, i) in visibleRelDiffs"
          :key="i"
          class="diff-row"
          :class="item.status"
          style="cursor: pointer"
          @click="focusRelRow(item)"
        >
          <div class="diff-row-top">
            <span class="status-badge" :class="item.status">{{ statusLabel(item.status) }}</span>
            <code v-if="item.studentFormula">我的连线：{{ item.studentRelId }} {{ item.studentFormula }}</code>
            <code v-if="item.goldFormula">专家标准：{{ item.goldRelId }} {{ item.goldFormula }}</code>
          </div>
          <p class="diff-reason">💡 诊断说明：{{ item.reason }}（点击可在上方双图中高亮对应连接）</p>
        </div>
      </div>
    </section>
  </main>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import client from '../../api/client'
import GraphCanvas from '../../components/GraphCanvas.vue'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const report = ref({})
const diffTab = ref('props')
const colorFilter = ref('ALL')
const focusStudentRelId = ref('')
const focusGoldRelId = ref('')

const diff = computed(() => report.value.diffReport || {})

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

function focusRelRow(item) {
  focusStudentRelId.value = item.studentRelId || ''
  focusGoldRelId.value = item.goldRelId || ''
}

function reviseWithDraft() {
  const code = report.value.caseCode
  sessionStorage.setItem(
    `mingfa-revise-${code}`,
    JSON.stringify({
      propositions: report.value.studentPropositions || [],
      relations: report.value.studentRelations || []
    })
  )
  router.push({
    path: `/learn/workbench/${code}`,
    query: { mode: report.value.trainingMode || 'FULL_GRAPH' }
  })
}

async function loadReport() {
  loading.value = true
  try {
    const res = await client.get(`/training/attempts/${route.params.attemptId}`)
    report.value = res?.attemptId ? res : (res?.data?.data || res?.data || {})
    diffTab.value = report.value.trainingMode === 'RELATION_PUZZLE' ? 'rels' : 'props'
    colorFilter.value = 'ALL'
  } finally {
    loading.value = false
  }
}

watch(() => route.params.attemptId, loadReport, { immediate: true })
</script>

<style scoped>
.report-hero {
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
.report-hero-info h2 {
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
</style>
