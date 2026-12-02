<script setup>
import { ref } from 'vue'
import { BookOpen, FileCheck2, ArrowRight, Compass, CheckCircle2 } from 'lucide-vue-next'
import CaseIllustration from './mingfa-ui/CaseIllustration.vue'

const emit = defineEmits(['open-workspace'])

const subTab = ref('cases') // 'cases' | 'guide'

const demoCases = [
  {
    id: 1,
    title: '示范案例 01 · 余某诉徐某劳务合同纠纷案',
    tag: '合同纠纷 · 基础示范',
    highlights: '11 个标准要素 · 7 条逻辑关系',
    summary: '完整示范如何从原告诉称、被告辩称与法院说理中提取要件事实，并构建“支持/反驳”论证图谱。'
  },
  {
    id: 2,
    title: '示范案例 02 · 张某与某医院医疗损害责任纠纷案',
    tag: '侵权责任 · 进阶示范',
    highlights: '14 个标准要素 · 9 条逻辑关系',
    summary: '示范司法鉴定意见与因果力比例在裁判文书中的要素归类与说理结构。'
  }
]

const guideSteps = [
  {
    step: '01',
    title: '要素划分（Segmentation）',
    desc: '将裁判文书原文按独立语义单元切分，区分“当事人陈述”“证据认定”与“裁判说理”。',
    color: '#1a73e8'
  },
  {
    step: '02',
    title: '标签判别（Labeling）',
    desc: '为每个片段匹配法学要素标签：要件事实、抗辩理由、法律规范或裁判结论。',
    color: '#1e8e3e'
  },
  {
    step: '03',
    title: '论证关系与图示（Argumentation）',
    desc: '识别要素之间的支持（Support）与反驳（Attack）关系，形成结构化说理图谱。',
    color: '#f9ab00'
  }
]
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px;">
    <!-- Signature Google-styled Header Banner -->
    <section
      class="g-card"
      style="
        background: linear-gradient(135deg, #e8f0fe 0%, #ffffff 65%, #fef7e0 100%);
        display: flex;
        justify-content: space-between;
        align-items: center;
        gap: 20px;
        padding: 24px 28px;
      "
    >
      <div style="display: flex; align-items: center; gap: 16px;">
        <div style="width: 52px; height: 52px; border-radius: 16px; background: var(--g-blue); color: #fff; display: flex; align-items: center; justify-content: center; flex-shrink: 0;">
          <BookOpen :size="26" />
        </div>
        <div>
          <h2 style="margin: 0 0 4px; font-size: 22px; font-weight: 700;">案例学习中心</h2>
          <div style="font-size: 13px; color: var(--g-text-secondary);">
            标注指南与示范性裁判文书，先看规范示范，再进工作台实训
          </div>
        </div>
      </div>

      <!-- Segmented Switch -->
      <div style="display: inline-flex; background: var(--g-surface-variant); padding: 4px; border-radius: 999px;">
        <button
          class="g-chip"
          :class="{ active: subTab === 'cases' }"
          style="border: none; border-radius: 999px; height: 34px;"
          @click="subTab = 'cases'"
        >
          <FileCheck2 :size="14" /> 示范案例
        </button>
        <button
          class="g-chip"
          :class="{ active: subTab === 'guide' }"
          style="border: none; border-radius: 999px; height: 34px;"
          @click="subTab = 'guide'"
        >
          <Compass :size="14" /> 标注指南
        </button>
      </div>
    </section>

    <!-- Demo Cases -->
    <section v-if="subTab === 'cases'" style="display: grid; grid-template-columns: repeat(auto-fill, minmax(380px, 1fr)); gap: 18px;">
      <article v-for="c in demoCases" :key="c.id" class="g-card" style="display: flex; flex-direction: column; justify-content: space-between; gap: 16px;">
        <div style="display: flex; align-items: flex-start; gap: 14px;">
          <div style="width: 54px; height: 54px; border-radius: 14px; overflow: hidden; flex-shrink: 0;">
            <CaseIllustration style="width: 100%; height: 100%;" />
          </div>
          <div>
            <span class="g-badge g-badge-blue" style="margin-bottom: 8px;">{{ c.tag }}</span>
            <h3 style="margin: 0 0 6px; font-size: 16px; font-weight: 600; line-height: 1.45;">{{ c.title }}</h3>
            <div style="font-size: 12px; color: var(--g-text-muted); margin-bottom: 8px;">{{ c.highlights }}</div>
            <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary); line-height: 1.6;">{{ c.summary }}</p>
          </div>
        </div>

        <button class="g-btn-primary" type="button" @click="emit('open-workspace', c.title)">
          查看示范标注 <ArrowRight :size="16" />
        </button>
      </article>
    </section>

    <!-- Annotation Guide -->
    <section v-else style="display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 18px;">
      <article
        v-for="g in guideSteps"
        :key="g.step"
        class="g-card"
        style="border-top: 4px solid; display: flex; flex-direction: column; gap: 10px;"
        :style="{ borderTopColor: g.color }"
      >
        <div style="display: flex; justify-content: space-between; align-items: center;">
          <span style="font-size: 24px; font-weight: 700;" :style="{ color: g.color }">{{ g.step }}</span>
          <CheckCircle2 :size="18" :color="g.color" />
        </div>
        <h3 style="margin: 0; font-size: 17px; font-weight: 600;">{{ g.title }}</h3>
        <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary); line-height: 1.65;">{{ g.desc }}</p>
      </article>
    </section>
  </div>
</template>
