<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { loadReviewCenter } from './reviewSources'
import { useRequest } from './shared'
import MistakeReviewPanel from './MistakeReviewPanel.vue'

const route = useRoute()
const { busy, error, run } = useRequest()
const center = ref(null)

const initialSource = computed(() => {
  if (route.query.view === 'practice') return 'practice'
  if (['all', 'practice', 'teaching'].includes(String(route.query.source || ''))) return String(route.query.source)
  if (route.query.assignmentId && !String(route.query.assignmentId).includes(':')) return 'teaching'
  return 'all'
})

function load() {
  return run(async () => { center.value = await loadReviewCenter('all') })
}

function recordReview({ reviewKey, record }) {
  if (reviewKey && record) center.value.reviews[reviewKey] = record
}

onMounted(load)
</script>

<template>
  <div class="mf-task-hub" v-loading="busy">
    <header v-if="!center" class="mf-hub-header">
      <h1 class="mf-page-title">错题复习</h1>
    </header>
    <div v-if="error" class="teaching-error" role="alert">
      {{ error }} <el-button link type="primary" @click="load">重新加载</el-button>
    </div>

    <div v-else-if="center?.missing" class="teaching-error" role="alert">
      {{ center.missing }}加载失败，当前仅显示已加载的错题。
      <el-button link type="primary" @click="load">重试</el-button>
    </div>
    <MistakeReviewPanel
      v-if="center"
      :source="initialSource"
      :initial-case="String(route.query.caseId || '')"
      :initial-view="String(route.query.view || '')"
      :cases="center.cases"
      :reviews="center.reviews"
      :initial-assignment-id="String(route.query.assignmentId || route.query.reviewTask || '')"
      :initial-topic="String(route.query.topic || '')"
      @review-recorded="recordReview"
    />
  </div>
</template>
