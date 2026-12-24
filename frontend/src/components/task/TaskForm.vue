<template>
  <el-form :model="form" label-position="top" class="task-form">
    <el-alert
      v-if="isEdit && expired"
      title="任务已截止"
      type="warning"
      :closable="false"
      show-icon
      class="task-expired-alert"
    >
      请设置新的截止时间以延长任务期限。切割已完成的文书在延长标注截止后可继续标注；若仍需提交切割，请同时延长文本切割截止时间。
    </el-alert>
    <el-form-item label="任务名称">
      <el-input v-model="form.taskName" placeholder="请输入任务名称" :disabled="expiredLocked" />
    </el-form-item>
    <el-form-item label="任务描述">
      <el-input v-model="form.description" type="textarea" placeholder="请输入任务描述" :disabled="expiredLocked" />
    </el-form-item>
    <el-form-item label="文本切割截止日期">
      <div class="deadline-picker-row">
        <el-date-picker
          v-model="segDeadlineDate"
          type="date"
          placeholder="选择日期"
          value-format="YYYY-MM-DD"
          style="width: 42%"
        />
        <el-time-picker
          v-model="segDeadlineTime"
          placeholder="选择时间"
          format="HH:mm:ss"
          value-format="HH:mm:ss"
          style="width: 30%"
        />
        <el-input-number
          v-model="form.segReminderHours"
          :min="1"
          :max="720"
          :step="1"
          size="small"
          style="width: 24%"
        />
        <span class="reminder-unit">小时前提醒</span>
      </div>
    </el-form-item>
    <el-form-item label="标注截止日期">
      <div class="deadline-picker-row">
        <el-date-picker
          v-model="deadlineDate"
          type="date"
          placeholder="选择日期"
          value-format="YYYY-MM-DD"
          style="width: 42%"
        />
        <el-time-picker
          v-model="deadlineTime"
          placeholder="选择时间"
          format="HH:mm:ss"
          value-format="HH:mm:ss"
          style="width: 30%"
        />
        <el-input-number
          v-model="form.annotReminderHours"
          :min="1"
          :max="720"
          :step="1"
          size="small"
          style="width: 24%"
        />
        <span class="reminder-unit">小时前提醒</span>
      </div>
      <p v-if="isEdit && expired" class="deadline-extend-hint">新的截止时间必须晚于当前时间</p>
    </el-form-item>
    <el-form-item label="标注指南版本">
      <div v-if="isEdit" class="readonly-config-row">
        <span>{{ configLabel }}</span>
        <el-button v-if="form.configId" link type="primary" @click="openConfigView">展开</el-button>
      </div>
      <el-select
        v-else
        v-model="form.configId"
        placeholder="请选择标注指南版本"
        style="width: 100%"
      >
        <el-option
          v-for="cfg in configs"
          :key="cfg.id"
          :label="cfg.versionName"
          :value="cfg.id"
        />
      </el-select>
    </el-form-item>
    <el-form-item v-if="isEdit" label="文书">
      <ul v-if="allDocuments.length" class="task-form-doc-list">
        <li v-for="doc in allDocuments" :key="docKey(doc)">
          <span v-if="doc.sourceType" class="task-doc-source-tag">{{ sourceLabel(doc.sourceType) }}</span>
          <span v-if="doc.pending" class="task-doc-pending-tag">待保存</span>
          <span v-if="doc.removing" class="task-doc-remove-tag">待移除</span>
          <span class="task-item-name">{{ doc.title || doc.fileName }}</span>
          <span class="task-item-actions">
            <el-button
              v-if="doc.removing"
              link
              type="primary"
              @click="undoRemoveDocument(doc)"
            >撤销</el-button>
            <el-button
              v-else-if="!expiredLocked"
              link
              type="danger"
              @click="removeDocument(doc)"
            >移除</el-button>
          </span>
        </li>
      </ul>
      <p v-else class="muted">暂无文书</p>
      <el-button v-if="isEdit && !expiredLocked" type="primary" plain style="margin-top: 8px" @click="$emit('add-documents')">
        增加文书
      </el-button>
    </el-form-item>
    <el-form-item label="参与者">
      <ul v-if="memberEntries.length" class="task-form-doc-list">
        <li v-for="entry in memberEntries" :key="entry.key">
          <span class="task-doc-source-tag" :class="entry.roleClass">{{ entry.roleLabel }}</span>
          <span v-if="entry.pending" class="task-doc-pending-tag">待保存</span>
          <span v-if="entry.removing" class="task-doc-remove-tag">待移除</span>
          <span class="task-item-name">{{ entry.name }}</span>
          <span v-if="entry.removable && !expiredLocked" class="task-item-actions">
            <el-button
              v-if="entry.removing"
              link
              type="primary"
              @click="undoRemoveAnnotator(entry.userId)"
            >撤销</el-button>
            <el-button
              v-else
              link
              type="danger"
              @click="removeAnnotator(entry.userId)"
            >移除</el-button>
          </span>
        </li>
      </ul>
      <p v-else class="muted">尚未选取参与者</p>
      <el-button
        v-if="isEdit && !expiredLocked"
        type="primary"
        plain
        style="margin-top: 8px"
        @click="$emit('add-members')"
      >
        增加参与者
      </el-button>
    </el-form-item>
    <el-form-item v-if="!isEdit" label=" ">
      <el-button type="primary" plain @click="$emit('pick-members')">选取参与者</el-button>
    </el-form-item>
  </el-form>
