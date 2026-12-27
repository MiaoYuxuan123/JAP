<template>
  <div v-if="data" class="annotate-page">
    <WorkbenchHeader :back-label="route.query.goldMaterial ? '返回案例' : (isArbitration ? '返回裁定台' : '返回文书列表')"
      :badge="route.query.goldMaterial ? '标准答案编写' : (isArbitration ? '裁定修订' : '科研标注')"
      :title="data.document.title" :submit-label="isArbitration ? '保存修订' : '提交标注'"
      :disabled="saving" @back="goBack" @submit="submit(false)">
      <el-button v-if="route.query.goldMaterial" type="primary" :loading="adopting" @click="adoptGold">写入案例标准答案</el-button>
      <WorkbenchGuide v-if="!isArbitration && !propositionLocked" research mode="FULL_GRAPH" />
      <TaskGuideDialog kind="research" :id="route.params.taskId" />
    </WorkbenchHeader>
    <el-alert v-if="!isArbitration && data.annotation?.draft && data.annotation.rejectReason"
      type="warning" title="标注已退回" :description="data.annotation.rejectReason" show-icon />
    <AnnotationWorkbench v-model="answer" :body="data.document.content" :locked="propositionLocked" :guide="data.config"
      can-save :save-status="saveStatus" :saving="saving" @save="submit(true)"
      graph-editor="research" :document-title="data.document.title" :before-edit-graph="canEditGraph"
      @graph-saved="handleGraphEditorSaved" />
  </div>
</template>

<script setup>
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import WorkbenchGuide from './learn/WorkbenchGuide.vue'
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import WorkbenchHeader from '../components/annotation/WorkbenchHeader.vue'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { libraryContext } from '../teaching/reportNavigation'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { cloneLayout, EMPTY_LAYOUT, graphLayoutForSave, unlockGraphLayout } from '../utils/graphLayoutOverride'
import { fetchAnnotationItem, isArbitrationMode } from '../utils/annotationRoute'

const route = useRoute()
const router = useRouter()
const data = ref(null)
const isArbitration = computed(() => isArbitrationMode(route.query))
const propositionLocked = computed(() => Boolean(data.value?.propositionLocked) && !isArbitration.value)
const propositions = ref([])
const relations = ref([])
const graphLayout = ref(EMPTY_LAYOUT())
const saving = ref(false)
const failed = ref(false)
const answer = computed({
  get:()=>({propositions:propositions.value,relations:relations.value,graphLayout:graphLayout.value}),
  set:value=>{
    propositions.value = value.propositions
    relations.value = value.relations
    graphLayout.value = value.graphLayout
  }
})
const saveStatus = computed(()=>saving.value ? '保存中…' : failed.value ? '保存失败' : hasUnsavedChanges() ? '未保存' : '已保存')
const savedSnapshot = ref('')
const skipLeaveGuard = ref(false)

function currentSnapshot() {
  return JSON.stringify(answer.value)
}

function markSaved() {
  savedSnapshot.value = currentSnapshot()
}

function hasUnsavedChanges() {
  return currentSnapshot() !== savedSnapshot.value
}

async function confirmLeave() {
  if (!hasUnsavedChanges()) return true
  try {
    await ElMessageBox.confirm(
        '当前内容尚未保存，离开后将丢失未保存的修改，是否继续离开？',
        '未保存的内容',
        { type: 'warning', confirmButtonText: '离开', cancelButtonText: '继续编辑' }
    )
    return true
  } catch {
    return false
  }
}

async function goBack() {
  const taskId = route.params.taskId
  const dataId = route.params.dataId
  const target = route.query.goldMaterial
      ? { path: `/teaching/materials/${route.query.goldMaterial}`, query: libraryContext(route.query) }
      : isArbitration.value
      ? (route.query.returnTo || `/review/${taskId}?docId=${dataId}&select=final`)
      : `/tasks/${taskId}/data`
  if (!(await confirmLeave())) return
  skipLeaveGuard.value = true
  router.push(target)
}

