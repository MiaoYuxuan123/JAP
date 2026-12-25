<template>
  <div class="mf-task-hub">
    <header class="mf-hub-header">
      <div>
        <h1 class="mf-page-title">科研标注</h1>
        <p class="muted" style="margin: 6px 0 0">查看和管理全校的科研任务。</p>
      </div>
    </header>

    <ManagedTaskList :list="list" admin @open="openDrawer" />

    <el-drawer
      v-model="drawerVisible"
      title="任务详情与管理"
      direction="rtl"
      size="480px"
      destroy-on-close
      @closed="handleDrawerClosed"
    >
      <template v-if="expandedKey">
        <TaskInlineDetail
          :detail="details[expandedKey]"
          :show-reviewer="true"
          mode="admin"
        />
        <div class="task-detail-actions">
          <el-button
            type="danger"
            plain
            :loading="deletingTaskId === expandedKey"
            @click="removeTask(expandedKey, details[expandedKey]?.summary?.taskName || '')"
          >
            删除该任务
          </el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import ManagedTaskList from '../../components/task/ManagedTaskList.vue'
import { useManagedTasks } from '../../components/task/useManagedTasks'
import { useRouter } from 'vue-router'
import TaskInlineDetail from '../../components/task/TaskInlineDetail.vue'

const router = useRouter()
const list = useManagedTasks(router)
const {
  details, expandedKey, drawerVisible, deletingTaskId, openDrawer, handleDrawerClosed,
  removeTask
} = list
</script>
