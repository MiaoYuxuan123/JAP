<template>
  <main class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <div>
        <h2 class="mf-section-title">教师课堂实训与班级高频错因看板</h2>
        <p class="mf-section-sub">
          对应法学院《能力训练模块开发需求》第七章统计规范：一键发布分层训练任务，实时洞察班级法源混淆热点并开展匿名课堂讲评。
        </p>
      </div>
      <div style="display: flex; gap: 10px">
        <button type="button" class="mf-btn-outline" @click="router.push('/tasks')">
          多人协同标注 →
        </button>
        <button type="button" class="mf-btn-primary" @click="router.push('/teaching/tasks')">
          发布班级任务
        </button>
      </div>
    </div>

    <!-- 顶部四张关键指标卡 -->
    <div class="stats-kpi-grid">
      <div class="mf-card kpi-card">
        <span>参与实训学生 / 班级人数</span>
        <strong>{{ stats.activeStudents || 0 }} <small>/ {{ stats.totalStudents || 0 }} 人</small></strong>
      </div>
      <div class="mf-card kpi-card">
        <span>班级实训平均总分</span>
        <strong class="blue">{{ stats.avgScore || 0 }} <small>分</small></strong>
      </div>
      <div class="mf-card kpi-card">
        <span>要素与法源定性正确率</span>
        <strong class="green">{{ stats.avgElementRate || 0 }}<small>%</small></strong>
      </div>
      <div class="mf-card kpi-card">
        <span>论证关系建构正确率</span>
        <strong class="amber">{{ stats.avgRelationRate || 0 }}<small>%</small></strong>
      </div>
    </div>

    <!-- 中部：班级高频概念混淆榜 + 已发布实训任务 -->
    <div class="teach-mid-grid">
      <section class="mf-card">
        <h3 class="sub-h3">⚠️ 班级高频概念混淆与典型误区（自动聚类）</h3>
        <div v-if="stats.topErrors?.length" class="error-bars">
          <div v-for="(err, idx) in stats.topErrors" :key="idx" class="err-row">
            <span>{{ err.label }}</span>
            <b>{{ err.count }} 人次</b>
          </div>
        </div>
        <p v-else class="muted-note">暂无错因统计记录</p>
        <div class="pedagogy-tip">
          <strong>课堂讲评建议：</strong>针对高频出现的「GM-L 法条 vs GM-I 法律解释」与「SF 事实 vs SM 规范评价」混淆，可点击下方任意学生答卷开启<strong>匿名课堂投屏对比</strong>。
        </div>
      </section>

      <section class="mf-card">
        <h3 class="sub-h3">📋 当前课程已发布的训练任务（{{ tasks.length }} 项）</h3>
        <div class="pub-task-list">
          <div v-for="t in tasks" :key="t.id" class="pub-task-item">
            <div>
              <strong>{{ t.title }}</strong>
              <span>{{ t.courseClass }} · 《{{ t.caseTitle }}》 · {{ modeLabel(t.trainingMode) }}</span>
            </div>
            <div class="pub-task-right">
              <span>已完成 <b>{{ t.completedStudents || 0 }}</b> 人 · 均分 <b>{{ t.avgScore || 0 }}</b></span>
              <button type="button" class="mf-btn-outline" @click="router.push({ path: `/learn/workbench/${t.caseCode}`, query: { mode: 'XRAY' } })">
                标准图讲评
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>

    <!-- 学生最近提交队列（支持匿名讲评开关与快捷评语） -->
    <section class="mf-card" style="margin-top: 22px">
      <div class="sub-header-inline">
        <h3 class="sub-h3" style="margin: 0">学生实训提交与课堂讲评台</h3>
        <el-switch v-model="anonymousMode" active-text="课堂投屏匿名模式" />
      </div>
      <el-table :data="stats.recentSubmissions || []" stripe style="width: 100%; margin-top: 12px">
        <el-table-column label="学生姓名" width="150">
          <template #default="{ row }">
            {{ anonymousMode ? `匿名法科生 #${row.attemptId}` : row.studentName }}
          </template>
        </el-table-column>
        <el-table-column prop="caseTitle" label="实训案例" min-width="210" />
        <el-table-column label="模式 / 版本" width="175">
          <template #default="{ row }">{{ modeLabel(row.trainingMode) }} · V{{ row.attemptNo }}</template>
        </el-table-column>
        <el-table-column prop="totalScore" label="得分" width="85" />
        <el-table-column prop="teacherComment" label="教师指导评语" min-width="220" show-overflow-tooltip />
        <el-table-column label="讲评与批阅" width="210">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/learn/report/${row.attemptId}`)">双图差异讲评</el-button>
            <el-button link type="success" @click="openCommentDialog(row)">写评语</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <!-- 新建实训任务弹窗 -->
    <el-dialog v-model="createVisible" title="发布法律论证能力训练任务" width="540px">
      <el-form :model="newTask" label-position="top">
        <el-form-item label="训练任务标题" required>
          <el-input v-model="newTask.title" placeholder="例如：第四周课后实训：违章建筑租赁无效过错拆解" />
        </el-form-item>
        <el-form-item label="选择法学院标准案例">
          <el-select v-model="newTask.caseCode" style="width: 100%">
            <el-option v-for="c in cases" :key="c.caseCode" :label="`${c.caseCode} 《${c.title}》（${c.difficulty} · ${c.propositionCount}要素）`" :value="c.caseCode" />
          </el-select>
        </el-form-item>
        <el-form-item label="阶梯训练题型">
          <el-radio-group v-model="newTask.trainingMode">
            <el-radio-button value="ELEMENT_QUIZ">Lv.1 要素定性快筛</el-radio-button>
            <el-radio-button value="RELATION_PUZZLE">Lv.2 论证逻辑拼图</el-radio-button>
            <el-radio-button value="FULL_GRAPH">Lv.3 全真独立解构</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="面向班级与截止日期">
          <div style="display: grid; grid-template-columns: 1fr 1fr; gap: 10px; width: 100%">
            <el-input v-model="newTask.courseClass" placeholder="授课班级" />
            <el-input v-model="newTask.deadline" placeholder="截止时间，如 2026-12-25 23:59" />
          </div>
        </el-form-item>
        <el-form-item label="阅读问题与实训引导说明">
          <el-input v-model="newTask.description" type="textarea" :rows="3" placeholder="提示学生重点关注的争议焦点、易混淆法源或论证结构…" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreateTask">确认发布</el-button>
      </template>
    </el-dialog>

    <!-- 教师写评语弹窗 -->
    <el-dialog v-model="commentVisible" title="添加针对性教学指导评语" width="480px">
      <el-input v-model="commentDraft" type="textarea" :rows="4" placeholder="针对该生的法源定性或三段论连接给出修改建议…" />
      <template #footer>
        <el-button @click="commentVisible = false">取消</el-button>
        <el-button type="primary" @click="saveComment">保存评语</el-button>
      </template>
    </el-dialog>
  </main>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../../api/client'

const router = useRouter()
const loading = ref(false)
const submitting = ref(false)
const anonymousMode = ref(false)
const cases = ref([])
const tasks = ref([])
const stats = ref({})

const createVisible = ref(false)
const newTask = reactive({
  title: '',
  caseCode: 'CASE-04',
  trainingMode: 'RELATION_PUZZLE',
  courseClass: '2024级法学本科实训班',
  deadline: '2026-12-26 23:59',
  description: '请重点梳理出租方与承租方各自过错事实如何匹配合同无效损失分担规则，注意不要遗漏组合关系(J)。'
})

const commentVisible = ref(false)
const activeAttemptId = ref(null)
const commentDraft = ref('')

function modeLabel(mode) {
  return {
    ELEMENT_QUIZ: 'Lv.1 要素定性',
    RELATION_PUZZLE: 'Lv.2 逻辑拼图',
    FULL_GRAPH: 'Lv.3 独立解构'
  }[mode] || mode
}

async function loadData() {
  loading.value = true
  try {
    const res = await client.get('/training/dashboard')
    const data = res?.cases ? res : (res?.data?.data || res?.data || {})
    cases.value = data.cases || []
    tasks.value = data.tasks || []
    stats.value = data.teacherStats || {}
  } finally {
    loading.value = false
  }
}

async function submitCreateTask() {
  if (!newTask.title.trim()) {
    ElMessage.warning('请填写训练任务标题')
    return
  }
  submitting.value = true
  try {
    await client.post('/training/tasks', newTask)
    ElMessage.success('实训任务已发布，学生端可立即看到并开始训练！')
    createVisible.value = false
    newTask.title = ''
    await loadData()
  } finally {
    submitting.value = false
  }
}

function openCommentDialog(row) {
  activeAttemptId.value = row.attemptId
  commentDraft.value = row.teacherComment || ''
  commentVisible.value = true
}

async function saveComment() {
  if (!activeAttemptId.value) return
  await client.post(`/training/attempts/${activeAttemptId.value}/comment`, { comment: commentDraft.value })
  ElMessage.success('教师评语已保存，学生首页将同步收到提醒')
  commentVisible.value = false
  await loadData()
}

onMounted(loadData)
</script>

<style scoped>
.stats-kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}
.kpi-card span {
  display: block;
  font-size: 13px;
  color: var(--mf-muted);
  margin-bottom: 8px;
}
.kpi-card strong {
  font-size: 30px;
  color: var(--mf-navy);
}
.kpi-card strong small {
  font-size: 14px;
  font-weight: 500;
  color: var(--mf-muted);
}
.kpi-card strong.blue { color: #1769f5; }
.kpi-card strong.green { color: #059669; }
.kpi-card strong.amber { color: #d97706; }

.teach-mid-grid {
  display: grid;
  grid-template-columns: 1fr 1.25fr;
  gap: 20px;
}
.sub-h3 {
  margin: 0 0 14px;
  font-size: 17px;
  color: var(--mf-navy);
}
.error-bars {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.err-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 11px 14px;
  border-radius: 10px;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  font-size: 13.5px;
  color: #7c2d12;
}
.pedagogy-tip {
  margin-top: 14px;
  padding: 11px 13px;
  border-radius: 10px;
  background: #f3f8ff;
  font-size: 12.5px;
  line-height: 1.6;
  color: #36507d;
}
.pub-task-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 290px;
  overflow-y: auto;
}
.pub-task-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 14px;
  border-radius: 10px;
  border: 1px solid #e4ecf8;
  background: #fbfdff;
}
.pub-task-item strong {
  display: block;
  font-size: 14px;
  color: var(--mf-navy);
}
.pub-task-item span {
  font-size: 12px;
  color: var(--mf-muted);
}
.pub-task-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}
.sub-header-inline {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
@media (max-width: 1000px) {
  .stats-kpi-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .teach-mid-grid {
    grid-template-columns: 1fr;
  }
}
</style>
