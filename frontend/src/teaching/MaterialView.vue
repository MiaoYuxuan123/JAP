<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, Eye, Sparkles } from 'lucide-vue-next'
import client from '../api/client'
import ReasoningEditor from './ReasoningEditor.vue'
import { isTeacher, useRequest } from './shared'
const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
const model = reactive({ id: null, seedCode: '', title: '', caseNo: '', body: '', tags: [], standard: { propositions: [], relations: [] }, published: false, archived: false, revision: 1, canEdit: !route.params.id }), editing = ref(!route.params.id), tagText = ref(''), fileInput = ref(null), parsed = ref([]), selectedFile = ref(null)
const canEdit = computed(() => teacher && model.canEdit)
const libraryPath = computed(() => teacher ? '/teaching/materials' : '/learning/cases')
const hasStandard = computed(() => (model.standard?.propositions || []).length > 0)
function workbenchRoute(mode = 'XRAY') {
  if (model.seedCode) return { path: `/learn/workbench/${model.seedCode}`, query: { mode } }
  return { path: `/learn/material/${model.id || route.params.id}`, query: { mode } }
}
onMounted(async () => { if (route.params.id) await run(async () => { Object.assign(model, await client.get(`/teaching/materials/${route.params.id}`)); tagText.value = model.tags.join('，') }) })
async function save() { await run(async () => { const payload = { ...model, tags: tagText.value.split(/[,，、]/).map(t => t.trim()).filter(Boolean) }; const result = route.params.id ? await client.put(`/teaching/materials/${route.params.id}`, payload) : await client.post('/teaching/materials', payload); ElMessage.success('素材已保存'); if (route.params.id) { Object.assign(model, result); editing.value = false } else router.replace(`/teaching/materials/${result.id}`) }) }
async function importFile(event) { const files = [...(event.target.files || [])]; if (!files.length) return; await run(async () => { const body = new FormData(); files.forEach(f => body.append('files', f)); const result = await client.post('/tasks/documents/upload', body); parsed.value = result.list; selectedFile.value = 0; useFile(0); if (result.errors?.length) ElMessage.warning(result.errors.join('；')) }); event.target.value = '' }
function useFile(i) { const p = parsed.value[i]; if (!p) return; model.title = p.title; model.body = p.extractedText; model.standard = { propositions: [], relations: [] }; model.published = false }
async function copy() { await run(async () => { const result = await client.post('/teaching/materials', { ...model, title: `${model.title}（副本）`, published: false, archived: false }); router.push(`/teaching/materials/${result.id}`) }) }
async function openGold() { if (editing.value) await save(); if (!route.params.id || error.value) return; await run(async () => { const session = await client.post(`/teaching/materials/${route.params.id}/gold`); await router.push({ path: `/annotate/${session.taskId}/${session.dataId}`, query: { goldMaterial: route.params.id } }) }) }
async function studied() { await run(async () => { await client.post(`/teaching/materials/${route.params.id}/study`); ElMessage.success('已标记为已学习'); router.push(libraryPath.value) }) }
</script>

<template>
  <div class="teaching-page" :class="{ 'mat-wide': !(editing && canEdit) }" v-loading="busy">
    <header class="mat-head">
      <div class="mat-head-left">
        <RouterLink :to="libraryPath" class="mat-back-pill"><ArrowLeft :size="16" /> 返回案例库</RouterLink>
        <div class="mat-title-block">
          <div class="mat-meta-row">
            <el-tag v-for="t in model.tags" :key="t" class="case-tag" disable-transitions>{{ t }}</el-tag>
            <span v-if="model.caseNo" class="mat-meta-text">{{ model.caseNo }}</span>
            <span v-if="hasStandard" class="mat-meta-text">{{ model.standard.propositions.length }} 个命题 · {{ model.standard.relations?.length || 0 }} 条关系</span>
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
        <el-button v-if="!teacher && route.params.id && model.body" round :loading="busy" @click="studied">标记已学习</el-button>
        <el-button v-if="canEdit && !editing" round @click="editing = true">编辑标准案例</el-button>
        <el-button v-if="canEdit && route.params.id && model.body" round @click="openGold">在标注工作台编写标准答案</el-button>
        <el-button v-if="teacher && route.params.id" round @click="copy">复制为我的案例</el-button>
        <el-button v-if="editing && canEdit" type="primary" round :loading="busy" @click="save">保存素材</el-button>
      </div>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
    <section v-if="editing && canEdit" class="teaching-card">
      <el-form label-position="top">
        <div class="teaching-actions"><input ref="fileInput" type="file" hidden multiple accept=".txt,.docx,.pdf,.zip" @change="importFile" /><el-button @click="fileInput.click()">解析并导入文书</el-button><el-select v-if="parsed.length > 1" v-model="selectedFile" aria-label="选择解析文书" style="width:320px" @change="useFile"><el-option v-for="(p, i) in parsed" :key="i" :label="p.title" :value="i" /></el-select></div>
        <el-form-item label="标题"><el-input v-model="model.title" maxlength="255" /></el-form-item>
        <el-form-item label="案号"><el-input v-model="model.caseNo" maxlength="128" /></el-form-item>
        <el-form-item label="文书标签（逗号分隔）"><el-input v-model="tagText" placeholder="合同解除，维修义务" /></el-form-item>
        <el-form-item label="正文"><el-input v-model="model.body" type="textarea" :rows="10" @change="model.standard = { propositions: [], relations: [] }; model.published = false" /></el-form-item>
        <div class="teaching-actions"><el-checkbox v-model="model.published">发布为可学习的示范案例</el-checkbox><el-checkbox v-model="model.archived">归档素材</el-checkbox></div>
      </el-form>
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
.mat-head-actions { flex: none; }
</style>
