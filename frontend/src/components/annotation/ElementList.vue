<script setup>
import { annotationStyle } from '../../utils/annotationColors'
import PanelActions from './PanelActions.vue'
import { computed, ref, watch } from 'vue'
import { relationTone, tagTone } from '../../teaching/shared'
import { relationDisplayRows } from '../../utils/reviewHelpers'
const props = defineProps({ propositions:Array, relations:Array, body:String, selectedId:String, memberIds:Array, legend:Array, types:Array,
  readonly:Boolean, locked:Boolean, height:Number, startResize:Function, resizeByKey:Function, segmentation:Boolean, showProps:Boolean, showRelations:Boolean })
const emit = defineEmits(['select','edit','remove','move'])
const root = ref(null)
const dragging = ref('')
const rows = computed(()=>relationDisplayRows(props.relations,props.propositions,props.types).map(row =>
  row.type ? row : { ...row, formula:row.expression || '待判别关系', typeText:'待判别' }
))
const textOf = p => (p.text || props.body.slice(p.startPos,p.endPos)).replace(/\\r\\n|\\[rn]|[\r\n]+/g, ' ').trim()
const tagOf = p => props.legend.find(t=>t.code===p.tag)
function drop(index) {
  if (dragging.value) emit('move', dragging.value, index)
  dragging.value = ''
}
watch(()=>props.selectedId,()=>root.value?.querySelector('.active')?.scrollIntoView?.({block:'nearest'}),{flush:'post'})
</script>
<template>
  <div ref="root" class="items-pane">
    <strong v-if="showProps" class="section-title">要素列表 · {{ propositions.length }}<PanelActions panel="list" /></strong>
    <div v-if="showProps" class="items" :style="!showRelations ? {} : {flex:'0 1 '+height+'px'}">
      <div v-for="(p,index) in propositions" :key="p.elementId || p.propId" :data-list-prop-id="p.propId"
        class="item proposition-table-row" :style="annotationStyle(p.tag, legend)" :class="{active:selectedId===p.propId,related:memberIds.includes(p.propId)}"
        @dragover.prevent @drop.prevent="drop(index)" @click="$emit('select',p.propId)">
        <span class="number" :draggable="!readonly && !locked" :title="locked || readonly ? p.propId : '拖动调整顺序'"
          @dragstart="dragging=p.propId" @dragend="dragging=''">{{ p.propId }}</span>
        <button class="item-name" type="button" :title="textOf(p)">{{ textOf(p) }}</button>
        <button v-if="!segmentation" type="button" class="item-tag" :class="tagTone(p.tag)"
          :style="annotationStyle(p.tag, legend)" :title="tagOf(p)?.name || '未定性'"
          @click.stop="readonly ? $emit('select',p.propId) : $emit('edit',p.propId,$event)">{{ p.tag || '未定性' }}</button>
        <button v-if="!readonly && !locked" class="remove" type="button" :aria-label="'删除'+p.propId" @click.stop="$emit('remove',p.propId)">×</button>
      </div>
      <p v-if="!propositions.length">暂无要素</p>
    </div>
    <template v-if="showRelations">
      <div v-if="showProps" class="resize-handle resize-handle--row" role="separator" tabindex="0" aria-label="要素列表高度"
        @pointerdown="startResize('proposition',$event)" @keydown="resizeByKey('proposition',$event)"></div>
      <strong class="section-title">关系列表 · {{ rows.length }}<PanelActions panel="relations" /></strong>
      <div class="items">
        <div v-for="r in rows" :key="r.relId" :data-list-rel-id="r.relId" class="item relation-table-row"
          :class="{active:selectedId===r.relId}" @click="$emit('select',r.relId)">
          <span class="number">{{ r.relId }}</span>
          <button class="item-name" type="button" :title="r.formula">{{ r.formula }}</button>
          <span class="item-tag" :class="relationTone(r.type)">{{ r.typeText }}</span>
          <button v-if="!readonly" type="button" @click.stop="$emit('edit',r.relId,$event)">编辑</button>
          <button v-if="!readonly" class="remove" type="button" :aria-label="'删除'+r.relId" @click.stop="$emit('remove',r.relId)">×</button>
        </div>
        <p v-if="!rows.length">暂无关系</p>
      </div>
    </template>
  </div>
</template>
<style scoped>
.items-pane{display:flex;flex-direction:column;min-height:0;height:100%;font-size:13px}
.items-pane .section-title{display:flex;align-items:center;flex:none;padding:5px 12px;margin:0;border-bottom:1px solid #e5eaf1;font-size:14px}
.items{min-height:80px;flex:1;overflow:auto}
.items-pane .item{display:flex;align-items:center;gap:5px;padding:8px;min-height:42px;border-bottom:1px solid #eef1f6;cursor:pointer}
.items-pane .item:hover,.related{background:#f3f8ff}
.items-pane .item.active{background:#e1edff}
.items-pane .proposition-table-row.related {background:color-mix(in srgb,var(--tone-fg) 8%,white)}
.items-pane .proposition-table-row.active {background:var(--tone-bg);box-shadow:inset 4px 0 var(--tone-fg)}
.proposition-table-row .number {color:var(--tone-fg);font-weight:700}
.proposition-table-row .item-tag {font-weight:650;color:color-mix(in srgb,var(--tone-fg) 80%,black)}
.proposition-table-row.active .item-tag {background:var(--tone-fg);color:white}
.number{min-width:30px;color:#475b73;font-weight:600}
.number[draggable=true]{cursor:grab}
.number[draggable=true]:before{content:'⠿';color:#8998ad}
button{border:0;padding:3px;background:none;cursor:pointer;font:inherit;color:#1458ae}
.item-name{flex:1;min-width:0;text-align:left;overflow:hidden;white-space:nowrap;text-overflow:ellipsis;color:#23334b}
.item-tag{box-sizing:border-box;display:inline-flex;align-items:center;justify-content:center;width:5.5em;min-width:5.5em;min-height:30px;padding:0 7px;background:var(--tone-bg);color:var(--tone-fg);border-radius:var(--g-radius-control);white-space:nowrap;text-align:center}
.remove{font-size:18px;color:#af4352}
p{text-align:center;color:#66778c}
.resize-handle--row{height:10px;cursor:row-resize;touch-action:none;background:linear-gradient(#cfdae6,#cfdae6) center/52px 3px no-repeat}
</style>
