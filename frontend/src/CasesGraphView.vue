<script setup>
import { computed, ref, watch } from 'vue'
import { Search, Network, List, ArrowRight } from 'lucide-vue-next'

const props = defineProps({
  initialQuery: { type: String, default: '' }
})
const emit = defineEmits(['open-workspace'])

const query = ref(props.initialQuery)
watch(() => props.initialQuery, (val) => { query.value = val })

const viewMode = ref('graph') // 'graph' | 'list'
const selectedTag = ref('全部')
const selectedNodeId = ref(1)

const tags = ['全部', '合同解除', '维修义务', '因果关系', '正当防卫', '表见代理']

const cases = [
  {
    id: 1,
    title: '（2024）京0105民初12840号 · 房屋租赁合同解除纠纷',
    tags: ['合同解除', '维修义务'],
    court: '北京市朝阳区人民法院',
    summary: '聚焦出租人法定维修义务与承租人拒付租金抗辩权的逻辑冲突。',
    x: 260,
    y: 170,
    relations: [2, 3]
  },
  {
    id: 2,
    title: '（2023）沪0115民初4410号 · 商铺渗漏解除合同案',
    tags: ['合同解除', '维修义务'],
    court: '上海市浦东新区人民法院',
    summary: '相似案例（89%）：涉第三方装修导致渗漏时出租人的维修责任边界。',
    x: 470,
    y: 110,
    relations: [1]
  },
  {
    id: 3,
    title: '（2022）京0108民初8821号 · 商业租赁表见代理案',
    tags: ['合同解除', '表见代理'],
    court: '北京市海淀区人民法院',
    summary: '重点训练“反驳关系（Attack）”在代理权外观抗辩中的识别。',
    x: 460,
    y: 250,
    relations: [1, 4]
  },
  {
    id: 4,
    title: '（2024）沪0104民初6612号 · 医疗损害责任因果关系案',
    tags: ['因果关系'],
    court: '上海市徐汇区人民法院',
    summary: '多因一果场景下鉴定意见与因果力比例的要素提取训练。',
    x: 680,
    y: 190,
    relations: [3]
  }
]

const filteredCases = computed(() => {
  return cases.filter((c) => {
    const q = query.value.trim().toLowerCase()
    const matchQ = !q || c.title.toLowerCase().includes(q) || c.summary.toLowerCase().includes(q)
    const matchTag = selectedTag.value === '全部' || c.tags.includes(selectedTag.value)
    return matchQ && matchTag
  })
})

