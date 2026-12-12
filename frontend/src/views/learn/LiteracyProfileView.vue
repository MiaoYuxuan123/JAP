<template>
  <main class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <h1 class="mf-page-title">素养画像</h1>
      <button type="button" class="mf-cta-btn" @click="router.push('/learning/cases')">
        前往案例库继续实训 →
      </button>
    </div>

    <div class="profile-grid">
      <!-- 左侧 SVG 四维能力雷达图 -->
      <section class="mf-card radar-card">
        <h3>四维法律思维能力雷达</h3>
        <div class="radar-svg-wrap">
          <svg viewBox="0 0 280 260" class="radar-svg" aria-label="四维能力雷达图">
            <!-- 同心网格菱形 -->
            <polygon v-for="scale in [0.25, 0.5, 0.75, 1]" :key="scale" :points="diamondPoints(scale * 90)" class="radar-grid-poly" />
            <line x1="140" y1="35" x2="140" y2="215" class="radar-axis" />
            <line x1="50" y1="125" x2="230" y2="125" class="radar-axis" />
            <!-- 学生能力多边形 -->
            <polygon :points="studentPolygon" class="radar-data-poly" />
            <circle v-for="(pt, idx) in studentCoords" :key="idx" :cx="pt.x" :cy="pt.y" r="4.5" class="radar-dot" />
            <!-- 四维标签 -->
            <text x="140" y="20" text-anchor="middle" class="radar-label">要素与法源辨析 {{ profile.elementCapability || 0 }}%</text>
            <text x="234" y="118" text-anchor="start" class="radar-label">涵摄判断</text>
            <text x="234" y="132" text-anchor="start" class="radar-label">{{ profile.relationCapability || 0 }}%</text>
            <text x="140" y="242" text-anchor="middle" class="radar-label">图谱建构 {{ profile.structureCapability || 0 }}%</text>
            <text x="46" y="118" text-anchor="end" class="radar-label">抗辩审视</text>
            <text x="46" y="132" text-anchor="end" class="radar-label">{{ profile.evaluationCapability || 0 }}%</text>
          </svg>
        </div>
        <div class="radar-summary">
          <div><span>已解构权威文书</span><strong>{{ profile.completedCases || 0 }} / {{ profile.totalCases || 8 }} 篇</strong></div>
          <div><span>累计提交与订正</span><strong>{{ profile.attemptCount || 0 }} 轮</strong></div>
        </div>
      </section>

      <!-- 右侧：高频易混概念错题复盘本 -->
      <section class="mf-card mistakes-card">
        <div class="mistakes-head">
          <h3>易混法律概念与法源错题本</h3>
        </div>

        <div v-if="mistakes.length" class="mistake-list">
          <article v-for="(mk, idx) in mistakes" :key="idx" class="mistake-item">
            <div class="mk-top">
              <span class="mk-case">《{{ mk.caseTitle }}》 · {{ mk.goldPropId }}</span>
              <div class="mk-tags">
                <span class="wrong-chip">你标为：{{ mk.studentTag }}</span>
                <span>→</span>
                <span class="gold-chip">标准：{{ mk.goldTag }}</span>
              </div>
            </div>
            <p class="mk-quote">“{{ mk.text }}”</p>
            <p class="mk-explain">{{ mk.explanation }}</p>
            <div class="mk-actions">
              <button v-if="mk.source === 'TEACHING' && mk.submissionId" type="button" class="mf-ghost-btn" @click="router.push(`/learning/submissions/${mk.submissionId}`)">
                查看当次批改
              </button>
              <button v-else-if="mk.attemptId" type="button" class="mf-ghost-btn" @click="router.push(`/learn/report/${mk.attemptId}`)">
                定位当次诊断
              </button>
              <button type="button" class="mf-cta-btn" @click="openMistakePractice(mk)">
                {{ mk.source === 'TEACHING' ? '前往案例订正' : '针对性重练' }}
              </button>
            </div>
          </article>
        </div>
        <div v-else class="mk-empty">
          🎉 目前没有未消化的概念混淆错题！可以前往案例库挑战「高级」指导性案例检验迁移能力。
        </div>
      </section>
    </div>

    <!-- 历次作品档案表 -->
    <section class="mf-card" style="margin-top: 22px">
      <h3 style="margin-top: 0; color: var(--mf-navy)">历次实训与版本演进档案</h3>
      <el-table :data="attempts" stripe style="width: 100%">
        <el-table-column prop="caseTitle" label="裁判文书案例" min-width="230" />
        <el-table-column label="版本" width="80">
          <template #default="{ row }"><el-tag size="small">V{{ row.attemptNo }}</el-tag></template>
        </el-table-column>
        <el-table-column label="训练模式" width="150">
          <template #default="{ row }">{{ modeLabel(row.trainingMode) }}</template>
        </el-table-column>
        <el-table-column prop="elementScore" label="要素辨析" width="95" />
        <el-table-column prop="relationScore" label="关系判断" width="95" />
        <el-table-column prop="totalScore" label="综合得分" width="95" />
        <el-table-column prop="submittedAt" label="提交时间" width="155" />
        <el-table-column label="操作" width="140">
          <template #default="{ row }">
            <el-button link type="primary" @click="openAttemptDetail(row)">查看对标详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import client from '../../api/client'

