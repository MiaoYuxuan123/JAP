<script setup>
import { computed, ref } from 'vue'
import { relationSemanticKey } from '../../utils/reviewHelpers'
import PanelActions from './PanelActions.vue'
import GraphCanvas from '../GraphCanvas.vue'
const props = defineProps({
  propositions: Array, relations: { type:Array, default:()=>[] }, layout:Object, legacyPositions:Object,
  selectedId:String, readonly:Boolean, focusRequest:Number, legend:Array
})
const emit = defineEmits(['select','layout'])
const refresh = ref(0)
const selected = computed(()=>props.relations.find(r=>r.relId===props.selectedId))
const keyFor = row => relationSemanticKey(row,props.relations,props.propositions)
function selectRelation(key) {
  const row = props.relations.find(r=>r.relId===key) || props.relations.find(r=>keyFor(r)===key)
  if (row) emit('select',row.relId)
}
</script>
<template>
  <div class="graph-heading"><strong>论证图谱</strong><slot />
    <button type="button" @click="refresh++">刷新</button><PanelActions panel="showGraph" />
  </div>
  <div v-if="!propositions?.length && !layout?.nodes?.length" class="graph-placeholder">暂无图谱</div>
  <GraphCanvas v-else :key="refresh" :propositions="propositions" :relations="relations" :legend="legend"
    :layout-override="layout || null" :legacy-positions="legacyPositions" include-unlinked :movable="!readonly"
    :min-zoom="0.01" :active-prop-id="selected ? '' : selectedId" :active-relation-id="selected?.relId || ''"
    :active-relation-key="keyFor(selected)" :focus-relation-request="selected ? focusRequest || 1 : 0"
    @select-prop="$emit('select',$event.propId)" @select-relation="selectRelation" @update:layout-override="$emit('layout',$event)" />
</template>
<style scoped>
.graph-heading{display:flex;align-items:center;gap:8px;padding:5px 12px;font-size:14px;border-bottom:1px solid #dae1eb}
.graph-heading strong{margin-right:auto}
.graph-heading :deep(.panel-actions){margin-left:0}
.graph-heading > button, .graph-heading :slotted(button){font:inherit;color:#1358af;border:none;background:transparent;cursor:pointer}
.graph-placeholder{margin:auto;color:#63758a}
.graph-canvas{flex:1;min-height:0}
</style>
