<template>
  <div
    class="doc-stage-progress"
    :class="{ compact }"
    :style="{ '--stage-count': stages.length, '--fill-percent': fillWidth }"
  >
    <div class="doc-stage-progress-bar">
      <div class="doc-stage-progress-track">
        <div class="doc-stage-progress-fill" />
      </div>
      <div class="doc-stage-progress-nodes">
        <div
          v-for="(item, idx) in nodeItems"
          :key="item.stage"
          class="doc-stage-progress-node"
          :class="item.state"
        >
          <span class="doc-stage-progress-dot" />
          <span class="doc-stage-progress-label">{{ item.label }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import {
  getWorkflowStages,
  stageProgressIndex,
  stageProgressLabel
} from '../../utils/taskRows'

const props = defineProps({
  stage: { type: String, default: '标注中' },
  workflowVersion: { type: Number, default: 2 },
  compact: { type: Boolean, default: false },
  stageLabelOverrides: { type: Object, default: () => ({}) }
})

const stages = computed(() => getWorkflowStages(props.workflowVersion))

const activeIndex = computed(() => stageProgressIndex(props.stage, props.workflowVersion))

const fillWidth = computed(() => {
  if (stages.value.length <= 1) return '0%'
  const ratio = activeIndex.value / (stages.value.length - 1)
  return `${Math.round(ratio * 100)}%`
})

const nodeItems = computed(() =>
  stages.value.map((stage, idx) => ({
    stage,
    label: props.stageLabelOverrides[stage] || stageProgressLabel(stage),
    state: idx < activeIndex.value ? 'done' : idx === activeIndex.value ? 'active' : 'pending'
  }))
)
</script>
