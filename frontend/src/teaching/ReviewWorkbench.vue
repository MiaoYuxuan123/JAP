<script setup>
import { computed } from 'vue'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'

const props = defineProps({ item: { type: Object, required: true }, answered: Boolean })
defineEmits(['capture'])
const target = computed(() => props.item.miniGraph?.studentRel?.relId || props.item.stuProp?.propId ||
  props.item.miniGraph?.members?.find(m => props.item.latestAnswer?.propositions?.some(p => p.propId === m.propId))?.propId || '')
</script>

<template>
  <div class="mistake-workspace">
    <div v-if="item.body && item.latestAnswer" class="review-context">
      <AnnotationWorkbench readonly :model-value="item.latestAnswer" :body="item.body"
        :guide="item.guideConfig" :initial-selection="target" :segmentation="item.mode === 'SEGMENTATION'"
        :allow-capture="!answered && item.drill?.type === 'segment'"
        @capture="$emit('capture', $event)" />
    </div>
    <p v-else role="status">该次答卷缺少原文或标注快照，仅显示已保留的题目内容。</p>
    <slot />
  </div>
</template>

<style scoped>
.review-context { display:flex; flex-direction:column; height:clamp(440px,60vh,740px); margin-bottom:12px; }
.mistake-workspace { min-width:0; }
</style>