const router = useRouter()
const loading = ref(false)
const profile = ref({})
const attempts = ref([])

const mistakes = computed(() => profile.value.mistakes || [])

function diamondPoints(r) {
  return `140,${125 - r} ${140 + r},125 140,${125 + r} ${140 - r},125`
}

const studentCoords = computed(() => {
  const e = (Math.max(profile.value.elementCapability || 0, 8) / 100) * 90
  const rel = (Math.max(profile.value.relationCapability || 0, 8) / 100) * 90
  const s = (Math.max(profile.value.structureCapability || 0, 8) / 100) * 90
  const ev = (Math.max(profile.value.evaluationCapability || 0, 8) / 100) * 90
  return [
    { x: 140, y: 125 - e },
    { x: 140 + rel, y: 125 },
    { x: 140, y: 125 + s },
    { x: 140 - ev, y: 125 }
  ]
})

const studentPolygon = computed(() => studentCoords.value.map((p) => `${p.x},${p.y}`).join(' '))

function modeLabel(mode) {
  return {
    SEGMENTATION: '文本切割专项',
    LABEL: '要素标签专项',
    RELATION: '论证关系专项',
    ELEMENT_QUIZ: 'Lv.1 要素定性快筛',
    RELATION_PUZZLE: 'Lv.2 论证逻辑拼图',
    FULL_GRAPH: 'Lv.3 全真独立解构'
  }[mode] || mode
}

function openAttemptDetail(row) {
  if (row.source === 'TEACHING' && row.submissionId) {
    router.push(`/learning/submissions/${row.submissionId}`)
    return
  }
  router.push(`/learn/report/${row.attemptId}`)
}

function openMistakePractice(mk) {
  if (mk.source === 'TEACHING') {
    if (mk.assignmentId && mk.assignmentCaseId) {
      const modeMap = { LABEL: 'ELEMENT_QUIZ', RELATION: 'RELATION_PUZZLE', SEGMENTATION: 'SEGMENTATION', FULL_GRAPH: 'FULL_GRAPH' }
      router.push({ path: `/learn/assignment/${mk.assignmentId}/cases/${mk.assignmentCaseId}`, query: { mode: modeMap[mk.assignmentMode] || 'FULL_GRAPH' } })
    } else if (mk.assignmentId) {
      router.push(`/learning/tasks/${mk.assignmentId}`)
    }
    return
  }
  router.push({ path: `/learn/workbench/${mk.caseCode}`, query: { mode: 'ELEMENT_QUIZ' } })
}

onMounted(async () => {
  loading.value = true
  try {
    const res = await client.get('/training/dashboard')
    const data = res?.capabilityProfile ? res : (res?.data?.data || res?.data || {})
    profile.value = data.capabilityProfile || {}
    attempts.value = data.myAttempts || []
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.profile-grid {
  display: grid;
  grid-template-columns: 380px minmax(0, 1fr);
  gap: 20px;
}
.radar-card h3,
.mistakes-head h3 {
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

.mistakes-head {
  margin-bottom: 14px;
}
.mistake-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: 410px;
  overflow-y: auto;
  padding-right: 4px;
}
.mistake-item {
  border: 1px solid #e2eaf6;
  border-radius: 12px;
  padding: 13px 15px;
  background: #fbfdff;
}
.mk-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.mk-case {
  font-size: 12.5px;
  font-weight: 700;
  color: var(--mf-navy);
}
.mk-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}
.wrong-chip {
  background: var(--diff-wrong-bg);
  color: var(--diff-wrong-text);
  padding: 2px 8px;
  border-radius: 6px;
  font-weight: 700;
}
.gold-chip {
  background: var(--diff-correct-bg);
  color: var(--diff-correct-text);
  padding: 2px 8px;
  border-radius: 6px;
  font-weight: 700;
}
.mk-quote {
  margin: 8px 0;
  padding: 8px 11px;
  background: #f1f6fe;
  border-radius: 8px;
  font-size: 13px;
  color: #1e293b;
}
.mk-explain {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: #475569;
  line-height: 1.55;
}
.mk-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
.mk-empty {
  padding: 40px 20px;
  text-align: center;
  color: var(--mf-muted);
  font-size: 14px;
}
@media (max-width: 980px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
</style>
