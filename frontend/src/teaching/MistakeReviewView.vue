<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { loadReviewCenter } from './reviewSources'
import { useRequest } from './shared'
import MistakeReviewPanel from './MistakeReviewPanel.vue'

const route = useRoute()
const { busy, error, run } = useRequest()
const center = ref(null)
const source = route.query.view === 'practice' ? 'practice'
  : ['all', 'practice', 'teaching'].includes(route.query.source) ? route.query.source
  : route.query.assignmentId && !String(route.query.assignmentId).includes(':') ? 'teaching' : 'all'
const sources = [['all', '全部错题'], ['teaching', '教学任务'], ['practice', '自主练习']]
function load() {
  return run(async () => { center.value = await loadReviewCenter(source) })
}

function recordReview({ reviewKey, record }) {
  if (reviewKey && record) center.value.reviews[reviewKey] = record
}

onMounted(load)
</script>

<template>
  <div class="mf-task-hub" v-loading="busy">
    <header class="mf-hub-header">
      <h1 class="mf-page-title">错题复习</h1>
      <div class="mf-lock-pills" role="group" aria-label="错题来源">
        <RouterLink v-for="[key, label] in sources" :key="key" class="mf-lock-pill"
          :aria-current="source === key ? 'page' : undefined" :class="{ active: source === key }"
          :to="{ path: '/learning/mistakes', query: { source: key } }">{{ label }}</RouterLink>
      </div>
    </header>
    <div v-if="error" class="teaching-error" role="alert">
      {{ error }} <el-button link type="primary" @click="load">重新加载</el-button>
    </div>

    <div v-else-if="center?.missing" class="teaching-error" role="alert">
      {{ center.missing }}加载失败，当前仅显示已加载的错题。
      <el-button link type="primary" @click="load">重试</el-button>
    </div>
    <MistakeReviewPanel v-if="center" :source="source"
      :initial-case="String(route.query.caseId || '')"
      :initial-view="String(route.query.view || '')"
      :cases="center.cases"
      :reviews="center.reviews"
      :initial-assignment-id="String(route.query.assignmentId || '')"
      :initial-topic="String(route.query.topic || '')"
      @review-recorded="recordReview"
    />
  </div>
</template>
