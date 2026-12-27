<script setup>
import PanelActions from './PanelActions.vue'
import { ArrowRightLeft, Plus } from 'lucide-vue-next'
import { relationTone } from '../../teaching/shared'
import { computed, ref, watch } from 'vue'
import { formatRelationExpression, relationMemberIds } from '../../utils/reviewHelpers'
import { dependents } from '../../utils/annotationEdits'
const props = defineProps({ propositions:Array, relations:Array, types:Array, expanded:Boolean })
const emit = defineEmits(['save'])
const type = ref('')
const members = ref(['',''])
const editing = ref('')
const multi = computed(()=>['I','J'].includes(type.value))
const complete = computed(() => type.value && members.value.every(Boolean))
const roles = computed(() => ({
  S: ['支持依据', '支持对象'], A: ['反驳依据', '反驳对象'], M: ['起点', '终点']
})[type.value] || [])
function setType(code) {
  type.value = code
  if (!multi.value) members.value.splice(2)
}
const options = computed(()=>{
  const omitted = dependents(props.relations,editing.value)
  return [
    ...props.propositions.map(p=>({id:p.propId,label:p.text})),
    ...props.relations.filter(r=>!omitted.has(r.relId)).map(r=>({id:r.relId,label:formatRelationExpression(r,props.relations,props.propositions)}))
  ]
})
const formula = computed(()=>formatRelationExpression({type:type.value,members:members.value.map(id=>id||'?')},props.relations,props.propositions))
function edit(r) {
  editing.value = r?.relId || ''
  type.value = r?.type || props.types[0]?.code
  members.value = r ? [...relationMemberIds(r)] : ['','']
}
watch(()=>props.types,()=>edit(),{immediate:true})
defineExpose({edit})
</script>
<template>
  <form class="builder" :class="{ expanded }"
    @submit.prevent="complete && $emit('save',{kind:'relation',id:editing,type,members})">
    <header class="builder-heading">
      <strong>{{ editing ? '修改关系 · ' + editing : '添加关系' }}</strong>
      <PanelActions panel="builder" />
    </header>
    <div class="builder-main">
      <div class="type-row" role="group" aria-label="关系类型">
        <button v-for="t in types" :key="t.code" type="button" class="type-choice" :class="relationTone(t.code)"
          :aria-pressed="type === t.code" :aria-label="t.name" :title="t.name + ' (' + t.code + ')'"
          @click="setType(t.code)">
          <b>{{ t.code }}</b>{{ t.name?.replace(/关系$/, '') || t.code }}
        </button>
      </div>
      <div class="member-grid">
        <div v-for="(id,i) in members" :key="i" class="member-field">
          <label>
            <span class="member-title"><b>{{ i+1 }}</b>{{ roles[i] || '成员 ' + (i+1) }}</span>
            <select v-model="members[i]" :aria-label="'成员'+(i+1)" :title="options.find(o=>o.id===id)?.label">
              <option value="">选择要素或关系</option>
              <option v-for="o in options" :key="o.id" :value="o.id" :disabled="members.includes(o.id) && id!==o.id">
                {{ o.id }}　{{ o.label?.slice(0,60) }}
              </option>
            </select>
          </label>
          <button v-if="multi && members.length>2" type="button" class="remove-member"
            :aria-label="'移除成员'+(i+1)" @click="members.splice(i,1)">移除</button>
        </div>
      </div>
      <footer>
        <code aria-live="polite" :title="formula">{{ formula }}</code>
        <button v-if="multi" type="button" aria-label="增加成员" @click="members.push('')"><Plus :size="16" />增加成员</button>
        <button v-else type="button" aria-label="交换方向" @click="members.reverse()"><ArrowRightLeft :size="15" />交换方向</button>
        <button type="button" @click="edit()">{{ editing ? '取消' : '清空' }}</button>
        <button class="confirm" :disabled="!complete">{{ editing ? '保存修改' : '确认添加' }}</button>
      </footer>
    </div>
  </form>
</template>
<style scoped>
.builder {
  container-type:inline-size;
  flex:0 1 auto;
  min-height:0;
  max-height:55%;
  overflow:auto;
  border-top:1px solid #ccd7e6;
  color:#22344c;
  font-size:15px;
  background:white;
}
.builder.expanded { flex:1; max-height:none; border-top:0; }
.builder-heading { display:flex; align-items:center; padding:7px 12px 4px; position:sticky; top:0; z-index:1; background:white; }
.builder-main { max-width:1050px; margin:auto; padding:5px 14px 14px; display:grid; gap:14px; }
.type-row, footer { display:flex; gap:8px; align-items:center; flex-wrap:wrap; }
.builder-main button, select {
  display:inline-flex; justify-content:center; align-items:center; gap:6px; min-height:38px;
  padding:6px 12px; border:1px solid #cbd6e5; border-radius:var(--g-radius-control); font:inherit;
  color:#304765; background:white; cursor:pointer;
}
.builder-main button:hover:enabled, select:hover { border-color:#4378c2; background:#f4f8ff; }
.builder-main .type-choice { flex:1 0 auto; padding:6px 9px; }
.type-choice b { font-size:13px; color:var(--tone-fg,#235eab); }
.builder-main .type-choice[aria-pressed=true] {
  color:var(--tone-fg,#175ab3); border-color:currentColor; background:var(--tone-bg,#e9f2ff);
  font-weight:600; box-shadow:inset 0 0 0 1px currentColor;
}
.member-grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:12px 16px; }
.member-field { position:relative; min-width:0; }
.member-field label { display:grid; gap:6px; grid-template-columns:minmax(0,1fr); }
.member-title { display:flex; gap:7px; align-items:center; font-size:14px; font-weight:600; }
.member-title b { color:#1f5aaa; background:#eaf2fc; padding:2px 6px; border-radius:4px; font-size:12px; }
select { width:100%; min-width:0; min-height:42px; text-overflow:ellipsis; }
.builder-main .remove-member { position:absolute; top:0; right:0; min-height:20px; padding:0 4px; font-size:13px; border:0; color:#aa302b; }
code { margin-right:auto; overflow-wrap:anywhere; font-size:15px; color:#175bb0; }
.builder-main .confirm { border-color:#185abd; color:white; background:#185abd; font-weight:600; }
.builder-main .confirm:hover:enabled { background:#104990; }
.builder-main button:disabled { opacity:.55; cursor:default; }
@container (max-width:480px) {
  .builder-main { gap:10px; padding:5px 10px 10px; }
  .builder-main button { padding:5px 8px; font-size:14px; }
  .type-row,footer { gap:5px; }
  .member-grid { gap:8px; }
  select { padding:5px; font-size:14px; }
  code { width:100%; }
}
@container (max-width:320px) { .member-grid { grid-template-columns:minmax(0,1fr); } }
</style>
