<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <div>
        <h1 class="mf-page-title">科研标注</h1>
        <p class="muted" style="margin: 6px 0 0">创建任务、分配成员，跟进标注进度。</p>
      </div>
      <button type="button" class="mf-cta-btn" @click="openCreate">
        ＋ 发布科研任务
      </button>
    </header>

    <ManagedTaskList :list="list" @open="openDrawer" />

    <el-drawer
      v-model="drawerVisible"
      :title="expandedKey && isDetailExpired(expandedKey) ? '延长任务截止时间 / 任务配置' : '任务配置与成员管理'"
      direction="rtl"
      size="560px"
      destroy-on-close
      @closed="handleDrawerClosed"
    >
      <template v-if="expandedKey && editForms[expandedKey]">
        <TaskForm
          :form="editForms[expandedKey]"
          :documents="details[expandedKey]?.documents || []"
          :users="users"
          :configs="configs"
          mode="edit"
          :expired="isDetailExpired(expandedKey)"
          :context-task-id="expandedKey"
          @add-documents="goAddDocuments(expandedKey)"
          @add-members="goAddMembers(expandedKey)"
        />
        <div class="task-detail-actions" style="justify-content: space-between">
          <el-button
            type="danger"
            plain
            :loading="deletingTaskId === expandedKey"
            @click="removeTask(expandedKey, details[expandedKey]?.summary?.taskName || '')"
          >
            删除任务
          </el-button>
          <div style="display: flex; gap: 10px">
            <el-button @click="cancelDetail(expandedKey)">重置修改</el-button>
            <el-button
              type="primary"
              :loading="savingTaskId === expandedKey"
              @click="saveDetail(expandedKey)"
            >
              {{ isDetailExpired(expandedKey) ? '延长截止时间' : '保存配置' }}
            </el-button>
          </div>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import ManagedTaskList from '../../components/task/ManagedTaskList.vue'
import { useManagedTasks } from '../../components/task/useManagedTasks'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../../api/client'
import TaskForm from '../../components/task/TaskForm.vue'
import { taskFormFromDetail } from '../../utils/taskForm'
import { isTaskExpiredFromDetail } from '../../utils/taskRows'
import {
  clearTaskUpdateDraft,
  hasConfigChanges,
  hasDeadlineOnlyChanges,
  isFutureDeadline,
  loadTaskUpdateDraft,
  toUpdatePayload
} from '../../utils/taskUpdateDraft'
import { syncTasksRoute } from '../../utils/navigationReturn'

const router = useRouter()
const users = ref([])
const configs = ref([])
const editForms = reactive({})
const savingTaskId = ref(null)
const list = useManagedTasks(router, {
  async prepare(taskId) {
    await ensureFormResources()
    await buildEditForm(taskId)
  },
  onRemoved(taskId) {
    delete editForms[taskId]
    clearTaskUpdateDraft(taskId)
  }
})
const {
  details, expandedKey, drawerVisible, deletingTaskId, openDrawer, handleDrawerClosed,
  activeTaskId, load, removeTask
} = list

function isDetailExpired(taskId) {
  return isTaskExpiredFromDetail(details.value[taskId])
}

async function ensureFormResources() {
  const jobs = []
  if (!users.value.length) jobs.push(client.get('/users').then((d) => { users.value = d || [] }))
  if (!configs.value.length) jobs.push(client.get('/configs/versions').then((d) => { configs.value = d || [] }))
  await Promise.all(jobs)
}

async function buildEditForm(taskId) {
  const draft = loadTaskUpdateDraft(taskId)
  Object.assign(editForms, {
    [taskId]: taskFormFromDetail(
      details.value[taskId],
      draft.addDocuments || [],
      draft.addAnnotatorIds || [],
      draft.removeAnnotatorIds || [],
      draft.removeDocumentIds || []
    )
  })
}

function openCreate() {
  router.push('/tasks/create')
}

function goAddDocuments(taskId) {
  syncTasksRoute(router, taskId)
  router.push(`/tasks/${taskId}/documents/add`)
}

function goAddMembers(taskId) {
  syncTasksRoute(router, taskId)
  router.push(`/tasks/${taskId}/members/add`)
}

async function saveDetail(taskId) {
  const form = editForms[taskId]
  if (!form) return
  const summary = details.value[taskId]?.summary
  const expired = isDetailExpired(taskId)
  if (!hasConfigChanges(form, summary)) {
    ElMessage.info(expired ? '请设置新的截止时间' : '没有需要保存的修改')
    return
  }
  if (expired) {
    if (!hasDeadlineOnlyChanges(form, summary)) {
      ElMessage.warning('任务已截止，当前仅可延长截止时间')
      return
    }
    if (!isFutureDeadline(form.deadline, form.segmentationDeadline)) {
      ElMessage.warning('新的截止时间必须晚于当前时间')
      return
    }
  } else if (!form.taskName?.trim()) {
    ElMessage.warning('任务名称不能为空')
    return
  }
  if (form.segmentationDeadline && form.deadline && new Date(form.deadline) < new Date(form.segmentationDeadline)) {
    ElMessage.warning('标注截止时间必须晚于文本切割截止时间')
    return
  }
  savingTaskId.value = taskId
  try {
    const payload = toUpdatePayload(form)
    details.value[taskId] = await client.put(`/tasks/${taskId}/config`, payload)
    clearTaskUpdateDraft(taskId)
    await load(true)
    await buildEditForm(taskId)
    activeTaskId.value = taskId
    ElMessage.success(
      expired && isDetailExpired(taskId)
        ? '截止时间已延长（当前阶段截止时间仍需继续调整）'
        : expired
          ? '截止时间已延长，任务已恢复进行'
          : '配置已保存'
    )
  } finally {
    savingTaskId.value = null
  }
}

function cancelDetail(taskId) {
  clearTaskUpdateDraft(taskId)
  Object.assign(editForms, { [taskId]: taskFormFromDetail(details.value[taskId], []) })
}
</script>
