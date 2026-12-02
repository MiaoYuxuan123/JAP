<script setup>
import { computed, ref } from 'vue'
import { ArrowRight, CheckCircle2, Clock, AlertCircle, Sparkles } from 'lucide-vue-next'
import CaseIllustration from './mingfa-ui/CaseIllustration.vue'

const emit = defineEmits(['open-workspace', 'go-mistakes'])

const statusFilter = ref('all')
const tagFilter = ref('全部')

const tags = ['全部', '合同纠纷', '侵权责任', '正当防卫', '劳动争议']

const tasks = ref([
  {
    id: 1,
    title: '（2024）京0105民初12840号 · 房屋租赁合同解除纠纷',
    tag: '合同纠纷',
    status: 'in_progress',
    stepLabel: '第 2 步：标签判别（选择题）',
    progress: 55,
    score: null,
    due: '本周五 22:00 截止'
  },
  {
    id: 2,
    title: '（2024）沪0104民初6612号 · 医疗损害责任因果关系案',
    tag: '侵权责任',
    status: 'mistake',
    stepLabel: '已自动批改 · 1 题待订正',
    progress: 100,
    score: 82,
    due: '建议今日复盘'
  },
  {
    id: 3,
    title: '（2023）浙01刑终412号 · 夜间入户防卫过当边界案',
    tag: '正当防卫',
    status: 'in_progress',
    stepLabel: '第 1 步：要素划分',
    progress: 20,
    score: null,
    due: '下周一 18:00 截止'
  },
  {
    id: 4,
    title: '（2024）粤0305民初9011号 · 竞业限制违约金酌减案',
    tag: '劳动争议',
    status: 'completed',
    stepLabel: '已完成 · 能力已入档',
    progress: 100,
    score: 94,
    due: '已归档'
  }
])

const filteredTasks = computed(() => {
  return tasks.value.filter((t) => {
    const matchStatus = statusFilter.value === 'all' || t.status === statusFilter.value
    const matchTag = tagFilter.value === '全部' || t.tag === tagFilter.value
    return matchStatus && matchTag
  })
})
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 24px;">
    <!-- Macro Growth Summary Bar -->
    <section class="g-card" style="display: grid; grid-template-columns: 1.4fr 1fr 1fr; gap: 24px; align-items: center;">
      <div>
        <div style="display: flex; align-items: center; gap: 8px; margin-bottom: 6px;">
          <span class="g-badge g-badge-blue"><Sparkles :size="13" /> 法学素养成长</span>
          <span style="font-size: 13px; color: var(--g-text-muted);">本周已连续训练 4 天</span>
        </div>
        <h2 style="margin: 0 0 6px; font-size: 20px; font-weight: 600;">
          每一次要素标注，都在训练你的法律论证思维
        </h2>
        <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary);">
          当前综合素养：<strong>事实提炼 86%</strong> · <strong>争点识别 79%</strong> · <strong>论证构建 74%</strong>
        </p>
      </div>

      <div style="padding: 14px 16px; background: var(--g-bg); border-radius: 12px;">
        <div style="font-size: 12px; color: var(--g-text-muted); margin-bottom: 4px;">本周已完成案例</div>
        <div style="font-size: 26px; font-weight: 600; color: var(--g-text-primary);">
          3 <span style="font-size: 13px; font-weight: 400; color: var(--g-text-muted);">/ 5 篇</span>
        </div>
      </div>

      <div
        style="padding: 14px 16px; background: var(--g-red-tonal); border-radius: 12px; cursor: pointer; display: flex; justify-content: space-between; align-items: center;"
        @click="emit('go-mistakes')"
      >
        <div>
          <div style="font-size: 12px; color: var(--g-red); margin-bottom: 4px;">待订正错题</div>
          <div style="font-size: 26px; font-weight: 600; color: var(--g-red);">2 题</div>
        </div>
        <ArrowRight :size="18" color="#d93025" />
      </div>
    </section>

    <!-- Filter Bar -->
    <section style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px;">
      <div style="display: flex; gap: 8px;">
        <button class="g-chip" :class="{ active: statusFilter === 'all' }" @click="statusFilter = 'all'">全部任务</button>
        <button class="g-chip" :class="{ active: statusFilter === 'in_progress' }" @click="statusFilter = 'in_progress'">进行中</button>
        <button class="g-chip" :class="{ active: statusFilter === 'mistake' }" @click="statusFilter = 'mistake'">待订正</button>
        <button class="g-chip" :class="{ active: statusFilter === 'completed' }" @click="statusFilter = 'completed'">已完成</button>
      </div>

      <div style="display: flex; gap: 6px; flex-wrap: wrap;">
        <button
          v-for="tag in tags"
          :key="tag"
          class="g-chip"
          :class="{ active: tagFilter === tag }"
          @click="tagFilter = tag"
        >
          {{ tag }}
        </button>
      </div>
    </section>

    <!-- 3-Column Google Classroom Style Cards with CaseIllustration -->
    <section style="display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 18px;">
      <article
        v-for="task in filteredTasks"
        :key="task.id"
        class="g-card"
        style="display: flex; flex-direction: column; justify-content: space-between; gap: 16px; transition: box-shadow 0.15s ease;"
      >
        <div>
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px;">
            <span class="g-badge g-badge-blue">{{ task.tag }}</span>
            <span
              v-if="task.status === 'completed'"
              class="g-badge g-badge-green"
            ><CheckCircle2 :size="12" /> {{ task.score }} 分</span>
            <span
              v-else-if="task.status === 'mistake'"
              class="g-badge g-badge-red"
            ><AlertCircle :size="12" /> {{ task.score }} 分 · 待订正</span>
            <span
              v-else
              class="g-badge g-badge-gray"
            ><Clock :size="12" /> {{ task.due }}</span>
          </div>

          <div style="display: flex; align-items: flex-start; gap: 14px;">
            <div style="width: 52px; height: 52px; flex-shrink: 0; border-radius: 12px; overflow: hidden;">
              <CaseIllustration style="width: 100%; height: 100%;" />
            </div>
            <div>
              <h3 style="margin: 0 0 6px; font-size: 16px; font-weight: 600; line-height: 1.45;">
                {{ task.title }}
              </h3>
              <div style="font-size: 13px; color: var(--g-text-secondary);">
                {{ task.stepLabel }}
              </div>
            </div>
          </div>
        </div>

        <div>
          <div style="height: 6px; background: var(--g-surface-variant); border-radius: 999px; overflow: hidden; margin-bottom: 14px;">
            <div
              :style="{
                width: task.progress + '%',
                height: '100%',
                background: task.status === 'completed' ? 'var(--g-green)' : task.status === 'mistake' ? 'var(--g-red)' : 'var(--g-blue)'
              }"
            ></div>
          </div>

          <div style="display: flex; justify-content: flex-end;">
            <button
              class="g-btn-primary"
              style="width: 100%;"
              type="button"
              @click="emit('open-workspace', task.title)"
            >
              {{ task.status === 'completed' ? '回顾解析' : task.status === 'mistake' ? '进入订正' : '继续训练' }}
              <ArrowRight :size="16" />
            </button>
          </div>
        </div>
      </article>
    </section>
  </div>
</template>