const adopting = ref(false)
async function adoptGold() {
  const materialId = route.query.goldMaterial
  if (!materialId || adopting.value) return
  if (!propositions.value.length) return ElMessage.warning('请先标注至少一个要素')
  adopting.value = true
  try {
    await ElMessageBox.confirm('将用当前标注替换案例中的标准答案。已发布任务使用的版本保持不变。', '写入案例标准答案', {
      type: 'warning', confirmButtonText: '确认写入', cancelButtonText: '继续编辑'
    })
    if (!(await submit(true))) return
    await client.post(`/teaching/materials/${materialId}/gold/adopt`, {
      taskId: route.params.taskId, dataId: route.params.dataId, revision: route.query.goldRevision
    })
    skipLeaveGuard.value = true
    ElMessage.success('标准答案已写回案例库')
    router.push({ path: `/teaching/materials/${materialId}`, query: libraryContext(route.query) })
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.response?.data?.message || e.message || '写入失败，请重试')
  } finally { adopting.value = false }
}

onBeforeRouteLeave(async (_to, _from, next) => {
  if (skipLeaveGuard.value) {
    skipLeaveGuard.value = false
    next()
    return
  }
  if (await confirmLeave()) next()
  else next(false)
})


function canEditGraph() {
  if (!hasUnsavedChanges()) return true
  ElMessage.warning('请先点击“立即保存”，再编辑图谱')
  return false
}

function handleGraphEditorSaved(nextLayout) {
  graphLayout.value = nextLayout ? cloneLayout(nextLayout) : EMPTY_LAYOUT()
  markSaved()
}
async function submit(isDraft) {
  if (saving.value) return false
  saving.value = true
  failed.value = false
  const snapshot = currentSnapshot()
  try {
    await persist(isDraft,snapshot)
    return true
  } catch (e) {
    failed.value = true
    ElMessage.error(e.response?.data?.message || '保存失败，请重试')
    return false
  } finally { saving.value = false }
}
async function persist(isDraft,snapshot) {
  const taskId = Number(route.params.taskId)
  const dataId = Number(route.params.dataId)
  const layoutToSave = isDraft ? graphLayout.value : unlockGraphLayout(graphLayout.value)

  if (isArbitration.value) {
    await client.post('/reviews/manual', {
      taskId,
      dataId,
      propositions: propositions.value,
      relations: relations.value,
      graphLayout: graphLayoutForSave(layoutToSave),
      basedOnAnnotatorId: route.query.fromUserId ? Number(route.query.fromUserId) : null
    })
    if (!isDraft) graphLayout.value = cloneLayout(layoutToSave)
    savedSnapshot.value = isDraft ? snapshot : currentSnapshot()
    ElMessage.success(isDraft ? '裁定草稿已暂存' : '已保存裁定草稿，请在裁定界面确认')
    if (!isDraft) {
      const returnTo = route.query.returnTo || `/review/${taskId}?docId=${dataId}&select=final`
      router.push(returnTo)
    }
    return
  }

  if (!isDraft && !propositions.value.length && !relations.value.length) {
    ElMessage.warning('请标注后再提交')
    return
  }

  await client.post('/annotations/submit', {
    taskId,
    dataId,
    propositions: propositions.value,
    relations: relations.value,
    graphLayout: graphLayoutForSave(layoutToSave),
    isDraft
  })
  if (!isDraft) graphLayout.value = cloneLayout(layoutToSave)
  savedSnapshot.value = isDraft ? snapshot : currentSnapshot()
  ElMessage.success(isDraft ? '草稿已暂存' : '标注已提交')
  if (!isDraft) router.push(`/tasks/${route.params.taskId}/data`)
}

async function load() {
  const taskId = route.params.taskId
  const dataId = route.params.dataId
  data.value = await fetchAnnotationItem(client, taskId, dataId, route.query)
  notices.viewDocument(taskId, dataId)
  propositions.value = normalizeElements(data.value.annotation.propositions || [])
  relations.value = [...(data.value.annotation.relations || [])]
  graphLayout.value = data.value.annotation.graphLayout
    ? cloneLayout(data.value.annotation.graphLayout)
    : EMPTY_LAYOUT()

  markSaved()
}
function normalizeElements(items) {
  return [...items].map((item, index) => ({
    ...item,
    elementId: item.elementId || `E${index + 1}`,
    tag: item.tag || '',
    sequenceNo: item.sequenceNo || index + 1,
    sortOrder: item.sortOrder || item.sequenceNo || index + 1
  }))
}


function beforeUnload(event) {
  if (data.value && hasUnsavedChanges()) { event.preventDefault(); event.returnValue = '' }
}
onMounted(()=>{ load(); window.addEventListener('beforeunload',beforeUnload) })
onUnmounted(()=>window.removeEventListener('beforeunload',beforeUnload))
</script>
<style scoped>
.annotate-page{display:flex;flex-direction:column;height:100dvh;min-height:0;overflow:hidden;background:#f0f4f9;color:#202124}
</style>