</template>

<script setup>
import { ElDatePicker, ElTimePicker } from 'element-plus'
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { documentKey, sourceTypeLabel } from '../../utils/taskCreateDraft'
import { buildGuideViewRoute } from '../../utils/navigationReturn'
import { draftFromForm, saveTaskUpdateDraft } from '../../utils/taskUpdateDraft'

const props = defineProps({
  form: { type: Object, required: true },
  documents: { type: Array, default: () => [] },
  users: { type: Array, default: () => [] },
  configs: { type: Array, default: () => [] },
  mode: { type: String, default: 'create' },
  expired: { type: Boolean, default: false },
  contextTaskId: { type: [Number, String, null], default: null },
  returnRowKey: { type: [String, null], default: null }
})

defineEmits(['add-documents', 'add-members', 'pick-members'])

const router = useRouter()
const isEdit = computed(() => props.mode === 'edit')
const expiredLocked = computed(() => isEdit.value && props.expired)

const segDeadlineDate = ref(null)
const segDeadlineTime = ref(null)
const deadlineDate = ref(null)
const deadlineTime = ref(null)

function syncPickerFromForm(formKey, dateRef, timeRef) {
  const val = props.form[formKey]
  if (val) {
    const parts = val.split('T')
    dateRef.value = parts[0]
    timeRef.value = parts[1] || null
  } else {
    dateRef.value = null
    timeRef.value = null
  }
}

function syncFormFromPicker(formKey, dateVal, timeVal) {
  if (dateVal) {
    props.form[formKey] = dateVal + 'T' + (timeVal || '23:59:59')
  } else {
    props.form[formKey] = null
  }
}

watch(() => props.form.segmentationDeadline, (val) => {
  syncPickerFromForm('segmentationDeadline', segDeadlineDate, segDeadlineTime)
}, { immediate: true })

watch([segDeadlineDate, segDeadlineTime], ([d, t]) => {
  syncFormFromPicker('segmentationDeadline', d, t)
})

watch(() => props.form.deadline, (val) => {
  syncPickerFromForm('deadline', deadlineDate, deadlineTime)
}, { immediate: true })

watch([deadlineDate, deadlineTime], ([d, t]) => {
  syncFormFromPicker('deadline', d, t)
})

const userMap = computed(() => {
  const map = new Map()
  for (const u of props.users) map.set(u.id, u)
  return map
})

const configLabel = computed(() => {
  const cfg = props.configs.find((c) => c.id === props.form.configId)
  return cfg?.versionName || `版本 #${props.form.configId || '—'}`
})

const removeDocIdSet = computed(() => new Set(props.form.pendingRemoveDocumentIds || []))

const allDocuments = computed(() => {
  const existing = (props.documents || [])
    .map((d) => ({
      ...d,
      pending: false,
      removing: removeDocIdSet.value.has(d.id)
    }))
  const pending = (props.form.pendingDocuments || []).map((d) => ({ ...d, pending: true, removing: false }))
  return [...existing, ...pending]
})

const removeAnnotatorIdSet = computed(() => new Set(props.form.pendingRemoveAnnotatorIds || []))

const memberEntries = computed(() => {
  const entries = []
  if (isEdit.value) {
    for (const id of props.form.annotatorIds || []) {
      const u = userMap.value.get(id)
      const removing = removeAnnotatorIdSet.value.has(id)
      entries.push({
        key: `a-${id}`,
        userId: id,
        name: u?.realName || `用户#${id}`,
        roleLabel: '标注员',
        roleClass: 'role-annotate',
        pending: false,
        removing,
        removable: true
      })
    }
    for (const id of props.form.reviewerIds || (props.form.reviewerId ? [props.form.reviewerId] : [])) {
      const u = userMap.value.get(id)
      entries.push({
        key: `r-${id}`,
        userId: id,
        name: u?.realName || `用户#${id}`,
        roleLabel: '裁定者',
        roleClass: 'role-arbitrate',
        pending: false,
        removing: false,
        removable: false
      })
    }
    for (const id of props.form.pendingAddAnnotatorIds || []) {
      const u = userMap.value.get(id)
      entries.push({
        key: `pa-${id}`,
        userId: id,
        name: u?.realName || `用户#${id}`,
        roleLabel: '标注员',
        roleClass: 'role-annotate',
        pending: true,
        removing: false,
        removable: true
      })
    }
    return entries
  }

  for (const id of props.form.annotatorIds || []) {
    const u = userMap.value.get(id)
    entries.push({
      key: `a-${id}`,
      userId: id,
      name: u?.realName || `用户#${id}`,
      roleLabel: '标注员',
      roleClass: 'role-annotate',
      pending: false,
      removing: false,
      removable: false
    })
  }
  for (const id of props.form.reviewerIds || (props.form.reviewerId ? [props.form.reviewerId] : [])) {
    const u = userMap.value.get(id)
    entries.push({
      key: `r-${id}`,
      userId: id,
      name: u?.realName || `用户#${id}`,
      roleLabel: '裁定者',
      roleClass: 'role-arbitrate',
      pending: false,
      removing: false,
      removable: false
    })
  }
  return entries
})

