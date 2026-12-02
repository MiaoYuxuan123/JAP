<script setup>
import { computed, ref } from 'vue'
import { Award, TrendingUp, Target, Flame, Bell, ArrowRight, CheckCircle2, Sparkles, Scale } from 'lucide-vue-next'
import CaseIllustration from './mingfa-ui/CaseIllustration.vue'

const emit = defineEmits(['open-workspace'])

const radarDims = [
  {
    label: '事实提炼',
    value: 86,
    color: '#1a73e8',
    detail: '能快速从复杂案情中剥离程序性陈述，精准锁定要件事实。'
  },
  {
    label: '争点识别',
    value: 79,
    color: '#1e8e3e',
    detail: '对原被告核心抗辩焦点把握准确，复合型争议仍可继续强化。'
  },
  {
    label: '要素划分',
    value: 84,
    color: '#f9ab00',
    detail: '文书段落切分粒度合理，极少遗漏关键履行对价或时间节点。'
  },
  {
    label: '论证构建',
    value: 74,
    color: '#d93025',
    detail: '当前薄弱项：建议重点训练“反驳关系（Attack）”与因果链条衔接。'
  },
  {
    label: '法条适用',
    value: 81,
    color: '#9334e6',
    detail: '《民法典》合同编与侵权编核心条文匹配准确率稳步提升。'
  }
]

const hoveredIdx = ref(0)
const activeDim = computed(() => radarDims[hoveredIdx.value])

const CX = 170
const CY = 145
const R = 82

function polarToCartesian(r, index) {
  const angle = (Math.PI * 2 * index) / radarDims.length - Math.PI / 2
  return {
    x: CX + r * Math.cos(angle),
    y: CY + r * Math.sin(angle)
  }
}

function ringPoints(level) {
  return radarDims
    .map((_, i) => {
      const p = polarToCartesian(R * level, i)
      return `${p.x.toFixed(1)},${p.y.toFixed(1)}`
    })
    .join(' ')
}

const dataPoints = radarDims
  .map((d, i) => {
    const p = polarToCartesian((R * d.value) / 100, i)
    return `${p.x.toFixed(1)},${p.y.toFixed(1)}`
  })
  .join(' ')

const labelCoords = radarDims.map((d, i) => {
  const p = polarToCartesian(R + 30, i)
  return { ...d, x: p.x, y: p.y, index: i }
})

