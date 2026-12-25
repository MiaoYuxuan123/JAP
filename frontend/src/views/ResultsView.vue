<template>
  <div v-if="review" class="review-page results-page">
    <header class="review-header">
      <div class="review-header-left">
        <el-button class="review-back-btn" @click="$router.push(`/tasks/${taskId}/data`)">← 返回文书列表</el-button>
        <span class="mf-wb-badge">定稿结果与导出</span>
        <h1>{{ currentDoc?.document?.title || '选择文书' }}</h1>
      </div>
      <div class="review-header-right">
        <TaskGuideDialog kind="research" :id="taskId" />
        <WorkbenchModeSwitch v-model="resultLayoutPreset" label="结果视图切换" />
        <el-button type="primary" plain @click="openComparison">版本差异比对</el-button>
        <el-select v-model="currentDocId" class="review-doc-select" placeholder="切换文书">
          <el-option
            v-for="item in review.documents"
            :key="item.document.id"
            :label="item.document.title"
            :value="item.document.id"
          />
        </el-select>
        <el-button type="primary" :disabled="!canExport || exporting" :loading="exporting" @click="exportData">
          导出 ZIP
        </el-button>
      </div>
    </header>

    <el-alert
      v-if="!canExport"
      class="results-alert"
      title="仅任务参与者可查看与导出结果。"
      type="info"
      show-icon
      :closable="false"
    />
    <el-alert
      v-if="exportMessage"
      class="results-alert"
      :title="exportMessage"
      type="success"
      show-icon
      @close="exportMessage = ''"
    />

    <div class="review-body annotation-review">
      <AnnotationWorkbench readonly :model-value="activeData" :guide="taskDetail?.configSnapshot"
        :body="currentDoc?.document?.content || ''" :layout-preset="resultLayoutPreset" />

      <aside class="review-sidebar">
        <h3>标注员列表</h3>
        <div class="review-sidebar-list">
          <button
            v-for="item in sidebarItems"
            :key="item.key"
            type="button"
            class="review-sidebar-item"
            :class="{ active: selectedKey === item.key }"
            @click="selectedKey = item.key"
          >
            <span class="review-sidebar-icon">{{ item.icon }}</span>
            <span class="review-sidebar-meta">
              <span class="review-sidebar-label">{{ item.label }}</span>
              <span class="review-sidebar-count">{{ item.countText }}</span>
            </span>
          </button>
        </div>
      </aside>
    </div>
  </div>
</template>

<script setup>
import { useNoticesStore } from '../stores/notices'
const notices = useNoticesStore()
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElLoading, ElMessage } from 'element-plus'
import client from '../api/client'
import WorkbenchModeSwitch from '../components/annotation/WorkbenchModeSwitch.vue'
import AnnotationWorkbench from '../components/annotation/AnnotationWorkbench.vue'
import TaskGuideDialog from '../components/task/TaskGuideDialog.vue'
import { useAuthStore } from '../stores/auth'
import { canAccessAllTaskResults, exportTaskZip, resolveExportAnnotatorId } from '../utils/taskZipExport'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const taskId = computed(() => Number(route.params.taskId))
const review = ref(null)
const taskDetail = ref(null)
const currentDocId = ref(null)
const selectedKey = ref('')
const resultLayoutPreset = ref('standard')
const exportMessage = ref('')
const exporting = ref(false)
const currentDoc = computed(() => review.value?.documents.find((d) => d.document.id === currentDocId.value))
watch(currentDoc, doc => {
  if (doc) notices.viewDocument(taskId.value, doc.document.id)
})
function openComparison() {
  router.push({
    path: `/review/${taskId.value}/compare`,
    query: { docId: currentDocId.value, select: 'final', return: 'results' }
  })
}
const annotatorNameMap = computed(() => {
  const map = new Map()
  for (const a of taskDetail.value?.annotators || []) {
    map.set(a.id, a.realName || a.username)
  }
  return map
})

const exportAnnotatorId = computed(() => resolveExportAnnotatorId(taskDetail.value, auth.user))

const visibleAnnotatorResults = computed(() => {
  const results = currentDoc.value?.annotatorResults || []
  const scopeId = exportAnnotatorId.value
  if (scopeId == null) return results
  return results.filter((r) => r.userId === scopeId)
})

