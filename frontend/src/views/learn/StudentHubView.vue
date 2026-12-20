<template>
  <main class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <h1 class="mf-page-title">历史实训记录</h1>
      <RouterLink to="/learning/cases?tab=history">返回练习记录 →</RouterLink>
    </div>
    <!-- 顶部主推实训横幅（吸收 HCI/JAP 原型视觉并注入真实法学院案例进度） -->
    <div class="hub-hero-grid">
      <section class="mf-card hero-main-card">
        <div class="hero-art-box">
          <CaseIllustration />
        </div>
        <div v-if="heroCase" class="hero-body">
          <span class="hero-eyebrow">推荐下一步实训 · {{ heroCase?.category || '真实裁判文书解构' }}</span>
          <h2>{{ heroCase.title }}</h2>
          <p class="hero-goal">
            <strong>训练目标：</strong>{{ heroCase.learningGoal }}
          </p>
          <div class="hero-meta-row">
            <span class="mf-badge" :class="diffClass(heroCase?.difficulty)">难度：{{ heroCase?.difficulty || '基础' }}</span>
            <span>{{ heroCase?.propositionCount || 11 }} 个标准要素 · {{ heroCase?.relationCount || 7 }} 条逻辑关系</span>
            <span>预计约 {{ heroCase?.estimatedMinutes || 15 }} 分钟</span>
          </div>
          <div class="hero-actions">
            <button type="button" class="mf-btn-outline" @click="openWorkbench(heroCase.caseCode, 'XRAY')">
              <Eye :size="16" /> 先看说理透视范例
            </button>
            <button type="button" class="mf-btn-primary" @click="openWorkbench(heroCase.caseCode, recommendedMode(heroCase))">
              开始阶梯闯关 <ArrowRight :size="16" />
            </button>
          </div>
        </div>
        <div v-else-if="!loading" class="hero-body">
          <h2>{{ cases.length ? '已练习全部内置案例' : '暂无内置案例' }}</h2>
          <RouterLink class="mf-btn-outline" to="/learning/cases">浏览其他案例</RouterLink>
        </div>
      </section>

      <!-- 右侧：最新教师反馈 / 智能诊断速览卡 -->
      <section class="mf-card hero-feedback-card">
        <div class="feedback-head">
          <div class="feedback-title-wrap">
            <MessageSquareQuote :size="20" class="accent-amber" />
            <h3>最新诊断与教师评语</h3>
          </div>
          <span v-if="latestAttempt" class="score-chip">{{ latestAttempt.totalScore }} 分</span>
        </div>

        <template v-if="latestAttempt">
          <p class="fb-case-name">
            《{{ latestAttempt.caseTitle }}》 · 第 V{{ latestAttempt.attemptNo }} 稿（{{ modeLabel(latestAttempt.trainingMode) }}）
          </p>
          <blockquote class="fb-quote">
            {{ latestAttempt.teacherComment || latestAttempt.reflectionNote || '系统已完成标准论证图四色比对诊断。' }}
          </blockquote>
          <div class="fb-footer">
            <span class="fb-time">{{ latestAttempt.submittedAt }}</span>
            <button type="button" class="mf-btn-outline" @click="router.push(`/learn/report/${latestAttempt.attemptId}?from=history`)">
              查看四色对标报告 <ArrowRight :size="15" />
            </button>
          </div>
        </template>
        <div v-else class="fb-empty">
          <p>尚未提交实训作品</p>
          <button type="button" class="mf-btn-outline" @click="openWorkbench('CASE-01', 'ELEMENT_QUIZ')">
            5 分钟体验要素定性快筛 →
          </button>
        </div>
      </section>
    </div>

    <!-- 四维法律素养快照条 -->
    <section class="capability-strip mf-card">
      <div class="cap-summary">
        <strong>我的法律论证素养进展</strong>
        <span>已解构 <b>{{ profile.completedCases || 0 }}</b> / {{ profile.totalCases || 8 }} 篇法学院标准案例 · 累计实训 <b>{{ profile.attemptCount || 0 }}</b> 次</span>
      </div>
      <div class="cap-bars">
        <div v-for="dim in capabilityDims" :key="dim.label" class="cap-bar-item">
          <div class="cap-bar-top">
            <span>{{ dim.label }}</span>
            <strong>{{ dim.value }}%</strong>
          </div>
          <div class="cap-track"><span :style="{ width: `${dim.value}%`, background: dim.color }"></span></div>
        </div>
      </div>
      <button type="button" class="mf-btn-outline" @click="router.push('/learn/profile')">
        查看素养画像
      </button>
      <button type="button" class="mf-btn-outline" @click="router.push('/learn/guide')">
        查看标注指南
      </button>
    </section>

    <!-- 课堂实训任务列表 -->
    <section style="margin-top: 28px">
      <div class="mf-section-header">
        <div>
          <h2 class="mf-section-title">课程能力训练任务</h2>
        </div>
        <div class="filter-pills">
          <button
            v-for="tab in ['全部', '待实训', '已完成']"
            :key="tab"
            type="button"
            class="pill-tab"
            :class="{ active: taskFilter === tab }"
            @click="taskFilter = tab"
          >
            {{ tab }}
          </button>
        </div>
      </div>

      <div class="task-cards-grid">
        <article v-for="t in visibleTasks" :key="t.id" class="mf-card training-task-card">
          <div class="tt-top">
            <span class="mode-tag" :class="t.trainingMode.toLowerCase()">{{ modeLabel(t.trainingMode) }}</span>
            <span class="status-pill" :class="{ done: t.attemptCount > 0 }">
              {{ t.attemptCount > 0 ? `最新 ${t.latestScore} 分 · 已练 ${t.attemptCount} 次` : '待完成' }}
            </span>
          </div>
          <h3>{{ t.title }}</h3>
          <p class="tt-desc">{{ t.description }}</p>
          <div class="tt-case-line">
            <BookOpen :size="15" />
            <span>依托文书：《{{ t.caseTitle }}》（{{ t.propositionCount }} 要素 / {{ t.relationCount }} 关系）</span>
          </div>
          <div class="tt-bottom">
            <span class="tt-deadline">截止：{{ t.deadline }}</span>
            <div class="tt-actions">
              <button
                v-if="t.latestAttemptId"
                type="button"
                class="mf-btn-outline"
                @click="router.push(`/learn/report/${t.latestAttemptId}?from=history`)"
              >
                查看最新报告
              </button>
              <button
                type="button"
                class="mf-btn-primary"
                v-if="!t.attemptCount || (t.allowRetry && !isFullScore(t.latestScore))"
                @click="openWorkbench(t.caseCode, t.trainingMode, t.id)"
              >
                {{ t.attemptCount > 0 ? '再次挑战' : '进入实训' }}
              </button>
            </div>
          </div>
        </article>
      </div>
    </section>

    <!-- 初稿 → 诊断 → 修订稿 进步轨迹回看 -->
    <section v-if="attempts.length" style="margin-top: 32px">
      <div class="mf-section-header">
        <div>
          <h2 class="mf-section-title">近期实训记录</h2>
        </div>
      </div>
      <div class="attempts-list mf-card">
        <div v-for="a in attempts.slice(0, 5)" :key="a.attemptId" class="attempt-row">
          <div class="attempt-main">
            <span class="version-pill">V{{ a.attemptNo }}</span>
            <div>
              <strong>{{ a.caseTitle }}</strong>
              <span class="attempt-sub">{{ modeLabel(a.trainingMode) }} · 提交于 {{ a.submittedAt }}</span>
            </div>
          </div>
          <div class="attempt-metrics">
            <span>要素 <b>{{ a.elementScore }}</b></span>
            <span>关系 <b>{{ a.relationScore }}</b></span>
            <span>结构 <b>{{ a.structureScore }}</b></span>
            <span class="total-badge" :class="{ high: a.totalScore >= 85 }">总评 {{ a.totalScore }} 分</span>
          </div>
          <button type="button" class="mf-btn-outline" @click="router.push(`/learn/report/${a.attemptId}?from=history`)">
            查看四色比对 →
          </button>
        </div>
      </div>
    </section>
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, BookOpen, Eye, MessageSquareQuote } from 'lucide-vue-next'
import client from '../../api/client'
import { isFullScore } from '../../teaching/reportNavigation'
import CaseIllustration from '../../mingfa-ui/CaseIllustration.vue'

