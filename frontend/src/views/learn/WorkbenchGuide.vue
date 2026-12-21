<script setup>
import { ElTour, ElTourStep } from 'element-plus'
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { CircleHelp } from 'lucide-vue-next'
import { useAuthStore } from '../../stores/auth'

const props = defineProps({
  mode: { type: String, required: true },
  assignment: Boolean,
  relationQuiz: Boolean,
  autoStart: Boolean
})
const auth = useAuthStore()
const key = `mingfa:workbench-guide:v1:${auth.user?.id ?? 'guest'}`
const open = ref(false)
const trigger = ref(null)
const steps = computed(() => {
  const preview = props.mode === 'XRAY'
  const paper = {
    XRAY: '点击标出的句子，追踪支持它的要素。用原文上方的筛选按钮单独查看事实、规范或结论。',
    SEGMENTATION: '划选一个完整命题，点击「确认提取该片段」。需要调整边界时，删除原片段再重新划选。',
    ELEMENT_QUIZ: '点击原文中的标记，结合上下文判断这句话是在陈述事实、引用规范，还是给出结论。',
    RELATION_PUZZLE: '先读标记的句子，记下它们的编号，判断哪一句为另一句提供了依据。',
    FULL_GRAPH: '划选一个完整命题，再选性质标签。系统会按原文顺序编号，点击标记可修改标签。'
  }
  const tool = props.relationQuiz
    ? ['判断关系', '按题卡中的成员顺序判断关系类型。可以重新选择，提交前请检查未答项。']
    : ({
        XRAY: ['对照论证图', '点击图中的要素回到原句。可放大查看局部，用「适应」恢复全图。'],
        SEGMENTATION: ['核对切分', '点击片段清单中的条目回看原文，检查遗漏和重复。误删时可用顶部的撤销按钮。'],
        ELEMENT_QUIZ: ['选择标签', '从分组中选择标签。用上一句、下一句回看答案，进度条显示已完成的数量。']
      })[props.mode] || ['建立关系', '先选关系类型，再依次选成员。例如 P1 支持 P2，先选 P1 再选 P2。核对方向后点击「添加关系」。']
  const target = preview ? '.graph-stage-head' : props.mode === 'ELEMENT_QUIZ' ? '.quiz-head' : '.tool-head'
  return [
    ['.paper-header', '阅读原文', paper[props.mode]],
    [target, ...tool],
    ['.assistant-trigger', '查找相似案例', '输入争点、法条或文书片段查找参考资料。关闭助手后可以继续阅读或作答。'],
    ['.wb-submit-btn', preview ? '开始练习' : '检查并提交', preview
      ? '看完示范后，可从这里开始要素定性练习。'
      : props.assignment ? '修改会自动保存为草稿。检查完成后点击「提交作答」，确认提交后再查看批改。' : '完成练习后提交，查看作答与参考标注的差异。']
  ]
})

onMounted(async () => {
  if (!props.autoStart) return
  try { if (localStorage.getItem(key)) return } catch { return }
  await nextTick()
  open.value = true
})
watch(open, value => {
  if (value) return
  try { localStorage.setItem(key, 'seen') } catch { /* 存储不可用时仍可手动打开 */ }
  nextTick(() => trigger.value?.focus({ preventScroll: true }))
})
</script>

<template>
  <button ref="trigger" type="button" class="wb-tool-btn guide-trigger" @click="open = true">
    <CircleHelp :size="15" /> 操作指南
  </button>
  <el-tour v-model="open" :target-area-clickable="false" :scroll-into-view-options="{ behavior: 'instant', block: 'center' }" :content-style="{ width: 'min(340px, 92vw)' }">
    <template #indicators="{ current, total }">
      <span class="guide-step">{{ current + 1 }} / {{ total }}</span>
      <el-button link @click="open = false">跳过</el-button>
    </template>
    <el-tour-step v-for="([target, title, description], i) in steps" :key="target"
      :target="'.wb-root ' + target" :title="title" :description="description"
      :placement="i === 1 ? 'top' : 'bottom'"
      :prev-button-props="{ children: '上一步' }"
      :next-button-props="{ children: i === steps.length - 1 ? '完成' : '下一步' }" />
  </el-tour>
</template>

<style scoped>
.guide-step { margin-right: 8px; color: #475569; font-size: 13px; }
</style>
