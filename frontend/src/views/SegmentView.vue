<template>
  <div v-if="data" class="segment-page" :class="{ 'has-reject-alert': rejectReason }">
    <header class="segment-topbar">
      <div class="segment-brand">
        <el-button class="annotate-back-btn" @click="isArbitration ? cancelArbitration() : goBack()">
          ← {{ isArbitration ? '返回切割裁定' : '返回文书列表' }}
        </el-button>
        <span class="mf-wb-badge">{{ isArbitration ? '统一切割修订' : '文本要素切割' }}</span>
        <strong>{{ data.document.title }}</strong>
      </div>
      <div class="segment-actions">
        <template v-if="isArbitration">
          <el-button @click="cancelArbitration">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitArbitration">保存统一切割</el-button>
        </template>
        <template v-else>
          <el-button :disabled="submitted || saving" @click="save(true)">暂存草稿</el-button>
          <el-button type="primary" :disabled="submitted || saving" :loading="saving" @click="save(false)">提交切割</el-button>
        </template>
      </div>
    </header>

    <el-alert
      v-if="rejectReason && rejectAlertVisible"
      class="annotate-reject-alert"
      title="文本切割结果未被采纳"
      :description="`裁定意见：${rejectReason}`"
      type="warning"
      show-icon
      @close="rejectAlertVisible = false"
    />

    <main class="segment-workbench">
      <aside class="segment-panel segment-list-panel">
        <div class="segment-heading"><h3>要素列表</h3><el-tag>{{ propositions.length }}</el-tag></div>
        <p class="segment-hint">按原文顺序自动编号，切割阶段不选择标签。</p>
        <div class="segment-list">
          <div v-for="p in propositions" :key="p.propId" class="segment-list-row" @click="focusProposition(p)">
            <strong>{{ p.propId }}</strong>
            <el-tooltip :content="p.text" placement="top"><span>{{ p.text }}</span></el-tooltip>
            <el-button v-if="!readonly" link type="danger" @click.stop="removeProposition(p)">删除</el-button>
          </div>
          <el-empty v-if="!propositions.length" description="请在右侧原文中划选要素" :image-size="70" />
        </div>
      </aside>

      <section class="segment-panel segment-source-panel">
        <div class="segment-heading">
          <div><h3>原文切分区</h3><span class="segment-hint">拖动选择文字即可生成要素，已切割内容会高亮显示。</span></div>
          <div><el-button :disabled="readonly" @click="undo">撤回</el-button><el-button :disabled="readonly" @click="redo">重做</el-button></div>
        </div>
        <el-alert v-if="submitted && !isArbitration" title="文本切割已提交，正在等待其他标注者和裁定者处理" type="success" :closable="false" />
        <div ref="sourceTextEl" class="segment-source" :class="{ readonly }" @mouseup="handleSelection" v-html="markedHtml"></div>
      </section>
    </main>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { selectionSpanFromSourceElement } from '../utils/reviewHelpers'

const route = useRoute()
const router = useRouter()
const data = ref(null)
const propositions = ref([])
const history = ref([])
const redoStack = ref([])
const sourceTextEl = ref(null)
const saving = ref(false)
const rejectAlertVisible = ref(true)
const isArbitration = computed(() => route.query.mode === 'segmentation-arbitration')
const submitted = computed(() => data.value?.segmentation && !data.value.segmentation.draft)
const readonly = computed(() => !isArbitration.value && submitted.value)
const rejectReason = computed(() => {
  const seg = data.value?.segmentation
  return seg?.draft && seg?.rejectReason ? seg.rejectReason : ''
})

watch(rejectReason, (reason) => {
  if (reason) rejectAlertVisible.value = true
})

const markedHtml = computed(() => {
  const text = data.value?.document?.content || ''
  let html = ''
  let cursor = 0
  for (const p of [...propositions.value].sort((a, b) => a.startPos - b.startPos)) {
    html += escapeHtml(text.slice(cursor, p.startPos))
    html += `<mark class="segment-id annotation-mark" data-prop-id="${p.propId}">${p.propId}</mark><span class="segment-mark" data-prop-id="${p.propId}">${escapeHtml(text.slice(p.startPos, p.endPos))}</span>`
    cursor = p.endPos
  }
  return html + escapeHtml(text.slice(cursor))
})

