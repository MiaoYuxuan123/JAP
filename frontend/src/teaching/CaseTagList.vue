<script setup>
import { computed } from 'vue'
import { shortCaseTag, tagTone } from './shared'

const props = defineProps({
  tags: { type: Array, default: () => [] },
  max: { type: Number, default: 2 },
  placement: { type: String, default: 'top' }
})

const normalized = computed(() => [...new Set((props.tags || []).filter(Boolean))])
const visible = computed(() => normalized.value.slice(0, props.max))
const overflow = computed(() => Math.max(0, normalized.value.length - props.max))
</script>

<template>
  <el-popover
    v-if="normalized.length"
    :trigger="['hover', 'focus', 'click']"
    :placement="placement"
    :width="240"
    :content="normalized.join('、')"
  >
    <template #reference>
      <button type="button" class="case-tag-trigger" :aria-label="normalized.join('、')" @click.stop>
        <span
          v-for="t in visible"
          :key="t"
          class="case-tag tonal-tag"
          :class="tagTone(t)"
          :title="t"
        >{{ shortCaseTag(t) }}</span>
        <span v-if="overflow > 0" class="case-tag-more">+{{ overflow }}</span>
      </button>
    </template>
  </el-popover>
</template>

<style scoped>
.case-tag-trigger {
  display: inline-flex;
  align-items: center;
  min-width: 0;
  max-width: 100%;
  gap: 4px;
  padding: 0;
  min-height: 28px;
  border: 0;
  background: transparent;
  font: inherit;
  color: inherit;
  cursor: pointer;
}
.case-tag {
  display: inline-flex;
  box-sizing: border-box;
  align-items: center;
  justify-content: center;
  width: 3em;
  min-width: 3em;
  height: 24px;
  line-height: 1;
  padding: 0 4px;
  text-align: center;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.case-tag-more {
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
  white-space: nowrap;
}
</style>
