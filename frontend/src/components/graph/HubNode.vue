<template>
  <div
    class="ag-hub-node"
    :class="[hubClass, {
      'ag-hub-node--editable': data.editable,
      'ag-hub--highlighted': selected || data.highlighted,
      'ag-hub--locked': data.locked
    }]"
  >
    <span v-if="data.locked" class="ag-hub-lock-dot"></span>
    <span v-if="showPlus" class="ag-hub-plus">+</span>
    <Handle
      v-for="handle in handles"
      :key="handle.id"
      :id="handle.id"
      :type="handle.type"
      :position="handle.position"
      :style="handle.style"
      :class="{
        'ag-handle--visible': data.showHandles,
        'ag-handle--snap': data.snapHandleId === handle.id
      }"
      @click.stop="onHandleClick(handle.id)"
    />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { Handle, Position } from '@vue-flow/core'

const props = defineProps({
  data: { type: Object, default: () => ({}) },
  selected: { type: Boolean, default: false }
})

const hubClass = computed(() => {
  const k = props.data.hubKind || 'hub-m'
  return `ag-hub--${k.replace('hub-', '')}`
})

const showPlus = computed(() => {
  const k = props.data.hubKind || ''
  return ['hub-j', 'hub-m'].includes(k)
})

const handles = [
  { id: 'center-source', type: 'source', position: Position.Top, style: { left: '50%', top: '50%', transform: 'translate(-50%, -50%)' } },
  { id: 'center-target', type: 'target', position: Position.Top, style: { left: '50%', top: '50%', transform: 'translate(-50%, -50%)' } }
]

function onHandleClick(handleId) {
  if (!props.data.showHandles || !props.data.onHandlePick) return
  props.data.onHandlePick(handleId)
}
</script>

<style scoped>
.ag-hub-node {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  border-radius: 50%;
  display: grid;
  place-items: center;
  pointer-events: none;
  position: relative;
}

.ag-hub-node--editable {
  pointer-events: all;
  cursor: grab;
}

.ag-hub-node--editable:active {
  cursor: grabbing;
}

.ag-hub--s {
  background: #1e293b;
  border: none;
}

.ag-hub--a,
.ag-hub--m,
.ag-hub--j {
  background: #fff;
  border: 1.8px solid #1e293b;
}

.ag-hub-plus {
  font-size: 14px;
  font-weight: 700;
  line-height: 1;
  color: #1e293b;
  user-select: none;
  pointer-events: none;
}

.ag-hub--highlighted {
  border-color: #1769f5;
  box-shadow: 0 0 0 5px rgba(23, 105, 245, .22), 0 0 14px rgba(23, 105, 245, .36);
}

.ag-hub--s.ag-hub--highlighted {
  background: #1769f5;
}

.ag-hub--highlighted .ag-hub-plus {
  color: #1769f5;
}

.ag-hub--locked {
  box-shadow: 0 0 0 6px rgba(99, 102, 241, .18);
}

.ag-hub--locked.ag-hub--s {
  background: #6366f1;
}

.ag-hub--locked.ag-hub--a,
.ag-hub--locked.ag-hub--m,
.ag-hub--locked.ag-hub--j {
  border-color: #6366f1;
  border-style: dashed;
}

.ag-hub-lock-dot {
  position: absolute;
  inset: -7px;
  border: 1px dashed #6366f1;
  border-radius: 50%;
  pointer-events: none;
}
</style>
