<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { usePendingChanges } from './usePendingChanges'
import { libraryContext } from './reportNavigation'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Eye, Sparkles } from 'lucide-vue-next'
import client from '../api/client'
import ReasoningEditor from './ReasoningEditor.vue'
import { isTeacher, useRequest } from './shared'
const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
const model = reactive({ id: null, seedCode: '', title: '', caseNo: '', body: '', tags: [], standard: { propositions: [], relations: [] }, published: false, archived: false, revision: 1, canEdit: !route.params.id }), editing = ref(!route.params.id), tagText = ref(''), fileInput = ref(null), parsed = ref([]), selectedFile = ref(null)
const canEdit = computed(() => teacher && model.canEdit)
const libraryPath = computed(() => ({
  path: teacher ? '/teaching/materials' : '/learning/cases', query: libraryContext(route.query)
}))
const hasStandard = computed(() => (model.standard?.propositions || []).length > 0)
function workbenchRoute(mode = 'XRAY') {
  if (model.seedCode) return { path: `/learn/workbench/${model.seedCode}`, query: { ...libraryContext(route.query), from: 'library', mode } }
  return { path: `/learn/material/${model.id || route.params.id}`, query: { ...libraryContext(route.query), from: 'library', mode } }
}
const saving = ref(false)
const editingBody = ref(false)
const bodyDraft = ref('')
const baseline = ref('')
const dirty = computed(() => editing.value && (JSON.stringify(model) !== baseline.value ||
  tagText.value !== model.tags.join('，') || (editingBody.value && bodyDraft.value !== model.body)))
const invalidReason = computed(() => {
  if (!model.title.trim()) return '请填写案例标题'
  if (!model.body.trim()) return '请输入正文或导入文书'
  if (model.published && !hasStandard.value) return '请先标注至少一个标准命题，或取消发布后保存为草稿'
  return ''
})
usePendingChanges(dirty, saving, '尚未保存的案例正文、标签和标准标注将丢失。')
function rememberMaterial() {
  tagText.value = model.tags.join('，')
  baseline.value = JSON.stringify(model)
  parsed.value = []
  selectedFile.value = null
}
rememberMaterial()

function load() {
  if (!route.params.id) return
  return run(async () => {
    Object.assign(model, await client.get(`/teaching/materials/${route.params.id}`))
    rememberMaterial()
  })
}
onMounted(load)

async function cancelEdit() {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('将恢复到上次保存的案例内容。', '放弃这次修改？', {
        type: 'warning', confirmButtonText: '放弃修改', cancelButtonText: '继续编辑'
      })
    } catch { return }
  }
  Object.assign(model, JSON.parse(baseline.value))
  rememberMaterial()
  editing.value = false
  error.value = ''
}

async function save() {
  if (invalidReason.value || busy.value) return false
  saving.value = true
  const result = await run(async () => {
    const payload = { ...model, tags: tagText.value.split(/[,，、]/).map(t => t.trim()).filter(Boolean) }
    return route.params.id ? client.put(`/teaching/materials/${route.params.id}`, payload) : client.post('/teaching/materials', payload)
  })
  saving.value = false
  if (!result) return false
  Object.assign(model, result)
  rememberMaterial()
  editing.value = false
  ElMessage.success('素材已保存')
  if (!route.params.id) await router.replace({ path: `/teaching/materials/${result.id}`, query: libraryContext(route.query) })
  return true
}

