<template>
  <div class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <h1 class="mf-page-title">素养画像</h1>
      <button type="button" class="mf-cta-btn" @click="router.push('/learning/cases')">
        前往案例学习 →
      </button>
    </div>

    <div v-if="profileError" role="alert" class="teaching-error">画像加载失败 <el-button link @click="loadProfile">重试</el-button></div>
    <div class="profile-grid">
      <!-- 左侧 SVG 四维能力雷达图 -->
      <section v-if="!profileError" class="mf-card radar-card">
        <h3>实训能力概览</h3>
        <div class="radar-svg-wrap">
          <svg viewBox="-26 0 332 260" class="radar-svg" aria-label="四维能力雷达图">
            <!-- 同心网格菱形 -->
            <polygon v-for="scale in [0.25, 0.5, 0.75, 1]" :key="scale" :points="diamondPoints(scale * 90)" class="radar-grid-poly" />
            <line x1="140" y1="35" x2="140" y2="215" class="radar-axis" />
            <line x1="50" y1="125" x2="230" y2="125" class="radar-axis" />
            <!-- 学生能力多边形 -->
            <polygon :points="studentPolygon" class="radar-data-poly" />
            <circle v-for="(pt, idx) in studentCoords" :key="idx" :cx="pt.x" :cy="pt.y" r="4.5" class="radar-dot" />
            <!-- 四维标签 -->
            <text x="140" y="20" text-anchor="middle" class="radar-label">要素与法源辨析 {{ scoreLabel('element') }}</text>
            <text x="234" y="118" text-anchor="start" class="radar-label">关系判断</text>
            <text x="234" y="132" text-anchor="start" class="radar-label">{{ scoreLabel('relation') }}</text>
            <text x="140" y="242" text-anchor="middle" class="radar-label">切分与结构 {{ scoreLabel('structure') }}</text>
            <text x="46" y="118" text-anchor="end" class="radar-label">综合均分</text>
            <text x="46" y="132" text-anchor="end" class="radar-label">{{ scoreLabel('evaluation') }}</text>
          </svg>
        </div>
        <p class="muted">各项按实际参与评分的作答取平均，综合均分取已有维度的平均值。专项复习不计入成绩。</p>
        <div class="radar-summary">
          <div><span>已练习案例</span><strong>{{ profile.completedCases || 0 }} / {{ profile.totalCases ?? 0 }} 篇</strong></div>
          <div><span>累计作答</span><strong>{{ profile.attemptCount || 0 }} 轮</strong></div>
        </div>
      </section>

      <section class="mf-card weaknesses">
        <h3>薄弱项分析</h3>
        <p class="muted">按教学任务和自主练习最新答卷中的待巩固题数排序</p>
        <div v-if="reviewError" class="teaching-error" role="alert">
          {{ reviewError }} <el-button link type="primary" @click="loadTopics">重试</el-button>
        </div>
        <p v-else-if="reviewBusy" role="status">正在分析答卷…</p>
        <p v-else-if="missingSource" role="alert" class="teaching-error">
          {{ missingSource }}暂时不可用，统计仅包含已加载的记录。
          <el-button link type="primary" @click="loadTopics">重试</el-button>
        </p>
        <template v-if="topics.length">
          <div v-for="topic in topics" :key="topic.key" class="weakness-row">
            <div>
              <strong>{{ topic.title }}</strong>
              <div class="meter"><span :style="{ width: topic.unpassedCount / topics[0].unpassedCount * 100 + '%' }"></span></div>
            </div>
            <span>{{ topic.unpassedCount }} 题</span>
            <RouterLink :to="{ path: '/learning/mistakes', query: { topic: topic.key } }"
              :aria-label="'专项复习：' + topic.title">专项复习 →</RouterLink>
          </div>
          <p class="suggestion">建议先复习「{{ topics[0].title }}」，还有 {{ topics[0].unpassedCount }} 题待巩固。</p>
        </template>
        <p v-else-if="!reviewBusy && !reviewError && !missingSource">暂无待巩固的错题，可尝试新的案例。</p>
        <p v-if="topics.length" class="muted">{{ advice[topics[0].key] }}</p>
        <RouterLink v-if="suggested" class="practice-link" :to="{
          path: '/learning/mistakes',
          query: { source: suggested.practice ? 'practice' : 'teaching', assignmentId: suggested.assignmentId,
            caseId: suggested.assignmentCaseId, topic: topics[0].key }
        }">{{ suggested.assignmentTitle }} · 复习《{{ suggested.caseTitle }}》（{{ suggested.count }} 题）→</RouterLink>
      </section>
    </div>

    <AbilityTrend v-if="!profileError" :rows="attempts" :initial-attempt="String(route.query.attempt || '')" @open="openAttemptDetail" />
    <PracticeMistakes ref="practiceReport" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { buildReviewDeck } from '../../teaching/diagnosticEngine'
