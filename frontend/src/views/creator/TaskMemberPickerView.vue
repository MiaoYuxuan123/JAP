<template>
  <section class="panel task-member-picker-page">
    <div class="task-create-header">
      <el-button text @click="goBack">← {{ backLabel }}</el-button>
      <h2>选取参与者</h2>
    </div>

    <p class="hint">可选择多个裁定者，系统会按文书分配裁定工作；创建者也可同时担任标注员或裁定者。</p>

    <div v-if="lockedAnnotators.length || lockedReviewers.length" class="existing-panel">
      <h3>已在任务中</h3>
      <ul class="member-list">
        <li v-for="user in lockedAnnotators" :key="`a-${user.id}`">
          <span class="role-tag annotate">标注员</span>
          {{ user.realName }}（{{ user.username }}）
          <span class="locked-label">不可取消</span>
        </li>
        <li v-for="user in lockedReviewers" :key="`r-${user.id}`">
          <span class="role-tag arbitrate">裁定者</span>
          {{ user.realName }}（{{ user.username }}）
          <span class="locked-label">不可取消</span>
        </li>
      </ul>
    </div>

    <div class="picker-panel">
      <el-input v-model="keyword" placeholder="搜索姓名 / 账号" clearable style="margin-bottom: 12px" />
      <el-table :data="pagedUsers" size="small" style="width: 100%">
        <el-table-column prop="realName" label="姓名" min-width="160" />
        <el-table-column prop="username" label="账号" min-width="160" />
        <el-table-column label="标注员" width="100" align="center">
          <template #default="{ row }">
            <el-checkbox
              :model-value="isAnnotator(row.id)"
              :disabled="isLockedAnnotator(row.id)"
              @change="(v) => toggleAnnotator(row.id, v)"
            />
          </template>
        </el-table-column>
        <el-table-column label="裁定者" width="100" align="center">
          <template #default="{ row }">
            <el-checkbox
              :model-value="reviewerIds.includes(row.id)"
              :disabled="isLockedReviewer(row.id)"
              @change="(v) => toggleReviewer(row.id, v)"
            />
          </template>
        </el-table-column>
      </el-table>
      <div v-if="filteredUsers.length > pageSize" class="pager">
        <el-pagination
          v-model:current-page="currentPage"
          :page-size="pageSize"
          :total="filteredUsers.length"
          layout="prev, pager, next, total"
          background
        />
      </div>
    </div>

    <div class="selected-panel">
      <h3>本次选取预览</h3>
        <p class="muted">标注员 {{ displayAnnotatorIds.length }} 人 · 裁定者 {{ reviewerIds.length }} 人</p>
      <div class="selected-actions">
        <el-button @click="goBack">取消</el-button>
        <el-button type="primary" @click="confirm">确认选取</el-button>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../../api/client'
import { loadTaskCreateDraft, saveTaskCreateDraft } from '../../utils/taskCreateDraft'
import { loadTaskUpdateDraft, saveTaskUpdateDraft } from '../../utils/taskUpdateDraft'
import { tasksReturnRoute } from '../../utils/navigationReturn'

const router = useRouter()
const route = useRoute()
const editTaskId = computed(() => {
  const id = route.params.taskId
  return id ? Number(id) : null
})
const isEdit = computed(() => !!editTaskId.value)

const users = ref([])
const keyword = ref('')
const annotatorIds = ref([])
const reviewerIds = ref([])
const lockedAnnotatorIds = ref([])
const lockedReviewerIds = ref([])
const currentPage = ref(1)
const pageSize = 10

const backLabel = computed(() => (isEdit.value ? '返回任务详情' : '返回创建任务'))

const selectableUsers = computed(() => users.value.filter((u) => u.role !== 'admin'))

const filteredUsers = computed(() =>
  selectableUsers.value.filter((u) => {
    if (!keyword.value) return true
    return `${u.realName} ${u.username}`.includes(keyword.value)
  })
)

const pagedUsers = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredUsers.value.slice(start, start + pageSize)
})

watch(keyword, () => {
  currentPage.value = 1
})

watch(filteredUsers, (list) => {
  const maxPage = Math.max(1, Math.ceil(list.length / pageSize) || 1)
  if (currentPage.value > maxPage) currentPage.value = maxPage
})

const lockedAnnotators = computed(() =>
  selectableUsers.value.filter((u) => lockedAnnotatorIds.value.includes(u.id))
)

const lockedReviewers = computed(() =>
  selectableUsers.value.filter((u) => lockedReviewerIds.value.includes(u.id))
)

const displayAnnotatorIds = computed(() => {
  if (isEdit.value) {
    return annotatorIds.value.filter((id) => !lockedAnnotatorIds.value.includes(id))
  }
  return annotatorIds.value
})