const router = useRouter()
const loading = ref(false)
const cases = ref([])
const tasks = ref([])
const attempts = ref([])
const profile = ref({})
const taskFilter = ref('全部')

const heroCase = computed(() => cases.value.find(c => !c.userAttemptCount))

const latestAttempt = computed(() => attempts.value[0] || null)

const visibleTasks = computed(() => {
  if (taskFilter.value === '待实训') return tasks.value.filter((t) => !t.attemptCount)
  if (taskFilter.value === '已完成') return tasks.value.filter((t) => t.attemptCount > 0)
  return tasks.value
})

const capabilityDims = computed(() => [
  { label: '要素与法源辨析', value: profile.value.elementCapability || 0, color: '#1769f5' },
  { label: '涵摄与支持判断', value: profile.value.relationCapability || 0, color: '#0d9488' },
  { label: '论证图结构建构', value: profile.value.structureCapability || 0, color: '#6366f1' },
  { label: '抗辩与缺陷审视', value: profile.value.evaluationCapability || 0, color: '#ea580c' }
])

function modeLabel(mode) {
  const map = {
    XRAY: '说理透视精读',
    ELEMENT_QUIZ: 'Lv.1 要素定性快筛',
    RELATION_PUZZLE: 'Lv.2 论证逻辑拼图',
    FULL_GRAPH: 'Lv.3 全真独立解构'
  }
  return map[mode] || mode
}

