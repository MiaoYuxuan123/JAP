<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Eye, Sparkles } from 'lucide-vue-next'
import client from '../api/client'
import ReasoningEditor from './ReasoningEditor.vue'
import { isTeacher, tagTone, useRequest } from './shared'

const route = useRoute()
const router = useRouter()
const teacher = isTeacher()
const { busy, error, run } = useRequest()

const model = reactive({
  id: null,
  seedCode: '',
  title: '',
  caseNo: '',
  body: '',
  tags: [],
  standard: { propositions: [], relations: [] },
  published: false,
  archived: false,
  revision: 1,
  canEdit: !route.params.id,
  studied: false
})

const editing = ref(!route.params.id)
const layoutPreset = ref('standard')
const tagText = ref('')
const fileInput = ref(null)
const parsed = ref([])
const selectedFile = ref(null)

const canEdit = computed(() => teacher && model.canEdit)
const isEditing = computed(() => editing.value && canEdit.value)
const isFullscreen = computed(() => Boolean(route.meta.fullscreen))
const libraryPath = computed(() => (teacher ? '/teaching/materials' : '/learning/cases'))
const ready = computed(() => Boolean(model.id && model.body?.trim()))
const hasStandard = computed(() => ready.value && model.standard?.propositions?.length > 0)
let savedMaterial = null

function showSaved(data) {
  savedMaterial = data
  Object.assign(model, structuredClone(data))
  model.standard ??= { propositions: [], relations: [] }
  tagText.value = (model.tags || []).join('，')
  parsed.value = []
  selectedFile.value = null
  editing.value = false
}

function workbenchRoute(mode = 'XRAY') {
  if (model.seedCode) return { path: `/learn/workbench/${model.seedCode}`, query: { mode } }
  return { path: `/learn/material/${model.id || route.params.id}`, query: { mode } }
}

async function loadMaterial() {
  if (!route.params.id) return
  await run(async () => {
    const data = await client.get(`/teaching/materials/${route.params.id}`)
    if (String(data.id) === String(route.params.id)) showSaved(data)
  })
}

onMounted(loadMaterial)

function cancelEdit() {
  if (busy.value || !savedMaterial) return
  error.value = ''
  showSaved(savedMaterial)
}

async function save() {
  await run(async () => {
    const payload = {
      ...model,
      tags: tagText.value.split(/[,，、]/).map((t) => t.trim()).filter(Boolean)
    }
    const result = route.params.id
      ? await client.put(`/teaching/materials/${route.params.id}`, payload)
      : await client.post('/teaching/materials', payload)
    ElMessage.success('素材已保存')
    if (route.params.id) {
      showSaved(result)
    } else {
      router.replace(`/teaching/materials/${result.id}`)
    }
  })
}

async function importFile(event) {
  const files = [...(event.target.files || [])]
  if (!files.length) return
  await run(async () => {
    const body = new FormData()
    files.forEach((f) => body.append('files', f))
    const result = await client.post('/tasks/documents/upload', body)
    parsed.value = result.list
    selectedFile.value = 0
    useFile(0)
    if (result.errors?.length) ElMessage.warning(result.errors.join('；'))
  })
  event.target.value = ''
}

function useFile(i) {
  const p = parsed.value[i]
  if (!p) return
  model.title = p.title
  model.body = p.extractedText
  model.standard = { propositions: [], relations: [] }
  model.published = false
}

async function copy() {
  await run(async () => {
    const result = await client.post('/teaching/materials', {
      ...model,
      title: `${model.title}（副本）`,
      published: false,
      archived: false
    })
    router.push(`/teaching/materials/${result.id}`)
  })
}

async function openGold() {
  if (!ready.value || busy.value || !canEdit.value) return
  if (editing.value) {
    await save()
    if (editing.value || error.value) return
  }
  await run(async () => {
    const session = await client.post(`/teaching/materials/${route.params.id}/gold`)
    await router.push({
      path: `/annotate/${session.taskId}/${session.dataId}`,
      query: { goldMaterial: route.params.id }
    })
  })
}

