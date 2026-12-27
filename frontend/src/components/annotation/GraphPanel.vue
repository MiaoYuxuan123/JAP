<script setup>
import { computed } from 'vue'
import { relationSemanticKey } from '../../utils/reviewHelpers'
import PanelActions from './PanelActions.vue'
import GraphCanvas from '../GraphCanvas.vue'
const props = defineProps({
  propositions: Array, relations: { type:Array, default:()=>[] }, layout:Object, legacyPositions:Object,
  selectedId:String, readonly:Boolean, focusRequest:Number, legend:Array
})
const emit = defineEmits(['select','layout'])
const selected = computed(()=>props.relations.find(r=>r.relId===props.selectedId))
const keyFor = row => relationSemanticKey(row,props.relations,props.propositions)
function selectRelation(key) {
  const row = props.relations.find(r=>r.relId===key) || props.relations.find(r=>keyFor(r)===key)
  if (row) emit('select',row.relId)
}
</script>
<template>
  <div class="graph-heading"><strong>论证图谱</strong><span class="graph-heading-spacer" /><slot />
    <PanelActions panel="showGraph" />
  </div>
  <div v-if="!propositions?.length && !layout?.nodes?.length" class="graph-placeholder">暂无图谱</div>
  <GraphCanvas v-else :propositions="propositions" :relations="relations" :legend="legend"
    :layout-override="layout || null" :legacy-positions="legacyPositions" include-unlinked :movable="!readonly"
    :min-zoom="0.01" :active-prop-id="selected ? '' : selectedId" :active-relation-id="selected?.relId || ''"
    :active-relation-key="keyFor(selected)" :focus-relation-request="selected ? focusRequest || 1 : 0"
    @select-prop="$emit('select',$event.propId)" @select-relation="selectRelation" @update:layout-override="$emit('layout',$event)" />
</template>
<style scoped>
.graph-heading{display:flex;align-items:center;gap:8px;padding:5px 12px;font-size:14px;border-bottom:1px solid #dae1eb}
.graph-heading strong{margin-right:auto}
.graph-heading-spacer{flex:1}
.graph-heading :deep(.panel-actions){margin-left:0}
.graph-heading :slotted(button){display:inline-flex;align-items:center;justify-content:center;min-height:32px;padding:0 12px;border:1px solid #d6dee8;border-radius:var(--g-radius-control);background:#fff;color:#315274;font:500 13px/1.2 var(--g-font,inherit);cursor:pointer}.graph-heading :slotted(button):hover{background:#f1f6fb;border-color:#b7c8da}
.graph-placeholder{flex:1;min-height:0;width:100%;margin:0;padding:24px;border:0;border-radius:0;background:transparent;display:grid;place-items:center;color:#63758a;font-size:14px}
.graph-canvas{flex:1;min-height:0}
</style>
