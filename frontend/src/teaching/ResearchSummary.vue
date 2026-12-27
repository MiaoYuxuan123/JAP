<script setup>
import { onMounted, ref } from 'vue'
import client from '../api/client'
import { formatTime } from './shared'
import { stageProgressLabel } from '../utils/taskRows'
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
  <div class="research-items">
    <span v-if="loading" class="muted">正在加载科研任务…</span>
    <button v-else-if="failed" type="button" @click="load">科研任务加载失败，点击重试</button>
    <span v-else-if="!items.length" class="muted">暂无待处理的科研标注任务</span>
    <RouterLink v-for="t in items" :key="t.taskId" :to="'/tasks/'+t.taskId+'/data'" class="research-row">
      <div><strong :title="t.taskName">{{ t.taskName }}</strong>
        <small>{{ stageProgressLabel(t.status) }} · {{ t.deadline ? formatTime(t.deadline) + ' 截止' : '长期开放' }}</small>
      </div>
      <span>查看任务</span>
    </RouterLink>
  </div>
</template>
<style scoped>
.research-items { display:flex; flex:1; flex-direction:column; min-height:48px; justify-content:flex-start }
.research-items > .muted { margin:auto; font-size:14px }
.research-row { display:flex; align-items:center; justify-content:space-between; gap:12px; flex:none; min-height:76px; padding:10px 4px; text-decoration:none; color:#203957; border-bottom:1px solid #edf0f4; box-sizing:border-box }
.research-row:last-child { border-bottom:0 }
.research-row div { min-width:0 }
.research-row strong { font-size:15px; display:block; overflow:hidden; white-space:nowrap; text-overflow:ellipsis }
.research-row small { display:block; margin-top:6px; font-size:13px; color:#566679 }
.research-row span { flex:none; padding:6px 12px; border:1px solid var(--home-border); border-radius:var(--g-radius-control); color:var(--home-accent); font-size:13px }
.research-row:hover { background:#f6f9ff }
.research-row:hover span { text-decoration:underline }
</style>