function isAnnotator(id) {
  return annotatorIds.value.includes(id)
}

function isLockedAnnotator(id) {
  return isEdit.value && lockedAnnotatorIds.value.includes(id)
}

function toggleAnnotator(id, checked) {
  if (isLockedAnnotator(id)) return
  if (checked) {
    if (!annotatorIds.value.includes(id)) annotatorIds.value.push(id)
  } else {
    annotatorIds.value = annotatorIds.value.filter((v) => v !== id)
  }
}

function isLockedReviewer(id) {
  return isEdit.value && lockedReviewerIds.value.includes(id)
}

function toggleReviewer(id, checked) {
  if (isLockedReviewer(id)) return
  if (checked) {
    if (!reviewerIds.value.includes(id)) reviewerIds.value.push(id)
  } else {
    reviewerIds.value = reviewerIds.value.filter((v) => v !== id)
  }
}

function goBack() {
  if (isEdit.value) {
    router.push(tasksReturnRoute(editTaskId.value))
    return
  }
  router.push('/tasks/create')
}

function confirm() {
  if (isEdit.value) {
    const addAnnotatorIds = annotatorIds.value.filter((id) => !lockedAnnotatorIds.value.includes(id))
    const addReviewerIds = reviewerIds.value.filter((id) => !lockedReviewerIds.value.includes(id))
    const draft = loadTaskUpdateDraft(editTaskId.value)
    draft.addAnnotatorIds = addAnnotatorIds
    draft.addReviewerIds = addReviewerIds
    saveTaskUpdateDraft(editTaskId.value, draft)
    ElMessage.success('参与者选取已保存')
    router.push(tasksReturnRoute(editTaskId.value))
    return
  }

  if (!annotatorIds.value.length) {
    ElMessage.warning('请至少选择一名标注员')
    return
  }
  if (!reviewerIds.value.length) {
    ElMessage.warning('请至少选择一名裁定者')
    return
  }
  const draft = loadTaskCreateDraft()
  draft.annotatorIds = [...annotatorIds.value]
  draft.reviewerIds = [...reviewerIds.value]
  draft.reviewerId = reviewerIds.value[0] || null
  saveTaskCreateDraft(draft)
  ElMessage.success('参与者选取已保存')
  router.push('/tasks/create')
}

async function loadExistingForEdit() {
  if (!editTaskId.value) return
  const detail = await client.get(`/tasks/${editTaskId.value}`)
  lockedAnnotatorIds.value = (detail.annotators || []).map((u) => u.id)
  lockedReviewerIds.value = (detail.reviewers || (detail.reviewer ? [detail.reviewer] : [])).map((u) => u.id)
  annotatorIds.value = [...lockedAnnotatorIds.value]
  reviewerIds.value = [...lockedReviewerIds.value]

  const pending = loadTaskUpdateDraft(editTaskId.value).addAnnotatorIds || []
  for (const id of pending) {
    if (!annotatorIds.value.includes(id)) annotatorIds.value.push(id)
  }
}

onMounted(async () => {
  users.value = await client.get('/users')
  if (isEdit.value) {
    await loadExistingForEdit()
    return
  }
  const draft = loadTaskCreateDraft()
  annotatorIds.value = [...(draft.annotatorIds || [])]
  reviewerIds.value = draft.reviewerIds?.length ? [...draft.reviewerIds] : (draft.reviewerId ? [draft.reviewerId] : [])
})
</script>

<style scoped>
.task-member-picker-page {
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
  margin-bottom: 18px;
  padding-bottom: 14px;
  border-bottom: 1px solid #edf2fa;
}

.task-create-header h2 {
  margin: 0;
  font-size: 21px;
  color: #101d43;
}

.hint {
  color: #5b6b86;
  margin: 0 0 18px;
}

.existing-panel,
.picker-panel,
.selected-panel {
  margin-bottom: 24px;
}

.picker-panel {
  width: 100%;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.existing-panel h3,
.selected-panel h3 {
  margin: 0 0 10px;
  font-size: 15px;
  color: #101d43;
}

.member-list {
  margin: 0;
  padding: 0;
  list-style: none;
  border: 1px solid #dde6f3;
  border-radius: 10px;
  overflow: hidden;
  background: #fcfdff;
}

.member-list li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid #edf2fa;
}

.member-list li:last-child {
  border-bottom: none;
}

.role-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  flex-shrink: 0;
}

.role-tag.annotate {
  background: #eef4ff;
  color: #175cd3;
}

.role-tag.arbitrate {
  background: #f3e8ff;
  color: #6d28d9;
}

.locked-label {
  margin-left: auto;
  font-size: 12px;
  color: #7c8da8;
}

.selected-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 12px;
}

.muted {
  color: #64748b;
  margin: 0 0 8px;
}
</style>