function replaceBody(text) {
  if (text === model.body) return
  model.body = text
  model.standard = { propositions: [], relations: [] }
  model.published = false
}
function applyBody() {
  replaceBody(bodyDraft.value)
  editingBody.value = false
}
async function importFile(event) {
  const files = [...(event.target.files || [])]
  if (!files.length) return
  event.target.value = ''
  await run(async () => {
    const body = new FormData()
    files.forEach(f => body.append('files', f))
    const result = await client.post('/tasks/documents/upload', body)
    parsed.value = result.list || []
    selectedFile.value = null
    if (result.errors?.length) ElMessage.warning(result.errors.join('；'))
  })
  if (parsed.value.length) await useFile(0)
}
async function useFile(i) {
  const file = parsed.value[i]
  if (!file) return
  if (model.title || model.body) {
    try {
      const warning = file.extractedText !== model.body && hasStandard.value ? '正文变化后，当前标准标注将清空，需重新标注并发布。' : ''
      await ElMessageBox.confirm(`将使用《${file.title}》替换当前标题和正文。${warning}`, '导入文书', {
        type: 'warning', confirmButtonText: '确认替换', cancelButtonText: '保留当前内容'
      })
    } catch { return }
  }
  selectedFile.value = i
  model.title = file.title
  replaceBody(file.extractedText)
}
async function copy() {
  const result = await run(() => client.post('/teaching/materials', {
    ...model, title: `${model.title}（副本）`, published: false, archived: false
  }))
  if (result) router.push({ path: `/teaching/materials/${result.id}`, query: libraryContext(route.query) })
}
async function openGold() {
  if (editing.value && !(await save())) return
  const session = await run(() => client.post(`/teaching/materials/${route.params.id}/gold`))
  if (session) router.push({
    path: `/annotate/${session.taskId}/${session.dataId}`,
    query: { ...libraryContext(route.query), goldMaterial: route.params.id, goldRevision: session.revision }
  })
}
async function studied() { await run(async () => { await client.post(`/teaching/materials/${route.params.id}/study`); ElMessage.success('已标记为已学习'); router.push(libraryPath.value) }) }
</script>