function diffClass(diff) {
  if (diff === '基础') return 'basic'
  if (diff === '中级') return 'medium'
  return 'advanced'
}

function recommendedMode(c) {
  if (!c) return 'ELEMENT_QUIZ'
  if (c.difficulty === '基础') return 'ELEMENT_QUIZ'
  if (c.difficulty === '中级') return 'RELATION_PUZZLE'
  return 'FULL_GRAPH'
}

function openWorkbench(caseCode, mode, taskId = '') {
  const query = { mode, from: 'history' }
  if (taskId) query.taskId = taskId
  router.push({ path: `/learn/workbench/${caseCode}`, query })
}

onMounted(async () => {
  loading.value = true
  try {
    const res = await client.get('/training/dashboard')
    const data = res?.cases ? res : (res?.data?.data || res?.data || {})
    cases.value = data.cases || []
    tasks.value = data.tasks || []
    attempts.value = (data.myAttempts || []).filter(row => row.source !== 'TEACHING')
    profile.value = data.capabilityProfile || {}
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.hub-hero-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(320px, 1fr);
  gap: 20px;
}
.hero-main-card {
  display: flex;
  align-items: center;
  gap: 24px;
  background: linear-gradient(135deg, #eef5ff 0%, #ffffff 62%, #ebf3ff 100%);
  border-color: #b8d2fb;
}
.hero-art-box {
  width: 148px;
  height: 162px;
  flex-shrink: 0;
}
.hero-body {
  min-width: 0;
  flex: 1;
}
.hero-eyebrow {
  display: inline-block;
  padding: 4px 11px;
  border-radius: 7px;
  background: #1769f5;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
}
.hero-body h2 {
  font-family: "Mingfa Serif", "Songti SC", serif;
  font-size: 27px;
  color: var(--mf-navy);
  margin: 12px 0 10px;
}
.hero-goal {
  margin: 0 0 12px;
  font-size: 14px;
  line-height: 1.6;
  color: #334669;
}
.hero-meta-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
  font-size: 13px;
  color: var(--mf-muted);
  margin-bottom: 16px;
}
.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.hero-feedback-card {
  display: flex;
  flex-direction: column;
}
.feedback-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.feedback-title-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}
.feedback-title-wrap h3 {
  margin: 0;
  font-size: 17px;
  color: var(--mf-navy);
}
.accent-amber {
  color: #e07c24;
}
.score-chip {
  padding: 3px 10px;
  border-radius: 999px;
  background: #ecfdf5;
  color: #047857;
  font-weight: 800;
  font-size: 13px;
}
.fb-case-name {
  font-size: 13px;
  color: var(--mf-muted);
  margin: 12px 0 8px;
}
.fb-quote {
  margin: 0;
  padding: 12px 14px;
  border-radius: 10px;
  background: #f6f9fe;
  border-left: 3px solid #f59e0b;
  font-size: 13.5px;
  line-height: 1.65;
  color: #2d3e5e;
}
.fb-footer {
  margin-top: auto;
  padding-top: 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.fb-time {
  font-size: 12px;
  color: #8796af;
}
.fb-empty {
  margin-top: 14px;
  color: var(--mf-muted);
  font-size: 13.5px;
  line-height: 1.65;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.capability-strip {
  margin-top: 20px;
  display: flex;
  align-items: center;
  gap: 28px;
  flex-wrap: wrap;
}
.cap-summary {
  min-width: 220px;
}
.cap-summary strong {
  display: block;
  font-size: 16px;
  color: var(--mf-navy);
  margin-bottom: 4px;
}
.cap-summary span {
  font-size: 13px;
  color: var(--mf-muted);
}
.cap-bars {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(4, minmax(120px, 1fr));
  gap: 16px;
}
.cap-bar-top {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
  color: #3a4c6b;
  margin-bottom: 6px;
}
.cap-track {
  height: 8px;
  background: #e6eef9;
  border-radius: 99px;
  overflow: hidden;
}
.cap-track span {
  display: block;
  height: 100%;
  border-radius: 99px;
}

.filter-pills {
  display: flex;
  gap: 6px;
  background: #e9f0fb;
  padding: 4px;
  border-radius: 10px;
}
.pill-tab {
  border: 0;
  background: transparent;
  padding: 6px 14px;
  border-radius: 7px;
  font-size: 13px;
  font-weight: 600;
  color: #4b5d7b;
  cursor: pointer;
}
.pill-tab.active {
  background: #fff;
  color: var(--mf-primary-dark);
  box-shadow: 0 2px 6px rgba(16, 29, 67, 0.08);
}

.task-cards-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 18px;
}
.training-task-card {
  display: flex;
  flex-direction: column;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}
.training-task-card:hover {
  border-color: #93bbf9;
  box-shadow: var(--mf-shadow-md);
}
.tt-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.mode-tag {
  padding: 4px 10px;
  border-radius: 7px;
  font-size: 12px;
  font-weight: 700;
}
.mode-tag.element_quiz { background: #e8f3ff; color: #155eef; }
.mode-tag.relation_puzzle { background: #ecfdf5; color: #047857; }
.mode-tag.full_graph { background: #fff4e8; color: #c2510c; }
.status-pill {
  font-size: 12.5px;
  color: #64748b;
  font-weight: 600;
}
.status-pill.done {
  color: #059669;
}
.training-task-card h3 {
  margin: 0 0 8px;
  font-size: 18px;
  color: var(--mf-navy);
}
.tt-desc {
  margin: 0 0 14px;
  font-size: 13.5px;
  color: #4c5d7a;
  line-height: 1.6;
}
.tt-case-line {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 8px 11px;
  border-radius: 8px;
  background: #f6f9ff;
  font-size: 12.5px;
  color: #36507d;
  margin-bottom: 16px;
}
.tt-bottom {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.tt-deadline {
  font-size: 12.5px;
  color: #7b8ba6;
}
.tt-actions {
  display: flex;
  gap: 8px;
}

.attempts-list {
  padding: 8px 20px;
}
.attempt-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 0;
  border-bottom: 1px solid #eef2f9;
}
.attempt-row:last-child {
  border-bottom: 0;
}
.attempt-main {
  display: flex;
  align-items: center;
  gap: 12px;
}
.version-pill {
  padding: 4px 10px;
  border-radius: 8px;
  background: #eaf2ff;
  color: #155eef;
  font-weight: 800;
  font-size: 13px;
}
.attempt-main strong {
  display: block;
  color: var(--mf-navy);
  font-size: 15px;
}
.attempt-sub {
  font-size: 12.5px;
  color: var(--mf-muted);
}
.attempt-metrics {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: #4c5d7a;
}
.total-badge {
  padding: 4px 10px;
  border-radius: 99px;
  background: #fff7ed;
  color: #c2410c;
  font-weight: 700;
}
.total-badge.high {
  background: #ecfdf5;
  color: #047857;
}

@media (max-width: 1100px) {
  .hub-hero-grid,
  .task-cards-grid {
    grid-template-columns: 1fr;
  }
  .cap-bars {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
