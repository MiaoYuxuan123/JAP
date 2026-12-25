<script setup>
import { onBeforeUnmount, ref } from 'vue'
import client from '../api/client'
import SimilarCaseGraph from './SimilarCaseGraph.vue'

const props = defineProps({
  origin: { type: [Number, String], required: true },
  teacher: Boolean,
  library: { type: Object, required: true }
})
defineEmits(['close'])
const graph = ref(null), focus = ref(props.origin), limit = ref(5)
const loading = ref(false), error = ref('')
let request = 0

function casePath(id) {
  return { path: props.library.path + '/' + id, query: props.library.query }
}
function practiceRoute(m, mode) {
  return { path: m.seedCode ? '/learn/workbench/' + m.seedCode : '/learn/material/' + m.id, query: { mode } }
}

async function load(id, count = 5) {
  const seq = ++request
  if (focus.value !== id) graph.value = null
  focus.value = id
  limit.value = count
  loading.value = true
  error.value = ''
  try {
    const data = await client.get('/teaching/graph', { params: { focus: id, limit: count } })
    if (seq === request) graph.value = data
  } catch (e) {
    if (seq === request) error.value = e.response?.data?.message || e.message || '图谱加载失败'
  } finally {
    if (seq === request) loading.value = false
  }
}
onBeforeUnmount(() => { request++ })
load(props.origin)
</script>

<template>
  <el-dialog :model-value="true" append-to-body title="相似案例" width="min(1240px, 96vw)" top="4vh" @close="$emit('close')">
    <template #header>
      <div class="teaching-actions">
        <strong>相似案例</strong>
        <el-button v-if="focus !== origin" size="small" @click="load(origin)">返回原案</el-button>
        <el-button v-if="graph?.hasMore" size="small" :disabled="loading" @click="load(focus, limit + 5)">查看更多</el-button>
        <span v-if="loading" role="status">正在查找相似案例…</span>
      </div>
    </template>
    <p v-if="error" class="teaching-error" role="alert">{{ error }} <el-button @click="load(focus, limit)">重试</el-button></p>
    <SimilarCaseGraph v-if="graph" :graph="graph" :initial-focus-id="focus" :teacher="teacher"
      :case-path="casePath" :practice-route="practiceRoute" @focus="load" />
  </el-dialog>
</template>
