<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { saveBlobAs } from '../utils/saveFile'
import client from '../api/client'
import GraphCanvas from '../components/GraphCanvas.vue'
import { isTeacher, useRequest, modeLabels, formatTime, generateRequestKey, tagLabels, relationLabels } from './shared'

const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
const task = ref(null), answer = ref({ propositions: [], relations: [] }), dirty = ref(false), savedAt = ref(''), question = ref(''), assistant = ref(null), asking = ref(false), assistantError = ref(''), saveError = ref(''), ready = ref(false)
let saveTimer, saving = null
const isSaving = ref(false), hasSavedDraft = ref(false)

// 教师端筛选与多案例标准图谱切换
const rosterCaseFilter = ref('ALL')
const rosterStatusFilter = ref('all')
const rosterQuery = ref('')
const selectedCaseId = ref(null)
const activeStdPropId = ref('')
const activeStdRelId = ref('')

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

// 教师端花名册：附带该学生该案例最新提交 ID，方便一键跳答卷
const latestSubByUserCase = computed(() => {
  const map = new Map()
  for (const s of task.value?.submissions || []) {
    const key = `${s.userId}:${s.assignmentCaseId || 0}`
    if (!map.has(key)) map.set(key, s)
  }
  return map
})

const enrichedRoster = computed(() =>
  (task.value?.roster || []).map(row => {
    const key = `${row.id}:${row.assignmentCaseId || 0}`
    const sub = latestSubByUserCase.value.get(key)
    return {
      ...row,
      submitted: row.totalScore != null,
      latestSubmissionId: sub?.id || null
    }
  })
)

const scopedRoster = computed(() => {
  const kw = rosterQuery.value.trim().toLowerCase()
  return enrichedRoster.value.filter(row => {
    if (rosterCaseFilter.value !== 'ALL' && String(row.assignmentCaseId) !== String(rosterCaseFilter.value)) return false
    if (kw && !`${row.realName || ''} ${row.username || ''}`.toLowerCase().includes(kw)) return false
    return true
  })
})

const filteredRoster = computed(() =>
  scopedRoster.value.filter(row => {
    if (rosterStatusFilter.value === 'pending' && row.submitted) return false
    if (rosterStatusFilter.value === 'submitted' && !row.submitted) return false
    return true
  })
)

const rosterStats = computed(() => {
  const scope = scopedRoster.value
  const total = scope.length
  const submitted = scope.filter(r => r.submitted)
  const pendingRows = scope.filter(r => !r.submitted)
  const pendingStudents = new Set(pendingRows.map(r => r.id)).size
  const avg = submitted.length
    ? (submitted.reduce((acc, r) => acc + Number(r.totalScore || 0), 0) / submitted.length).toFixed(1)
    : '—'
  return { total, submitted: submitted.length, pending: pendingRows.length, pendingStudents, avg }
})

const filteredSubmissions = computed(() => {
  const subs = task.value?.submissions || []
  if (rosterCaseFilter.value === 'ALL') return subs
  return subs.filter(s => String(s.assignmentCaseId) === String(rosterCaseFilter.value))
})

const activeStandardCase = computed(() => {
  const cases = task.value?.cases || []
  const hit = cases.find(c => String(c.id) === String(selectedCaseId.value)) || cases[0]
  if (hit && hit.standard) {
    return {
      id: hit.id,
      title: hit.title,
      caseNo: hit.caseNo || '',
      body: hit.body || '',
      standard: hit.standard || { propositions: [], relations: [] }
    }
  }
  return {
    id: 0,
    title: task.value?.materialTitle || task.value?.title || '',
    caseNo: '',
    body: task.value?.body || '',
    standard: task.value?.standard || { propositions: [], relations: [] }
  }
})

const stdProps = computed(() => activeStandardCase.value.standard?.propositions || [])
const stdRels = computed(() => (activeStandardCase.value.standard?.relations || []).filter(r => Boolean(r.type)))

const stdPaperSegments = computed(() => {
  const text = activeStandardCase.value.body || ''
  if (!text) return []
  const sorted = [...stdProps.value]
    .filter(p => typeof p.startPos === 'number' && typeof p.endPos === 'number' && p.endPos > p.startPos)
    .sort((a, b) => a.startPos - b.startPos)
  const out = []
  let cursor = 0
  for (const p of sorted) {
    const start = Math.max(cursor, Math.min(text.length, p.startPos))
    const end = Math.max(start, Math.min(text.length, p.endPos))
    if (start > cursor) out.push({ type: 'plain', text: text.slice(cursor, start) })
    if (end > start) out.push({ type: 'prop', text: text.slice(start, end), prop: p })
    cursor = end
  }
  if (cursor < text.length) out.push({ type: 'plain', text: text.slice(cursor) })
  return out
})

