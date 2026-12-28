<script setup>
import { defineAsyncComponent, computed, ref, watch, toRaw, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAnnotationEditor } from '../../composables/useAnnotationEditor'
import { annotationStyle } from '../../utils/annotationColors'
import { dependents } from '../../utils/annotationEdits'
import { relationSemanticKey, selectedPropositionIds } from '../../utils/reviewHelpers'
import { mergeDocumentWithAnnotation, propositionsForGraphEditor } from '../../utils/graphDocument'
import { tagLabels, relationLabels, tagTone } from '../../teaching/shared'
import WorkbenchLayout from '../WorkbenchLayout.vue'
import ElementList from './ElementList.vue'
import SourceText from './SourceText.vue'
import GraphPanel from './GraphPanel.vue'
import PanelActions from './PanelActions.vue'
import RelationBuilder from './RelationBuilder.vue'

defineOptions({ inheritAttrs:false })
const props = defineProps({
  initialSelection:String, allowCapture:Boolean, inlineSettings:Boolean, modelValue:Object, body:String, guide:Object, readonly:Boolean, locked:Boolean, relationsOnly:Boolean, layoutPreset:String,
  graphEditor:String, documentTitle:String, beforeEditGraph:Function,
  saveStatus:String, saving:Boolean, canSave:Boolean, segmentation:Boolean
})
const emit = defineEmits(['update:modelValue','save','select','capture','graph-saved'])
const { state, dispatch, undo, redo, canUndo, canRedo, reset } = useAnnotationEditor({
  initial:props.modelValue, permissions:()=>props, guide:()=>props.guide
})
const GraphEditorView = defineAsyncComponent(() => import('../../views/GraphEditorView.vue'))
const editingGraph = ref(false)
const editorPropositions = computed(() => {
  const { propositions, relations } = state.value
  return propositionsForGraphEditor(propositions, relations, propositions)
})
const activeRelation = computed(() => state.value.relations.find(r => r.relId === selected.value))
function editGraph() {
  if (props.beforeEditGraph && !props.beforeEditGraph()) return
  editingGraph.value = true
}
function saveGraph(layout) {
  if (props.graphEditor === 'research') emit('graph-saved', layout)
  else change({ kind:'layout', layout })
}
const menu = ref(null)
const layoutRef = ref(null)
const settingsTarget = ref(null)
const builder = ref(null)
const focusRequest = ref(0)
const merging = ref(false)
const selected = computed(()=>state.value.selectedId)
const selectedProp = computed(() => state.value.propositions.find(p => p.propId === selected.value))
function choices(items, fallback) {
  return items?.length ? items.map(t=>({...t,code:t.shortName || t.code})) :
    Object.entries(fallback).map(([code,name])=>({code,name}))
}
const labels = computed(()=>choices(props.guide?.primaryTags?.length
  ? [...props.guide.primaryTags,...(props.guide.secondaryTags || [])] : null, tagLabels))
