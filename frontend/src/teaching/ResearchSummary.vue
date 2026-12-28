<script setup>
import { onMounted, ref } from 'vue'
import HomeFeedRow from './HomeFeedRow.vue'
import client from '../api/client'
import { stageProgressLabel } from '../utils/taskRows'
defineProps({ hasNotices: Boolean, checkingNotices: Boolean })
const items = ref([]), failed = ref(false), loading = ref(false)
async function load() {
  loading.value = true
  failed.value = false
  try {
    const data = await client.get('/tasks/home-summary')
    items.value = data.items || []
  } catch { failed.value = true }
  finally { loading.value = false }
}
onMounted(load)
</script>
<template>
    <span v-if="loading" class="research-status muted">正在加载科研任务…</span>
    <button v-else-if="failed" class="research-status" type="button" @click="load">科研任务加载失败，点击重试</button>
    <span v-else-if="!items.length && !hasNotices && !checkingNotices" class="research-status muted">暂无待处理的科研标注任务</span>
    <HomeFeedRow v-for="t in items" :key="t.taskId" :title="t.taskName" category="科研任务"
      :time="t.deadline" time-label="截止" empty-time="长期开放"
      :detail="`当前阶段：${stageProgressLabel(t.status)}`"
      :to="'/tasks/' + t.taskId + '/data'" action="查看任务" />
</template>
<style scoped>
.research-status { flex: none; margin: 12px 4px; font-size: 14px; }
</style>