<template>
  <div class="teaching-page" :class="{ 'mat-wide': !(editing && canEdit) }" v-loading="busy">
    <header class="mat-head">
      <div class="mat-head-left">
        <RouterLink :to="libraryPath" class="mat-back-pill"><ArrowLeft :size="16" /> {{ teacher ? '返回案例素材库' : '返回案例学习' }}</RouterLink>
        <div class="mat-title-block">
          <div class="mat-meta-row">
            <el-tag v-for="t in model.tags" :key="t" size="small">{{ t }}</el-tag>
            <span v-if="model.caseNo" class="mat-meta-text">{{ model.caseNo }}</span>
            <span class="mat-meta-text">标准版本 V{{ model.revision }}{{ model.published ? ' · 公开示范' : '' }}{{ model.archived ? ' · 已归档' : '' }}</span>
          </div>
          <h1>{{ model.title || '新建案例' }}</h1>
        </div>
      </div>
      <div class="teaching-actions mat-head-actions">
        <el-button v-if="!editing && model.body && hasStandard" round @click="router.push(workbenchRoute('XRAY'))">
          <Eye :size="15" style="margin-right: 5px" /> 说理透视镜
        </el-button>
        <el-button v-if="!teacher && !editing && hasStandard" type="primary" round @click="router.push(workbenchRoute('ELEMENT_QUIZ'))">
          <Sparkles :size="15" style="margin-right: 5px" /> 自选闯关练习
        </el-button>
        <el-button v-if="!teacher && route.params.id && model.body" round :loading="busy" :disabled="model.studied" @click="studied">{{ model.studied ? '已学习' : '标记已学习' }}</el-button>
        <el-button v-if="canEdit && !editing" round @click="editing = true">编辑标准案例</el-button>
        <el-button v-if="canEdit && route.params.id && model.body" :disabled="editing && !!invalidReason" round @click="openGold">在标注工作台编写标准答案</el-button>
        <el-button v-if="teacher && route.params.id && !editing && model.id" round @click="copy">复制为我的案例</el-button>
        <el-button v-if="editing && canEdit && route.params.id" round @click="cancelEdit">取消编辑</el-button>
        <el-button v-if="editing && canEdit" type="primary" round :disabled="!!invalidReason" :loading="saving" @click="save">保存素材</el-button>
      </div>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}
      <el-button v-if="!model.id && route.params.id" link type="primary" @click="load">重新加载</el-button>
    </p>
    <section v-if="editing && canEdit" class="teaching-card">
      <el-form label-position="top">
        <div class="teaching-actions"><input ref="fileInput" type="file" hidden multiple accept=".txt,.docx,.pdf,.zip" @change="importFile" /><el-button @click="fileInput.click()">解析并导入文书</el-button><el-select v-if="parsed.length > 1" :model-value="selectedFile" aria-label="选择解析文书" style="max-width:320px" @change="useFile"><el-option v-for="(p, i) in parsed" :key="i" :label="p.title" :value="i" /></el-select></div>
        <el-form-item label="标题"><el-input v-model="model.title" maxlength="255" /></el-form-item>
        <el-form-item label="案号"><el-input v-model="model.caseNo" maxlength="128" /></el-form-item>
        <el-form-item label="文书标签（逗号分隔）"><el-input v-model="tagText" placeholder="合同解除，维修义务" /></el-form-item>
        <el-form-item label="正文">
          <el-input v-model="model.body" type="textarea" :rows="10" :readonly="hasStandard" />
          <div v-if="hasStandard" class="body-lock">
            <span>正文已关联 {{ model.standard.propositions.length }} 个命题，{{ model.standard.relations?.length || 0 }} 条关系。</span>
            <el-button @click="bodyDraft = model.body; editingBody = true">修改正文</el-button>
          </div>
        </el-form-item>
        <div class="teaching-actions"><el-checkbox v-model="model.published">发布为可学习的示范案例</el-checkbox><el-checkbox v-if="route.params.id" v-model="model.archived">归档素材</el-checkbox></div>
        <p class="muted" role="status">{{ invalidReason || (dirty ? '修改尚未保存' : '与已保存版本一致') }}</p>
      </el-form>
      <el-dialog v-model="editingBody" title="修改案例正文" width="min(680px, 94vw)" :close-on-click-modal="false">
        <el-alert title="正文变化会使原有标注位置失效。应用后将清空标准标注并取消发布，保存素材后生效。" type="warning" :closable="false" />
        <el-input v-model="bodyDraft" type="textarea" :rows="12" aria-label="修改案例正文" style="margin-top:14px" />
        <template #footer>
          <el-button @click="editingBody = false">保留原文</el-button>
          <el-button type="danger" :disabled="!bodyDraft.trim() || bodyDraft === model.body" @click="applyBody">应用正文并清空标注</el-button>
        </template>
      </el-dialog>
    </section>
    <ReasoningEditor v-if="model.body" v-model="model.standard" :body="model.body" mode="FULL_GRAPH" :readonly="!editing || !canEdit" :columns="!editing || !canEdit" />
  </div>
</template>

<style scoped>
.mat-wide { max-width: 1560px; }
.mat-head { display: flex; align-items: center; justify-content: space-between; gap: 16px; flex-wrap: wrap; background: #fff; border: 1px solid #e0e3e7; border-radius: 18px; padding: 16px 20px; }
.mat-head-left { display: flex; align-items: center; gap: 16px; min-width: 0; flex: 1; }
.mat-back-pill { flex: none; display: inline-flex; align-items: center; gap: 6px; height: 34px; padding: 0 14px; border-radius: 999px; background: #1a73e8; color: #fff; font-size: 13px; font-weight: 600; text-decoration: none; transition: background 0.15s ease; }
.mat-back-pill:hover { background: #1557b0; }
.mat-title-block { min-width: 0; }
.mat-meta-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 2px; }
.mat-meta-text { color: #5f6368; font-size: 12.5px; }
.mat-title-block h1 { margin: 0; font-size: 25px; line-height: 1.35; color: #202124; overflow-wrap: anywhere; }
.mat-head-actions { max-width: 100%; flex-wrap: wrap; }
.body-lock { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; margin-top: 10px; }
@media (max-width: 850px) {
  .mat-head-left { flex: 1 1 100%; flex-wrap: wrap; }
  .mat-title-block h1 { font-size: 19px; }
  .mat-head-actions .el-button { margin-left: 0; height: auto; min-height: 36px; white-space: normal; }
}
</style>
