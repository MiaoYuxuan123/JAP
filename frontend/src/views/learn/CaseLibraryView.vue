<template>
  <main class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <div>
        <h2 class="mf-section-title">法学院标准裁判文书案例库（共 {{ cases.length }} 份权威样本）</h2>
        <p class="mf-section-sub">
          全部源自南京大学法学院真实裁判文书及最高法指导性案例标注成果。每篇文书均支持「说理透视精读」与「三级阶梯闯关」。
        </p>
      </div>
      <div class="lib-filters">
        <button type="button" class="mf-btn-outline" @click="router.push('/learn/guide')">标注指南</button>
        <el-input v-model="keyword" placeholder="搜索案名、争议焦点或课程…" clearable style="width: 240px" />
        <el-select v-model="difficulty" style="width: 120px">
          <el-option label="全部难度" value="ALL" />
          <el-option label="基础" value="基础" />
          <el-option label="中级" value="中级" />
          <el-option label="高级" value="高级" />
        </el-select>
      </div>
    </div>

    <div class="cases-grid">
      <article v-for="c in filteredCases" :key="c.caseCode" class="mf-card case-lib-card">
        <div class="case-card-head">
          <div class="head-badges">
            <span class="case-code-chip">{{ c.caseCode }}</span>
            <span class="mf-badge" :class="diffClass(c.difficulty)">{{ c.difficulty }}</span>
            <span class="course-tag">{{ c.courseName }}</span>
          </div>
          <span v-if="c.userAttemptCount > 0" class="best-score-tag">
            已实训 · 最高 {{ c.userBestScore }} 分
          </span>
        </div>

        <h3>{{ c.title }}</h3>
        <p class="case-subtitle">{{ c.subtitle }}</p>

        <div class="focus-box">
          <strong>核心争议焦点：</strong>{{ c.disputeFocus }}
        </div>
        <p class="goal-line"><strong>法律素养目标：</strong>{{ c.learningGoal }}</p>

        <div class="stats-row">
          <span><b>{{ c.propositionCount }}</b> 个标准要素节点</span>
          <span><b>{{ c.relationCount }}</b> 条嵌套论证关系</span>
          <span>约 <b>{{ c.estimatedMinutes }}</b> 分钟</span>
        </div>

        <div class="mode-buttons">
          <button type="button" class="mode-btn xray" @click="go(c.caseCode, 'XRAY')">
            <Eye :size="15" /> 说理透视镜
          </button>
          <button type="button" class="mode-btn lv1" @click="go(c.caseCode, 'ELEMENT_QUIZ')">
            Lv.1 要素定性
          </button>
          <button type="button" class="mode-btn lv2" @click="go(c.caseCode, 'RELATION_PUZZLE')">
            Lv.2 逻辑拼图
          </button>
          <button type="button" class="mode-btn lv3" @click="go(c.caseCode, 'FULL_GRAPH')">
            Lv.3 独立解构
          </button>
        </div>
      </article>
    </div>
  </main>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Eye } from 'lucide-vue-next'
import client from '../../api/client'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const cases = ref([])
const keyword = ref(String(route.query.q || ''))
watch(() => route.query.q, (q) => { keyword.value = String(q || '') })
const difficulty = ref('ALL')

const filteredCases = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return cases.value.filter((c) => {
    if (difficulty.value !== 'ALL' && c.difficulty !== difficulty.value) return false
    if (!kw) return true
    return `${c.title}${c.subtitle}${c.category}${c.courseName}${c.disputeFocus}`.toLowerCase().includes(kw)
  })
})

function diffClass(diff) {
  if (diff === '基础') return 'basic'
  if (diff === '中级') return 'medium'
  return 'advanced'
}

function go(caseCode, mode) {
  router.push({ path: `/learn/workbench/${caseCode}`, query: { mode } })
}

onMounted(async () => {
  loading.value = true
  try {
    const res = await client.get('/training/cases')
    cases.value = Array.isArray(res) ? res : (res?.data?.data || res?.data || [])
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.lib-filters {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}
.cases-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}
.case-lib-card {
  display: flex;
  flex-direction: column;
  transition: transform 0.16s ease, box-shadow 0.16s ease, border-color 0.16s ease;
}
.case-lib-card:hover {
  transform: translateY(-2px);
  border-color: #93bbf9;
  box-shadow: var(--mf-shadow-md);
}
.case-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.head-badges {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.case-code-chip {
  font-size: 11.5px;
  font-weight: 800;
  color: #475569;
  background: #f1f5f9;
  padding: 3px 8px;
  border-radius: 6px;
}
.course-tag {
  font-size: 12px;
  color: #2563eb;
  background: #eff6ff;
  padding: 3px 9px;
  border-radius: 6px;
  font-weight: 600;
}
.best-score-tag {
  font-size: 12px;
  font-weight: 700;
  color: #047857;
  background: #ecfdf5;
  padding: 3px 10px;
  border-radius: 99px;
}
.case-lib-card h3 {
  margin: 0 0 4px;
  font-family: "Mingfa Serif", "Songti SC", serif;
  font-size: 20px;
  color: var(--mf-navy);
}
.case-subtitle {
  margin: 0 0 12px;
  font-size: 13.5px;
  font-weight: 600;
  color: #1d4ed8;
}
.focus-box {
  background: #f7faff;
  border: 1px solid #e2ecfc;
  border-radius: 10px;
  padding: 10px 12px;
  font-size: 13px;
  line-height: 1.55;
  color: #334155;
  margin-bottom: 10px;
}
.goal-line {
  margin: 0 0 14px;
  font-size: 13px;
  line-height: 1.6;
  color: #4b5b76;
}
.stats-row {
  display: flex;
  gap: 18px;
  font-size: 12.5px;
  color: var(--mf-muted);
  padding-top: 10px;
  border-top: 1px dashed #e2e8f0;
  margin-top: auto;
  margin-bottom: 14px;
}
.mode-buttons {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.mode-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 8px 6px;
  border-radius: 9px;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
  border: 1px solid transparent;
  transition: all 0.14s ease;
}
.mode-btn.xray {
  background: #101d43;
  color: #fff;
}
.mode-btn.xray:hover {
  background: #1d326e;
}
.mode-btn.lv1 {
  background: #eff6ff;
  color: #1d4ed8;
  border-color: #bfdbfe;
}
.mode-btn.lv2 {
  background: #ecfdf5;
  color: #047857;
  border-color: #a7f3d0;
}
.mode-btn.lv3 {
  background: #fff7ed;
  color: #c2410c;
  border-color: #fed7aa;
}
.mode-btn:hover {
  transform: translateY(-1px);
}
@media (max-width: 1024px) {
  .cases-grid {
    grid-template-columns: 1fr;
  }
  .mode-buttons {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