function escapeHtml(value) {
  return String(value)
    .replace(/[&<>"']/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch]))
    .replace(/\n/g, '<br>')
}

function snapshot() { history.value.push(JSON.stringify(propositions.value)); redoStack.value = [] }
function normalize() {
  propositions.value = [...propositions.value].sort((a, b) => a.startPos - b.startPos).map((p, i) => ({ ...p, propId: `P${i + 1}`, sequenceNo: i + 1, tag: '' }))
}
function overlaps(start, end) { return propositions.value.some((p) => Math.max(start, p.startPos) < Math.min(end, p.endPos)) }

function handleSelection(event) {
  if (readonly.value) return
  const span = selectionSpanFromSourceElement(event.currentTarget, data.value.document.content || '')
  if (!span) return
  if (overlaps(span.start, span.end)) {
    ElMessage.warning('该范围与已有要素重叠')
    window.getSelection()?.removeAllRanges()
    return
  }
  snapshot()
  propositions.value.push({ propId: '', sequenceNo: 0, startPos: span.start, endPos: span.end, text: span.text, tag: '' })
  normalize()
  window.getSelection()?.removeAllRanges()
}

function removeProposition(prop) {
  if (readonly.value) return
  snapshot()
  propositions.value = propositions.value.filter((p) => p.propId !== prop.propId)
  normalize()
}
function undo() {
  if (readonly.value || !history.value.length) return
  redoStack.value.push(JSON.stringify(propositions.value))
  propositions.value = JSON.parse(history.value.pop())
}
function redo() {
  if (readonly.value || !redoStack.value.length) return
  history.value.push(JSON.stringify(propositions.value))
  propositions.value = JSON.parse(redoStack.value.pop())
}
function focusProposition(prop) {
  const target = sourceTextEl.value?.querySelector(`[data-prop-id="${prop.propId}"].segment-mark`)
  target?.scrollIntoView({ behavior: 'smooth', block: 'center' })
  target?.classList.add('locating')
  setTimeout(() => target?.classList.remove('locating'), 1400)
}

async function save(isDraft) {
  if (!isDraft && !propositions.value.length) return ElMessage.warning('请先完成文本切割')
  if (!isDraft) await ElMessageBox.confirm('提交后文本切割将锁定，确认提交？', '提交切割', { type: 'warning' })
  saving.value = true
  try {
    await client.post('/segmentations/submit', { taskId: Number(route.params.taskId), dataId: Number(route.params.dataId), propositions: propositions.value, isDraft })
    ElMessage.success(isDraft ? '切割草稿已保存' : '文本切割已提交')
    if (isDraft) await load()
    else router.push(`/tasks/${route.params.taskId}/data`)
  } finally {
    saving.value = false
  }
}

function goBack() { router.push(`/tasks/${route.params.taskId}/data`) }
function arbitrationReturnTo() {
  return route.query.returnTo || `/segment-review/${route.params.taskId}?docId=${route.params.dataId}&select=final`
}
function cancelArbitration() { router.push(arbitrationReturnTo()) }

async function submitArbitration() {
  if (!propositions.value.length) return ElMessage.warning('请先完成文本切割')
  saving.value = true
  try {
    await client.post('/segmentation-reviews/manual', {
      taskId: Number(route.params.taskId),
      dataId: Number(route.params.dataId),
      propositions: propositions.value,
      isDraft: true
    })
    ElMessage.success('统一文本切割已提交，请确认最终结果')
    router.push(arbitrationReturnTo())
  } finally {
    saving.value = false
  }
}

function clonePropositions(items) {
  return JSON.parse(JSON.stringify(items || []))
}

function resolveArbitrationSource(doc) {
  if (route.query.fromFinal === '1' && doc.finalSegmentation && typeof doc.finalSegmentation === 'object') {
    return doc.finalSegmentation
  }
  const fromUserId = Number(route.query.fromUserId)
  if (fromUserId) {
    return doc.segmentationResults?.find((result) => result.userId === fromUserId)
  }
  return doc.finalSegmentation && typeof doc.finalSegmentation === 'object'
    ? doc.finalSegmentation
    : doc.segmentationResults?.find((result) => !result.draft) || doc.segmentationResults?.[0]
}

async function loadArbitration() {
  const taskId = Number(route.params.taskId)
  const dataId = Number(route.params.dataId)
  const review = await client.get(`/segmentation-reviews/${taskId}`)
  const doc = review.documents?.find((item) => item.document.id === dataId)
  if (!doc) {
    ElMessage.error('未找到当前文书的文本切割裁定数据')
    return cancelArbitration()
  }
  const source = resolveArbitrationSource(doc)
  data.value = {
    document: doc.document,
    segmentation: { propositions: clonePropositions(source?.propositions), draft: true }
  }
  propositions.value = clonePropositions(source?.propositions)
  history.value = []
  redoStack.value = []
}

async function load() {
  if (isArbitration.value) {
    await loadArbitration()
    return
  }
  data.value = await client.get(`/segmentations/tasks/${route.params.taskId}/items/${route.params.dataId}`)
  propositions.value = [...(data.value.segmentation?.propositions || [])]
}
onMounted(load)
</script>

<style scoped>
.segment-page{min-height:100vh;background:#f5f8fd;color:#101d43}
.segment-topbar{height:60px;background:rgba(255,255,255,0.96);backdrop-filter:blur(10px);border-bottom:1px solid #dde6f3;display:flex;align-items:center;justify-content:space-between;padding:0 24px;box-shadow:0 1px 3px rgba(16,29,67,0.04)}
.segment-brand,.segment-actions,.segment-heading{display:flex;align-items:center;gap:12px}
.segment-brand strong{font-size:15.5px;color:#101d43;font-family:var(--font-display)}
.segment-workbench{display:grid;grid-template-columns:340px minmax(0,1fr);gap:16px;padding:16px;height:calc(100vh - 60px);box-sizing:border-box}
.segment-page.has-reject-alert .segment-workbench{height:calc(100vh - 126px)}
.segment-panel{background:#ffffff;border:1px solid #dde6f3;border-radius:14px;padding:18px 20px;min-height:0;box-shadow:0 4px 14px rgba(16,29,67,0.04)}
.segment-list-panel,.segment-source-panel{display:flex;flex-direction:column}
.segment-heading{justify-content:space-between}
.segment-heading h3{margin:0;color:#101d43}
.segment-hint{font-size:13px;color:#5b6b86;margin:6px 0 0}
.segment-list{overflow:auto;margin-top:12px}
.segment-list-row{display:grid;grid-template-columns:46px minmax(0,1fr) 44px;align-items:center;gap:8px;padding:10px 8px;border-bottom:1px solid #edf2fa;border-radius:8px;cursor:pointer;transition:background 0.14s ease}
.segment-list-row:hover{background:#f2f7ff}
.segment-list-row strong{color:#175cd3;font-size:13px}
.segment-list-row span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.segment-source{margin-top:14px;padding:26px 28px;overflow:auto;flex:1;border:1px solid #dbe6f6;background:#f9fbff;border-radius:12px;font-size:17px;line-height:2.05;user-select:text;color:#101d43}
.segment-source.readonly{cursor:default}
.segment-source :deep(.segment-id){margin-right:5px;padding:1px 7px;border-radius:5px;background:#1769f5;color:#fff;font-weight:700;font-size:0.76em}
.segment-source :deep(.segment-mark){background:linear-gradient(180deg,rgba(238,244,255,0.65),rgba(219,234,254,0.75));border-bottom:2px solid #3b82f6;border-radius:3px;padding:1px 2px}
.segment-source :deep(.segment-mark.locating){background:#fef3c7;outline:3px solid rgba(245,158,11,.24)}
@media(max-width:900px){.segment-workbench{grid-template-columns:1fr;height:auto}.segment-list-panel{max-height:320px}.segment-source{min-height:480px}}
</style>
