<script setup>
import { computed, nextTick, ref } from 'vue'
import DashboardIcon from './DashboardIcon.vue'
import './profile.css'

defineProps({ student: { type: Object, required: true } })

// Each reviewed work contributes its first and latest submission once.
const works = [
  { id: 4, title: '租赁押金争议', focus: '综合标注 · 押金返还条件', date: '2026-11-13', version: 2, status: 'completed', first: [76, 74, 80, 74, 65, 69], latest: [90, 86, 94, 90, 82, 86], feedback: '事实与规范区分清楚，修订后补全了押金返还的支持关系。可以继续检查组合关系的成员是否完整。' },
  { id: 3, title: '网络购物纠纷', focus: '综合标注 · 退换货责任', date: '2026-11-10', version: 2, status: 'revision', first: [72, 70, 76, 70, 62, 64], latest: [86, 84, 88, 84, 78, 78], feedback: '要素识别较完整。请复核“商品存在质量问题”与“商家应承担退货责任”的支持方向，并补充与规范要素的关联。' },
  { id: 2, title: '校园借物争议', focus: '综合标注 · 损坏赔偿责任', date: '2026-11-06', version: 2, status: 'completed', first: [82, 80, 84, 78, 72, 76], latest: [92, 88, 90, 88, 84, 82], feedback: '切割边界准确，能够区分使用损耗和实际损坏。修订后，赔偿结论与事实依据的关联更加清晰。' },
  { id: 1, title: '二手交易纠纷', focus: '综合标注 · 商品描述与约定', date: '2026-11-02', version: 1, status: 'completed', first: [84, 82, 88, 82, 76, 78], latest: [84, 82, 88, 82, 76, 78], feedback: '已完成三项标注。建议关注一般规范与个别规范的区分，并检查每条关系的起点和终点。' }
]
const dimensions = [
  { name: '边界判断', group: '文本切割', description: '定位语义单元的起止位置，准确处理拆分与合并。', advice: '结合上下文核对边界，避免将独立条件与结论混在同一片段。' },
  { name: '语义完整', group: '文本切割', description: '保留表达判断所需的条件、对象与完整语义。', advice: '切割后单独阅读片段，检查指代、条件和限定语是否完整。' },
  { name: '要素识别', group: '要素识别与分类', description: '识别材料中的相关要素，区分要素与背景内容。', advice: '回看尚未处理的原文范围，检查是否遗漏与判断有关的事实或规范。' },
  { name: '标签分类', group: '要素识别与分类', description: '依据指南区分 SF、GF、SM、GM 及二级标签。', advice: '对照指南的定义与正例，重点核对一般规范和个别规范。' },
  { name: '关系判断', group: '关系标注', description: '判断关联对象、关系类型、方向及成员顺序。', advice: '从结论回溯支持它的事实和规范，逐条核对关系类型与方向。' },
  { name: '结构表达', group: '关系标注', description: '用组合、嵌套及完整成员表达论证结构。', advice: '检查组合关系的成员是否齐全，再用结构图复核嵌套引用。' }
]

const period = ref('all')
const showFirst = ref(true)
const selectedDimension = ref(4)
const workFilter = ref('all')
const selectedWork = ref(null)
const scoreDialogOpen = ref(false)
const scopeWorks = computed(() => period.value === 'recent' ? works.slice(0, 2) : works)
const averages = (items, field) => dimensions.map((_, index) => Math.round(items.reduce((sum, work) => sum + work[field][index], 0) / items.length))
const latestScores = computed(() => averages(scopeWorks.value, 'latest'))
const firstScores = computed(() => averages(scopeWorks.value, 'first'))
const activeDimension = computed(() => dimensions[selectedDimension.value])
const filteredWorks = computed(() => works.filter(work => workFilter.value === 'all' || work.status === workFilter.value))
const revisionCount = works.reduce((sum, work) => sum + work.version - 1, 0)
const chronologicalWorks = [...works].reverse()

function totalScore(scores) {
  return Math.round((scores[0] + scores[1]) / 2 * 0.3 + (scores[2] + scores[3]) / 2 * 0.35 + (scores[4] + scores[5]) / 2 * 0.35)
}
const averageScore = computed(() => Math.round(works.reduce((sum, work) => sum + totalScore(work.latest), 0) / works.length))
const scoreGain = computed(() => averageScore.value - Math.round(works.reduce((sum, work) => sum + totalScore(work.first), 0) / works.length))