const recentMessages = [
  { id: 1, title: '房屋租赁合同解除纠纷 · 第 2 步已自动批改', time: '10 分钟前', type: 'success' },
  { id: 2, title: '医疗损害责任案有 1 道错题待订正', time: '2 小时前', type: 'warn' },
  { id: 3, title: '王老师发布了新实训任务：夜间入户防卫过当边界案', time: '昨天', type: 'info' }
]
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px;">
    <!-- Legal-themed Hero Banner (Google Workspace / Coursera style) -->
    <section
      class="g-card"
      style="
        background: linear-gradient(135deg, #e8f0fe 0%, #f3e8fd 50%, #e6f4ea 100%);
        border: none;
        padding: 28px 32px;
        display: flex;
        justify-content: space-between;
        align-items: center;
        gap: 24px;
        overflow: hidden;
        position: relative;
      "
    >
      <div style="max-width: 620px; z-index: 1;">
        <div style="display: inline-flex; align-items: center; gap: 6px; padding: 4px 12px; border-radius: 999px; background: rgba(255,255,255,0.85); font-size: 12px; font-weight: 600; color: #1967d2; margin-bottom: 12px;">
          <Sparkles :size="14" /> 明法智辩 · 本学期第 6 周
        </div>
        <h2 style="margin: 0 0 8px; font-size: 26px; font-weight: 700; color: #1f1f1f; letter-spacing: -0.02em;">
          欢迎回来，林同学
        </h2>
        <p style="margin: 0 0 18px; font-size: 14px; color: #444746; line-height: 1.6;">
          从真实裁判文书的要素解构与论证推演中，持续打磨你的法律思维与专业素养。
        </p>
        <div style="display: flex; gap: 10px; flex-wrap: wrap;">
          <button class="g-btn-primary" type="button" @click="emit('open-workspace')">
            继续今日实训 <ArrowRight :size="16" />
          </button>
          <span class="g-badge" style="background: rgba(255,255,255,0.85); color: #1e8e3e; padding: 8px 14px; font-size: 13px;">
            <Flame :size="14" /> 已连续训练 4 天
          </span>
        </div>
      </div>

      <!-- Subtle Animated Legal Vector Illustration -->
      <div class="hero-float" style="width: 150px; height: 150px; flex-shrink: 0; display: flex; align-items: center; justify-content: center; background: rgba(255,255,255,0.72); border-radius: 28px; box-shadow: 0 8px 24px rgba(26,115,232,0.12);">
        <Scale :size="72" color="#1a73e8" stroke-width="1.6" />
      </div>
    </section>

    <!-- 4-Column Multi-color Google KPI Strip -->
    <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 16px;">
      <div class="g-card kpi-card" style="padding: 18px 20px; border-top: 3px solid #1a73e8;">
        <div style="display: flex; align-items: center; gap: 8px; color: #1967d2; font-size: 13px; font-weight: 600;">
          <Award :size="16" /> 累计完成训练
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">14 篇</div>
      </div>

      <div class="g-card kpi-card" style="padding: 18px 20px; border-top: 3px solid #1e8e3e;">
        <div style="display: flex; align-items: center; gap: 8px; color: #1e8e3e; font-size: 13px; font-weight: 600;">
          <TrendingUp :size="16" /> 近 5 次平均分
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">87.5 分</div>
      </div>

      <div class="g-card kpi-card" style="padding: 18px 20px; border-top: 3px solid #f9ab00;">
        <div style="display: flex; align-items: center; gap: 8px; color: #b06000; font-size: 13px; font-weight: 600;">
          <Target :size="16" /> 错题订正率
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">80%</div>
      </div>

      <div class="g-card kpi-card" style="padding: 18px 20px; border-top: 3px solid #d93025;">
        <div style="display: flex; align-items: center; gap: 8px; color: #d93025; font-size: 13px; font-weight: 600;">
          <Flame :size="16" /> 连续训练
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">4 天</div>
      </div>
    </div>

    <!-- Middle 2-Column: Interactive Radar Chart + Recent Activity -->
    <div style="display: grid; grid-template-columns: 1.15fr 1fr; gap: 18px;">
      <!-- Interactive 5-Dimension Radar Chart -->
      <div class="g-card" style="display: flex; flex-direction: column; gap: 12px;">
        <div style="display: flex; justify-content: space-between; align-items: center;">
          <h3 style="margin: 0; font-size: 16px; font-weight: 600;">五维法学素养雷达</h3>
          <span class="g-badge g-badge-blue">悬停维度查看诊断</span>
        </div>

        <div style="display: flex; align-items: center; justify-content: center;">
          <svg viewBox="0 0 340 290" style="width: 100%; max-width: 360px; height: auto; overflow: visible;">
            <!-- Concentric Pentagon Grid -->
            <polygon
              v-for="lvl in [0.25, 0.5, 0.75, 1]"
              :key="lvl"
              :points="ringPoints(lvl)"
              fill="none"
              stroke="#e0e2e0"
              stroke-width="1"
            />
            <!-- Axis Lines -->
            <line
              v-for="(_, i) in radarDims"
              :key="'axis-' + i"
              :x1="CX"
              :y1="CY"
              :x2="polarToCartesian(R, i).x"
              :y2="polarToCartesian(R, i).y"
              stroke="#eceef0"
              stroke-width="1"
            />
            <!-- Data Polygon -->
            <polygon
              :points="dataPoints"
              fill="rgba(26, 115, 232, 0.16)"
              stroke="#1a73e8"
              stroke-width="2.2"
              style="transition: all 0.25s ease;"
            />
            <!-- Interactive Data Dots -->
            <g
              v-for="(d, i) in radarDims"
              :key="'dot-' + i"
              style="cursor: pointer;"
              @mouseenter="hoveredIdx = i"
            >
              <circle
                v-if="hoveredIdx === i"
                :cx="polarToCartesian((R * d.value) / 100, i).x"
                :cy="polarToCartesian((R * d.value) / 100, i).y"
                r="10"
                :fill="d.color"
                opacity="0.2"
              />
              <circle
                :cx="polarToCartesian((R * d.value) / 100, i).x"
                :cy="polarToCartesian((R * d.value) / 100, i).y"
                :r="hoveredIdx === i ? 5.5 : 4"
                :fill="hoveredIdx === i ? d.color : '#1a73e8'"
                stroke="#ffffff"
                stroke-width="1.5"
                style="transition: all 0.2s ease;"
              />
            </g>
            <!-- Interactive Labels (No Clipping) -->
            <text
              v-for="lbl in labelCoords"
              :key="lbl.label"
              :x="lbl.x"
              :y="lbl.y"
              text-anchor="middle"
              dominant-baseline="middle"
              font-size="12"
              :font-weight="hoveredIdx === lbl.index ? '700' : '500'"
              :fill="hoveredIdx === lbl.index ? lbl.color : '#444746'"
              style="cursor: pointer; transition: fill 0.15s ease;"
              @mouseenter="hoveredIdx = lbl.index"
            >
              {{ lbl.label }} {{ lbl.value }}%
            </text>
          </svg>
        </div>

        <!-- Hover Dimension Detail Box -->
        <div
          style="padding: 12px 16px; border-radius: 12px; background: var(--g-bg); border-left: 4px solid; transition: border-color 0.2s ease;"
          :style="{ borderLeftColor: activeDim.color }"
        >
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 4px;">
            <strong style="font-size: 14px;" :style="{ color: activeDim.color }">{{ activeDim.label }}</strong>
            <span style="font-size: 13px; font-weight: 700;">{{ activeDim.value }}%</span>
          </div>
          <div style="font-size: 13px; color: var(--g-text-secondary); line-height: 1.55;">
            {{ activeDim.detail }}
          </div>
        </div>
      </div>

      <!-- Recent Messages & Recommended Training -->
      <div class="g-card" style="display: flex; flex-direction: column; justify-content: space-between; gap: 14px;">
        <div>
          <div style="display: flex; align-items: center; gap: 8px; margin-bottom: 14px;">
            <Bell :size="16" color="#1a73e8" />
            <h3 style="margin: 0; font-size: 16px; font-weight: 600;">近期动态与消息</h3>
          </div>

          <div style="display: flex; flex-direction: column; gap: 10px;">
            <div
              v-for="msg in recentMessages"
              :key="msg.id"
              style="padding: 12px 14px; border-radius: 12px; background: var(--g-bg); display: flex; justify-content: space-between; align-items: center; gap: 10px;"
            >
              <div style="display: flex; align-items: center; gap: 10px; font-size: 13px; color: var(--g-text-primary);">
                <CheckCircle2 :size="15" :color="msg.type === 'success' ? '#1e8e3e' : msg.type === 'warn' ? '#d93025' : '#1a73e8'" />
                <span>{{ msg.title }}</span>
              </div>
              <span style="font-size: 12px; color: var(--g-text-muted); white-space: nowrap;">{{ msg.time }}</span>
            </div>
          </div>
        </div>

        <div
          style="padding: 16px; border-radius: 14px; background: linear-gradient(135deg, #e8f0fe 0%, #e6f4ea 100%); display: flex; align-items: center; justify-content: space-between; gap: 14px;"
        >
          <div style="display: flex; align-items: center; gap: 12px;">
            <div style="width: 48px; height: 48px; border-radius: 12px; overflow: hidden; flex-shrink: 0;">
              <CaseIllustration style="width: 100%; height: 100%;" />
            </div>
            <div>
              <div style="font-size: 12px; font-weight: 600; color: var(--g-blue-text);">推荐专项训练</div>
              <div style="font-size: 14px; font-weight: 600; color: var(--g-text-primary);">强化「论证构建（Attack 关系）」</div>
            </div>
          </div>
          <button class="g-btn-primary" style="height: 36px; white-space: nowrap;" type="button" @click="emit('open-workspace')">
            开始训练 <ArrowRight :size="15" />
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.hero-float {
  animation: heroFloat 4s ease-in-out infinite;
}

@keyframes heroFloat {
  0%, 100% { transform: translateY(0px); }
  50% { transform: translateY(-6px); }
}

.kpi-card {
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.kpi-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--g-shadow-sm);
}
</style>
