<template>
  <section class="panel task-doc-picker-page">
    <div class="task-create-header">
      <el-button text @click="goBack">← {{ editTaskId ? '返回任务详情' : '返回创建任务' }}</el-button>
      <h2>选取 / 上传文书</h2>
    </div>

    <div v-if="editTaskId && existingDocuments.length" class="existing-panel">
      <h3>任务已有文书（{{ existingDocuments.length }}）</h3>
      <ul class="task-doc-selected-list existing-list">
        <li v-for="doc in existingDocuments" :key="`ex-${doc.id}`">
          <span class="task-doc-source-tag">{{ sourceTypeLabel(doc.sourceType) }}</span>
          <span>{{ doc.title || doc.fileName }}</span>
          <span class="locked-label">已在任务中</span>
        </li>
      </ul>
    </div>

    <el-tabs v-model="activeTab">
      <el-tab-pane label="文书总库" name="global">
        <el-table :data="pagedGlobalDocuments" style="width: 100%" @row-click="previewGlobal">
          <el-table-column prop="documentId" label="ID" width="90" />
          <el-table-column prop="title" label="标题" min-width="220" />
          <el-table-column prop="type" label="类型" width="120" />
          <el-table-column label="操作" width="300">
            <template #default="{ row }">
              <el-tag v-if="isExistingGlobal(row.id)" type="info" size="small">已在任务中</el-tag>
              <template v-else>
                <el-button link type="primary" @click.stop="addGlobal(row)">直接使用</el-button>
                <el-button link type="warning" @click.stop="openRecreate(row)">修改范围</el-button>
              </template>
            </template>
          </el-table-column>
        </el-table>

      </el-tab-pane>

      <el-tab-pane label="自主上传" name="upload">
        <el-upload
          ref="uploadRef"
          drag
          multiple
          accept=".pdf,.docx,.txt,.zip"
          :http-request="uploadFile"
          :file-list="uploadFileList"
          :show-file-list="true"
          @remove="handleUploadRemove"
        >
          <div class="el-upload__text">拖拽或点击上传 PDF / Word / TXT / ZIP</div>
        </el-upload>
      </el-tab-pane>
    </el-tabs>

    <div class="selected-panel">
      <h3>已选文书（{{ selected.length }}）</h3>
      <ul v-if="selected.length" class="task-doc-selected-list">
        <li v-for="doc in selected" :key="documentKey(doc)">
          <span class="task-doc-source-tag">{{ sourceTypeLabel(doc.sourceType) }}</span>
          <span>{{ doc.title || doc.fileName }}</span>
          <el-button link type="danger" @click="removeSelected(doc)">移除</el-button>
        </li>
      </ul>
      <p v-else class="muted">尚未选择文书</p>
      <div class="selected-actions">
        <el-button @click="goBack">取消</el-button>
        <el-button type="primary" :disabled="!selected.length" @click="confirm">确认选取</el-button>
      </div>
    </div>

    <div v-if="activeTab === 'global' && globalDocuments.length > globalPageSize" class="pager page-pagination">
      <el-pagination
        v-model:current-page="globalCurrentPage"
        :page-size="globalPageSize"
        :total="globalDocuments.length"
        layout="prev, pager, next, total"
        background
      />
    </div>

    <el-dialog v-model="previewVisible" title="文书预览" width="720px">
      <template v-if="previewDoc">
        <h3>{{ previewDoc.title }}</h3>
        <p class="muted">{{ previewDoc.documentId }} · {{ previewDoc.type }}</p>
        <div class="document-text"><div v-for="(line, index) in decodeDocumentBreaks(previewDoc.content).split('\n')" :key="index" class="document-paragraph">{{ line.trimStart() }}</div></div>
      </template>
    </el-dialog>

    <el-dialog v-model="recreateVisible" title="修改标注范围" width="780px" :close-on-click-modal="true">
      <template v-if="recreateForm">
        <el-form label-position="top">
          <el-form-item label="文书标题">
            <el-input v-model="recreateForm.title" />
          </el-form-item>
          <el-form-item label="正文（可裁剪或编辑标注范围）">
            <el-input v-model="recreateForm.extractedText" type="textarea" :rows="16" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="recreateVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmRecreate">加入已选</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="uploadPreviewVisible" title="上传预览 - 确认后加入已选" width="900px" :close-on-click-modal="true">
      <template v-if="uploadPreviewItems.length === 0">
        <el-empty description="无解析结果" />
      </template>
      <template v-else>
        <el-table :data="uploadPreviewItems" @selection-change="onUploadPreviewSelectionChange">
          <el-table-column type="selection" width="50" />
          <el-table-column prop="fileName" label="文件名" min-width="200" show-overflow-tooltip />
          <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
          <el-table-column prop="type" label="文书类型" width="140" />
          <el-table-column prop="contentLength" label="字符数" width="100">
            <template #default="{ row }">{{ contentLengthOf(row)?.toLocaleString() }}</template>
          </el-table-column>
          <el-table-column label="操作" width="80">
            <template #default="{ $index }">
              <el-button link type="primary" @click="openEditUploadPreviewItem($index)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <template #footer>
        <el-button type="danger" @click="removeSelectedUploadPreview">移除选中</el-button>
        <el-button @click="discardUploadPreview">丢弃全部</el-button>
        <el-button type="primary" @click="confirmUploadPreview">
          加入已选{{ uploadPreviewSelection.length ? `（${uploadPreviewSelection.length}）` : '' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="uploadEditVisible" title="编辑文书" width="680px" :close-on-click-modal="true">
      <el-form v-if="uploadEditForm" :model="uploadEditForm" label-position="top">
        <el-form-item label="文件名">
          <el-input :model-value="uploadEditForm.fileName" disabled />
        </el-form-item>
        <el-form-item label="标题">
          <el-input v-model="uploadEditForm.title" />
        </el-form-item>
        <el-form-item>
          <template #label>
            <span>正文内容（已提取 {{ contentLengthOf(uploadEditForm)?.toLocaleString() }} 字符，可修改）</span>
          </template>
          <el-input v-model="uploadEditForm.extractedText" type="textarea" :rows="16" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="uploadEditVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmUploadEdit">确认</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { decodeDocumentBreaks } from '../../utils/documentParagraphs'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElTable, ElTableColumn, ElUpload } from 'element-plus'
import client from '../../api/client'
import {
  documentKey,
  loadTaskCreateDraft,
  saveTaskCreateDraft,
  sourceTypeLabel
} from '../../utils/taskCreateDraft'
import { loadTaskUpdateDraft, saveTaskUpdateDraft } from '../../utils/taskUpdateDraft'
import { tasksReturnRoute } from '../../utils/navigationReturn'

const router = useRouter()
const route = useRoute()
const editTaskId = computed(() => {
  const id = route.params.taskId
  return id ? Number(id) : null
})
const activeTab = ref('global')
const globalDocuments = ref([])
const globalCurrentPage = ref(1)
const globalPageSize = 10
const selected = ref([])

const pagedGlobalDocuments = computed(() => {
  const start = (globalCurrentPage.value - 1) * globalPageSize
  return globalDocuments.value.slice(start, start + globalPageSize)
})

watch(globalDocuments, (list) => {
  const maxPage = Math.max(1, Math.ceil(list.length / globalPageSize) || 1)
  if (globalCurrentPage.value > maxPage) globalCurrentPage.value = maxPage
})

const previewVisible = ref(false)
const previewDoc = ref(null)
const recreateVisible = ref(false)
const recreateForm = ref(null)
const uploadRef = ref(null)
const uploadFileList = ref([])
const uploadPreviewVisible = ref(false)
const uploadPreviewItems = ref([])
const uploadPreviewSelection = ref([])
const uploadEditVisible = ref(false)
const uploadEditForm = ref(null)
const uploadEditIndex = ref(-1)
const existingDocuments = ref([])
let uploadPreviewSeq = 0

function contentLengthOf(item) {
  if (!item) return 0
  if (item.extractedText != null) return String(item.extractedText).length
  if (typeof item.contentLength === 'number') return item.contentLength
  return 0
}

function onUploadPreviewSelectionChange(val) {
  uploadPreviewSelection.value = val
}

function isExistingGlobal(globalDocId) {
  return existingDocuments.value.some(
    (d) => d.sourceType === 'GLOBAL' && Number(d.globalDocId || d.id) === Number(globalDocId)
  )
}

function goBack() {
  if (editTaskId.value) {
    router.push(tasksReturnRoute(editTaskId.value))
    return
  }
  router.push('/tasks/create')
}

function loadSelectedFromDraft() {
  if (editTaskId.value) {
    selected.value = [...(loadTaskUpdateDraft(editTaskId.value).addDocuments || [])]
    return
  }
  selected.value = [...(loadTaskCreateDraft().documents || [])]
}

function persistSelected() {
  if (editTaskId.value) {
    const draft = loadTaskUpdateDraft(editTaskId.value)
    draft.addDocuments = selected.value
    saveTaskUpdateDraft(editTaskId.value, draft)
    return
  }
  const draft = loadTaskCreateDraft()
  draft.documents = selected.value
  saveTaskCreateDraft(draft)
}

function addDocument(doc) {
  const key = documentKey(doc)
  if (selected.value.some((item) => documentKey(item) === key)) {
    ElMessage.warning('该文书已在已选列表中')
    return
  }
  selected.value.push({ ...doc, key })
}

function removeSelected(doc) {
  const key = documentKey(doc)
  selected.value = selected.value.filter((item) => documentKey(item) !== key)
}

function addGlobal(row) {
  if (isExistingGlobal(row.id)) {
    ElMessage.warning('该文书已在任务中')
    return
  }
  addDocument({
    sourceType: 'GLOBAL',
    globalDocId: row.id,
    title: row.title,
    fileName: row.title
  })
  ElMessage.success('已加入已选列表')
}

async function previewGlobal(row) {
  previewDoc.value = await client.get(`/documents/${row.id}`)
  previewVisible.value = true
}

async function openRecreate(row) {
  const detail = await client.get(`/documents/${row.id}`)
  recreateForm.value = reactive({
    sourceType: 'RECREATE',
    globalDocId: row.id,
    title: detail.title || row.title,
    fileName: (detail.title || row.title) + '.txt',
    extractedText: detail.content || '',
    _originalText: detail.content || ''
  })
  recreateVisible.value = true
}

function confirmRecreate() {
  const modified = recreateForm.value.extractedText?.trim()
  if (!modified) {
    ElMessage.warning('正文不能为空')
    return
  }
  if (isExistingGlobal(recreateForm.value.globalDocId)) {
    ElMessage.warning('该文书已在任务中')
    recreateVisible.value = false
    return
  }
  const originalText = (recreateForm.value._originalText || '').trim()
  if (originalText && modified === originalText) {
    addDocument({
      sourceType: 'GLOBAL',
      globalDocId: recreateForm.value.globalDocId,
      title: recreateForm.value.title,
      fileName: recreateForm.value.fileName
    })
    ElMessage.success('未修改正文，已作为文书总库原文加入')
  } else {
    addDocument({
      sourceType: 'RECREATE',
      globalDocId: recreateForm.value.globalDocId,
      title: recreateForm.value.title,
      fileName: recreateForm.value.fileName,
      extractedText: modified
    })
    ElMessage.success('修改后的文书已加入已选列表')
  }
  recreateVisible.value = false
}

async function uploadFile({ file, onSuccess, onError }) {
  const fd = new FormData()
  fd.append('files', file)
  try {
    const data = await client.post('/tasks/documents/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
    if (data.errors?.length) ElMessage.warning(data.errors.join('；'))
    if (data.list?.length) {
      const items = data.list.map((item) => ({
        ...item,
        contentLength: item.contentLength ?? (item.extractedText || '').length,
        _uid: file.uid,
        _previewKey: `${file.uid}-${uploadPreviewSeq++}`
      }))
      uploadPreviewItems.value = [...uploadPreviewItems.value, ...items]
      if (!uploadFileList.value.some((f) => f.uid === file.uid)) {
        uploadFileList.value.push(file)
      }
      uploadPreviewVisible.value = true
      const count = data.list.length > 1 ? `ZIP 内 ${data.list.length} 个文件` : file.name
      ElMessage.success(`${count} 解析完成，请在对话框中确认`)
    } else {
      ElMessage.error(`${file.name} 解析失败`)
    }
    onSuccess?.(data)
  } catch (error) {
    onError?.(error)
  }
}

function syncUploadFiles() {
  const activeUids = new Set(uploadPreviewItems.value.map((p) => p._uid))
  uploadFileList.value = uploadFileList.value.filter((f) => activeUids.has(f.uid))
}

function handleUploadRemove(file) {
  uploadFileList.value = uploadFileList.value.filter((f) => f.uid !== file.uid)
  uploadPreviewItems.value = uploadPreviewItems.value.filter((item) => item._uid !== file.uid)
  uploadPreviewSelection.value = uploadPreviewSelection.value.filter((item) => item._uid !== file.uid)
  if (uploadPreviewItems.value.length === 0) uploadPreviewVisible.value = false
}

function removeSelectedUploadPreview() {
  const checked = uploadPreviewSelection.value
  if (checked.length === 0) {
    ElMessage.warning('请先勾选要移除的文件')
    return
  }
  uploadPreviewItems.value = uploadPreviewItems.value.filter((item) => !checked.includes(item))
  uploadPreviewSelection.value = []
  syncUploadFiles()
  if (uploadPreviewItems.value.length === 0) uploadPreviewVisible.value = false
}

function openEditUploadPreviewItem(idx) {
  uploadEditIndex.value = idx
  const item = uploadPreviewItems.value[idx]
  uploadEditForm.value = {
    ...item,
    extractedText: item.extractedText || '',
    contentLength: contentLengthOf(item)
  }
  uploadEditVisible.value = true
}

function confirmUploadEdit() {
  if (uploadEditIndex.value < 0 || !uploadEditForm.value) {
    uploadEditVisible.value = false
    return
  }
  const text = uploadEditForm.value.extractedText || ''
  if (!text.trim()) {
    ElMessage.warning('正文不能为空')
    return
  }
  uploadPreviewItems.value[uploadEditIndex.value] = {
    ...uploadEditForm.value,
    contentLength: text.length
  }
  ElMessage.success('修改已暂存')
  uploadEditVisible.value = false
}

function discardUploadPreview() {
  uploadPreviewItems.value = []
  uploadPreviewSelection.value = []
  uploadFileList.value = []
  uploadPreviewVisible.value = false
  uploadEditVisible.value = false
  uploadEditForm.value = null
  uploadEditIndex.value = -1
  uploadRef.value?.clearFiles()
}

function confirmUploadPreview() {
  const checked = uploadPreviewSelection.value
  if (checked.length === 0) {
    ElMessage.warning('请先勾选要加入已选的文件')
    return
  }
  let added = 0
  for (const item of checked) {
    const before = selected.value.length
    addDocument({
      sourceType: 'UPLOAD',
      fileName: item.fileName,
      title: item.title || item.fileName,
      extractedText: item.extractedText
    })
    if (selected.value.length > before) added++
  }
  uploadPreviewItems.value = uploadPreviewItems.value.filter((item) => !checked.includes(item))
  uploadPreviewSelection.value = []
  syncUploadFiles()
  if (added > 0) ElMessage.success(`已加入已选列表 ${added} 篇文书`)
  if (uploadPreviewItems.value.length === 0) {
    discardUploadPreview()
  }
}

function confirm() {
  persistSelected()
  ElMessage.success('文书选取已保存')
  if (editTaskId.value) {
    router.push(tasksReturnRoute(editTaskId.value))
    return
  }
  router.push('/tasks/create')
}

onMounted(async () => {
  loadSelectedFromDraft()
  if (editTaskId.value) {
    const detail = await client.get(`/tasks/${editTaskId.value}`)
    existingDocuments.value = detail.documents || []
  }
  const data = await client.get('/documents')
  globalDocuments.value = data.list || []
})
</script>

<style scoped>
.task-doc-picker-page {
  max-width: 980px;
  margin: 26px auto 48px;
  padding: 28px 32px;
  background: #ffffff;
  border: 1px solid #dde6f3;
  border-radius: 16px;
  box-shadow: 0 4px 16px rgba(16, 29, 67, 0.04);
}

.task-create-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
  padding-bottom: 14px;
  border-bottom: 1px solid #edf2fa;
}

.task-create-header h2 {
  margin: 0;
  font-size: 21px;
  color: #101d43;
}

.existing-panel {
  margin-bottom: 20px;
}

.existing-panel h3 {
  margin: 0 0 10px;
  font-size: 15px;
  color: #101d43;
}

.existing-list .locked-label {
  margin-left: auto;
  font-size: 12px;
  color: #7c8da8;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.selected-panel {
  margin-top: 28px;
  padding-top: 20px;
  border-top: 1px solid #dde6f3;
}

.selected-panel h3 {
  margin: 0 0 12px;
  font-size: 16px;
  color: #101d43;
}

.task-doc-selected-list {
  margin: 0 0 16px;
  padding: 0;
  list-style: none;
  border: 1px solid #dde6f3;
  border-radius: 10px;
  overflow: hidden;
  background: #fcfdff;
}

.task-doc-selected-list li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid #edf2fa;
}

.task-doc-selected-list li:last-child {
  border-bottom: none;
}

.task-doc-source-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  background: #eef4ff;
  color: #175cd3;
  flex-shrink: 0;
}

.selected-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

.document-text {
  max-height: 420px;
  overflow: auto;
  white-space: pre-wrap;
  line-height: 1.75;
  background: #f8fbff;
  border: 1px solid #dbe6f6;
  padding: 14px;
  border-radius: 10px;
  color: #101d43;
}

.muted {
  color: #64748b;
}
</style>