async function studied() {
  if (!ready.value || model.studied || teacher) return
  await run(async () => {
    await client.post(`/teaching/materials/${route.params.id}/study`)
    model.studied = true
    ElMessage.success('已标记为已学习')
  })
}
</script>

<template>
  <!-- 示范标注 / 标准案例预览：与协同标注 AnnotateView 对齐的沉浸式三栏工作台 -->
  <div v-if="!isEditing" class="annotate-page material-workbench-page" v-loading="busy">
    <header class="annotate-topbar modern">
      <div class="annotate-workbar">
        <div class="annotate-workbar-left">
          <el-button class="annotate-back-btn" @click="router.push(libraryPath)">
            ← 返回案例库
          </el-button>
          <span class="mf-wb-badge">{{ teacher ? '标准案例' : '示范标注' }}</span>
          <div class="annotate-title-group material-title-group">
            <strong :title="model.title">{{ model.title || '案例详情' }}</strong>
            <span v-if="model.caseNo" class="material-meta-chip" :title="model.caseNo">{{ model.caseNo }}</span>
            <div v-if="model.tags?.length" class="material-topbar-tags" :title="model.tags.join('、')">
              <el-tag v-for="t in model.tags" :key="t" size="small" :class="['case-tag', tagTone(t)]" disable-transitions>{{ t }}</el-tag>
            </div>
          </div>
        </div>

        <div class="annotate-workbar-actions">
          <div v-if="ready" class="mf-mode-switch" role="group" aria-label="工作台布局模式">
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'standard' }"
              :aria-pressed="layoutPreset === 'standard'"
              @click="layoutPreset = 'standard'"
            >
              标准三栏
            </button>
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'focus' }"
              :aria-pressed="layoutPreset === 'focus'"
              @click="layoutPreset = 'focus'"
            >
              专注原文
            </button>
            <button
              type="button"
              class="mf-mode-btn"
              :class="{ active: layoutPreset === 'graph' }"
              :aria-pressed="layoutPreset === 'graph'"
              @click="layoutPreset = 'graph'"
            >
              原文与图谱
            </button>
          </div>

          <el-button
            v-if="hasStandard"
            class="topbar-btn ghost"
            @click="router.push(workbenchRoute('XRAY'))"
          >
            <Eye :size="15" style="margin-right: 5px" /> 说理透视镜
          </el-button>

          <template v-if="!teacher">
            <el-button
              v-if="ready"
              :disabled="model.studied"
              class="topbar-btn ghost"
              :loading="busy"
              @click="studied"
            >
              {{ model.studied ? '已学习' : '标记已学习' }}
            </el-button>
            <el-button
              v-if="hasStandard"
              type="primary"
              class="submit-btn"
              @click="router.push(workbenchRoute('ELEMENT_QUIZ'))"
            >
              <Sparkles :size="15" style="margin-right: 5px" /> 自选闯关练习
            </el-button>
          </template>

          <template v-else>
            <el-button v-if="canEdit" class="topbar-btn ghost" @click="editing = true">
              编辑标准案例
            </el-button>
            <el-button v-if="ready" class="topbar-btn ghost" @click="copy">
              复制为我的案例
            </el-button>
            <el-button
              v-if="canEdit && ready"
              type="primary"
              class="submit-btn"
              @click="openGold"
            >
              在标注工作台编写标准答案
            </el-button>
          </template>
        </div>
      </div>
    </header>

    <p v-if="error" class="teaching-error material-wb-error" role="alert">{{ error }}</p>

    <ReasoningEditor
      v-if="ready"
      v-model="model.standard"
      :body="model.body"
      mode="FULL_GRAPH"
      readonly
      columns
      :layout-preset="layoutPreset"
    />
    <div v-else-if="!busy && !error" class="material-empty-wrap">
      <div class="annotate-card material-empty-card">暂无案例正文内容</div>
    </div>
  </div>

  <!-- 教师编辑态（已有案例全屏路由下保留一致工作台顶栏；新建案例沿用标准表单页） -->
  <div v-else :class="isFullscreen ? 'annotate-page material-edit-page' : 'teaching-page'" v-loading="busy">
    <header v-if="isFullscreen" class="annotate-topbar modern">
      <div class="annotate-workbar">
        <div class="annotate-workbar-left">
          <el-button class="annotate-back-btn" @click="router.push(libraryPath)">
            ← 返回案例库
          </el-button>
          <span class="mf-wb-badge">编辑标准案例</span>
          <div class="annotate-title-group material-title-group">
            <strong :title="model.title">{{ model.title || '新建案例' }}</strong>
          </div>
        </div>
        <div class="annotate-workbar-actions">
          <el-button v-if="route.params.id" class="topbar-btn ghost" :disabled="busy" @click="cancelEdit">
            取消编辑
          </el-button>
          <el-button v-if="ready" class="topbar-btn ghost" @click="openGold">
            在标注工作台编写标准答案
          </el-button>
          <el-button type="primary" class="submit-btn" :loading="busy" @click="save">
            保存素材
          </el-button>
        </div>
      </div>
    </header>

    <header v-else class="mat-head">
      <div class="mat-head-left">
        <RouterLink :to="libraryPath" class="mat-back-pill">← 返回案例库</RouterLink>
        <div class="mat-title-block">
          <h1>{{ model.title || '新建案例' }}</h1>
        </div>
      </div>
      <div class="teaching-actions mat-head-actions">
        <el-button type="primary" round :loading="busy" @click="save">保存素材</el-button>
      </div>
    </header>

    <div :class="isFullscreen ? 'material-edit-scroll' : ''">
      <div :class="isFullscreen ? 'teaching-page material-edit-inner' : 'material-edit-stack'">
        <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
        <section class="teaching-card">
          <el-form label-position="top">
            <div class="teaching-actions" style="margin-bottom: 12px">
              <input ref="fileInput" type="file" hidden multiple accept=".txt,.docx,.pdf,.zip" @change="importFile" />
              <el-button @click="fileInput.click()">解析并导入文书</el-button>
              <el-select
                v-if="parsed.length > 1"
                v-model="selectedFile"
                aria-label="选择解析文书"
                style="width: min(100%, 320px)"
                @change="useFile"
              >
                <el-option v-for="(p, i) in parsed" :key="i" :label="p.title" :value="i" />
              </el-select>
            </div>
            <el-form-item label="标题">
              <el-input v-model="model.title" maxlength="255" />
            </el-form-item>
            <el-form-item label="案号">
              <el-input v-model="model.caseNo" maxlength="128" />
            </el-form-item>
            <el-form-item label="文书标签（逗号分隔）">
              <el-input v-model="tagText" placeholder="合同解除，维修义务" />
            </el-form-item>
            <el-form-item label="正文">
              <el-input
                v-model="model.body"
                type="textarea"
                :rows="10"
                @change="model.standard = { propositions: [], relations: [] }; model.published = false"
              />
            </el-form-item>
            <div class="teaching-actions">
              <el-checkbox v-model="model.published">发布为可学习的示范案例</el-checkbox>
              <el-checkbox v-model="model.archived">归档素材</el-checkbox>
            </div>
          </el-form>
        </section>

        <ReasoningEditor
          v-if="model.body"
          v-model="model.standard"
          :body="model.body"
          mode="FULL_GRAPH"
          :readonly="false"
          :columns="false"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