function radarPoint(index, value, radius = 116) {
  const angle = Math.PI / 3 * index - Math.PI / 2
  return { x: 208 + Math.cos(angle) * radius * value / 100, y: 158 + Math.sin(angle) * radius * value / 100 }
}
function radarPolygon(values) {
  return values.map((value, index) => {
    const point = radarPoint(index, value)
    return `${point.x},${point.y}`
  }).join(' ')
}
function trendPoint(work, index, field) {
  return { x: 48 + index * 112, y: 149 - (totalScore(work[field]) - 50) * 2.2 }
}
function trendLine(field) {
  return chronologicalWorks.map((work, index) => {
    const point = trendPoint(work, index, field)
    return `${point.x},${point.y}`
  }).join(' ')
}
function openWork(work) {
  selectedWork.value = work
  scoreDialogOpen.value = true
}
async function showRevision() {
  workFilter.value = 'revision'
  await nextTick()
  document.getElementById('profile-works')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <main class="profile-page">
    <div class="profile-page-heading">
      <div><h2>我的学习画像</h2><p>在每一次练习与修订中，看见自己的进步。</p></div>
      <span class="profile-demo"><span></span>静态演示 · 示例数据</span>
    </div>

    <section class="profile-identity" aria-label="个人资料">
      <div class="profile-person">
        <div class="profile-avatar" aria-hidden="true"><DashboardIcon name="user" :size="42" /></div>
        <div class="profile-person-copy">
          <div class="profile-name"><h3>{{ student.name }}</h3><span>学生</span></div>
          <p>{{ student.university }}<i></i>{{ student.department }}<i></i>{{ student.year }}</p>
          <span class="profile-joined">{{ student.joinedAt }}加入学习</span>
        </div>
      </div>
      <dl class="profile-contact">
        <div><dt>学号</dt><dd>{{ student.studentId }}</dd></div>
        <div><dt>专业</dt><dd>{{ student.major }}</dd></div>
        <div class="profile-email"><dt>邮箱</dt><dd>{{ student.email }}</dd></div>
      </dl>
    </section>

    <div class="profile-stats" aria-label="学习概况">
      <article><span class="profile-stat-icon blue"><DashboardIcon name="book" :size="23" /></span><div><p>已完成案例</p><strong>8<small>个</small></strong></div><span class="profile-stat-note">学习与随堂练习</span></article>
      <article><span class="profile-stat-icon purple"><DashboardIcon name="document" :size="23" /></span><div><p>已评训练</p><strong>{{ works.length }}<small>份</small></strong></div><span class="profile-stat-note">综合标注作品</span></article>
      <article><span class="profile-stat-icon amber"><DashboardIcon name="chart" :size="23" /></span><div><p>作品平均分</p><strong>{{ averageScore }}<small>/ 100</small></strong></div><span class="profile-stat-note gain">较初稿 +{{ scoreGain }} 分</span></article>
      <article><span class="profile-stat-icon teal"><DashboardIcon name="pencil" :size="23" /></span><div><p>完成修订</p><strong>{{ revisionCount }}<small>次</small></strong></div><span class="profile-stat-note">让反馈成为进步</span></article>
    </div>

    <div class="profile-analysis-grid">
      <section class="profile-card profile-ability">
        <header class="profile-card-header">
          <div><h3>六维能力画像</h3><p>从切割、要素到关系，查看每一项训练表现</p></div>
          <label class="profile-period"><span class="sr-only">能力统计范围</span><select v-model="period"><option value="all">全部已评作品</option><option value="recent">最近 2 份作品</option></select></label>
        </header>
        <div class="profile-chart-legend"><span><i class="legend-dot latest"></i>最新提交</span><label><input v-model="showFirst" type="checkbox"><i class="legend-dot first"></i>对比初稿</label></div>
        <div class="profile-radar-layout">
          <div class="profile-radar">
            <svg viewBox="0 0 416 324" role="img" :aria-label="`六维能力雷达图，${dimensions.map((dimension, index) => `${dimension.name}${latestScores[index]}分`).join('，')}`">
              <defs><linearGradient id="profile-radar-fill" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#75b4ff" stop-opacity="0.38"/><stop offset="100%" stop-color="#397ae9" stop-opacity="0.1"/></linearGradient></defs>
              <polygon v-for="level in [100, 80, 60, 40, 20]" :key="level" :points="radarPolygon(Array(6).fill(level))" :fill="level === 100 ? '#f8fbff' : 'none'" stroke="#dce6f2" stroke-width="1" />
              <line v-for="(_, index) in dimensions" :key="index" x1="208" y1="158" :x2="radarPoint(index, 100).x" :y2="radarPoint(index, 100).y" stroke="#e2eaf4" />
              <text v-for="level in [20, 40, 60, 80, 100]" :key="`scale-${level}`" x="214" :y="158 - 116 * level / 100 + 4" class="radar-scale">{{ level }}</text>
              <polygon v-if="showFirst" :points="radarPolygon(firstScores)" fill="#b5c6dd" fill-opacity="0.12" stroke="#9aafcc" stroke-width="1.7" stroke-dasharray="5 5" />
              <polygon :points="radarPolygon(latestScores)" fill="url(#profile-radar-fill)" stroke="#367fe9" stroke-width="2.3" stroke-linejoin="round" />
              <circle v-for="(value, index) in latestScores" :key="`point-${index}`" :cx="radarPoint(index, value).x" :cy="radarPoint(index, value).y" r="4" fill="#fff" stroke="#367fe9" stroke-width="2" />
              <g v-for="(dimension, index) in dimensions" :key="dimension.name">
                <text :x="radarPoint(index, 100, 155).x" :y="radarPoint(index, 100, 140).y + 3" :text-anchor="index === 0 || index === 3 ? 'middle' : index < 3 ? 'start' : 'end'" class="radar-label">{{ dimension.name }}</text>
                <text :x="radarPoint(index, 100, 155).x" :y="radarPoint(index, 100, 140).y + 22" :text-anchor="index === 0 || index === 3 ? 'middle' : index < 3 ? 'start' : 'end'" class="radar-value">{{ latestScores[index] }}</text>
              </g>
            </svg>
          </div>
          <div class="profile-dimension-list" aria-label="选择能力维度">
            <button v-for="(dimension, index) in dimensions" :key="dimension.name" type="button" :class="{ selected: selectedDimension === index }" :aria-pressed="selectedDimension === index" @click="selectedDimension = index">
              <span class="dimension-title">{{ dimension.name }}<small>{{ dimension.group }}</small></span>
              <span class="dimension-meter"><span :style="{ width: `${latestScores[index]}%` }"></span></span>
              <strong>{{ latestScores[index] }}<small>分</small></strong>
            </button>
          </div>
        </div>
        <div class="profile-dimension-detail" aria-live="polite"><DashboardIcon name="target" :size="22" /><div><strong>{{ activeDimension.name }}<span>较初稿 +{{ latestScores[selectedDimension] - firstScores[selectedDimension] }} 分</span></strong><p>{{ activeDimension.description }}{{ activeDimension.advice }}</p></div></div>
        <p class="profile-method">统计 {{ scopeWorks.length }} 份综合训练，每份取最新已评提交。六维为教学展示建议，采用示例细项评分。</p>
      </section>

      <div class="profile-right-column">
        <section class="profile-card profile-growth">
          <header class="profile-card-header"><div><h3>每一次修订，都有进步</h3><p>按作品对比初稿与最新得分</p></div><span class="profile-header-icon"><DashboardIcon name="chart" :size="23" /></span></header>
          <div class="profile-growth-summary"><strong>+{{ Math.round(works.reduce((sum, work) => sum + totalScore(work.latest) - totalScore(work.first), 0) / works.length) }}<small>分</small></strong><span>已评作品平均提升</span></div>
          <svg class="profile-trend" viewBox="0 0 420 194" role="img" aria-label="四份作品的初稿与最新评分对比，具体分数见下方近期训练表">
            <line v-for="score in [60, 80, 100]" :key="score" x1="35" x2="397" :y1="149 - (score - 50) * 2.2" :y2="149 - (score - 50) * 2.2" stroke="#e7edf5" stroke-dasharray="4 4" />
            <text v-for="score in [60, 80, 100]" :key="`label-${score}`" x="3" :y="153 - (score - 50) * 2.2" class="trend-axis">{{ score }}</text>
            <polyline :points="trendLine('first')" fill="none" stroke="#a7b9d2" stroke-width="2" stroke-dasharray="5 5" />
            <polyline :points="trendLine('latest')" fill="none" stroke="#367fe9" stroke-width="2.5" stroke-linejoin="round" />
            <g v-for="(work, index) in chronologicalWorks" :key="work.id">
              <circle :cx="trendPoint(work, index, 'first').x" :cy="trendPoint(work, index, 'first').y" r="3" fill="#a7b9d2" />
              <circle :cx="trendPoint(work, index, 'latest').x" :cy="trendPoint(work, index, 'latest').y" r="4" fill="#fff" stroke="#367fe9" stroke-width="2" />
              <text :x="trendPoint(work, index, 'latest').x" :y="trendPoint(work, index, 'latest').y - 12" text-anchor="middle" class="trend-score">{{ totalScore(work.latest) }}</text>
              <text :x="trendPoint(work, index, 'latest').x" y="180" text-anchor="middle" class="trend-axis">{{ work.date.slice(5).replace('-', '/') }}</text>
            </g>
          </svg>
          <div class="profile-chart-legend trend-legend"><span><i class="legend-dot latest"></i>最新提交</span><span><i class="legend-dot first"></i>初稿</span></div>
        </section>

        <section class="profile-next-step">
          <span class="profile-next-icon"><DashboardIcon name="chat" :size="22" /></span>
          <div><span class="profile-next-eyebrow">接下来，关注关系判断</span><h3>把要素连接成完整的论证</h3><p>你已能较好地识别要素。下一步可以根据教师反馈，核对支持关系的方向与组合成员。</p><button type="button" @click="showRevision">查看待修订作品 <span aria-hidden="true">→</span></button></div>
        </section>
      </div>
    </div>

    <section id="profile-works" class="profile-card profile-works">
      <header class="profile-card-header"><div><h3>近期训练与评分</h3><p>保留每一份作品的反馈与修订轨迹</p></div><div class="profile-filters" aria-label="筛选训练"><button v-for="filter in [{ value: 'all', label: '全部' }, { value: 'revision', label: '待修订' }, { value: 'completed', label: '已完成' }]" :key="filter.value" type="button" :class="{ active: workFilter === filter.value }" :aria-pressed="workFilter === filter.value" @click="workFilter = filter.value">{{ filter.label }}</button></div></header>
      <div class="profile-table-scroll">
        <table class="profile-work-table"><thead><tr><th scope="col">训练作品</th><th scope="col">最近评价</th><th scope="col">初稿得分</th><th scope="col">最新得分</th><th scope="col">状态</th><th scope="col"><span class="sr-only">操作</span></th></tr></thead><tbody>
          <tr v-for="work in filteredWorks" :key="work.id">
            <td>
              <div class="profile-work-name">
                <span class="profile-work-icon"><DashboardIcon name="document" :size="21" /></span>
                <div><strong>{{ work.title }}</strong><small>{{ work.focus }}</small></div>
              </div>
            </td>
            <td class="profile-date">{{ work.date }}</td>
            <td class="profile-first-score">{{ totalScore(work.first) }}</td>
            <td>
              <span class="profile-latest-score">{{ totalScore(work.latest) }}</span>
              <span v-if="work.version > 1" class="profile-score-gain">+{{ totalScore(work.latest) - totalScore(work.first) }}</span>
              <small class="profile-version">V{{ work.version }}</small>
            </td>
            <td>
              <span class="profile-work-status" :class="work.status">
                <i></i>{{ work.status === 'revision' ? '待修订' : '已完成' }}
              </span>
            </td>
            <td>
              <button class="profile-detail-button" type="button" :aria-label="`查看${work.title}的评分与反馈`" @click="openWork(work)">
                评分与反馈 <span aria-hidden="true">›</span>
              </button>
            </td>
          </tr>
        </tbody></table>
      </div>
      <footer class="profile-table-footer"><DashboardIcon name="check" :size="16" />综合得分按切割 30%、要素 35%、关系 35% 合计，展示为整数。</footer>
    </section>

    <el-dialog v-model="scoreDialogOpen" title="评分与反馈" width="560px" class="profile-score-dialog">
      <div v-if="selectedWork" class="profile-score-content">
        <div class="profile-dialog-title"><div><h3>{{ selectedWork.title }}</h3><p>{{ selectedWork.date }} · 最新提交 V{{ selectedWork.version }}</p></div><strong>{{ totalScore(selectedWork.latest) }}<small>/ 100</small></strong></div>
        <dl class="profile-dialog-scores"><div v-for="(dimension, index) in dimensions" :key="dimension.name"><dt>{{ dimension.name }}</dt><dd>{{ selectedWork.latest[index] }}<small> / 100</small></dd></div></dl>
        <div class="profile-teacher-feedback"><h4>教师反馈</h4><p>{{ selectedWork.feedback }}</p></div>
        <p class="profile-dialog-note">示例评分与反馈 · 六维细项用于界面演示</p>
      </div>
      <template #footer><el-button type="primary" @click="scoreDialogOpen = false">我知道了</el-button></template>
    </el-dialog>
  </main>
</template>
