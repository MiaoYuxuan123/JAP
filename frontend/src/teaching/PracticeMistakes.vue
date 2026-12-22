<script setup>
import { ref } from 'vue'
import { CheckCircle2 } from 'lucide-vue-next'
import client from '../api/client'
import { useRequest, tagTone, relationTone, formatTime } from './shared'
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
  <el-dialog v-model="visible" title="自主练习报告" width="min(720px, 94vw)" append-to-body>
    <div v-loading="busy" class="practice-detail">
      <p v-if="error" class="teaching-error" role="alert">
        {{ error }} <el-button link type="primary" @click="open(attemptId)">重试</el-button>
      </p>

      <template v-if="data">
        <header class="pm-head">
          <div class="pm-head-info">
            <div class="pm-badges">
              <span class="pm-ver">V{{ data.version }}</span>
              <span class="pm-mode">{{ practiceModes[data.mode] || data.mode }}</span>
              <span class="pm-time">{{ formatTime(data.submittedAt) }}</span>
            </div>
            <h3>{{ data.title }}</h3>
          </div>
          <span
            class="pm-score-pill"
            :class="{ high: (data.report?.totalScore ?? 0) >= 85, warn: (data.report?.totalScore ?? 0) < 60 }"
          >
            <strong>{{ data.report?.totalScore ?? 0 }}</strong><small>分</small>
          </span>
        </header>

        <div v-if="!data.report?.issues?.length" class="pm-perfect">
          <CheckCircle2 :size="28" color="#1e8e3e" />
          <span>本次作答未发现错漏，继续保持！</span>
        </div>

        <section v-else class="pm-issues">
          <div class="pm-section-title">
            <h4>错漏诊断</h4>
            <span class="tonal-tag tone-neutral">{{ data.report.issues.length }} 项</span>
          </div>
          <article v-for="issue in data.report.issues" :key="issue.key" class="pm-issue-card">
            <div class="pm-issue-head">
              <span class="pm-issue-type">{{ issue.type }}</span>
              <strong>{{ issue.prompt }}</strong>
            </div>
            <div class="pm-answer-grid">
              <div class="pm-ans-box is-student">
                <small>本次作答</small>
                <span>{{ issue.studentAnswer || '未作答' }}</span>
              </div>
              <div class="pm-ans-box is-gold">
                <small>标准答案</small>
                <span>{{ issue.expectedAnswer }}</span>
              </div>
            </div>
            <p v-if="issue.reason" class="pm-issue-reason">{{ issue.reason }}</p>
          </article>
        </section>

        <details class="pm-answer-fold">
          <summary>查看本次完整作答（{{ (data.answer?.propositions || []).length }} 要素 · {{ (data.answer?.relations || []).length }} 关系）</summary>
          <div class="pm-answer-list">
            <div v-for="p in data.answer?.propositions || []" :key="p.propId" class="pm-ans-row">
              <span class="pm-seq">{{ p.propId }}</span>
              <span class="pm-text">{{ p.text }}</span>
              <span class="tonal-tag" :class="tagTone(p.tag)">{{ p.tag || '未标注' }}</span>
            </div>
            <div v-for="r in data.answer?.relations || []" :key="r.relId" class="pm-ans-row">
              <span class="pm-seq">{{ r.relId }}</span>
              <code class="pm-text">{{ r.type }}({{ (r.members || []).join(', ') }})</code>
              <span class="tonal-tag" :class="relationTone(r.type)">{{ r.type }}</span>
            </div>
          </div>
        </details>
      </template>
    </div>
  </el-dialog>
</template>

<style scoped>
.practice-detail {
  min-height: 120px;
  max-height: 68vh;
  overflow: auto;
  overflow-wrap: anywhere;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.pm-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding-bottom: 14px;
  border-bottom: 1px solid #eef0f3;
}

.pm-head-info {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.pm-badges {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.pm-ver {
  background: #1a73e8;
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
}

.pm-mode {
  background: #e8f0fe;
  color: #1967d2;
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 999px;
}

.pm-time {
  font-size: 12px;
  color: #5f6368;
}

.pm-head h3 {
  margin: 0;
  font-size: 17px;
  font-weight: 600;
  color: #1f1f1f;
  line-height: 1.4;
}

.pm-score-pill {
  flex: none;
  display: inline-flex;
  align-items: baseline;
  gap: 2px;
  padding: 6px 14px;
  border-radius: 12px;
  background: #e8f0fe;
  color: #1967d2;
}

.pm-score-pill strong {
  font-size: 24px;
  font-weight: 700;
  line-height: 1;
}

.pm-score-pill small {
  font-size: 12px;
  font-weight: 600;
}

.pm-score-pill.high {
  background: #e6f4ea;
  color: #137333;
}

.pm-score-pill.warn {
  background: #fce8e6;
  color: #b3261e;
}

.pm-perfect {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 24px 16px;
  border-radius: 14px;
  background: #f5fbf6;
  border: 1px solid #ceead6;
  color: #137333;
  font-size: 14px;
  font-weight: 600;
}

.pm-issues {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pm-section-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.pm-section-title h4 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #1f1f1f;
}

.pm-issue-card {
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  border-left: 3.5px solid #d93025;
  background: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pm-issue-head {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
}

.pm-issue-type {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
  background: #fce8e6;
  color: #b3261e;
}

.pm-issue-head strong {
  font-size: 13.5px;
  color: #202124;
  line-height: 1.5;
}

.pm-answer-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.pm-ans-box {
  padding: 8px 10px;
  border-radius: 8px;
  display: flex;
  flex-direction: column;
  gap: 3px;
  font-size: 12.5px;
}

.pm-ans-box small {
  font-size: 11px;
  color: #5f6368;
}

.pm-ans-box.is-student {
  background: #fff5f5;
  color: #b3261e;
}

.pm-ans-box.is-gold {
  background: #f3faf5;
  color: #137333;
}

.pm-issue-reason {
  margin: 0;
  font-size: 12.5px;
  color: #5f6368;
  line-height: 1.55;
}

.pm-answer-fold {
  border: 1px solid #e8eaed;
  border-radius: 12px;
  background: #fafbfc;
  padding: 10px 14px;
}

.pm-answer-fold summary {
  cursor: pointer;
  font-size: 13px;
  font-weight: 600;
  color: #1967d2;
}

.pm-answer-list {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.pm-ans-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 8px;
  background: #ffffff;
  border: 1px solid #eef0f3;
  font-size: 12.5px;
}

.pm-seq {
  flex: none;
  font-weight: 700;
  color: #1967d2;
  min-width: 28px;
}

.pm-text {
  flex: 1;
  min-width: 0;
  color: #3c4043;
}

@media (max-width: 600px) {
  .pm-answer-grid {
    grid-template-columns: 1fr;
  }
}
</style>