/* 与 AnnotateView 统一的 M3 工作台顶栏样式 */
.material-workbench-page,
.material-edit-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  height: 100dvh;
  min-height: 0;
  background: #f0f4f9;
}

.annotate-page .annotate-topbar {
  flex: none;
  background: #fff;
  border-bottom: 1px solid #dadce0;
  box-shadow: none;
}

.annotate-page .annotate-workbar {
  padding: 8px 16px;
  flex-wrap: wrap;
  row-gap: 8px;
}

.material-workbench-page .annotate-workbar-left,
.material-edit-page .annotate-workbar-left {
  flex: 1 1 410px;
}

.annotate-page .annotate-workbar-actions {
  flex: 0 1 auto;
  max-width: 100%;
  flex-wrap: wrap;
  gap: 6px;
}

.annotate-workbar-actions :deep(.el-button) {
  margin: 0;
}

.material-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  flex: 1;
  flex-wrap: nowrap;
  overflow: hidden;
}

.annotate-page .annotate-title-group strong {
  min-width: 0;
  flex: 1;
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  letter-spacing: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.material-meta-chip {
  max-width: 38%;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  color: #5f6368;
  background: #f1f3f4;
  padding: 2px 9px;
  border-radius: 999px;
  white-space: nowrap;
}

.material-topbar-tags {
  max-width: 30%;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 1;
  min-width: 0;
  overflow: hidden;
}

.annotate-page :deep(.el-button) {
  border-radius: 999px;
}

.annotate-page :deep(.el-tag) {
  border-radius: 999px;
}

.annotate-page :deep(.annotate-back-btn) {
  min-width: 0 !important;
  height: 36px !important;
  padding: 0 16px !important;
  color: #1a73e8 !important;
  background: #fff !important;
  border-color: #dadce0 !important;
  font-weight: 500 !important;
  box-shadow: none !important;
}

.annotate-page :deep(.annotate-back-btn:hover),
.annotate-page :deep(.annotate-back-btn:focus) {
  color: #174ea6 !important;
  background: #f8f9fa !important;
  border-color: #dadce0 !important;
}

.annotate-page :deep(.topbar-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 16px;
  color: #1a73e8;
  border-color: #dadce0;
  background: #fff;
}

.annotate-page :deep(.topbar-btn.ghost:hover) {
  color: #174ea6;
  background: #f8f9fa;
  border-color: #dadce0;
}

.annotate-page :deep(.submit-btn) {
  height: 36px;
  min-width: 0;
  padding: 0 20px;
  color: #fff;
  background: #1a73e8;
  border-color: #1a73e8;
  font-weight: 500;
}

.annotate-page :deep(.submit-btn:hover) {
  background: #1765cc;
  border-color: #1765cc;
}

.material-wb-error {
  margin: 0 14px 12px;
}

.material-empty-wrap {
  padding: 24px;
}

.material-empty-card {
  text-align: center;
  color: #5f6368;
  padding: 48px 24px;
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
  box-shadow: none;
}

.material-edit-scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 16px 24px 40px;
}

