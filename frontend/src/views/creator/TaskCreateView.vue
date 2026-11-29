<template>
  <section class="panel task-create-page">
    <div class="task-create-header">
      <el-button text @click="goBack">← 返回任务目录</el-button>
      <h2>新增任务</h2>
    </div>

    <TaskForm
      :form="form"
      :documents="[]"
      :users="users"
      :configs="configs"
      mode="create"
      @pick-members="goPickMembers"
    />

    <el-form :model="form" label-position="top" class="task-form-extra">
      <el-form-item label="任务文书" required>
        <div class="task-doc-picker-summary">
          <p v-if="!form.documents.length" class="muted">尚未选取文书，请前往选取或上传。</p>
          <ul v-else class="task-doc-selected-list">
            <li v-for="doc in form.documents" :key="documentKey(doc)">
              <span class="task-doc-source-tag">{{ sourceTypeLabel(doc.sourceType) }}</span>
              <span>{{ doc.title || doc.fileName }}</span>
              <el-button link type="danger" @click="removeDocument(doc)">移除</el-button>
            </li>
          </ul>
          <el-button type="primary" plain @click="goPickDocuments">选取 / 上传文书</el-button>
        </div>
      </el-form-item>
    </el-form>

    <div class="task-create-actions">
      <el-button @click="goBack">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">创建任务</el-button>
    </div>
  </section>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../../api/client'
import TaskForm from '../../components/task/TaskForm.vue'
import {
  clearTaskCreateDraft,
  documentKey,
  loadTaskCreateDraft,
  saveTaskCreateDraft,
  sourceTypeLabel,
  toCreatePayload
} from '../../utils/taskCreateDraft'

const router = useRouter()
const submitting = ref(false)
const users = ref([])
const configs = ref([])
const form = reactive(loadTaskCreateDraft())

function persistDraft() {
  saveTaskCreateDraft(form)
}

function goBack() {
  persistDraft()
  router.push('/tasks')
}

function goPickDocuments() {
  persistDraft()
  router.push('/tasks/create/documents')
}

function goPickMembers() {
  persistDraft()
  router.push('/tasks/create/members')
}

function removeDocument(doc) {
  const key = documentKey(doc)
  form.documents = form.documents.filter((item) => documentKey(item) !== key)
  persistDraft()
}

async function submit() {
  if (!form.taskName?.trim()) {
    ElMessage.warning('请填写任务名称')
    return
  }
  if (!form.configId) {
    ElMessage.warning('请选择指南版本')
    return
  }
  if (!form.documents.length) {
    ElMessage.warning('请至少选取一篇文书')
    return
  }
  if (!form.annotatorIds?.length) {
    ElMessage.warning('请选取参与者（至少一名标注员）')
    return
  }
   if (!form.reviewerIds?.length && !form.reviewerId) {
     ElMessage.warning('请至少选取一名裁定者')
    return
  }
  if (form.segmentationDeadline && form.deadline && new Date(form.deadline) < new Date(form.segmentationDeadline)) {
    ElMessage.warning('标注截止时间必须晚于文本切割截止时间')
    return
  }
  submitting.value = true
  try {
    await client.post('/tasks', toCreatePayload(form))
    clearTaskCreateDraft()
    ElMessage.success('任务创建成功')
    router.push('/tasks')
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  Object.assign(form, loadTaskCreateDraft())
  const [userList, configList] = await Promise.all([
    client.get('/users'),
    client.get('/configs/versions')
  ])
  users.value = userList || []
  configs.value = configList || []
  if (!form.configId && configs.value.length) {
    form.configId = configs.value[0].id
  }
})
</script>

<style scoped>
.task-create-page {
  max-width: 840px;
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
  margin-bottom: 22px;
  padding-bottom: 14px;
  border-bottom: 1px solid #edf2fa;
}

.task-create-header h2 {
  margin: 0;
  font-size: 21px;
  color: #101d43;
}

.task-form-extra {
  max-width: 720px;
}

.task-doc-picker-summary {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.task-doc-selected-list {
  margin: 0;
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

.task-create-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid #edf2fa;
}

.muted {
  color: #64748b;
  margin: 0;
}
</style>