function formatTagName(code) {
  if (!code) return '未定性'
  return tagLabels[code] ? `${code} · ${tagLabels[code]}` : code
}

function toneClass(tag) {
  if (!tag) return 'tone-empty'
  if (tag.startsWith('GM')) return 'tone-gm'
  if (tag === 'SF') return 'tone-sf'
  if (tag === 'GF') return 'tone-gf'
  return 'tone-sm'
}

function selectStdProp(prop) {
  activeStdPropId.value = prop.propId
  const hitRel = stdRels.value.find(r => (r.members || []).includes(prop.propId))
  activeStdRelId.value = hitRel ? hitRel.relId : ''
}

onMounted(async () => {
  await run(async () => {
    const data = await client.get(`/teaching/assignments/${route.params.id}`)
    task.value = data
    if (data.cases?.length) {
      selectedCaseId.value = data.cases[0].id
    }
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

watch(selectedCaseId, () => {
  activeStdPropId.value = ''
  activeStdRelId.value = ''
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

<template>
  <div class="teaching-page" v-loading="busy">
    <header class="teaching-heading">
      <div>
        <RouterLink :to="taskListPath">{{ hasSubmitted ? '返回已完成任务' : '返回任务列表' }}</RouterLink>
        <h1>{{ task?.title || '加载任务' }}</h1>
        <p v-if="hasSubmitted && !teacher" class="muted">已完成 · {{ writable ? '当前为订正 / 再次作答，原提交记录将保留' : '查看历史提交记录' }}</p>
        <p v-if="task">{{ task.className }} · {{ modeLabels[task.mode] }} · 截止 {{ formatTime(task.deadline) }}</p>
      </div>
      <div v-if="writable && !(task?.cases?.length)" class="teaching-actions">
        <span :class="saveError && !isSaving ? 'teaching-error' : 'muted'" role="status" aria-live="polite" aria-atomic="true">{{ saveStatus }}</span>
        <el-button type="primary" :loading="busy" :disabled="!answered" @click="submit">{{ hasSubmitted ? '提交订正并评分' : '提交并评分' }}</el-button>
      </div>
    </header>

    <p v-if="error || saveError" class="teaching-error" role="alert">{{ error || saveError }}</p>
    <div v-if="saveError" class="teaching-actions">
      <el-button v-if="writable" type="primary" plain :loading="isSaving" @click="saveDraft">重试保存</el-button>
      <el-button @click="downloadDraft">下载本地草稿</el-button>
      <el-button type="danger" plain @click="leaveWithoutSave">放弃修改并返回</el-button>
    </div>
    <el-alert v-if="task && !writable && !teacher" :title="task.archived ? '班级已归档，可查看历史答卷' : task.overdue ? '任务已截止，可查看历史答卷' : '本任务不允许重做，可查看已提交答卷'" type="info" :closable="false" />

    <template v-if="task">
      <section v-if="task.description" class="teaching-card">
        <p style="margin: 0 0 6px">{{ task.description }}</p>
        <p class="muted" style="margin: 0">{{ task.mode === 'FULL_GRAPH' ? '切割30% / 标签30% / 关系图示40%' : '单项训练按该项得分' }} · 共 {{ task.cases?.length || 1 }} 个案例 · 标准快照 V{{ task.revision }}</p>
      </section>

      <!-- 教师视角：学生名单筛选 + 提交历史 + 多案例 ELK 标准图谱预览 -->
      <template v-if="teacher">
        <section class="teaching-card">
          <div class="teaching-heading">
            <div>
              <h2>受派学生与提交统计</h2>
              <p class="muted">按案例或提交状态快速筛选，定位未交作业的学生或直达最新答卷批注</p>
            </div>
            <div class="roster-stats-strip">
              <span class="rs-chip">应交 <b>{{ rosterStats.total }}</b> 人次</span>
              <span class="rs-chip done">已交 <b>{{ rosterStats.submitted }}</b> 人次</span>
              <span class="rs-chip" :class="{ pending: rosterStats.pending > 0 }">
                未交 <b>{{ rosterStats.pendingStudents }}</b> 人<template v-if="rosterStats.pending !== rosterStats.pendingStudents">（{{ rosterStats.pending }} 人次）</template>
              </span>
              <span class="rs-chip avg">均分 <b>{{ rosterStats.avg }}</b></span>
            </div>
          </div>

          <div class="roster-filter-bar">
            <el-select v-if="(task.cases || []).length > 1" v-model="rosterCaseFilter" style="width: 240px" aria-label="按案例筛选">
              <el-option label="全部案例" value="ALL" />
              <el-option v-for="(c, idx) in task.cases" :key="c.id" :label="`案例 ${idx + 1}：${c.title}`" :value="String(c.id)" />
            </el-select>
            <el-radio-group v-model="rosterStatusFilter" size="small">
              <el-radio-button value="all">全部</el-radio-button>
              <el-radio-button value="pending">仅看未提交 ({{ rosterStats.pending }})</el-radio-button>
              <el-radio-button value="submitted">仅看已提交 ({{ rosterStats.submitted }})</el-radio-button>
            </el-radio-group>
            <el-input v-model="rosterQuery" clearable placeholder="搜索学生姓名或账号" style="max-width: 220px" />
          </div>

          <el-table :data="filteredRoster" stripe style="margin-top: 12px">
            <el-table-column prop="realName" label="学生" min-width="110" />
            <el-table-column prop="username" label="账号" min-width="110" />
            <el-table-column label="案例" min-width="180">
              <template #default="{ row }">{{ row.caseTitle || task.materialTitle || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="96">
              <template #default="{ row }">
                <el-tag size="small" :type="row.submitted ? 'success' : 'warning'">{{ row.submitted ? '已提交' : '未提交' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="最新成绩" width="110">
              <template #default="{ row }">{{ row.submitted ? `${row.totalScore} 分 (V${row.version})` : '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="130">
              <template #default="{ row }">
                <RouterLink v-if="row.latestSubmissionId" :to="`/learning/submissions/${row.latestSubmissionId}`">查看答卷 / 评语</RouterLink>
                <span v-else class="muted">等待提交</span>
              </template>
            </el-table-column>
          </el-table>

          <h2 style="margin-top: 26px">全部提交版本（{{ filteredSubmissions.length }}）</h2>
          <div v-for="s in filteredSubmissions" :key="s.id" class="teaching-row">
            <div>
              <strong>{{ s.realName }}</strong>
              <p class="case-count">{{ s.caseTitle }} · V{{ s.version }} · {{ formatTime(s.submittedAt) }}</p>
            </div>
            <span>{{ s.totalScore }} 分</span>
            <RouterLink :to="`/learning/submissions/${s.id}`">查看答卷 / 评语</RouterLink>
          </div>
          <p v-if="!filteredSubmissions.length" class="muted">当前筛选下暂无学生提交。</p>
        </section>

        <!-- 多案例标准答案与 ELK 论证图谱预览 -->
        <section v-if="activeStandardCase.body" class="teaching-card">
          <div class="teaching-heading">
            <div>
              <h2>任务参考标准与论证图谱</h2>
              <p class="muted">切换下方案例标签，查看本任务中每个案例的标准标注与 ELK 论证图</p>
            </div>
            <div v-if="(task.cases || []).length > 1" class="std-case-tabs">
              <button
                v-for="(c, idx) in task.cases"
                :key="c.id"
                type="button"
                class="std-case-btn"
                :class="{ active: String(activeStandardCase.id) === String(c.id) }"
                @click="selectedCaseId = c.id"
              >
                案例 {{ idx + 1 }} · {{ c.title.slice(0, 14) }}
              </button>
            </div>
          </div>

          <div class="std-split-grid">
            <div class="std-col">
              <div class="std-col-head">
                <strong>{{ activeStandardCase.title }}</strong>
                <span class="muted">{{ stdProps.length }} 命题</span>
              </div>
              <article class="std-paper">
                <template v-for="(seg, i) in stdPaperSegments" :key="i">
                  <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
                  <mark
                    v-else
                    class="std-mark"
                    :class="[toneClass(seg.prop.tag), { active: activeStdPropId === seg.prop.propId }]"
                    @click="selectStdProp(seg.prop)"
                  >
                    <sup class="std-mark-badge">{{ seg.prop.propId }} · {{ formatTagName(seg.prop.tag) }}</sup>{{ seg.text }}
                  </mark>
                </template>
              </article>
            </div>

            <div class="std-col">
              <div class="std-col-head">
                <strong>标准法律论证图谱</strong>
                <span class="muted">{{ stdRels.length }} 关系</span>
              </div>
              <div class="std-graph-stage">
                <GraphCanvas
                  :propositions="stdProps"
                  :relations="stdRels"
                  :active-relation-id="activeStdRelId"
                />
              </div>
              <div v-if="stdRels.length" class="std-rel-chips">
                <button
                  v-for="r in stdRels"
                  :key="r.relId"
                  type="button"
                  class="std-rel-chip"
                  :class="{ active: activeStdRelId === r.relId }"
                  @click="activeStdRelId = activeStdRelId === r.relId ? '' : r.relId"
                >
                  <b>{{ r.relId }}</b> {{ r.type }}({{ (r.members || []).join(', ') }}) · {{ relationLabels[r.type] || r.type }}
                </button>
              </div>
            </div>
          </div>
        </section>
      </template>

      <!-- 学生视角 -->
      <template v-else>
        <section v-if="task.attempts?.length" class="teaching-card">
          <h2>我的提交记录</h2>
          <div class="teaching-actions">
            <RouterLink v-for="a in task.attempts" :key="a.id" :to="`/learning/submissions/${a.id}`">
              <el-button>V{{ a.version }} · {{ a.totalScore }} 分</el-button>
            </RouterLink>
          </div>
        </section>

        <section v-if="task.cases?.length" class="teaching-card">
          <h2>按案例完成</h2>
          <div v-for="c in task.cases" :key="c.id" class="teaching-row">
            <div>
              <strong>{{ c.title }}</strong>
              <p class="case-count">{{ c.status }}<template v-if="c.score != null"> · {{ c.score }} 分</template></p>
            </div>
            <el-button type="primary" @click="c.status === '已完成' && c.submissionId && !task.allowRetry ? router.push(`/learning/submissions/${c.submissionId}`) : router.push({ path: `/learn/assignment/${task.id}/cases/${c.id}`, query: { mode: { LABEL: 'ELEMENT_QUIZ', RELATION: 'RELATION_PUZZLE', SEGMENTATION: 'SEGMENTATION', FULL_GRAPH: 'FULL_GRAPH' }[task.mode] || 'FULL_GRAPH' } })">
              {{ c.status === '已完成' && !task.allowRetry ? '查看结果' : (c.status === '已完成' ? '查看或订正' : '开始作答') }}
            </el-button>
          </div>
        </section>

        <section class="teaching-card teaching-assistant">
          <h2>类题助手</h2>
          <p class="muted">输入争点或片段，查找相似案例和本人历史题目（进入作答工作台后也可随时从右上角打开类题助手）。</p>
          <form class="teaching-actions" @submit.prevent="ask">
            <el-input v-model="question" placeholder="例如：如何区分案件事实与规范定性" maxlength="2000" aria-label="类题检索问题" style="flex:1" />
            <el-button type="primary" native-type="submit" :loading="asking" :disabled="!question.trim()">查找类似题目</el-button>
          </form>
          <p v-if="assistantError" class="teaching-error" role="alert">{{ assistantError }}</p>
          <template v-if="assistant">
            <p class="muted">{{ assistant.mode === 'ai' ? 'AI 回答' : '类题检索' }}</p>
            <p class="teaching-snippet">{{ assistant.answer }}</p>
            <p v-if="assistant.notice" class="muted">{{ assistant.notice }}</p>
            <div v-for="(source, i) in assistant.sources" :key="source.url" class="teaching-row">
              <div>
                <RouterLink :to="source.url">[{{ i + 1 }}] {{ source.title }}</RouterLink>
                <p class="teaching-snippet">{{ source.snippet }}</p>
              </div>
              <span class="muted">{{ (source.score * 100).toFixed(1) }}%</span>
            </div>
          </template>
        </section>
      </template>
    </template>
  </div>
</template>

<style scoped>
.roster-stats-strip {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.rs-chip {
  padding: 4px 12px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #3c4043;
  font-size: 13px;
}
.rs-chip.done { background: #e6f4ea; color: #137333; }
.rs-chip.pending { background: #fef7e0; color: #b06000; }
.rs-chip.avg { background: #e8f0fe; color: #174ea6; }
.roster-filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 8px;
}
.std-case-tabs {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.std-case-btn {
  padding: 5px 12px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 13px;
  cursor: pointer;
}
.std-case-btn.active {
  background: #1a73e8;
  border-color: #1a73e8;
  color: #fff;
}
.std-split-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr);
  gap: 16px;
  margin-top: 12px;
}
.std-col {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.std-col-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}
.std-paper {
  white-space: pre-wrap;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15px;
  line-height: 2.2;
  padding: 16px 18px;
  border-radius: 12px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  max-height: 440px;
  overflow-y: auto;
}
.std-mark {
  padding: 2px 4px;
  border-radius: 6px;
  cursor: pointer;
}
.std-mark.active {
  box-shadow: 0 0 0 2px #1a73e8;
}
.std-mark.tone-gm { background: #e8f0fe; color: #174ea6; }
.std-mark.tone-sf { background: #e6f4ea; color: #137333; }
.std-mark.tone-gf { background: #e4f7fb; color: #007b83; }
.std-mark.tone-sm { background: #fef7e0; color: #b06000; }
.std-mark.tone-empty { background: #f1f3f4; color: #3c4043; }
.std-mark-badge {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
}
.std-graph-stage {
  height: 360px;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  overflow: hidden;
}
.std-rel-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.std-rel-chip {
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
}
.std-rel-chip.active {
  background: #e8f0fe;
  border-color: #1a73e8;
  color: #174ea6;
}
@media (max-width: 960px) {
  .std-split-grid {
    grid-template-columns: 1fr;
  }
}
</style>