const sidebarItems = computed(() => {
  const items = visibleAnnotatorResults.value.map((r, index) => {
    const props = r.propositions || []
    const rels = r.relations || []
    const isMine = exportAnnotatorId.value != null && r.userId === exportAnnotatorId.value
    return {
      key: `annotator-${r.userId}`,
      label: isMine ? '我的标注' : (annotatorNameMap.value.get(r.userId) || `标注员 ${String.fromCharCode(65 + index)}`),
      icon: '👤',
      countText: `${props.length} 要素 / ${rels.length} 关系`
    }
  })
  const final = currentDoc.value?.finalResult
  if (final && typeof final === 'object' && final.propositions && final.finalResult !== false) {
    const props = final.propositions || []
    const rels = final.relations || []
    items.push({
      key: 'final',
      label: '最终裁定结果',
      icon: '✓',
      countText: `${props.length} 要素 / ${rels.length} 关系`
    })
  }
  return items
})

const activeData = computed(() => {
  if (!currentDoc.value) return { propositions: [], relations: [], graphLayout: null }
  if (selectedKey.value === 'final') {
    const f = currentDoc.value.finalResult || {}
    return {
      propositions: f.propositions || [],
      relations: f.relations || [],
      graphLayout: f.graphLayout || null
    }
  }
  const userId = Number(selectedKey.value.replace('annotator-', ''))
  const result = visibleAnnotatorResults.value.find((r) => r.userId === userId)
  return {
    propositions: result?.propositions || [],
    relations: result?.relations || [],
    graphLayout: result?.graphLayout || null
  }
})

const canExport = computed(() => {
  const userId = auth.user?.id
  return (
    canAccessAllTaskResults(taskDetail.value, auth.user) ||
    taskDetail.value?.annotators?.some((u) => u.id === userId)
  )
})

watch(sidebarItems, (items) => {
  if (!items.length) return
  if (!items.some((i) => i.key === selectedKey.value)) {
    selectedKey.value = items[0].key
  }
})

watch(
  () => route.query.dataId,
  (dataId) => {
    if (!dataId || !review.value?.documents?.length) return
    const docId = Number(dataId)
    const exists = review.value.documents.some((d) => d.document.id === docId)
    if (exists) currentDocId.value = docId
  }
)

function resolveInitialDocId(reviewData) {
  const queryDocId = route.query.dataId ? Number(route.query.dataId) : null
  if (queryDocId != null) {
    const matched = reviewData.documents.find((d) => d.document.id === queryDocId)
    if (matched) return matched.document.id
  }
  return reviewData.documents[0]?.document.id ?? null
}

async function load() {
  const [reviewData, detail] = await Promise.all([
    client.get(`/reviews/${taskId.value}`),
    client.get(`/tasks/${taskId.value}`)
  ])
  review.value = reviewData
  taskDetail.value = detail
  currentDocId.value = resolveInitialDocId(reviewData)
  if (sidebarItems.value.length) {
    selectedKey.value = sidebarItems.value.find((i) => i.key === 'final')?.key || sidebarItems.value[0].key
  }
}

async function exportData() {
  if (!canExport.value || exporting.value) return
  exporting.value = true
  exportMessage.value = ''
  const loading = ElLoading.service({
    lock: true,
    text: '正在准备导出…',
    background: 'rgba(255,255,255,0.7)'
  })
  try {
    const savedName = await exportTaskZip({
      review: review.value,
      taskDetail: taskDetail.value,
      currentDocId: currentDocId.value,
      annotatorId: exportAnnotatorId.value,
      onProgress: (text) => {
        if (text) loading.setText(text)
      }
    })
    exportMessage.value = `已保存：${savedName}`
    ElMessage.success('导出完成')
  } catch (err) {
    if (err?.name === 'AbortError') return
    ElMessage.error(err?.message || '导出失败')
  } finally {
    loading.close()
    exporting.value = false
  }
}

onMounted(load)

</script>

<style scoped>
.results-page .review-header-right {
  flex-wrap: wrap;
  row-gap: 8px;
}


.results-alert {
  flex-shrink: 0;
  margin: 0 14px 10px;
}

.review-sidebar-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
}

.review-sidebar-label {
  line-height: 1.3;
}

.review-sidebar-count {
  font-size: 11px;
  font-weight: 400;
  color: #64748b;
}

.review-sidebar-item.active .review-sidebar-count {
  color: #175cd3;
}

</style>