function persistDraft() {
  if (!isEdit.value || props.contextTaskId == null) return
  saveTaskUpdateDraft(props.contextTaskId, draftFromForm(props.form))
}

function removeAnnotator(id) {
  if ((props.form.pendingAddAnnotatorIds || []).includes(id)) {
    props.form.pendingAddAnnotatorIds = props.form.pendingAddAnnotatorIds.filter((v) => v !== id)
  } else if ((props.form.annotatorIds || []).includes(id)) {
    if (!props.form.pendingRemoveAnnotatorIds) props.form.pendingRemoveAnnotatorIds = []
    if (!props.form.pendingRemoveAnnotatorIds.includes(id)) {
      props.form.pendingRemoveAnnotatorIds.push(id)
    }
  }
  persistDraft()
}

function undoRemoveAnnotator(id) {
  props.form.pendingRemoveAnnotatorIds = (props.form.pendingRemoveAnnotatorIds || []).filter((v) => v !== id)
  persistDraft()
}

function removeDocument(doc) {
  if (doc.pending) {
    const key = documentKey(doc)
    props.form.pendingDocuments = (props.form.pendingDocuments || []).filter((item) => documentKey(item) !== key)
  } else if (doc.id != null) {
    if (!props.form.pendingRemoveDocumentIds) props.form.pendingRemoveDocumentIds = []
    if (!props.form.pendingRemoveDocumentIds.includes(doc.id)) {
      props.form.pendingRemoveDocumentIds.push(doc.id)
    }
  }
  persistDraft()
}

function undoRemoveDocument(doc) {
  props.form.pendingRemoveDocumentIds = (props.form.pendingRemoveDocumentIds || []).filter((v) => v !== doc.id)
  persistDraft()
}

function sourceLabel(sourceType) {
  return sourceTypeLabel(sourceType)
}

function docKey(doc) {
  if (doc.id != null && !doc.pending) return `existing-${doc.id}`
  if (doc.key) return doc.key
  return `${doc.sourceType}-${doc.title}-${doc.pending}`
}

function openConfigView() {
  if (!props.form.configId) return
  router.push(buildGuideViewRoute(props.form.configId, {
    returnPath: '/tasks',
    taskId: props.contextTaskId,
    rowKey: props.returnRowKey
  }))
}
</script>

<style scoped>
.task-form {
  max-width: 720px;
}

.task-form-doc-list {
  margin: 0;
  padding: 0;
  list-style: none;
  width: 100%;
  border: 1px solid #dde6f3;
  border-radius: 10px;
  overflow: hidden;
  background: #fcfdff;
}

.task-form-doc-list li {
  padding: 9px 12px;
  border-bottom: 1px solid #edf2fa;
  display: flex;
  align-items: center;
  gap: 8px;
}

.task-form-doc-list li:last-child {
  border-bottom: none;
}

.task-item-name {
  flex: 1;
  min-width: 0;
  font-weight: 500;
  color: #101d43;
}

.task-item-actions {
  margin-left: auto;
  flex-shrink: 0;
}

.task-doc-source-tag,
.task-doc-pending-tag,
.task-doc-remove-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
  flex-shrink: 0;
}

.deadline-picker-row {
  display: flex;
  gap: 8px;
  align-items: center;
  width: 100%;
}

.task-doc-source-tag {
  background: #eef4ff;
  color: #175cd3;
}

.task-doc-source-tag.role-annotate {
  background: #eef4ff;
  color: #175cd3;
}

.task-doc-source-tag.role-arbitrate {
  background: #f3e8ff;
  color: #6d28d9;
}

.task-doc-pending-tag {
  background: #fffbeb;
  color: #b45309;
}

.task-doc-remove-tag {
  background: #fef2f2;
  color: #dc2626;
}

.readonly-config-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.muted {
  color: #64748b;
  margin: 0;
}

.reminder-unit {
  font-size: 12px;
  color: #64748b;
  flex-shrink: 0;
}

.task-expired-alert {
  margin-bottom: 16px;
}

.deadline-extend-hint {
  margin: 8px 0 0;
  font-size: 13px;
  color: #64748b;
}
</style>
