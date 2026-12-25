<script setup>
import { useRouter } from 'vue-router'

const props = defineProps({ list: { type: Object, required: true }, admin: Boolean })
defineEmits(['open'])
const router = useRouter()
const {
  tasks, activeTaskId, quickLock, sortBy, filters, total, hasMore, loadingPage,
  enrichedRows, activeCount, attentionCount, doneCount, displayRows, displayStatus,
  statusClass, load, applyFilters, handleSortChange
} = props.list
</script>

<template>
  <section class="mf-quick-bar">
    <div class="mf-lock-pills" role="tablist" aria-label="任务状态快速锁定">
      <button
        type="button"
        class="mf-lock-pill"
        :class="{ active: quickLock === 'all' }"
        @click="quickLock = 'all'"
      >
        全部任务
        <span class="mf-lock-count">{{ enrichedRows.length }}</span>
      </button>
      <button
        type="button"
        class="mf-lock-pill"
        :class="{ active: quickLock === 'active' }"
        @click="quickLock = 'active'"
      >
        进行中
        <span class="mf-lock-count">{{ activeCount }}</span>
      </button>
      <button
        type="button"
        class="mf-lock-pill is-urgent"
        :class="{ active: quickLock === 'attention' }"
        @click="quickLock = 'attention'"
      >
        临期 / 已截止
        <span class="mf-lock-count">{{ attentionCount }}</span>
      </button>
      <button
        type="button"
        class="mf-lock-pill"
        :class="{ active: quickLock === 'done' }"
        @click="quickLock = 'done'"
      >
        已定稿可导出
        <span class="mf-lock-count">{{ doneCount }}</span>
      </button>
    </div>

    <div class="mf-quick-controls">
      <el-input
        v-model="filters.keyword"
        placeholder="搜索任务名称..."
        clearable
        style="width: 220px"
        @clear="applyFilters"
        @keyup.enter="applyFilters"
      />

      <el-select v-model="sortBy" style="width: 164px" @change="handleSortChange">
        <el-option label="按截止时间优先" value="deadlineUrgent" />
        <el-option label="最近发布优先" value="createdDesc" />
        <el-option label="最早发布优先" value="createdAsc" />
      </el-select>
    </div>
  </section>

  <section v-if="displayRows.length" class="mf-task-list">
    <article
      v-for="row in displayRows"
      :key="row.taskId"
      class="mf-task-card"
      :class="[
        `urgency-${row.deadlineMeta.urgency}`,
        { 'is-highlight': activeTaskId === row.taskId }
      ]"
      :data-task-id="row.taskId"
    >
      <div class="mf-task-main">
        <div class="mf-task-head">
          <span v-if="admin" class="task-role-tag role-creator">{{ row.creatorName || '教师发起' }}</span>
          <span class="task-status-tag" :class="statusClass(row.status)">
            {{ displayStatus(row.status) }}
          </span>
          <h3 class="mf-task-title" @click="router.push(`/tasks/${row.taskId}/data`)">
            {{ row.taskName }}
          </h3>
        </div>

        <div class="mf-task-sub">
          <span class="mf-task-sub-item">标注员：{{ row.annotatorText }}</span>
          <span v-if="!admin && row.reviewerText" class="mf-task-sub-item">· 裁定者：{{ row.reviewerText }}</span>
          <span class="mf-task-sub-item">· 共 {{ row.docCount }} 篇文书</span>
        </div>
      </div>

      <div class="mf-deadline-box" :class="`urgency-${row.deadlineMeta.urgency}`">
        <span class="mf-urgency-badge">
          <i class="mf-urgency-dot" />
          {{ row.deadlineMeta.badgeText }}
        </span>
        <span class="mf-deadline-date">{{ row.deadlineMeta.dateLabel }}</span>
      </div>

      <div class="mf-task-actions">
        <button
          type="button"
          class="mf-cta-btn"
          :class="{
            'is-export': row.isExportable,
            'is-subtle': !row.isExportable
          }"
          @click="router.push(`/tasks/${row.taskId}/data`)"
        >
          {{ row.isExportable ? '查看结果 / 导出' : '查看文书进度' }} →
        </button>
        <button
          type="button"
          class="mf-ghost-btn"
          @click="$emit('open', row.taskId)"
        >
          {{ admin ? '详情' : row.deadlineMeta.isExpired ? '延期 / 配置' : '配置' }}
        </button>
      </div>
    </article>
  </section>

  <div v-else-if="!loadingPage" class="mf-empty-state">
    <strong>当前筛选下暂无任务</strong>
  </div>

  <div v-if="loadingPage || hasMore" class="task-page-status">
    <span v-if="loadingPage">正在加载任务...</span>
    <el-button v-else-if="hasMore" plain size="small" @click="load(false)">
      加载更多任务（已展示 {{ tasks.length }} / {{ total }}）
    </el-button>
  </div>
</template>

<style scoped>
.mf-task-card {
  grid-template-columns: minmax(0, 1fr) 216px 348px;
}

.mf-task-actions .mf-cta-btn {
  width: 224px;
  justify-content: center;
}

.mf-task-actions .mf-ghost-btn {
  width: 116px;
  padding: 0;
  justify-content: center;
}

@media (max-width: 980px) {
  .mf-task-card {
    grid-template-columns: 1fr;
  }
}
</style>
