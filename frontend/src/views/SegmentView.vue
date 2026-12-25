<template>
  <div v-if="data" class="segment-page">
    <header class="segment-topbar">
      <div class="segment-brand">
        <el-button class="annotate-back-btn" @click="isArbitration ? cancelArbitration() : goBack()">
          ← {{ isArbitration ? '返回切割裁定' : '返回文书列表' }}
        </el-button>
        <span class="mf-wb-badge">{{ isArbitration ? '统一切割修订' : '文本要素切割' }}</span>
        <strong>{{ data.document.title }}</strong>
          <TaskGuideDialog kind="research" :id="route.params.taskId" />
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

    <el-alert v-if="readonly" title="文本切割已提交，正在等待其他标注者和裁定者处理" type="success" :closable="false" />
    <AnnotationWorkbench v-model="answer" segmentation :readonly="!!readonly" :body="data.document.content" />
  </div>
</template>

<script setup>
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'

const route = useRoute()
const router = useRouter()
const data = ref(null)
const answer = ref({ propositions: [], relations: [] })
const propositions = computed(() => answer.value.propositions)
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
  answer.value = { propositions: data.value.segmentation.propositions, relations: [] }
}

async function load() {
  if (isArbitration.value) {
    await loadArbitration()
    return
  }
  data.value = await client.get(`/segmentations/tasks/${route.params.taskId}/items/${route.params.dataId}`)
  notices.viewDocument(route.params.taskId, route.params.dataId)
  answer.value = { propositions: data.value.segmentation?.propositions || [], relations: [] }
}
onMounted(load)
</script>

<style scoped>
.segment-page{height:100dvh;display:flex;flex-direction:column;background:#f5f8fd;color:#101d43}
.segment-topbar{height:60px;background:rgba(255,255,255,0.96);backdrop-filter:blur(10px);border-bottom:1px solid #dde6f3;display:flex;align-items:center;justify-content:space-between;padding:0 24px;box-shadow:0 1px 3px rgba(16,29,67,0.04)}
.segment-brand,.segment-actions{display:flex;align-items:center;gap:12px}
.segment-brand strong{font-size:15.5px;color:#101d43;font-family:var(--font-display)}
</style>