const legend = computed(()=>labels.value.filter(t=>!t.parentTag && (props.guide?.primaryTags?.length || !t.code.includes('-'))))
const types = computed(()=>choices(props.guide?.relationTypes,relationLabels))
const members = computed(() => selectedPropositionIds(selected.value, state.value.relations))
function select(id) {
  state.value = { ...state.value, selectedId:id }
  if (!id) window.getSelection()?.removeAllRanges()
  if (state.value.relations.some(r=>r.relId===id)) focusRequest.value++
  emit('select',id)
}
onMounted(() => { if (props.initialSelection) select(props.initialSelection) })
watch(()=>props.initialSelection, id => select(id || ''))
watch(()=>props.modelValue,value=>{
  if (toRaw(value?.propositions) !== toRaw(state.value.propositions) || toRaw(value?.relations) !== toRaw(state.value.relations)) {
    reset(value)
    menu.value = null
    builder.value?.edit()
  } else if (value?.graphLayout !== state.value.graphLayout) {
    state.value = {...state.value, graphLayout:value?.graphLayout}
  }
})
function publish() {
  const { propositions,relations,graphLayout } = state.value
  emit('update:modelValue',{ ...props.modelValue, propositions, relations, graphLayout })
  select(selected.value)
  menu.value = null
  builder.value?.edit()
}
async function change(command) {
  if (props.readonly || merging.value) return
  try {
    if (command === 'undo') undo()
    else if (command === 'redo') redo()
    else {
      dispatch(command)
      const snapshot = state.value
      if (snapshot.graphLayout?.version===2 && command.kind!=='layout' && command.kind!=='tag') {
        merging.value = true
        try {
          const layout = await mergeDocumentWithAnnotation(snapshot.graphLayout,snapshot.propositions,snapshot.relations)
          if (snapshot.propositions !== state.value.propositions) return
          state.value = {...state.value,graphLayout:layout}
        } catch(error) {
          undo()
          throw error
        } finally { merging.value = false }
      }
    }
    publish()
  } catch(error) { ElMessage.warning(error.message) }
}
async function remove(id) {
  const ids = [...dependents(state.value.relations,id)]
  try {
    await ElMessageBox.confirm('将删除 '+ids.join('、')+'。确认继续？','删除标注',{type:'warning',confirmButtonText:'删除',cancelButtonText:'取消'})
    change({kind:'remove',id})
  } catch { /* cancelled */ }
}
function openMenu(command,event) {
  const point = event.changedTouches?.[0] || event
  const x = Math.max(8,Math.min(innerWidth-338,(point.clientX || 20)-90))
  const y = Math.max(8,Math.min(innerHeight-330,(point.clientY || 70)+10))
  menu.value = { command,style:{left:x+'px',top:y+'px'} }
}
function capture(span,event) {
  if (props.locked || props.readonly) return
  if (state.value.propositions.some(p=>p.startPos < span.endPos && span.startPos < p.endPos)) {
    menu.value = null
    ElMessage.warning('所选范围与已有要素重叠')
    return
  }
  openMenu({kind:'insert',...span},event)
}
function edit(id,event) {
  select(id)
  const rel = state.value.relations.find(r=>r.relId===id)
  if (rel) {
    layoutRef.value?.revealBuilder()
    builder.value?.edit(rel)
  }
  else if (!props.relationsOnly) openMenu({kind:'tag',id},event)
}
function choose(tag) {
  change({...menu.value.command,tag})
  window.getSelection()?.removeAllRanges()
}
watch(()=>props.readonly,()=>{ menu.value=null })
</script>
<template>
  <WorkbenchLayout v-bind="$attrs" ref="layoutRef" :settings-target="settingsTarget" :segmentation="segmentation" :layout-preset="layoutPreset" :legend="segmentation ? [] : legend" :readonly="readonly"
    :can-undo="canUndo" :can-redo="canRedo" :selected-id="selected" @undo="change('undo')" @redo="change('redo')">
    <template v-if="locked || selected || (canSave && !readonly)" #actions>
      <span v-if="locked">{{ relationsOnly ? '命题与标签已锁定' : '切分已锁定' }}</span>
      <span v-if="selected" class="material-focus-pill" :style="annotationStyle(selectedProp?.tag, labels)">{{ selected }}</span>
      <button v-if="selected" type="button" @click="select('')">取消选中</button>
      <template v-if="canSave && !readonly">
        <span role="status">{{ saveStatus }}</span>
        <button :disabled="saving || merging" @click="$emit('save')">{{ saveStatus?.includes('失败') ? '重试保存' : '立即保存' }}</button>
      </template>
    </template>
    <template #elements="panel">
      <ElementList v-bind="panel" :propositions="state.propositions" :relations="state.relations" :body="body"
        :selected-id="selected" :member-ids="members" :legend="labels" :types="types" :readonly="readonly" :locked="locked"
        :segmentation="segmentation" @select="select" @edit="edit" @remove="remove"
        @move="(id,to)=>change({kind:'move',id,to})" />
    </template>
    <template #document="{ visible, canUndo, canRedo, centerSplit, startResize, resizeByKey }">
      <div v-show="visible.source" class="source-split-pane" :style="{ '--source-split': visible.builder && !readonly && !segmentation ? centerSplit + '%' : '100%' }">
      <div class="source-heading"><strong>原文</strong><span class="source-heading-spacer" /><div v-if="!readonly" class="source-history-actions"><button type="button" :disabled="!canUndo" @click="change('undo')">撤销</button><button type="button" :disabled="!canRedo" @click="change('redo')">重做</button></div><span v-if="inlineSettings && visible.source" ref="settingsTarget" /><PanelActions panel="source" /></div>
      <SourceText :body="body" :propositions="state.propositions" :selected-id="selected" :member-ids="members" :legend="labels"
        :readonly="(readonly || locked) && !allowCapture" @select="select"
        @capture="(span,event) => allowCapture ? emit('capture',span) : capture(span,event)" />
      </div>
      <div v-if="visible.source && visible.builder && !readonly && !segmentation" class="resize-handle resize-handle--row center-split-handle" role="separator" tabindex="0" aria-label="原文和添加关系区域高度" aria-orientation="horizontal" aria-valuemin="30" aria-valuemax="78" :aria-valuenow="centerSplit" @keydown="resizeByKey('centerSplit',$event)" @pointerdown="startResize('centerSplit',$event)"></div>
      <div v-if="!readonly && !segmentation" v-show="visible.builder" class="builder-split-pane">
      <RelationBuilder :expanded="!visible.source" ref="builder" :types="types" :propositions="state.propositions"
        :relations="state.relations" :legend="labels" @save="change"/>
      </div>
    </template>
    <template v-if="!segmentation" #graph>
      <GraphPanel :propositions="state.propositions" :relations="state.relations" :layout="state.graphLayout" :legend="labels"
        :legacy-positions="modelValue.graphPositions" :readonly="readonly" :selected-id="selected"
        :focus-request="focusRequest" @select="select" @layout="change({kind:'layout',layout:$event})">
        <button v-if="graphEditor && !readonly" type="button" :disabled="merging || saving || !state.propositions.length"
          @click="editGraph">编辑</button>
      </GraphPanel>
    </template>
  </WorkbenchLayout>
  <el-drawer v-if="graphEditor && !readonly && !segmentation" v-model="editingGraph"
    size="max(75vw, min(100vw, 860px))" :with-header="false" :close-on-click-modal="false"
    :close-on-press-escape="false" destroy-on-close class="graph-editor-drawer">
    <GraphEditorView embedded :apply-to-answer="graphEditor === 'answer'" :guide="guide"
      :initial-document-title="documentTitle" :initial-propositions="editorPropositions"
      :initial-relations="state.relations" :initial-graph-document="state.graphLayout"
      :active-relation-id="activeRelation?.relId || ''"
      :active-relation-key="activeRelation ? relationSemanticKey(activeRelation, state.relations, state.propositions) : ''"
      :focus-relation-request="activeRelation ? 1 : 0"
      @close="editingGraph = false" @saved="saveGraph" />
  </el-drawer>
  <div v-if="menu && !readonly" class="menu-shade" @pointerdown.self="menu=null" @keydown.esc="menu=null">
    <div class="annotation-menu" role="dialog" aria-label="选择要素标签" :style="menu.style">
      <strong>{{ menu.command.text || menu.command.id }}</strong>
      <template v-if="!segmentation">
        <button v-for="item in labels" :key="item.code" :class="tagTone(item.code)" :style="annotationStyle(item.code,labels)" @click="choose(item.code)">{{ item.code }} · {{ item.name }}</button>
      </template>
      <button @click="choose('')">{{ segmentation ? '确认提取' : '暂不定性' }}</button>
      <button @click="menu=null">取消</button>
    </div>
  </div>
