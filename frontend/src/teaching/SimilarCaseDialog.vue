<script setup>
import { onBeforeUnmount, ref } from 'vue'
import { GitCompareArrows, RotateCcw } from 'lucide-vue-next'
import client from '../api/client'
import SimilarCaseGraph from './SimilarCaseGraph.vue'

const props = defineProps({
  origin: { type: [Number, String], required: true },
  teacher: Boolean,
  library: { type: Object, required: true }
})
defineEmits(['close'])
const graph = ref(null), focus = ref(props.origin)
const loading = ref(false), error = ref('')
let request = 0

function casePath(id) {
  return { path: props.library.path + '/' + id, query: props.library.query }
}
function practiceRoute(m, mode) {
  return { path: m.seedCode ? '/learn/workbench/' + m.seedCode : '/learn/material/' + m.id, query: { mode } }
}

async function load(id) {
  const seq = ++request
  if (focus.value !== id) graph.value = null
  focus.value = id
  loading.value = true
  error.value = ''
  try {
    const data = await client.get('/teaching/graph', { params: { focus: id, limit: 5 } })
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
  <el-dialog
    :model-value="true"
    append-to-body
    class="similar-case-dialog"
    width="min(1180px, 94vw)"
    top="5vh"
    @close="$emit('close')"
  >
    <template #header>
      <div class="scd-head">
        <div class="scd-head-left">
          <GitCompareArrows :size="16" class="scd-head-icon" />
          <strong class="scd-title">相似案例</strong>
          <span v-if="loading" class="scd-status" role="status">正在查找相似案例…</span>
        </div>
        <div v-if="String(focus) !== String(origin)" class="scd-head-actions">
          <button
            type="button"
            class="scd-btn"
            :disabled="loading"
            @click="load(origin)"
          >
            <RotateCcw :size="13" />
            <span>返回原案</span>
          </button>
        </div>
      </div>
    </template>

    <div v-if="error" class="scd-error" role="alert">
      <span>{{ error }}</span>
      <button type="button" class="scd-btn" @click="load(focus)">重试</button>
    </div>

    <div v-else-if="loading && !graph" class="scd-loading" role="status">
      正在匹配相似案例…
    </div>

    <SimilarCaseGraph
      v-if="graph"
      :graph="graph"
      :initial-focus-id="focus"
      :teacher="teacher"
      :case-path="casePath"
      :practice-route="practiceRoute"
      @focus="load"
    />
  </el-dialog>
</template>

<style>
.similar-case-dialog.el-dialog {
  padding: 0 !important;
  border-radius: 6px !important;
  overflow: hidden;
  border: 1px solid #d5dfe9;
  box-shadow: 0 20px 50px rgba(15, 23, 42, 0.18), 0 4px 12px rgba(15, 23, 42, 0.08);
}

.similar-case-dialog .el-dialog__header {
  margin: 0 !important;
  padding: 12px 46px 12px 18px !important;
  background: #f8fafd;
  border-bottom: 1px solid #e2e8f0;
}

.similar-case-dialog .el-dialog__headerbtn {
  top: 10px !important;
  right: 10px !important;
  width: 32px !important;
  height: 32px !important;
  border-radius: 4px;
}

.similar-case-dialog .el-dialog__headerbtn:hover {
  background: #e9eff7;
}

.similar-case-dialog .el-dialog__body {
  padding: 0 !important;
  background: #ffffff;
}
</style>

<style scoped>
.scd-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 28px;
}

.scd-head-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.scd-head-icon {
  color: #1a73e8;
  flex: none;
}

.scd-title {
  font-size: 15px;
  font-weight: 600;
  color: #1b2a3d;
}

.scd-status {
  font-size: 12px;
  color: #5c708a;
}

.scd-head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.scd-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid #cfdbe8;
  border-radius: 4px;
  background: #ffffff;
  color: #243b55;
  font: 500 12.5px/1 var(--g-font, inherit);
  cursor: pointer;
  transition: background 0.14s ease, border-color 0.14s ease, color 0.14s ease;
}

.scd-btn:hover:not(:disabled) {
  background: #eef4fd;
  border-color: #9fc0ee;
  color: #1555aa;
}

.scd-btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.scd-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 16px 18px;
  padding: 10px 14px;
  border-radius: 4px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  color: #b91c1c;
  font-size: 13px;
}

.scd-loading {
  height: 360px;
  display: grid;
  place-items: center;
  color: #5c708a;
  font-size: 13.5px;
}
</style>
