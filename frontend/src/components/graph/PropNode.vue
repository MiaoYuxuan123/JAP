<template>
  <div
    class="ag-prop-node"
    :style="{ '--prop-color': color }"
    :class="[data.tone,{
      'ag-prop-node--colored': Boolean(color),
      'ag-prop-node--highlighted': selected || data.highlighted,
      'ag-prop-node--editable': data.editable,
      'ag-prop-node--locked': data.locked
    }]"
  >
    <span v-if="data.locked" class="ag-lock-badge">锁</span>
    <span class="ag-prop-label">{{ data.label }}</span>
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
import { computed, inject } from 'vue'
import { annotationColor } from '../../utils/annotationColors'
import { Handle, Position } from '@vue-flow/core'

const props = defineProps({
  data: { type: Object, default: () => ({}) },
  selected: { type: Boolean, default: false }
})

const labels = inject('graphAnnotationLabels', null)
const color = computed(() => props.data.color || (props.data.tag ? annotationColor(props.data.tag, labels?.value) : undefined))

function onHandleClick(handleId) {
  if (!props.data.showHandles || !props.data.onHandlePick) return
  props.data.onHandlePick(handleId)
}

const handles = [
  { id: 'top', type: 'target', position: Position.Top, style: { left: '50%' } },
  { id: 'top-left', type: 'target', position: Position.Top, style: { left: '0%' } },
  { id: 'top-right', type: 'source', position: Position.Top, style: { left: '100%' } },
  { id: 'right', type: 'source', position: Position.Right, style: { top: '50%' } },
  { id: 'bottom-right', type: 'source', position: Position.Bottom, style: { left: '100%' } },
  { id: 'bottom', type: 'source', position: Position.Bottom, style: { left: '50%' } },
  { id: 'bottom-left', type: 'target', position: Position.Bottom, style: { left: '0%' } },
  { id: 'left', type: 'target', position: Position.Left, style: { top: '50%' } }
]
</script>

<style scoped>
.ag-prop-node {
  width: 100%;
  height: 100%;
  box-sizing: border-box;
  display: grid;
  place-items: center;
  border: 1.4px solid #1e293b;
  border-radius: 6px;
  background: #ffffff;
  font-size: 13px;
  font-weight: 700;
  color: #101d43;
  font-family: Inter, 'Microsoft YaHei', sans-serif;
  box-shadow: 0 2px 6px rgba(16, 29, 67, 0.05);
  pointer-events: none;
  position: relative;
}

.ag-prop-node[class*="tone-"]:not(.ag-prop-node--highlighted):not(.ag-prop-node--locked) {
  border-color: var(--prop-color,var(--tone-fg));
  color: var(--prop-color,var(--tone-fg));
  background: var(--tone-bg);
}

.ag-prop-node--editable {
  pointer-events: all;
  cursor: grab;
}

:deep(.ag-handle--visible) {
  pointer-events: all !important;
  cursor: crosshair;
}

.ag-prop-node--editable:active {
  cursor: grabbing;
}

.ag-prop-node--highlighted {
  border-color: #1769f5;
  border-width: 2px;
  color: #0f4ec2;
  background: #eff6ff;
  box-shadow: 0 0 0 4px rgba(23, 105, 245, .2), 0 4px 12px rgba(23, 105, 245, .18);
}

.ag-prop-node--locked {
  border-color: #6366f1;
  border-style: dashed;
  background: #f5f3ff;
  box-shadow: 0 0 0 4px rgba(99, 102, 241, .14);
}

.ag-prop-node--locked.ag-prop-node--highlighted {
  border-color: #1769f5;
  background: #eff6ff;
  box-shadow: 0 0 0 4px rgba(99, 102, 241, .16), 0 0 0 8px rgba(23, 105, 245, .2);
}

.ag-prop-node.ag-prop-node--colored {
  border-color: var(--prop-color);
  color: color-mix(in srgb, var(--prop-color) 80%, black);
  background: color-mix(in srgb, var(--prop-color) 17%, white);
}
.ag-prop-node.ag-prop-node--highlighted.ag-prop-node--colored {
  background: color-mix(in srgb, var(--prop-color) 30%, white);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--prop-color) 28%, transparent);
}

.ag-lock-badge {
  position: absolute;
  top: -11px;
  right: -11px;
  z-index: 2;
  height: 17px;
  min-width: 17px;
  padding: 0 4px;
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: #6366f1;
  color: #fff;
  font-size: 10px;
  font-weight: 700;
  line-height: 1;
  box-shadow: 0 2px 6px rgba(79, 70, 229, .26);
  pointer-events: none;
}

.ag-prop-label {
  padding: 0 6px;
  white-space: nowrap;
  pointer-events: none;
}
</style>

<style>
.ag-handle--visible {
  width: 7px !important;
  height: 7px !important;
  min-width: 7px !important;
  min-height: 7px !important;
  opacity: 1 !important;
  border: 1.5px solid #1769f5 !important;
  background: #fff !important;
  border-radius: 50%;
}

.ag-handle--snap {
  width: 9px !important;
  height: 9px !important;
  min-width: 9px !important;
  min-height: 9px !important;
  border: 2px solid #059669 !important;
  background: #ecfdf5 !important;
  box-shadow: 0 0 0 3px rgba(5, 150, 105, 0.22);
}
</style>
