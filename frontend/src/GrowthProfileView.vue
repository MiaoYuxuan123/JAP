<script setup>
import { Award, TrendingUp, Target, ArrowRight } from 'lucide-vue-next'

const emit = defineEmits(['open-workspace'])

const dimensions = [
  { name: '事实提炼与要素划分', score: 86, desc: '能准确识别要件事实与程序性陈述' },
  { name: '法律争点与标签判别', score: 79, desc: '对复合抗辩事由的归类准确率持续提升' },
  { name: '论证关系与图谱构建', score: 74, desc: '建议加强“反驳关系（Attack）”的专项训练' }
]
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px;">
    <div>
      <h2 style="margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.02em;">法学素养成长档案</h2>
    </div>

    <div style="display: grid; grid-template-columns: repeat(3, 1fr); gap: 16px;">
      <div class="g-card">
        <div style="display: flex; align-items: center; gap: 8px; color: var(--g-blue-text); font-size: 13px; font-weight: 600;">
          <Award :size="16" /> 累计完成训练
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">14 篇</div>
      </div>
      <div class="g-card">
        <div style="display: flex; align-items: center; gap: 8px; color: var(--g-green); font-size: 13px; font-weight: 600;">
          <TrendingUp :size="16" /> 近 5 次平均分
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">87.5 分</div>
      </div>
      <div class="g-card">
        <div style="display: flex; align-items: center; gap: 8px; color: #b06000; font-size: 13px; font-weight: 600;">
          <Target :size="16" /> 错题订正率
        </div>
        <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">80%</div>
      </div>
    </div>

    <div class="g-card" style="display: flex; flex-direction: column; gap: 18px;">
      <h3 style="margin: 0; font-size: 16px; font-weight: 600;">核心能力维度</h3>
      <div v-for="d in dimensions" :key="d.name" style="display: flex; flex-direction: column; gap: 6px;">
        <div style="display: flex; justify-content: space-between; font-size: 14px;">
          <strong>{{ d.name }}</strong>
          <span style="color: var(--g-blue-text); font-weight: 600;">{{ d.score }}%</span>
        </div>
        <div style="height: 8px; background: var(--g-surface-variant); border-radius: 999px; overflow: hidden;">
          <div :style="{ width: d.score + '%', height: '100%', background: 'var(--g-blue)' }"></div>
        </div>
        <div style="font-size: 12px; color: var(--g-text-muted);">{{ d.desc }}</div>
      </div>

      <div style="display: flex; justify-content: flex-end; padding-top: 8px;">
        <button class="g-btn-primary" type="button" @click="emit('open-workspace')">
          继续下一篇专项训练 <ArrowRight :size="16" />
        </button>
      </div>
    </div>
  </div>
</template>
