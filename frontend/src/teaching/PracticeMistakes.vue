<script setup>
import { ref } from 'vue'
import client from '../api/client'
import { useRequest, tagLabels, formatTime } from './shared'
import { practiceModes } from './reviewSources'

const visible = ref(false)
const data = ref(null)
const { busy, error, run } = useRequest()
const attemptId = ref(null)
function open(id) {
  if (busy.value) return
  attemptId.value = id
  visible.value = true
  data.value = null
  run(async () => { data.value = await client.get('/teaching/practice/attempts/' + id) })
}
defineExpose({ open })
</script>

<template>
  <el-dialog v-model="visible" title="自主练习报告" width="min(680px, 94vw)" append-to-body>
    <div v-loading="busy" class="practice-detail">
      <p v-if="error" role="alert">{{ error }} <el-button link @click="open(attemptId)">重试</el-button></p>
      <template v-if="data">
        <h3>{{ data.title }} · V{{ data.version }}</h3>
        <p>{{ practiceModes[data.mode] }} · {{ formatTime(data.submittedAt) }} · <strong>{{ data.report.totalScore }} 分</strong></p>
        <details>
          <summary>查看本次作答</summary>
          <p v-for="p in data.answer.propositions" :key="p.propId">{{ p.propId }} · {{ p.text }} {{ tagLabels[p.tag] || p.tag }}</p>
          <p v-for="r in data.answer.relations" :key="r.relId">{{ r.relId }} · {{ r.type }}({{ r.members?.join(', ') }})</p>
        </details>
        <p v-if="!data.report.issues.length">本次作答未发现错漏。</p>
        <article v-for="issue in data.report.issues" :key="issue.key">
          <strong>{{ issue.type }} · {{ issue.prompt }}</strong>
          <p>本次作答　{{ issue.studentAnswer || '未作答' }}</p>
          <p>标准答案　{{ issue.expectedAnswer }}</p>
          <span>{{ issue.reason }}</span>
        </article>
      </template>
    </div>
  </el-dialog>
</template>

<style scoped>
.practice-detail { min-height: 100px; max-height: 62vh; overflow: auto; overflow-wrap: anywhere; line-height: 1.6; }
article { padding: 14px 0; border-top: 1px solid #dde5ef; }
summary { cursor: pointer; color: #1558bd; padding-bottom: 14px; }
strong { color: #173969; }
</style>
