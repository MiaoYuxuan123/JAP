<script setup>
import { computed, ref } from 'vue'
import {
  ArrowLeft,
  Sparkles,
  CheckCircle2,
  XCircle,
  BookmarkPlus,
  Send,
  X,
  Search,
  Lightbulb,
  BookOpen
} from 'lucide-vue-next'

const props = defineProps({
  caseTitle: { type: String, default: '（2024）京0105民初12840号 · 房屋租赁合同解除纠纷' }
})

const emit = defineEmits(['back', 'go-mistakes'])

const currentStep = ref(2) // 1: 要素划分, 2: 标签判别, 3: 关系/图示, 4: 批改复盘
const aiOpen = ref(false)
const submitted = ref(false)
const aiInput = ref('')

const steps = [
  { id: 1, label: '要素划分' },
  { id: 2, label: '标签判别（选择题）' },
  { id: 3, label: '关系与图示（选择题）' },
  { id: 4, label: '批改与复盘' }
]

const paragraphs = [
  {
    id: 'p1',
    text: '原告张某诉称：2023年3月1日，原告与被告李某签订《房屋租赁合同》，约定租期两年，月租金6000元。合同履行期间，案涉房屋卫生间主管道于2023年10月发生严重渗漏，导致地板大面积起翘。原告多次书面通知被告维修，被告均未在合理期限内履行维修义务。',
    highlight: '事实主张 · 违约事实'
  },
  {
    id: 'p2',
    text: '被告李某辩称：渗漏系楼上住户装修所致，并非被告原因造成；且原告在未获被告同意的情况下自行停付2023年11月起租金，已构成违约，被告有权解除合同并没收押金。',
    highlight: '抗辩理由 · 因果与过错'
  },
  {
    id: 'p3',
    text: '本院认为：出租人应当履行租赁物的维修义务，除非当事人另有约定。承租人在租赁物需要维修时可以请求出租人在合理期限内维修。出租人未履行维修义务的，承租人可以自行维修，维修费用由出租人负担。本案中，案涉房屋主管道渗漏已严重影响正常居住使用，被告经催告后仍未维修，原告据此主张解除合同于法有据。',
    highlight: '裁判理由 · 法律适用'
  }
]

const questions = ref([
  {
    id: 'q1',
    type: '标签判别',
    excerpt: '“原告多次书面通知被告维修，被告均未在合理期限内履行维修义务。”',
    prompt: '该句在法律论证结构中属于哪一类核心要素？',
    options: [
      { key: 'A', text: '程序性事实（诉讼过程描述）' },
      { key: 'B', text: '违约要件事实（催告与未履行维修义务）' },
      { key: 'C', text: '裁判结论（法院最终认定）' },
      { key: 'D', text: '一般背景陈述（无直接证明力）' }
    ],
    selected: 'B',
    correct: 'B',
    explanation: '根据《民法典》第713条，承租人催告出租人在合理期限内维修而未履行，是后续行使维修权或解除权的关键要件事实。'
  },
  {
    id: 'q2',
    type: '关系/图示',
    excerpt: '被告抗辩“渗漏系楼上住户所致” vs 法院认定“出租人负有维修义务”',
    prompt: '这两者在论证图谱中构成何种逻辑关系？',
    options: [
      { key: 'A', text: '支持关系（Support）：共同强化同一主张' },
      { key: 'B', text: '反驳/削弱关系（Attack）：法院说理直接否定被告抗辩' },
      { key: 'C', text: '并列关系（Parallel）：互不影响' },
      { key: 'D', text: '因果关系（Cause）：前者导致后者' }
    ],
    selected: 'A',
    correct: 'B',
    explanation: '出租人的法定维修义务不以“渗漏由出租人亲自造成”为前提，法院说理直接反驳了被告以“第三方原因”免责的抗辩。'
  }
])

const aiMessages = ref([
  {
    role: 'assistant',
    text: '你好！我是你的法学训练助手。我可以帮你检索相似历史案例，或在你卡壳时提供法理思路提示（不会直接剧透答案哦）。'
  }
])

const score = computed(() => {
  const right = questions.value.filter((q) => q.selected === q.correct).length
  return Math.round((right / questions.value.length) * 100)
})

function submitStep() {
  submitted.value = true
  currentStep.value = 4
}

function askAi(promptText) {
  const text = promptText || aiInput.value.trim()
  if (!text) return
  aiMessages.value.push({ role: 'user', text })
  aiInput.value = ''

  if (text.includes('相似')) {
    aiMessages.value.push({
      role: 'assistant',
      text: '为你找到 2 篇高度相似的历史训练案例：\n1. （2023）沪0115民初4410号（相似度 89%）：同样涉及“房屋渗漏+出租人未维修+承租人拒付租金”，核心争点在于法定维修义务与抗辩权边界。\n2. （2022）京0108民初8821号（相似度 82%）：重点训练“反驳关系（Attack）”的识别。'
    })
  } else {
    aiMessages.value.push({
      role: 'assistant',
      text: '思路提示：判断“出租人是否免责”时，先看《民法典》第712-713条规定的法定维修义务主体是谁，再看被告的抗辩是否能阻却该义务的成立。'
    })
  }
}
</script>