import AbilityTrend from '../../teaching/AbilityTrend.vue'
import PracticeMistakes from '../../teaching/PracticeMistakes.vue'
import { loadReviewCenter } from '../../teaching/reviewSources'
import { useRequest } from '../../teaching/shared'
import client from '../../api/client'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const profile = ref({})
const attempts = ref([])
const rowKey = row => row.origin + '-' + row.id
const practiceReport = ref(null)
const advice = {
  segment: '先找到每句中的主体和行为，再对照标准片段检查是否把事实与结论划在了一起。',
  label: '先判断这句话描述了案件事实、一般规则还是裁判结论，再选择标签。',
  source: '圈出条文名称和引用依据，重点区分法律条文、司法解释与合同约定。',
  relation: '先找到结论，再逐一核对依据指向结论的方向，并检查是否需要组合多个前提。'
}
const topics = ref([])
const missingSource = ref('')
const suggested = computed(() => {
  const counts = new Map()
  for (const item of topics.value[0]?.items || []) {
    if (item.reviewPassed) continue
    const key = item.assignmentId + ':' + item.assignmentCaseId
    const row = counts.get(key) || { ...item, count: 0 }
    row.count++
    counts.set(key, row)
  }
  return [...counts.values()].sort((a, b) => b.count - a.count)[0]
})
const { busy: reviewBusy, error: reviewError, run } = useRequest()
function loadTopics() {
  return run(async () => {
    topics.value = []
    missingSource.value = ''
    const data = await loadReviewCenter()
    missingSource.value = data.missing
    topics.value = buildReviewDeck(data.cases, data.reviews).topics
      .filter(t => t.unpassedCount > 0)
      .sort((a, b) => b.unpassedCount - a.unpassedCount)
  })
}
onMounted(loadTopics)

function diamondPoints(r) {
  return `140,${125 - r} ${140 + r},125 140,${125 + r} ${140 - r},125`
}

function scoreLabel(key) {
  const count = key === 'evaluation' ? profile.value.attemptCount : profile.value[key + 'Samples']
  return count ? profile.value[key + 'Capability'] + '%' : '暂无数据'
}

const studentCoords = computed(() => {
  const e = ((profile.value.elementCapability || 0) / 100) * 90
  const rel = ((profile.value.relationCapability || 0) / 100) * 90
  const s = ((profile.value.structureCapability || 0) / 100) * 90
  const ev = ((profile.value.evaluationCapability || 0) / 100) * 90
  return [
    { x: 140, y: 125 - e },
    { x: 140 + rel, y: 125 },
    { x: 140, y: 125 + s },
    { x: 140 - ev, y: 125 }
  ]
})

const studentPolygon = computed(() => studentCoords.value.map((p) => `${p.x},${p.y}`).join(' '))

function openAttemptDetail(row) {
  if (row.origin === 'MATERIAL') return practiceReport.value.open(row.id)
  const path = row.origin === 'TEACHING' ? '/learning/submissions/' : '/learn/report/'
  router.push({ path: path + row.id, query: {
    from: 'profile', attempt: rowKey(row)
  } })
}

const profileError = ref(false)
async function loadProfile() {
  loading.value = true
  profileError.value = false
  try {
    const [res, history] = await Promise.all([client.get('/training/dashboard'), client.get('/teaching/practice/trend')])
    const data = res?.capabilityProfile ? res : (res?.data?.data || res?.data || {})
    profile.value = data.capabilityProfile || {}
    attempts.value = history
  } catch {
    profileError.value = true
  } finally {
    loading.value = false
  }
}
onMounted(loadProfile)
</script>

<style scoped>
.profile-grid {
  display: grid;
  grid-template-columns: 380px minmax(0, 1fr);
  gap: 20px;
}
.radar-card h3,
.weaknesses h3 {
  margin: 0;
  color: var(--mf-navy);
  font-size: 18px;
}
.radar-svg-wrap {
  display: flex;
  justify-content: center;
  margin: 12px 0;
}
.radar-svg {
  width: 100%;
  max-width: 320px;
}
.radar-grid-poly {
  fill: none;
  stroke: #dbe6f5;
  stroke-width: 1;
}
.radar-axis {
  stroke: #cbd9ec;
  stroke-dasharray: 3 3;
}
.radar-data-poly {
  fill: rgba(23, 105, 245, 0.2);
  stroke: #1769f5;
  stroke-width: 2.4;
}
.radar-dot {
  fill: #1769f5;
  stroke: #fff;
  stroke-width: 1.5;
}
.radar-label {
  font-size: 11px;
  font-weight: 700;
  fill: #243757;
}
.radar-summary {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid #edf2fa;
}
.radar-summary span {
  display: block;
  font-size: 12px;
  color: var(--mf-muted);
}
.radar-summary strong {
  font-size: 18px;
  color: var(--mf-navy);
}

.weakness-row { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; align-items: center; gap: 16px; padding: 14px 0; }
.weaknesses a { color: #1558bd; font-weight: 600; }
.meter { margin-top: 8px; background: #edf1f6; border-radius: 5px; }
.meter span { display: block; height: 6px; background: #4874c8; border-radius: inherit; }
.suggestion { padding: 14px; border-radius: 12px; color: #294577; background: #eff5ff; }
.practice-link { display: block; margin-top: 20px; }
@media (max-width: 980px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
</style>