const selectedNode = computed(() => cases.find((c) => c.id === selectedNodeId.value) || cases[0])
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px;">
    <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px;">
      <div>
        <h2 style="margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.02em;">案例检索与知识图谱</h2>
      </div>

      <!-- Segmented View Toggle -->
      <div style="display: inline-flex; background: var(--g-surface-variant); padding: 4px; border-radius: 999px;">
        <button
          class="g-chip"
          :class="{ active: viewMode === 'graph' }"
          style="border: none; border-radius: 999px; height: 32px;"
          @click="viewMode = 'graph'"
        >
          <Network :size="14" /> 知识图谱
        </button>
        <button
          class="g-chip"
          :class="{ active: viewMode === 'list' }"
          style="border: none; border-radius: 999px; height: 32px;"
          @click="viewMode = 'list'"
        >
          <List :size="14" /> 案例列表
        </button>
      </div>
    </div>

    <!-- Search & Tag Chips -->
    <div class="g-card" style="padding: 16px 20px; display: flex; flex-direction: column; gap: 12px;">
      <div style="position: relative; display: flex; align-items: center;">
        <Search :size="18" class="g-search-icon" />
        <input
          v-model="query"
          class="g-search-input"
          placeholder="输入案号、关键词或争点快速检索..."
        />
      </div>
      <div style="display: flex; gap: 8px; flex-wrap: wrap;">
        <button
          v-for="t in tags"
          :key="t"
          class="g-chip"
          :class="{ active: selectedTag === t }"
          @click="selectedTag = t"
        >
          {{ t }}
        </button>
      </div>
    </div>

    <!-- Knowledge Graph View -->
    <div v-if="viewMode === 'graph'" style="display: grid; grid-template-columns: 1.5fr 1fr; gap: 18px;">
      <div
        class="g-card"
        style="padding: 0; overflow: hidden; min-height: 380px; background-image: radial-gradient(#d2d6dc 1px, transparent 1px); background-size: 20px 20px;"
      >
        <svg viewBox="0 0 820 360" style="width: 100%; height: 100%; display: block;">
          <!-- Edges -->
          <g stroke="#c4c7c5" stroke-width="2" stroke-dasharray="4 4">
            <line x1="260" y1="170" x2="470" y2="110" />
            <line x1="260" y1="170" x2="460" y2="250" />
            <line x1="460" y1="250" x2="680" y2="190" />
          </g>
          <!-- Nodes -->
          <g
            v-for="c in filteredCases"
            :key="c.id"
            style="cursor: pointer;"
            @click="selectedNodeId = c.id"
          >
            <circle
              :cx="c.x"
              :cy="c.y"
              :r="selectedNodeId === c.id ? 28 : 22"
              :fill="selectedNodeId === c.id ? '#1a73e8' : '#ffffff'"
              :stroke="selectedNodeId === c.id ? '#1a73e8' : '#747775'"
              stroke-width="2.5"
            />
            <text
              :x="c.x"
              :y="c.y + 4"
              text-anchor="middle"
              font-size="12"
              font-weight="600"
              :fill="selectedNodeId === c.id ? '#ffffff' : '#1f1f1f'"
            >
              案例{{ c.id }}
            </text>
            <text
              :x="c.x"
              :y="c.y + 44"
              text-anchor="middle"
              font-size="12"
              fill="#444746"
            >
              {{ c.tags[0] }}
            </text>
          </g>
        </svg>
      </div>

      <!-- Right Detail Card -->
      <aside class="g-card" style="display: flex; flex-direction: column; justify-content: space-between; gap: 16px;">
        <div>
          <div style="display: flex; gap: 6px; flex-wrap: wrap; margin-bottom: 10px;">
            <span v-for="t in selectedNode.tags" :key="t" class="g-badge g-badge-blue">{{ t }}</span>
          </div>
          <h3 style="margin: 0 0 6px; font-size: 16px; font-weight: 600; line-height: 1.45;">
            {{ selectedNode.title }}
          </h3>
          <div style="font-size: 12px; color: var(--g-text-muted); margin-bottom: 12px;">
            审理法院：{{ selectedNode.court }}
          </div>
          <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary); line-height: 1.65;">
            {{ selectedNode.summary }}
          </p>
        </div>

        <button class="g-btn-primary" type="button" @click="emit('open-workspace', selectedNode.title)">
          进入该案例训练 <ArrowRight :size="16" />
        </button>
      </aside>
    </div>

    <!-- List View -->
    <div v-else style="display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 16px;">
      <article v-for="c in filteredCases" :key="c.id" class="g-card" style="display: flex; flex-direction: column; justify-content: space-between; gap: 14px;">
        <div>
          <div style="display: flex; gap: 6px; margin-bottom: 10px;">
            <span v-for="t in c.tags" :key="t" class="g-badge g-badge-blue">{{ t }}</span>
          </div>
          <h3 style="margin: 0 0 6px; font-size: 15px; font-weight: 600;">{{ c.title }}</h3>
          <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary); line-height: 1.6;">{{ c.summary }}</p>
        </div>
        <button class="g-btn-tonal" type="button" @click="emit('open-workspace', c.title)">
          开始训练 <ArrowRight :size="15" />
        </button>
      </article>
    </div>
  </div>
</template>