</template>
<style scoped>
.source-split-pane,.builder-split-pane{display:flex;flex-direction:column;min-height:0;min-width:0;overflow:hidden}.source-split-pane{flex:0 0 calc(var(--source-split) - 5px)}.builder-split-pane{flex:1 1 0}.builder-split-pane :deep(.builder){flex:1 1 0;height:100%;max-height:none}.source-heading{display:flex;align-items:center;gap:8px;min-height:44px;flex:none;padding:4px 12px;border-bottom:1px solid #dce3ec;font-size:14px;color:#24364e}.source-heading-spacer{flex:1}.source-history-actions{display:flex;align-items:center;gap:6px}.source-history-actions button{min-width:68px;height:32px;padding:0 12px;border:1px solid #d6dee8;border-radius:var(--g-radius-control);background:#fff;color:#315274;font:500 13px/1 var(--g-font,inherit);cursor:pointer;transition:background .15s ease,border-color .15s ease}.source-history-actions button:hover:not(:disabled){background:#f1f6fb;border-color:#b7c8da}.source-history-actions button:disabled{opacity:.45;cursor:default}
.menu-shade{position:fixed;inset:0;z-index:2001}
.annotation-menu{position:absolute;display:grid;grid-template-columns:repeat(2,minmax(0,1fr));width:min(330px,calc(100vw - 16px));gap:6px;max-height:min(310px,90vh);overflow:auto;border:1px solid #ccd6e5;background:white;box-shadow:0 5px 20px #18345630;border-radius:8px;padding:12px}
.annotation-menu strong{grid-column:1/-1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-size:13px}
.annotation-menu button{padding:8px 4px;border:none;border-radius:var(--g-radius-control);cursor:pointer;background:var(--tone-bg,#f0f4fa);color:var(--tone-fg,#234267)}
.annotation-menu button:hover{outline:1px solid}
.material-focus-pill{color:var(--tone-fg);background:var(--tone-bg);padding:3px 7px;border-radius:4px;font-weight:700}
</style>
