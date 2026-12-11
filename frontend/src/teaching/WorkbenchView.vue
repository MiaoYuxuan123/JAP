<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { saveBlobAs } from '../utils/saveFile'
import client from '../api/client'
import ReasoningEditor from './ReasoningEditor.vue'
import { isTeacher, useRequest, modeLabels, formatTime, generateRequestKey } from './shared'
const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
const task = ref(null), answer = ref({ propositions: [], relations: [] }), dirty = ref(false), savedAt = ref(''), question = ref(''), assistant = ref(null), asking = ref(false), assistantError = ref(''), saveError = ref(''), ready = ref(false)
let saveTimer, saving = null
const isSaving = ref(false), hasSavedDraft = ref(false)
const saveStatus = computed(() => {
  if (isSaving.value) return '正在自动保存…'
  if (saveError.value) return '自动保存失败'
  if (dirty.value) return '正在自动保存…'
  if (savedAt.value) return `已自动保存 · ${savedAt.value}`
  return hasSavedDraft.value ? '已自动保存' : '作答内容将自动保存'
})
const hasSubmitted = computed(() => Boolean(task.value?.attempts?.length))
const taskListPath = computed(() => teacher ? '/teaching/tasks' : hasSubmitted.value ? '/learning/tasks?status=completed' : '/learning/tasks')
const requestKey = ref(generateRequestKey())
const auth = useAuthStore(), ownerId = auth.user?.id, discard = ref(false)
const answered = computed(() => task.value?.mode === 'LABEL' ? answer.value.propositions?.some(p => p.tag) : task.value?.mode === 'RELATION' ? answer.value.relations?.some(r => r.type) : answer.value.propositions?.length > 0)
const writable = computed(() => task.value && !teacher && !task.value.archived && !task.value.overdue && (task.value.allowRetry || !task.value.attempts?.length))
onMounted(async () => {
  await run(async () => {
    const data = await client.get(`/teaching/assignments/${route.params.id}`)
    task.value = data
    hasSavedDraft.value = Boolean(data.draft?.propositions || data.draft?.relations)
    answer.value = hasSavedDraft.value ? data.draft : {
      propositions: data.propositions.map(p => ({ ...p, tag: p.tag || '' })),
      relations: data.relations.map(r => ({ ...r, type: '' }))
    }
    if (!hasSavedDraft.value && data.attempts?.length) {
      const last = await client.get(`/teaching/submissions/${data.attempts[0].id}`)
      answer.value = last.answer
    }
  })
  ready.value = true
})
watch(answer, () => { if (!ready.value || !writable.value) return; dirty.value = true; clearTimeout(saveTimer); saveTimer = setTimeout(() => saveDraft(), 1800) }, { deep: true, flush: 'sync' })
async function saveDraft() {
  clearTimeout(saveTimer)
  if (!dirty.value || !writable.value) return true
  while (saving) { await saving; if (!dirty.value || !writable.value) return true }
  const payload = JSON.stringify(answer.value)
  isSaving.value = true
  saving = (async () => {
    try {
      await client.put(`/teaching/assignments/${route.params.id}/draft`, JSON.parse(payload))
      if (JSON.stringify(answer.value) === payload) dirty.value = false
      hasSavedDraft.value = true
      savedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
      saveError.value = ''
      return true
    } catch (e) {
      saveError.value = e.response?.data?.message || '保存没有成功，请检查网络连接后再试。'
      return false
    } finally {
      isSaving.value = false
      saving = null
    }
  })()
  return saving
}
async function submit() { clearTimeout(saveTimer); if (saving) await saving; await run(async () => { const result = await client.post(`/teaching/assignments/${route.params.id}/submissions`, { requestKey: requestKey.value, answer: answer.value }); dirty.value = false; ElMessage.success('提交成功，已生成批改结果'); router.replace(`/learning/submissions/${result.id}`) }) }
async function ask() { if (!question.value.trim() || asking.value) return; asking.value = true; assistantError.value = ''; try { assistant.value = await client.post('/teaching/assistant', { question: question.value, assignmentId: Number(route.params.id) }, { timeout: 12000 }) } catch (e) { assistantError.value = e.response?.data?.message || 'AI 助手暂时没有响应，请稍后再试。' } finally { asking.value = false } }
onBeforeRouteLeave(async () => { clearTimeout(saveTimer); if (discard.value || !auth.isLoggedIn || auth.user?.id !== ownerId) return true; if (dirty.value && !(await saveDraft())) { ElMessage.warning('草稿保存失败，可下载本地草稿，或选择放弃修改并返回'); return false } })
function leaveWithoutSave() { discard.value = true; dirty.value = false; router.push(taskListPath.value) }
async function downloadDraft() { await saveBlobAs(new Blob([JSON.stringify({ assignmentId: Number(route.params.id), answer: answer.value }, null, 2)], { type: 'application/json' }), `任务-${route.params.id}-草稿.json`, { extension: '.json', description: '作答草稿', mimeType: 'application/json' }) }
function preventClose(e) { if (dirty.value) { e.preventDefault(); e.returnValue = '' } }
onMounted(() => window.addEventListener('beforeunload', preventClose))
onBeforeUnmount(() => { clearTimeout(saveTimer); window.removeEventListener('beforeunload', preventClose) })
</script>
<template><div class="teaching-page" v-loading="busy"><header class="teaching-heading"><div><RouterLink :to="taskListPath">{{ hasSubmitted ? '返回已完成任务' : '返回任务列表' }}</RouterLink><h1>{{ task?.title || '加载任务' }}</h1><p v-if="hasSubmitted" class="muted">已完成 · {{ writable ? '当前为订正 / 再次作答，原提交记录将保留' : '查看历史提交记录' }}</p><p v-if="task">{{ task.className }} · {{ modeLabels[task.mode] }} · 截止 {{ formatTime(task.deadline) }}</p></div><div v-if="writable && !(task?.cases?.length)" class="teaching-actions"><span :class="saveError && !isSaving ? 'teaching-error' : 'muted'" role="status" aria-live="polite" aria-atomic="true">{{ saveStatus }}</span><el-button type="primary" :loading="busy" :disabled="!answered" @click="submit">{{ hasSubmitted ? '提交订正并评分' : '提交并评分' }}</el-button></div></header><p v-if="error || saveError" class="teaching-error" role="alert">{{ error || saveError }}</p><div v-if="saveError" class="teaching-actions"><el-button v-if="writable" type="primary" plain :loading="isSaving" @click="saveDraft">重试保存</el-button><el-button @click="downloadDraft">下载本地草稿</el-button><el-button type="danger" plain @click="leaveWithoutSave">放弃修改并返回</el-button></div><el-alert v-if="task && !writable && !teacher" :title="task.archived ? '班级已归档，可查看历史答卷' : task.overdue ? '任务已截止，可查看历史答卷' : '本任务不允许重做，可查看已提交答卷'" type="info" :closable="false" />
  <template v-if="task"><section v-if="task.description" class="teaching-card"><p>{{ task.description }}</p><p class="muted">{{ task.mode === 'FULL_GRAPH' ? '切割30% / 标签30% / 关系图示40%' : '单项训练按该项得分' }} · 标准快照 V{{ task.revision }}</p></section>
  <section v-if="teacher" class="teaching-card"><h2>受派学生与最新成绩</h2><el-table :data="task.roster || []"><el-table-column prop="realName" label="学生" /><el-table-column prop="username" label="账号" /><el-table-column label="案例"><template #default="{ row }">{{ row.caseTitle || '尚未作答' }}</template></el-table-column><el-table-column label="最新成绩"><template #default="{ row }">{{ row.totalScore == null ? '未提交' : `${row.totalScore} 分` }}</template></el-table-column></el-table><h2 style="margin-top:24px">全部提交版本</h2><div v-for="s in task.submissions" :key="s.id" class="teaching-row"><div><strong>{{ s.realName }}</strong><p class="case-count">{{ s.caseTitle }} · V{{ s.version }} · {{ formatTime(s.submittedAt) }}</p></div><span>{{ s.totalScore }} 分</span><RouterLink :to="`/learning/submissions/${s.id}`">查看答卷 / 评语</RouterLink></div><p v-if="!task.submissions?.length" class="muted">暂无学生提交。</p></section>
  <section v-else-if="task.attempts?.length" class="teaching-card"><h2>我的提交记录</h2><div class="teaching-actions"><RouterLink v-for="a in task.attempts" :key="a.id" :to="`/learning/submissions/${a.id}`"><el-button>V{{ a.version }} · {{ a.totalScore }} 分</el-button></RouterLink></div></section>
  <section v-if="!teacher && task.cases?.length" class="teaching-card"><h2>按案例完成</h2><div v-for="c in task.cases" :key="c.id" class="teaching-row"><div><strong>{{ c.title }}</strong><p class="case-count">{{ c.status }}<template v-if="c.score != null"> · {{ c.score }} 分</template></p></div><el-button type="primary" @click="c.status === '已完成' && c.submissionId && !task.allowRetry ? router.push(`/learning/submissions/${c.submissionId}`) : router.push({ path: `/learn/assignment/${task.id}/cases/${c.id}`, query: { mode: { LABEL: 'ELEMENT_QUIZ', RELATION: 'RELATION_PUZZLE', SEGMENTATION: 'SEGMENTATION', FULL_GRAPH: 'FULL_GRAPH' }[task.mode] || 'FULL_GRAPH' } })">{{ c.status === '已完成' && !task.allowRetry ? '查看结果' : (c.status === '已完成' ? '查看或订正' : '开始作答') }}</el-button></div></section>
  <ReasoningEditor v-if="teacher" :model-value="task.standard" :body="task.body" mode="FULL_GRAPH" readonly />
  <section v-if="!teacher" class="teaching-card teaching-assistant"><h2>类题助手</h2><p class="muted">输入争点或片段，查找相似案例和本人历史题目。</p><form class="teaching-actions" @submit.prevent="ask"><el-input v-model="question" placeholder="例如：如何区分案件事实与规范定性" maxlength="2000" aria-label="类题检索问题" style="flex:1" /><el-button type="primary" native-type="submit" :loading="asking" :disabled="!question.trim()">查找类似题目</el-button></form><p v-if="assistantError" class="teaching-error" role="alert">{{ assistantError }}</p><template v-if="assistant"><p class="muted">{{ assistant.mode === 'ai' ? 'AI 回答' : '类题检索' }}</p><p class="teaching-snippet">{{ assistant.answer }}</p><p v-if="assistant.notice" class="muted">{{ assistant.notice }}</p><div v-for="(source, i) in assistant.sources" :key="source.url" class="teaching-row"><div><RouterLink :to="source.url">[{{ i + 1 }}] {{ source.title }}</RouterLink><p class="teaching-snippet">{{ source.snippet }}</p></div><span class="muted">{{ (source.score * 100).toFixed(1) }}%</span></div></template></section></template>
</div></template>
