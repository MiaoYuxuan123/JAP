<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import client from '../api/client'
import { saveBlobAs } from '../utils/saveFile'
import { isTeacher, useRequest, modeLabels, formatTime } from './shared'
const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
const tasks = ref([]), mistakes = ref([]), classes = ref([]), materials = ref([]), tab = ref(route.query.tab || 'tasks'), query = ref(''), mistakeStatus = ref('pending'), mistakeType = ref(''), visible = ref(false), preview = ref(null)
const form = reactive({ title: '', description: '', classId: null, materialId: null, materialIds: [], mode: 'FULL_GRAPH', deadline: '', allowRetry: true, id: null })
const trainMode = { LABEL: 'ELEMENT_QUIZ', RELATION: 'RELATION_PUZZLE', SEGMENTATION: 'SEGMENTATION', FULL_GRAPH: 'FULL_GRAPH' }
const legacyTasks = ref([])
const page = ref(1), pageSize = 10
const status = computed({ get: () => route.query.status === 'completed' ? '已完成' : '待完成', set: value => router.replace({ query: { ...route.query, status: value === '已完成' ? 'completed' : undefined } }) })
watch(() => route.query.tab, value => { tab.value = value === 'mistakes' ? 'mistakes' : 'tasks' })
const filtered = computed(() => tasks.value.filter(t => (teacher || t.status === status.value) && `${t.title} ${t.className}`.includes(query.value)))
const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))
watch([query, status, tab], () => { page.value = 1 })
const mistakeTaskId = computed({
  get: () => String(route.query.assignmentId || ''),
  set: value => router.replace({ query: { ...route.query, tab: 'mistakes', assignmentId: value || undefined } })
})
const mistakeTasks = computed(() => {
  const byId = new Map(tasks.value.map(t => [String(t.id), { id: String(t.id), title: t.title, className: t.className }]))
  for (const m of mistakes.value) {
    const id = String(m.assignmentId)
    if (!byId.has(id)) byId.set(id, { id, title: m.title, className: '' })
  }
  return [...byId.values()]
})
const filteredMistakes = computed(() => mistakes.value.filter(m => (!mistakeTaskId.value || String(m.assignmentId) === mistakeTaskId.value) && (mistakeStatus.value === 'all' || m.mastered === (mistakeStatus.value === 'mastered')) && (!mistakeType.value || m.detail.type === mistakeType.value) && `${m.title} ${m.detail.prompt}`.includes(query.value)))
const mistakeGroups = computed(() => {
  const metadata = new Map(mistakeTasks.value.map(t => [t.id, t]))
  const groups = new Map()
  for (const m of filteredMistakes.value) {
    const id = String(m.assignmentId)
    if (!groups.has(id)) groups.set(id, { ...metadata.get(id), mistakes: [] })
    groups.get(id).mistakes.push(m)
  }
  return [...groups.values()]
})
async function load() { await run(async () => { tasks.value = await client.get('/teaching/assignments'); if (teacher) { [classes.value, materials.value, legacyTasks.value] = await Promise.all([client.get('/teaching/classes'), client.get('/teaching/materials'), client.get('/teaching/legacy-assignments')]) } else mistakes.value = await client.get('/teaching/mistakes') }) }
function create() { Object.assign(form, { title: '', description: '', classId: classes.value.find(c => !c.archived)?.id, materialId: null, materialIds: [], mode: 'FULL_GRAPH', deadline: '', allowRetry: true, id: null }); preview.value = null; visible.value = true }
function republish(t) { create(); const ids = (t.cases || []).map(c => c.materialId).filter(Boolean); Object.assign(form, { title: t.title, description: t.description || '', materialIds: ids.length ? ids : (t.materialId ? [t.materialId] : []), mode: ({ ELEMENT_QUIZ: 'LABEL', RELATION_PUZZLE: 'RELATION' })[t.trainingMode] || t.mode || 'FULL_GRAPH' }) }
function openCase(t, c) { if (teacher) { router.push(`/teaching/tasks/${t.id}`); return } if (c.status === '已完成' && c.submissionId && !t.allowRetry) { router.push(`/learning/submissions/${c.submissionId}`); return } router.push({ path: `/learn/assignment/${t.id}/cases/${c.id}`, query: { mode: trainMode[t.mode] || 'FULL_GRAPH' } }) }
function openMistakeCase(m) {
  if (m.assignmentCaseId) {
    router.push({ path: `/learn/assignment/${m.assignmentId}/cases/${m.assignmentCaseId}`, query: { mode: trainMode[m.assignmentMode] || 'FULL_GRAPH' } })
  } else {
    router.push(`/learning/tasks/${m.assignmentId}`)
  }
}
function openGroupRevise(group) {
  const firstWithCase = group.mistakes.find(m => m.assignmentCaseId)
  const distinctCases = new Set(group.mistakes.map(m => m.assignmentCaseId).filter(Boolean))
  if (distinctCases.size === 1 && firstWithCase) {
    openMistakeCase(firstWithCase)
  } else {
    router.push(`/learning/tasks/${group.id}`)
  }
}
function edit(t) { Object.assign(form, t, { deadline: t.deadline ? new Date(t.deadline).toLocaleString('sv-SE', { timeZone: 'Asia/Shanghai' }).replace(' ', 'T').slice(0, 16) : '' }); preview.value = null; visible.value = true }
async function prepare() { await run(async () => { preview.value = await client.get(`/teaching/materials/${form.materialIds[0]}`); preview.value.selectedCount = form.materialIds.length }) }
async function save() { await run(async () => { if (form.id) await client.put(`/teaching/assignments/${form.id}`, form); else await client.post('/teaching/assignments', { ...form, materialIds: form.materialIds }); visible.value = false; ElMessage.success(form.id ? '任务已更新' : '任务已发布给当前班级成员') }); await load() }
async function supplement(t) { await run(async () => { await client.post(`/teaching/assignments/${t.id}/supplement`); ElMessage.success('已向新成员补发') }); await load() }
async function download(t) { await run(async () => { const blob = await client.get(`/teaching/assignments/${t.id}/export`, { responseType: 'blob', timeout: 60000 }); if (blob.type?.includes('json')) { const result = JSON.parse(await blob.text()); throw new Error(result.message || '导出失败') } await saveBlobAs(blob, `教学任务-${t.id}.zip`, { usePicker: false }); ElMessage.success('导出文件已下载') }) }

