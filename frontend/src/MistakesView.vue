<script setup>
import { computed, ref } from 'vue'
import { CheckCircle2, RotateCcw, ChevronDown, ChevronUp } from 'lucide-vue-next'

const emit = defineEmits(['open-workspace'])

const typeFilter = ref('全部')
const statusFilter = ref('pending')
const expandedId = ref(null)

const mistakes = ref([
  {
    id: 1,
    headline: '反驳关系误判：法定维修义务不因第三方原因免除',
    caseTitle: '（2024）京0105民初12840号 · 房屋租赁合同解除纠纷',
    tag: '合同纠纷',
    errorType: '关系/图示',
    status: 'pending',
    excerpt: '被告抗辩“渗漏系楼上住户所致” vs 法院认定“出租人负有维修义务”',
    yourAnswer: 'A. 支持关系',
    correctAnswer: 'B. 反驳/削弱关系',
    reason: '出租人的法定维修义务不以“渗漏由出租人亲自造成”为前提，法院说理直接反驳了被告以“第三方原因”免责的抗辩。'
  },
  {
    id: 2,
    headline: '要素归类混淆：司法鉴定意见 ≠ 当事人陈述',
    caseTitle: '（2024）沪0104民初6612号 · 医疗损害责任因果关系案',
    tag: '侵权责任',
    status: 'pending',
    errorType: '标签判别',
    excerpt: '“鉴定意见载明：院方未尽到高度注意义务，与损害后果之间存在一定因果关系，参与度为30%。”',
    yourAnswer: 'A. 当事人陈述',
    correctAnswer: 'C. 证据认定与因果力评价',
    reason: '司法鉴定意见经质证采信后，属于法院认定因果关系及责任比例的核心依据，而非单纯的当事人陈述。'
  },
  {
    id: 3,
    headline: '要素漏划：竞业限制补偿金数额属于履行对价事实',
    caseTitle: '（2024）粤0305民初9011号 · 竞业限制违约金酌减案',
    tag: '劳动争议',
    status: 'mastered',
    errorType: '要素划分',
    excerpt: '“劳动者月均工资为1.8万元，竞业限制补偿金为每月5400元。”',
    yourAnswer: '漏划补偿金要素',
    correctAnswer: '履行对价事实',
    reason: '补偿金标准是否达到法定或合理比例，是判断违约金是否过高的重要参照基准。'
  }
])

const filtered = computed(() => {
  return mistakes.value.filter((m) => {
    const matchType = typeFilter.value === '全部' || m.errorType === typeFilter.value
    const matchStatus = statusFilter.value === 'all' || m.status === statusFilter.value
    return matchType && matchStatus
  })
})

function toggleExpand(id) {
  expandedId.value = expandedId.value === id ? null : id
}

function toggleMastered(item) {
  item.status = item.status === 'mastered' ? 'pending' : 'mastered'
}
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px; width: 100%;">
    <!-- Header -->
    <div style="display: flex; justify-content: space-between; align-items: flex-end; flex-wrap: wrap; gap: 12px;">
      <div>
        <h2 style="margin: 0; font-size: 24px; font-weight: 700; letter-spacing: -0.02em;">错题本</h2>
      </div>

      <div style="display: flex; gap: 8px;">
        <button class="g-chip" :class="{ active: statusFilter === 'pending' }" @click="statusFilter = 'pending'">待订正</button>
        <button class="g-chip" :class="{ active: statusFilter === 'mastered' }" @click="statusFilter = 'mastered'">已掌握</button>
        <button class="g-chip" :class="{ active: statusFilter === 'all' }" @click="statusFilter = 'all'">全部</button>
      </div>
    </div>

    <!-- Type Filter -->
    <div style="display: flex; gap: 8px; flex-wrap: wrap;">
      <button
        v-for="t in ['全部', '要素划分', '标签判别', '关系/图示']"
        :key="t"
        class="g-chip"
        :class="{ active: typeFilter === t }"
        @click="typeFilter = t"
      >
        {{ t }}
      </button>
    </div>

    <!-- Scannable Mistake Cards -->
    <div style="display: flex; flex-direction: column; gap: 14px;">
      <article
        v-for="m in filtered"
        :key="m.id"
        class="g-card"
        style="padding: 20px 24px; display: flex; flex-direction: column; gap: 14px;"
      >
        <!-- Top Meta (Small, Muted) -->
        <div style="display: flex; justify-content: space-between; align-items: center; gap: 8px;">
          <div style="display: flex; align-items: center; gap: 8px;">
            <span class="g-badge g-badge-amber">{{ m.errorType }}</span>
            <span style="font-size: 12px; color: var(--g-text-muted);">{{ m.tag }} · {{ m.caseTitle }}</span>
          </div>
          <span v-if="m.status === 'mastered'" class="g-badge g-badge-green">
            <CheckCircle2 :size="12" /> 已掌握
          </span>
        </div>

        <!-- Primary Headline (Large, Bold, High Contrast) -->
        <h3 style="margin: 0; font-size: 18px; font-weight: 600; color: var(--g-text-primary); line-height: 1.4;">
          {{ m.headline }}
        </h3>

        <!-- Compact Answer Comparison -->
        <div style="display: flex; align-items: center; gap: 12px; flex-wrap: wrap; font-size: 14px;">
          <span style="padding: 4px 12px; border-radius: 8px; background: var(--g-red-tonal); color: #a50e0e; font-weight: 500;">
            误选：{{ m.yourAnswer }}
          </span>
          <span style="color: var(--g-text-muted);">→</span>
          <span style="padding: 4px 12px; border-radius: 8px; background: var(--g-green-tonal); color: #137333; font-weight: 600;">
            正解：{{ m.correctAnswer }}
          </span>
        </div>

        <!-- Collapsible Detail (Progressive Disclosure) -->
        <div
          v-if="expandedId === m.id"
          style="padding: 14px 16px; background: var(--g-bg); border-radius: 12px; display: flex; flex-direction: column; gap: 8px; font-size: 13px; line-height: 1.65;"
        >
          <div style="color: var(--g-text-secondary);">
            <strong>原文片段：</strong>{{ m.excerpt }}
          </div>
          <div style="color: var(--g-text-primary);">
            <strong>法理点拨：</strong>{{ m.reason }}
          </div>
        </div>

        <!-- Action Row -->
        <div style="display: flex; justify-content: space-between; align-items: center; padding-top: 4px;">
          <button class="g-btn-text" style="padding-left: 0;" type="button" @click="toggleExpand(m.id)">
            <component :is="expandedId === m.id ? ChevronUp : ChevronDown" :size="16" />
            {{ expandedId === m.id ? '收起解析' : '展开原句与解析' }}
          </button>

          <div style="display: flex; gap: 8px;">
            <button class="g-btn-text" type="button" @click="toggleMastered(m)">
              {{ m.status === 'mastered' ? '移回待订正' : '标为已掌握' }}
            </button>
            <button class="g-btn-primary" style="height: 36px;" type="button" @click="emit('open-workspace', m.caseTitle)">
              <RotateCcw :size="14" /> 立即重练
            </button>
          </div>
        </div>
      </article>
    </div>
  </div>
</template>
