<template>
  <div class="task-detail-panel">
    <div class="detail-summary-card">
      <div class="detail-summary-head">
        <span class="task-detail-stage">{{ stageText }}</span>
        <span class="detail-doc-pill">共 {{ detail?.summary?.documentCount || 0 }} 篇文书</span>
      </div>
      <h3 class="detail-title">{{ detail?.summary?.taskName || '未命名任务' }}</h3>
      <p v-if="detail?.summary?.description" class="detail-desc">
        {{ detail.summary.description }}
      </p>
    </div>

    <div class="task-detail-form">
      <label>文本切割截止</label>
      <div>
        <span class="field-value" :class="{ 'deadline-expired': isSegExpired }">
          {{ segDeadlineText }}
        </span>
      </div>

      <label>标注裁定截止</label>
      <div>
        <span class="field-value" :class="{ 'deadline-expired': isExpired }">
          {{ deadlineText }}
        </span>
      </div>

      <label>参与标注员</label>
      <div class="field-value">{{ annotatorNames }}</div>

      <template v-if="showReviewer">
        <label>冲突裁定者</label>
        <div class="field-value">{{ reviewerNames }}</div>
      </template>

      <label>标注指南</label>
      <div class="field-value config-row">
        <span>{{ detail?.configSnapshot?.versionName || '标准标注指南' }}</span>
        <el-button
          v-if="detail?.configSnapshot?.id"
          link
          type="primary"
          size="small"
          @click="openConfigView"
        >
          查看标注指南详情 →
        </el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { buildGuideViewRoute } from '../../utils/navigationReturn'
import { stageLabel } from '../../utils/taskRows'
import { formatShortDeadline } from '../../utils/taskDeadline'

const props = defineProps({
  detail: { type: Object, default: null },
  showReviewer: { type: Boolean, default: true },
  mode: { type: String, default: 'creator' },
  returnRowKey: { type: [String, null], default: null }
})

const router = useRouter()

const annotatorNames = computed(() =>
  (props.detail?.annotators || []).map((u) => u.realName).join('、') || '—'
)

const reviewerNames = computed(() =>
  (props.detail?.reviewers || []).map((u) => u.realName).join('、') ||
  props.detail?.reviewer?.realName ||
  '—'
)

const stageText = computed(() => stageLabel(props.detail?.summary?.status))

const segDeadlineText = computed(() => {
  const d = props.detail?.summary?.segmentationDeadline
  if (!d) return '长期开放（未设限）'
  return formatShortDeadline(d)
})

const deadlineText = computed(() => {
  const d = props.detail?.summary?.deadline
  if (!d) return '长期开放（未设限）'
  return formatShortDeadline(d)
})

const isSegExpired = computed(() => {
  const d = props.detail?.summary?.segmentationDeadline
  return Boolean(d && new Date(d) < new Date() && props.detail?.summary?.status !== '可导出')
})

const isExpired = computed(() => {
  const d = props.detail?.summary?.deadline
  return Boolean(d && new Date(d) < new Date() && props.detail?.summary?.status !== '可导出')
})

function openConfigView() {
  const configId = props.detail?.configSnapshot?.id
  const taskId = props.detail?.summary?.taskId
  if (!configId) return
  router.push(buildGuideViewRoute(configId, {
    returnPath: '/tasks',
    taskId,
    rowKey: props.returnRowKey
  }))
}
</script>

<style scoped>
.detail-summary-card {
  background: #f5f9ff;
  border: 1px solid #dbe7fa;
  border-radius: 12px;
  padding: 16px 18px;
  margin-bottom: 20px;
}

.detail-summary-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.detail-doc-pill {
  font-size: 12px;
  color: #5b6b86;
  font-weight: 600;
}

.detail-title {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: #101d43;
  line-height: 1.4;
}

.detail-desc {
  margin: 8px 0 0;
  font-size: 13px;
  color: #4b5e7d;
  line-height: 1.6;
}

.deadline-expired {
  color: #dc2626;
  font-weight: 700;
}

.config-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
</style>