.material-edit-inner {
  max-width: 1200px;
  margin: 0 auto;
}

.material-edit-stack {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* 新建案例非全屏页头 */
.mat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  background: #fff;
  border: 1px solid #e0e3e7;
  border-radius: 18px;
  padding: 16px 20px;
}

.mat-head-left {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  flex: 1;
}

.mat-back-pill {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  border-radius: 999px;
  background: #1a73e8;
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
  transition: background 0.15s ease;
}

.mat-back-pill:hover {
  background: #1557b0;
}

.mat-title-block {
  min-width: 0;
}

.mat-meta-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 2px;
}

.mat-meta-text {
  color: #5f6368;
  font-size: 12.5px;
}

.mat-title-block h1 {
  margin: 0;
  font-size: 25px;
  line-height: 1.35;
  color: #202124;
  overflow-wrap: anywhere;
}

.mat-head-actions {
  flex: none;
}

@media (max-width: 1400px) {
  .material-topbar-tags { display: none; }
}

@media (max-width: 1200px) {
  .material-meta-chip { display: none; }
}

@media (max-width: 1000px), (max-height: 570px) {
  .material-workbench-page, .material-edit-page { height: auto; }
  .annotate-page .annotate-topbar { position: static; }
  .annotate-page .annotate-workbar { padding: 8px; gap: 8px; }
  .annotate-page .annotate-workbar-actions { justify-content: flex-start; }
  .annotate-page .annotate-workbar-left { flex-basis: 100%; gap: 6px; }
  .material-edit-scroll { overflow: visible; padding: 10px; }
  .material-edit-inner .teaching-card { padding: 12px; min-width: 0; }
}

@media (max-width: 600px) {
  .mf-wb-badge { display: none; }
  .annotate-page :deep(.el-button) { padding-inline: 10px; }
  .mf-mode-switch { max-width: 100%; flex-wrap: wrap; }
  .mf-mode-btn { padding-inline: 6px; }
}
</style>
