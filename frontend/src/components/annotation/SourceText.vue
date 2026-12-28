<script setup>
import { computed, ref, watch } from 'vue'
import { paragraphBreaks } from '../../utils/documentParagraphs'
import { annotationStyle } from '../../utils/annotationColors'
import { tagTone } from '../../teaching/shared'
import { selectionSpanFromSourceElement } from '../../utils/reviewHelpers'
const props = defineProps({ body: {type:String,default:''}, propositions: {type:Array,default:()=>[]}, selectedId:String,
  memberIds:Array, readonly:Boolean, legend:Array })
const emit = defineEmits(['select','capture'])
const root = ref(null)
const highlighted = id => props.selectedId === id || props.memberIds?.includes(id)
const styleFor = tag => annotationStyle(tag, props.legend)
function tagTitle(p) {
  const name = props.legend?.find(t => t.code === p.tag)?.name
  return [p.propId, p.tag, name].filter(Boolean).join(' · ')
}
function capture(event) {
  if (props.readonly) return
  const span = selectionSpanFromSourceElement(root.value, props.body)
  if (span) emit('capture', { startPos:span.start, endPos:span.end, text:span.text },event)
}
function clearOnPlainClick(event) {
  if (!props.selectedId) return
  if (window.getSelection?.()?.toString()?.trim()) return
  if (event.target?.closest?.('.annotation-mark, .annotation-text')) return
  emit('select', '')
}
function reveal(id) {
  const source = root.value
  if (!source) return
  const mark = [...source.querySelectorAll('mark')].find(el => el.dataset.propId === id)
  source.style.removeProperty('--center-before')
  source.style.removeProperty('--center-after')
  if (!mark || !source.clientHeight) return

  const bounds = mark.getBoundingClientRect()
  const center = source.scrollTop + bounds.top - source.getBoundingClientRect().top
    - source.clientTop + bounds.height / 2
  const target = center - source.clientHeight / 2
  const maxScroll = source.scrollHeight - source.clientHeight

  source.style.setProperty('--center-before', `${Math.max(0, -target)}px`)
  source.style.setProperty('--center-after', `${Math.max(0, target - maxScroll)}px`)
  source.scrollTo({ top: Math.max(0, target), behavior: 'smooth' })
}
watch(() => [props.selectedId, props.memberIds], () => reveal(props.memberIds?.[0] || props.selectedId), {flush:'post'})

// Hidden separators and leading spaces retain their original DOM text lengths for selection offsets.
const paragraphs = computed(() => {
  const points = new Map()
  function at(pos) {
    if (!points.has(pos)) points.set(pos, { starts: [], ends: [] })
    return points.get(pos)
  }
  at(0)
  at(props.body.length)
  const lineStarts = new Set([0])
  const hiddenStarts = new Set()
  const hiddenEnds = new Set()
  function hide(start, end) {
    if (start === end) return
    at(start)
    at(end)
    hiddenStarts.add(start)
    hiddenEnds.add(end)
  }
  for (const match of props.body.matchAll(paragraphBreaks)) {
    const end = match.index + match[0].length
    lineStarts.add(end)
    hide(match.index, end)
  }
  for (const start of lineStarts) {
    const padding = props.body.slice(start).match(/^[\t \u00a0\u3000]+/)?.[0] || ''
    hide(start, start + padding.length)
  }
  for (const p of props.propositions) {
    const { startPos, endPos } = p
    if (!Number.isInteger(startPos) || !Number.isInteger(endPos) || startPos < 0 || endPos <= startPos || endPos > props.body.length) continue
    at(startPos).starts.push(p)
    at(endPos).ends.push(p)
  }
  const positions = [...points.keys()].sort((a,b)=>a-b)
  const active = new Set()
  const result = []
  let hidden = false
  for (const [i,pos] of positions.slice(0,-1).entries()) {
    const { starts, ends } = at(pos)
    ends.forEach(p=>active.delete(p))
    starts.forEach(p=>active.add(p))
    const members = [...active]
    if (hiddenEnds.has(pos)) hidden = false
    if (hiddenStarts.has(pos)) hidden = true
    if (lineStarts.has(pos)) result.push([])
    result.at(-1).push({ text:props.body.slice(pos,positions[i+1]), hidden, starts, members, prop:members.at(-1) })
  }
  return result
})
</script>
<template>
  <div ref="root" class="source-text shared-source" tabindex="0" aria-label="裁判文书原文" @click="clearOnPlainClick" @mouseup="capture" @touchend="capture" @keyup.shift="capture">
    <div v-for="(line,i) in paragraphs" :key="i" class="source-paragraph">
      <template v-for="(chunk,j) in line" :key="j">
        <mark v-for="p in chunk.starts" :key="p.propId" :data-prop-id="p.propId" class="annotation-mark" :title="tagTitle(p)"
          :class="[tagTone(p.tag),{active:highlighted(p.propId)}]" :style="styleFor(p.tag)"
          role="button" tabindex="0" @click="$emit('select',p.propId)" @keydown.enter.prevent="$emit('select',p.propId)"
          @keydown.space.prevent="$emit('select',p.propId)"><span>{{ p.propId }}</span></mark><span v-if="chunk.hidden" class="source-offset-text" aria-hidden="true">{{ chunk.text }}</span><span v-else-if="chunk.prop"
          :data-prop-id="chunk.prop.propId" class="annotation-text" :title="tagTitle(chunk.prop)" :style="styleFor(chunk.prop.tag)"
          :class="[tagTone(chunk.prop.tag),{active:chunk.members.some(p=>highlighted(p.propId))}]"
          @click="$emit('select',chunk.prop.propId)">{{ chunk.text }}</span><template v-else>{{ chunk.text }}</template>
      </template>
    </div>
  </div>
</template>
<style scoped>
.source-text.shared-source{flex:1;min-height:0;overflow:auto;overflow-anchor:none;padding:14px 20px;white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.95;font-size:var(--reading-size,17px)!important;font-family:var(--reading-font,'Microsoft YaHei',sans-serif)!important;color:#232d3d;user-select:text;text-indent:0}
.shared-source::before,.shared-source::after{content:'';display:block}
.shared-source::before{height:var(--center-before,0px)}
.shared-source::after{height:var(--center-after,0px)}
.source-paragraph{text-indent:2em;min-height:1lh}
.source-offset-text{display:none}
.shared-source .annotation-mark{background:var(--tone-fg);color:white;cursor:pointer;text-indent:0;user-select:none}
</style>
