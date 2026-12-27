<script setup>
import { annotationColor, annotationLabels } from '../../utils/annotationColors'
import { computed, defineAsyncComponent, ref, watch } from 'vue'
import { useTaskGuide } from '../../composables/useTaskGuide'

const LegacyGuide = defineAsyncComponent(() => import('../../views/learn/InteractiveGuideView.vue'))
const props = defineProps({ kind: String, id: [Number, String], config: Object, overview: Boolean })
const dialog = ref(null)
const guide = useTaskGuide()
const { config: loadedConfig, legacy, busy, error, attachment } = guide
const config = computed(() => props.config || loadedConfig.value)
const showOverview = ref(false)
const labels = computed(() => annotationLabels(config.value))
const groups = { primaryTags: '一级标签', secondaryTags: '二级标签', relationTypes: '关系定义' }
let range, focus, target

async function open(scope = props) {
  target = { kind: scope.kind, id: scope.id }
  showOverview.value = Boolean(scope.overview)
  if (!dialog.value.open) {
    focus = document.activeElement
    const selection = window.getSelection()
    range = selection?.rangeCount ? selection.getRangeAt(0).cloneRange() : null
    dialog.value.showModal?.()
  }
  if (scope.config || scope.overview) {
    guide.close()
    return
  }
  await guide.open(target)
}
function close() {
  showOverview.value = false
  guide.close()
  dialog.value?.close?.()
  if (range?.commonAncestorContainer.isConnected) {
    const selection = window.getSelection()
    selection.removeAllRanges()
    selection.addRange(range)
  }
  focus?.focus({ preventScroll: true })
  focus = range = null
}
watch(() => [props.kind, props.id], close)
defineExpose({ open, close })
</script>

<template>
  <button v-if="Number(id) > 0 || config || overview" type="button" class="guide-trigger" @mousedown.prevent @click.stop="open()">
    {{ kind === 'preview' ? '预览指南' : '标注指南' }}
  </button>
  <Teleport to="body">
    <dialog ref="dialog" aria-label="标注指南" class="task-guide" @cancel.prevent="close" @keydown.stop @click.stop>
      <header>
        <strong>{{ config?.versionName || '标注指南' }}</strong>
        <button class="guide-trigger" type="button" autofocus @click="close">关闭</button>
      </header>
      <main v-if="legacy || showOverview">
        <strong v-if="legacy && !showOverview">历史任务未指定指南</strong>
        <LegacyGuide />
      </main>
      <main v-else :aria-busy="busy">
        <template v-if="config">
          <p v-if="config.description">{{ config.description }}</p>
          <section v-for="(label, field) in groups" :key="field">
            <h3>{{ label }}</h3>
            <p v-if="!config[field]?.length">暂无{{ label }}</p>
            <dl v-else>
              <template v-for="row in config[field]" :key="row.shortName">
                <dt><i v-if="field !== 'relationTypes'" class="tag-swatch" :style="{ background:annotationColor(row.shortName, labels) }" />{{ row.shortName }} · {{ row.name }} <small v-if="row.parentTag">（{{ row.parentTag }}）</small></dt>
                <dd>{{ row.description }}</dd>
              </template>
            </dl>
          </section>
          <section v-if="attachment">
            <a :href="attachment.url" :download="attachment.name">下载原件 · {{ attachment.name }}</a>
            <iframe v-if="attachment.pdf" :src="attachment.url" :title="attachment.name" />
            <pre v-else-if="attachment.text !== null">{{ attachment.text }}</pre>
          </section>
        </template>
        <p v-if="busy" role="status">{{ config ? '正在加载附件…' : '正在加载指南…' }}</p>
        <p v-if="error" role="alert">{{ error }} <button type="button" class="guide-trigger" @click="guide.open(target)">重试</button></p>
      </main>
    </dialog>
  </Teleport>
</template>

<style scoped>
.tag-swatch { display:inline-block; width:12px; height:12px; border-radius:2px; margin-right:6px }
.guide-trigger { box-sizing:border-box;display:inline-flex;align-items:center;justify-content:center;flex:none;height:36px;color:#155c79;border:1px solid #bad5e0;background:#f1f9fc;border-radius:var(--g-radius-control);padding:0 14px;font-size:13.5px;font-weight:500;line-height:1.2;white-space:nowrap;cursor:pointer }
.guide-trigger:hover { background: #dfeff7 }
.task-guide { width: min(960px,94vw); max-height: 88dvh; margin: auto; padding: 0; border: none; border-radius: 14px; color: #233750; overscroll-behavior: contain; overflow-wrap: anywhere }
.task-guide::backdrop { background: #14243c73 }
.task-guide header { position: sticky; top: 0; z-index: 1; display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 16px 22px; font-size: 19px; background: white; border-bottom: 1px solid #dde6ee }
.task-guide main { padding: 8px 22px 22px; line-height: 1.65 }
.task-guide p, .task-guide dd, .task-guide pre { white-space: pre-wrap }
.task-guide h3 { margin: 18px 0 6px; font-size: 16px }
.task-guide dl { margin: 0; display: grid; grid-template-columns: minmax(180px,32%) 1fr }
.task-guide dt, .task-guide dd { margin: 0; padding: 8px; border-bottom: 1px solid #e9eef3 }
.task-guide dt { font-weight: 600; background: #f5f8fb }
.task-guide a { display: inline-block; margin: 20px 0 10px; color: #126088 }
.task-guide iframe { width: 100%; height: 65dvh; border: none }
@media(max-width:600px) { .task-guide dl { display: block } }
</style>
