<script setup>
defineProps({ modelValue: String, label: String, editing: Boolean })
defineEmits(['update:modelValue'])
const modes = [
  { key: 'standard', label: '完整视图', editLabel: '标准三栏' },
  { key: 'focus', label: '专注原文' },
  { key: 'graph', label: '全景图谱', editLabel: '原文与图谱' }
]
</script>

<template>
  <div class="mf-mode-switch" role="group" :aria-label="label">
    <button v-for="mode in modes" :key="mode.key" type="button" class="mf-mode-btn"
      :class="{ active: modelValue === mode.key }" :aria-pressed="modelValue === mode.key"
      @click="$emit('update:modelValue', mode.key)">
      {{ editing && mode.editLabel ? mode.editLabel : mode.label }}
    </button>
  </div>
</template>