<template>
  <div style="display: flex; flex-direction: column; height: calc(100vh - 64px); background: var(--g-bg);">
    <!-- Compact Workbench Header -->
    <div
      style="height: 56px; background: var(--g-surface); border-bottom: 1px solid var(--g-border); padding: 0 20px; display: flex; align-items: center; justify-content: space-between; gap: 16px;"
    >
      <div style="display: flex; align-items: center; gap: 12px; min-width: 0;">
        <button class="g-icon-btn" type="button" @click="emit('back')" title="返回任务列表">
          <ArrowLeft :size="18" />
        </button>
        <div style="white-space: nowrap; overflow: hidden; text-overflow: ellipsis; font-size: 14px; font-weight: 600;">
          {{ props.caseTitle }}
        </div>
      </div>

      <!-- 4-Step Stepper -->
      <div style="display: flex; align-items: center; gap: 6px;">
        <button
          v-for="s in steps"
          :key="s.id"
          class="g-chip"
          :class="{ active: currentStep === s.id }"
          style="height: 30px; font-size: 12px; border-radius: 999px;"
          @click="currentStep = s.id"
        >
          {{ s.id }}. {{ s.label }}
        </button>
      </div>

      <!-- Right Actions: Single Primary CTA -->
      <div style="display: flex; align-items: center; gap: 8px;">
        <button class="g-btn-tonal" style="height: 34px; font-size: 13px;" type="button" @click="aiOpen = !aiOpen">
          <Sparkles :size="15" /> AI 助手
        </button>
        <button class="g-btn-text" style="height: 34px; font-size: 13px;" type="button">
          暂存
        </button>
        <button class="g-btn-primary" style="height: 34px; font-size: 13px;" type="button" @click="submitStep">
          提交并自动批改
        </button>
      </div>
    </div>

    <!-- Main Split Area -->
    <div style="flex: 1; display: flex; overflow: hidden; position: relative;">
      <!-- Left 60%: Immersive Judgment Reader -->
      <div style="flex: 1.35; overflow-y: auto; padding: 28px 36px;">
        <div class="g-card" style="max-width: 780px; margin: 0 auto; padding: 36px 44px;">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 20px;">
            <span class="g-badge g-badge-blue">裁判文书原文</span>
            <span style="font-size: 12px; color: var(--g-text-muted);">划选文本可快速标记要素</span>
          </div>

          <div style="display: flex; flex-direction: column; gap: 20px;">
            <div
              v-for="p in paragraphs"
              :key="p.id"
              style="padding: 14px 16px; border-radius: 12px; background: #fafbfc; border: 1px solid var(--g-border-subtle);"
            >
              <div style="margin-bottom: 8px;">
                <span class="g-badge g-badge-gray" style="font-size: 11px;">{{ p.highlight }}</span>
              </div>
              <p style="margin: 0; font-size: 15px; line-height: 1.85; color: var(--g-text-primary);">
                {{ p.text }}
              </p>
            </div>
          </div>
        </div>
      </div>

      <!-- Right 40%: Structured Quiz & Instant Auto-Grading -->
      <div style="flex: 1; border-left: 1px solid var(--g-border); background: var(--g-surface); overflow-y: auto; padding: 24px;">
        <div v-if="submitted" class="g-card" style="margin-bottom: 20px; background: var(--g-blue-tonal); border-color: transparent;">
          <div style="display: flex; justify-content: space-between; align-items: center;">
            <div>
              <div style="font-size: 12px; color: var(--g-blue-text); font-weight: 600;">自动批改完成</div>
              <div style="font-size: 24px; font-weight: 700; color: var(--g-blue-text); margin-top: 2px;">
                本次得分：{{ score }} 分
              </div>
            </div>
            <button class="g-btn-primary" style="height: 34px; font-size: 13px;" @click="emit('go-mistakes')">
              去错题本复盘
            </button>
          </div>
        </div>

        <div style="display: flex; flex-direction: column; gap: 20px;">
          <div
            v-for="(q, idx) in questions"
            :key="q.id"
            class="g-card"
            style="padding: 18px 20px;"
          >
            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px;">
              <span class="g-badge g-badge-blue">第 {{ idx + 1 }} 题 · {{ q.type }}</span>
              <span v-if="submitted && q.selected === q.correct" class="g-badge g-badge-green">
                <CheckCircle2 :size="12" /> 回答正确
              </span>
              <span v-else-if="submitted" class="g-badge g-badge-red">
                <XCircle :size="12" /> 已自动收录至错题本
              </span>
            </div>

            <div style="font-size: 12px; color: var(--g-text-muted); background: var(--g-bg); padding: 8px 12px; border-radius: 8px; margin-bottom: 10px;">
              {{ q.excerpt }}
            </div>

            <div style="font-size: 14px; font-weight: 600; margin-bottom: 12px; line-height: 1.5;">
              {{ q.prompt }}
            </div>

            <div style="display: flex; flex-direction: column; gap: 8px;">
              <button
                v-for="opt in q.options"
                :key="opt.key"
                type="button"
                @click="!submitted && (q.selected = opt.key)"
                style="text-align: left; padding: 10px 14px; border-radius: 10px; border: 1px solid var(--g-border); background: var(--g-surface); cursor: pointer; font-size: 13px; display: flex; gap: 10px; align-items: center; transition: all 0.15s ease;"
                :style="{
                  borderColor: q.selected === opt.key ? 'var(--g-blue)' : 'var(--g-border)',
                  background: q.selected === opt.key ? 'var(--g-blue-tonal)' : 'var(--g-surface)'
                }"
              >
                <strong style="color: var(--g-blue-text);">{{ opt.key }}.</strong>
                <span>{{ opt.text }}</span>
              </button>
            </div>

            <!-- Instant Explanation -->
            <div
              v-if="submitted"
              style="margin-top: 14px; padding: 12px 14px; border-radius: 10px; font-size: 13px; line-height: 1.6;"
              :style="{
                background: q.selected === q.correct ? 'var(--g-green-tonal)' : 'var(--g-red-tonal)',
                color: q.selected === q.correct ? '#137333' : '#a50e0e'
              }"
            >
              <strong>法理点拨（正确答案 {{ q.correct }}）：</strong>{{ q.explanation }}
            </div>
          </div>
        </div>
      </div>

      <!-- Slide-out AI Learning Assistant Drawer -->
      <aside
        v-if="aiOpen"
        style="width: 360px; border-left: 1px solid var(--g-border); background: var(--g-surface); display: flex; flex-direction: column; box-shadow: var(--g-shadow-md); z-index: 20;"
      >
        <div style="padding: 16px 18px; border-bottom: 1px solid var(--g-border); display: flex; justify-content: space-between; align-items: center;">
          <div style="display: flex; align-items: center; gap: 8px; font-weight: 600; font-size: 15px;">
            <Sparkles :size="18" color="#1a73e8" /> AI 学习助手
          </div>
          <button class="g-icon-btn" style="width: 32px; height: 32px;" @click="aiOpen = false">
            <X :size="16" />
          </button>
        </div>

        <div style="padding: 12px 16px; display: flex; flex-wrap: wrap; gap: 6px; border-bottom: 1px solid var(--g-border-subtle);">
          <button class="g-chip" style="font-size: 12px; height: 28px;" @click="askAi('搜索相似历史案例')">
            <Search :size="12" /> 搜索相似案例
          </button>
          <button class="g-chip" style="font-size: 12px; height: 28px;" @click="askAi('给点思路提示')">
            <Lightbulb :size="12" /> 给点思路提示
          </button>
          <button class="g-chip" style="font-size: 12px; height: 28px;" @click="askAi('解释要件事实')">
            <BookOpen :size="12" /> 解释要素定义
          </button>
        </div>

        <div style="flex: 1; overflow-y: auto; padding: 16px; display: flex; flex-direction: column; gap: 12px;">
          <div
            v-for="(m, i) in aiMessages"
            :key="i"
            style="padding: 10px 14px; border-radius: 12px; font-size: 13px; line-height: 1.6; white-space: pre-line;"
            :style="{
              alignSelf: m.role === 'user' ? 'flex-end' : 'flex-start',
              background: m.role === 'user' ? 'var(--g-blue)' : 'var(--g-surface-variant)',
              color: m.role === 'user' ? '#fff' : 'var(--g-text-primary)',
              maxWidth: '90%'
            }"
          >
            {{ m.text }}
          </div>
        </div>

        <form
          @submit.prevent="askAi()"
          style="padding: 12px 16px; border-top: 1px solid var(--g-border); display: flex; gap: 8px;"
        >
          <input
            v-model="aiInput"
            class="g-search-input"
            style="height: 38px; padding: 0 14px; border-radius: 999px;"
            placeholder="问问相似案例或法理思路..."
          />
          <button class="g-btn-primary" style="height: 38px; width: 38px; padding: 0;" type="submit">
            <Send :size="15" />
          </button>
        </form>
      </aside>
    </div>
  </div>
</template>