onMounted(load)
</script>
<template><div class="teaching-page" v-loading="busy"><header class="teaching-heading"><div><h1>{{ teacher ? '任务管理' : '我的任务' }}</h1></div><div class="teaching-actions"><el-button v-if="teacher" type="primary" @click="create">发布教学任务</el-button></div></header><p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
  <section class="teaching-card"><div class="teaching-actions"><el-radio-group v-if="!teacher" v-model="tab"><el-radio-button value="tasks">我的任务</el-radio-button><el-radio-button value="mistakes">错题本</el-radio-button></el-radio-group><el-input v-model="query" clearable :placeholder="!teacher && tab === 'mistakes' ? '搜索任务名称或错题内容' : '搜索任务名称或班级'" :aria-label="!teacher && tab === 'mistakes' ? '搜索任务名称或错题内容' : '搜索任务名称或班级'" style="max-width:280px" /><el-radio-group v-if="!teacher && tab === 'tasks'" v-model="status"><el-radio-button value="待完成">待完成</el-radio-button><el-radio-button value="已完成">已完成</el-radio-button></el-radio-group><template v-if="tab === 'mistakes'"><el-select v-model="mistakeTaskId" placeholder="全部任务" filterable style="width:280px;max-width:100%" aria-label="所属任务"><el-option label="全部任务" value="" /><el-option v-for="t in mistakeTasks" :key="t.id" :label="`${t.title}${t.className ? ' · ' + t.className : ''} · #${t.id}`" :value="t.id" /></el-select><el-select v-model="mistakeStatus" style="width:150px" aria-label="错题状态"><el-option label="待订正" value="pending" /><el-option label="已掌握" value="mastered" /><el-option label="全部" value="all" /></el-select><el-select v-model="mistakeType" clearable placeholder="题型" style="width:150px" aria-label="错题题型"><el-option v-for="type in ['切割','标签','关系','图示']" :key="type" :label="type" :value="type" /></el-select></template></div></section>
  <template v-if="teacher || tab === 'tasks'"><article v-for="t in paged" :key="t.id" class="teaching-card"><div class="teaching-heading"><div><h2>{{ t.title }}</h2><div class="teaching-tags"><el-tag>{{ modeLabels[t.mode] }}</el-tag><el-tag type="info">{{ t.className }}</el-tag><el-tag v-if="t.overdue" type="warning">已截止</el-tag><el-tag v-if="t.archived" type="info">班级已归档</el-tag><el-tag v-if="!teacher" :type="t.status === '已完成' ? 'success' : 'info'">{{ t.status }}</el-tag></div><p class="case-count">截止：{{ formatTime(t.deadline) }} · {{ t.caseCount || t.cases?.length || 1 }} 个案例<span v-if="teacher"> · 全部完成 {{ t.completedStudents || 0 }} / {{ t.totalStudents || 0 }} · 最新均分 {{ Number(t.avgScore).toFixed(1) }}</span><span v-else-if="t.latest"> · 最近成绩 {{ t.latest.totalScore }} 分</span></p><div v-if="t.cases?.length" class="teaching-actions"> <el-button v-for="c in t.cases" :key="c.id" size="small" @click="openCase(t, c)">{{ c.title }}<template v-if="!teacher"> · {{ c.status }}<template v-if="c.score != null"> {{ c.score }}分</template></template></el-button></div></div><div class="teaching-actions"><el-button type="primary" plain @click="router.push(!teacher && t.latest ? `/learning/submissions/${t.latest.id}` : `${teacher ? '/teaching' : '/learning'}/tasks/${t.id}`)">{{ teacher ? '查看答卷' : t.status === '已完成' ? '查看成绩与反馈' : '进入任务' }}</el-button><el-button v-if="!teacher && t.status === '已完成' && t.allowRetry && !t.archived && !t.overdue" @click="router.push(`/learning/tasks/${t.id}`)">订正 / 再次作答</el-button><template v-if="teacher"><el-button @click="edit(t)">编辑</el-button><el-button :disabled="t.archived || t.overdue" @click="supplement(t)">补发给新成员</el-button><el-button @click="download(t)">导出成绩与标注</el-button></template></div></div></article><div v-if="!filtered.length" class="teaching-card teaching-empty">{{ teacher ? '暂无任务。先创建班级并添加学生，再发布任务。' : '当前分类没有任务。可在首页加入班级，并等待教师布置。' }}</div><el-pagination v-if="filtered.length > pageSize" v-model:current-page="page" :page-size="pageSize" :total="filtered.length" layout="prev, pager, next, jumper" background class="teaching-pager" /></template>
  <template v-else>
    <section v-for="group in mistakeGroups" :key="group.id" class="teaching-card" :data-mistake-task="group.id">
      <header class="teaching-heading">
        <div><h2>{{ group.title }}</h2><p class="muted">任务 #{{ group.id }}<template v-if="group.className"> · {{ group.className }}</template> · 符合筛选的错题 {{ group.mistakes.length }} 道</p></div>
        <el-button type="primary" plain @click="openGroupRevise(group)">返回本任务订正</el-button>
      </header>
      <article v-for="m in group.mistakes" :key="m.id" class="teaching-question">
        <div class="teaching-heading" style="margin-bottom:8px">
          <div class="teaching-actions">
            <el-tag :type="m.mastered ? 'success' : 'warning'">{{ m.mastered ? '已掌握' : '待订正' }} · {{ m.detail.type }}</el-tag>
            <el-tag v-if="m.caseTitle" type="info" effect="plain">{{ m.caseTitle }}</el-tag>
          </div>
          <el-button v-if="m.assignmentCaseId" size="small" link type="primary" @click="openMistakeCase(m)">去本案例订正 →</el-button>
        </div>
        <p>{{ m.detail.prompt }}</p><p>我的答案：{{ m.detail.studentAnswer }}</p><p>参考答案：{{ m.detail.expectedAnswer }}</p><p class="muted">{{ m.detail.reason }}</p>
      </article>
    </section>
    <p v-if="!filteredMistakes.length" class="teaching-card teaching-empty">{{ mistakeTaskId ? '本任务在当前筛选条件下暂无错题。' : '当前筛选条件下暂无错题。' }}</p>
  </template>
  <section v-if="teacher && legacyTasks.length" class="teaching-card"><details><summary>旧版实训任务（{{ legacyTasks.length }}）</summary><div v-for="t in legacyTasks" :key="t.id" class="teaching-row"><div><strong>{{ t.title }}</strong><p class="muted">{{ t.courseClass }}</p></div><el-button @click="republish(t)">选择班级重新发布</el-button></div></details></section>
  <el-dialog v-model="visible" :title="form.id ? '编辑任务' : '发布教学任务'" width="min(680px, 94vw)"><el-form label-position="top"><el-form-item label="任务名称"><el-input v-model="form.title" maxlength="255" /></el-form-item><el-form-item label="说明"><el-input v-model="form.description" type="textarea" :rows="2" /></el-form-item><template v-if="!form.id"><el-form-item label="班级"><el-select v-model="form.classId" style="width:100%"><el-option v-for="c in classes.filter(c => !c.archived)" :key="c.id" :label="`${c.name}（${c.studentCount}人）`" :value="c.id" /></el-select></el-form-item><el-form-item label="案例（可多选）"><el-select v-model="form.materialIds" multiple style="width:100%" @change="preview = null"><el-option v-for="m in materials.filter(m => !m.archived)" :key="m.id" :label="m.title" :value="m.id" /></el-select></el-form-item><el-form-item label="训练类型"><el-select v-model="form.mode" style="width:100%"><el-option v-for="(label, value) in modeLabels" :key="value" :label="label" :value="value" /></el-select></el-form-item></template><el-form-item label="截止时间（北京时间，留空则不限时）"><el-date-picker v-model="form.deadline" type="datetime" placeholder="请选择截止时间" format="YYYY-MM-DD HH:mm" value-format="YYYY-MM-DD[T]HH:mm" aria-label="任务截止时间" clearable style="width:100%" /></el-form-item><el-checkbox v-model="form.allowRetry">允许重做与订正</el-checkbox><template v-if="!form.id"><el-button :disabled="!form.materialIds.length" @click="prepare">预览所选案例</el-button><div v-if="preview" class="teaching-card" style="margin-top:12px"><h3>{{ preview.title }} · V{{ preview.revision }}</h3><p>{{ preview.standard.propositions?.length || 0 }} 个标准命题，{{ preview.standard.relations?.length || 0 }} 条关系。</p><p v-if="preview.published" class="muted">此案例已公开示范答案；如用于独立考核，请先复制并取消公开。</p><p v-else class="muted">此案例标准答案未向学生公开。</p><details><summary>查看标准答案</summary><p v-for="p in preview.standard.propositions" :key="p.propId">{{ p.propId }} [{{ p.tag }}] {{ p.text }}</p><p v-for="r in preview.standard.relations" :key="r.relId">{{ r.relId }} {{ r.type }}（{{ r.members?.join('，') }}）</p></details></div></template></el-form><p v-if="error" class="teaching-error" role="alert">{{ error }}</p><template #footer><el-button @click="visible = false">取消</el-button><el-button type="primary" :loading="busy" :disabled="!form.title.trim() || (!form.id && (!form.classId || !form.materialIds.length))" @click="save">{{ form.id ? '保存修改' : '确认发布' }}</el-button></template></el-dialog>
</div></template>

<style scoped>
.teaching-page { gap: 16px; }
.teaching-page h1 { margin-bottom: 0; }
</style>
