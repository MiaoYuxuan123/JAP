<template>
  <div v-if="data" class="annotate-page">
    <section class="annotate-topbar modern">
      <div class="annotate-workbar">
        <div class="annotate-workbar-left">
          <el-button class="annotate-back-btn" @click="goBack">
            ← {{ route.query.goldMaterial ? '返回案例' : (isArbitration ? '返回裁定台' : '返回文书列表') }}
          </el-button>
          <el-button v-if="route.query.goldMaterial" type="primary" :loading="adopting" @click="adoptGold">写入案例标准答案</el-button>
          <span class="mf-wb-badge">{{ route.query.goldMaterial ? '标准答案编写' : (isArbitration ? '裁定修订' : '科研标注') }}</span>
          <div class="annotate-title-group">
            <strong>{{ data.document.title }}</strong>
          </div>
        </div>
        <div class="annotate-workbar-actions">
          <TaskGuideDialog kind="research" :id="route.params.taskId" />
          <el-button type="primary" class="submit-btn" :loading="saving" @click="submit(false)">
            {{ isArbitration ? '保存修订' : '提交标注' }}
          </el-button>
        </div>
      </div>
    </section>
    <el-alert v-if="!isArbitration && data.annotation?.draft && data.annotation.rejectReason"
      type="warning" title="标注已退回" :description="data.annotation.rejectReason" show-icon />
    <AnnotationWorkbench v-model="answer" :body="data.document.content" :locked="propositionLocked" :guide="data.config"
      can-save :save-status="saveStatus" :saving="saving" @save="submit(true)" @select="activeId=$event">
      <template #graph-actions><button type="button" @click="openGraphEditor">编辑</button></template>
    </AnnotationWorkbench>
    <el-drawer
      v-model="graphEditorDrawer"
      direction="rtl"
      size="calc(100vw - 340px)"
      :with-header="false"
      :modal="false"
      modal-class="graph-editor-drawer-overlay"
      :destroy-on-close="true"
      class="graph-editor-drawer"
    >
      <GraphEditorView
        embedded
        :initial-document-title="data.document?.title || ''"
        :initial-propositions="editorPropositions"
        :initial-relations="relations"
        :guide="data.config" :initial-graph-document="graphLayout"
        :active-relation-id="activeRelationId"
        :active-relation-key="activeRelationKey"
        :focus-relation-request="focusRelationRequest"
        @close="graphEditorDrawer = false"
        @saved="handleGraphEditorSaved"
      />
    </el-drawer>
  </div>
</template>

<script setup>
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { libraryContext } from '../teaching/reportNavigation'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import GraphEditorView from './GraphEditorView.vue'
import { relationSemanticKey } from '../utils/reviewHelpers'
import { cloneLayout, EMPTY_LAYOUT, graphLayoutForSave, unlockGraphLayout } from '../utils/graphLayoutOverride'
import { propositionsForGraphEditor } from '../utils/graphDocument'
import { fetchAnnotationItem, isArbitrationMode } from '../utils/annotationRoute'

const route = useRoute()
const router = useRouter()
const data = ref(null)
const isArbitration = computed(() => isArbitrationMode(route.query))
const propositionLocked = computed(() => Boolean(data.value?.propositionLocked) && !isArbitration.value)
const propositions = ref([])
const relations = ref([])
const graphLayout = ref(EMPTY_LAYOUT())
const graphEditorDrawer = ref(false)
const activeId = ref('')
const activeRelationId = computed(()=>relations.value.find(r=>r.relId===activeId.value)?.relId || '')
const activeRelationKey = computed(()=>relationSemanticKey(relations.value.find(r=>r.relId===activeId.value),relations.value,propositions.value))
const focusRelationRequest = computed(()=>activeRelationId.value ? 1 : 0)
const editorPropositions = computed(()=>propositionsForGraphEditor(propositions.value,relations.value,propositions.value))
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


function openGraphEditor() {
  if (hasUnsavedChanges()) {
    ElMessage.warning('当前标注内容尚未暂存，请先点击“暂存”后再编辑图示')
    return
  }
  graphEditorDrawer.value = true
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
/* 工作台视觉对齐系统 M3 规范 */

/* 顶栏 */
.annotate-page .annotate-topbar {
  background: #fff;
  border-bottom: 1px solid #dadce0;
  box-shadow: none;
}

.annotate-page .annotate-workbar {
  padding: 0 20px;
}

.annotate-page .annotate-title-group strong {
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  letter-spacing: 0;
}

.annotate-page :deep(.el-button) {
  border-radius: 999px;
}

.annotate-page :deep(.annotate-back-btn) {
  min-width: 0 !important;
  height: 36px !important;
  padding: 0 16px !important;
  color: #1a73e8 !important;
  background: #fff !important;
  border-color: #dadce0 !important;
  font-weight: 500 !important;
  box-shadow: none !important;
}

.annotate-page :deep(.annotate-back-btn:hover),
.annotate-page :deep(.annotate-back-btn:focus) {
  color: #174ea6 !important;
  background: #f8f9fa !important;
  border-color: #dadce0 !important;
}

.annotate-page :deep(.guide-btn) {
  height: 32px;
  padding: 0 14px;
  color: #0b57d0;
  background: #e8f0fe;
  border-color: transparent;
  font-weight: 500;
}

.annotate-page :deep(.guide-btn:hover) {
  color: #0b57d0;
  background: #d3e3fd;
  border-color: transparent;
}

.annotate-page :deep(.topbar-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 18px;
  color: #1a73e8;
  border-color: #dadce0;
  background: #fff;
}

.annotate-page :deep(.topbar-btn.ghost:hover) {
  color: #174ea6;
  background: #f8f9fa;
  border-color: #dadce0;
}

.annotate-page :deep(.submit-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 22px;
  color: #fff;
  background: #1a73e8;
  border-color: #1a73e8;
  font-weight: 500;
}

.annotate-page :deep(.submit-btn:hover) {
  background: #1765cc;
  border-color: #1765cc;
}


.annotate-page{display:flex;flex-direction:column;height:100dvh;min-height:0;overflow:hidden}
.annotate-workbar,.annotate-workbar-left{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
.annotate-workbar{justify-content:space-between;padding-block:8px!important}
</style>
