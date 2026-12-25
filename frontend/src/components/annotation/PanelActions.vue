<script setup>
import { computed, inject } from 'vue'
import { Maximize2, Minimize2, Minus } from 'lucide-vue-next'

const props = defineProps({ panel: { type: String, required: true } })
const workspace = inject('workbenchPanels', null)
const name = computed(() => workspace?.labels[props.panel])
const focusLabel = computed(() => workspace?.focused.value ? '退出专注' : '只看' + name.value)
</script>

<template>
  <span v-if="workspace" class="panel-actions">
    <button type="button" :aria-label="focusLabel" :title="focusLabel" @click="workspace.focus(panel)">
      <Minimize2 v-if="workspace.focused.value" :size="15" /><Maximize2 v-else :size="15" />
    </button>
    <button type="button" :aria-label="'收起' + name" :title="'收起' + name"
      :disabled="workspace.count.value <= 1" @click="workspace.toggle(panel, false)">
      <Minus :size="17" />
    </button>
  </span>
</template>

<style scoped>
.panel-actions { display:inline-flex; margin-left:auto; gap:2px; flex:none; }
.panel-actions button { display:grid; place-items:center; width:28px; height:28px; border:none; border-radius:4px; color:#506582; background:transparent; cursor:pointer; padding:0; }
.panel-actions button:hover:enabled { background:#e8f0fe; color:#1555aa; }
.panel-actions button:disabled { opacity:.35; cursor:default; }
</style>
