<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, CheckCircle2, Eye, Sparkles } from 'lucide-vue-next'
import client from '../api/client'
import GraphCanvas from '../components/GraphCanvas.vue'
import ReasoningEditor from './ReasoningEditor.vue'
import { isTeacher, useRequest, tagLabels, relationLabels } from './shared'

const route = useRoute(), router = useRouter(), teacher = isTeacher(), { busy, error, run } = useRequest()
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
  canEdit: !route.params.id
})
const editing = ref(!route.params.id)
const tagText = ref('')
const fileInput = ref(null)
const parsed = ref([])
const selectedFile = ref(null)
const activePropId = ref('')
const activeRelationId = ref('')
const studiedDone = ref(false)
const savedSnapshot = ref('')

function captureSnapshot() {
  savedSnapshot.value = JSON.stringify({
    id: model.id,
    seedCode: model.seedCode,
    title: model.title,
    caseNo: model.caseNo,
    body: model.body,
    tags: model.tags || [],
    standard: model.standard || { propositions: [], relations: [] },
    published: model.published,
    archived: model.archived,
    revision: model.revision,
    canEdit: model.canEdit
  })
}

function cancelEdit() {
  if (!route.params.id) {
    router.push('/teaching/materials')
    return
  }
  if (savedSnapshot.value) {
    Object.assign(model, JSON.parse(savedSnapshot.value))
    tagText.value = (model.tags || []).join('，')
  }
  parsed.value = []
  selectedFile.value = null
  editing.value = false
}

const canEdit = computed(() => teacher && model.canEdit)
const stdProps = computed(() => model.standard?.propositions || [])
const stdRels = computed(() => (model.standard?.relations || []).filter((r) => Boolean(r.type)))
const hasStandard = computed(() => stdProps.value.length > 0)

function workbenchRoute(mode = 'XRAY') {
  if (model.seedCode) return { path: `/learn/workbench/${model.seedCode}`, query: { mode } }
  return { path: `/learn/material/${model.id || route.params.id}`, query: { mode } }
}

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

const paperSegments = computed(() => {
  const text = model.body || ''
  if (!text) return []
  const sorted = [...stdProps.value]
    .filter((p) => typeof p.startPos === 'number' && typeof p.endPos === 'number' && p.endPos > p.startPos)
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

function selectProp(prop) {
  activePropId.value = prop.propId
  const hitRel = stdRels.value.find((r) => (r.members || []).includes(prop.propId))
  activeRelationId.value = hitRel ? hitRel.relId : ''
}

onMounted(async () => {
  if (route.params.id) {
    await run(async () => {
      Object.assign(model, await client.get(`/teaching/materials/${route.params.id}`))
      tagText.value = (model.tags || []).join('，')
      captureSnapshot()
    })
  }
})

async function save() {
  await run(async () => {
    const payload = { ...model, tags: tagText.value.split(/[,，、]/).map(t => t.trim()).filter(Boolean) }
    const result = route.params.id
      ? await client.put(`/teaching/materials/${route.params.id}`, payload)
      : await client.post('/teaching/materials', payload)
    ElMessage.success('素材已保存')
    if (route.params.id) {
      Object.assign(model, result)
      tagText.value = (model.tags || []).join('，')
      captureSnapshot()
      editing.value = false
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
    files.forEach(f => body.append('files', f))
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
    const result = await client.post('/teaching/materials', { ...model, title: `${model.title}（副本）`, published: false, archived: false })
    router.push(`/teaching/materials/${result.id}`)
  })
}

async function openGold() {
  if (editing.value) await save()
  if (!route.params.id || error.value) return
  await run(async () => {
    const session = await client.post(`/teaching/materials/${route.params.id}/gold`)
    await router.push({ path: `/annotate/${session.taskId}/${session.dataId}`, query: { goldMaterial: route.params.id } })
  })
}

async function studied() {
  await run(async () => {
    await client.post(`/teaching/materials/${route.params.id}/study`)
    studiedDone.value = true
    ElMessage.success('已保存到学习记录')
  })
}
</script>

<template>
  <div class="teaching-page mat-page" v-loading="busy">
    <header class="teaching-heading">
      <div>
        <RouterLink class="mat-back-link" :to="teacher ? '/teaching/materials' : '/learning/cases'">
          <ArrowLeft :size="15" /> 返回案例库
        </RouterLink>
        <h1>{{ model.title || '新建案例' }}</h1>
        <p class="muted">{{ teacher ? '维护案例基本信息与标准论证结构，保存并公开后学生可透视精读或自选实训。' : '对照彩色标注卷宗与专业论证图谱理解裁判说理，或进入工作台开展自选实训。' }}</p>
      </div>
      <div class="teaching-actions">
        <template v-if="!editing && hasStandard">
          <el-button @click="router.push(workbenchRoute('XRAY'))">
            <Eye :size="15" style="margin-right: 5px" /> 说理透视镜
          </el-button>
          <el-button v-if="!teacher" type="primary" @click="router.push(workbenchRoute('ELEMENT_QUIZ'))">
            <Sparkles :size="15" style="margin-right: 5px" /> 自选闯关练习
          </el-button>
        </template>
        <el-button v-if="!teacher && model.body" :type="studiedDone ? 'success' : ''" plain :loading="busy" @click="studied">
          <CheckCircle2 :size="15" style="margin-right: 5px" /> {{ studiedDone ? '已记录学习' : '标记已学习' }}
        </el-button>
        <el-button v-if="canEdit && !editing" @click="editing = true">编辑基本信息</el-button>
        <el-button v-if="canEdit && route.params.id && model.body" type="primary" plain @click="openGold">在标注工作台编写标准答案</el-button>
        <el-button v-if="teacher && route.params.id" @click="copy">复制为我的案例</el-button>
        <el-button v-if="editing && canEdit" @click="cancelEdit">取消编辑</el-button>
        <el-button v-if="editing && canEdit" type="primary" :loading="busy" @click="save">保存素材</el-button>
      </div>
    </header>

    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>

    <!-- 教师编辑态 -->
    <template v-if="editing && canEdit">
      <section class="teaching-card">
        <el-form label-position="top">
          <div class="teaching-actions" style="margin-bottom: 12px">
            <input ref="fileInput" type="file" hidden multiple accept=".txt,.docx,.pdf,.zip" @change="importFile" />
            <el-button @click="fileInput.click()">解析并导入文书</el-button>
            <el-select v-if="parsed.length > 1" v-model="selectedFile" aria-label="选择解析文书" style="width:320px" @change="useFile">
              <el-option v-for="(p, i) in parsed" :key="i" :label="p.title" :value="i" />
            </el-select>
          </div>
          <el-form-item label="标题"><el-input v-model="model.title" maxlength="255" /></el-form-item>
          <el-form-item label="案号"><el-input v-model="model.caseNo" maxlength="128" /></el-form-item>
          <el-form-item label="文书标签（逗号分隔）"><el-input v-model="tagText" placeholder="合同解除，维修义务" /></el-form-item>
          <el-form-item label="正文">
            <el-input v-model="model.body" type="textarea" :rows="10" @change="model.standard = { propositions: [], relations: [] }; model.published = false" />
            <span class="muted">修改正文会清空本次编辑中的标准命题，避免位置错位；已有任务使用原发布快照。</span>
          </el-form-item>
          <div class="teaching-actions">
            <el-checkbox v-model="model.published">发布为可学习的示范案例</el-checkbox>
            <el-checkbox v-model="model.archived">归档素材</el-checkbox>
          </div>
          <p v-if="model.published" class="muted">示范学习会公开此案例的标准解构；教学任务发布时会提示这一点。</p>
        </el-form>
      </section>
      <ReasoningEditor v-if="model.body" v-model="model.standard" :body="model.body" mode="FULL_GRAPH" :readonly="false" />
    </template>

    <!-- 只读示范展示态：双栏彩色高亮原文 + 专业 ELK 论证图谱 -->
    <template v-else>
      <section class="teaching-card mat-meta-card">
        <div class="mat-meta-row">
          <div class="teaching-tags" style="margin: 0">
            <el-tag v-for="t in model.tags" :key="t">{{ t }}</el-tag>
            <el-tag v-if="model.caseNo" type="info" effect="plain">{{ model.caseNo }}</el-tag>
          </div>
          <span class="muted">
            标准版本 V{{ model.revision }} · {{ stdProps.length }} 命题 · {{ stdRels.length }} 关系 · {{ model.published ? '公开示范' : '未公开' }}{{ model.archived ? ' · 已归档' : '' }}
          </span>
        </div>
      </section>

      <div v-if="model.body" class="mat-split-grid">
        <section class="teaching-card mat-paper-card">
          <div class="teaching-heading">
            <h2>裁判文书示范标注卷宗</h2>
            <span class="muted">点击任意高亮命题可联动定位右侧论证图谱</span>
          </div>
          <article class="mat-paper">
            <template v-for="(seg, i) in paperSegments" :key="i">
              <span v-if="seg.type === 'plain'">{{ seg.text }}</span>
              <mark
                v-else
                class="mat-mark"
                :class="[toneClass(seg.prop.tag), { active: activePropId === seg.prop.propId }]"
                @click="selectProp(seg.prop)"
              >
                <sup class="mat-mark-badge">{{ seg.prop.propId }} · {{ formatTagName(seg.prop.tag) }}</sup>{{ seg.text }}
              </mark>
            </template>
          </article>
        </section>

        <section class="teaching-card mat-graph-card">
          <div class="teaching-heading">
            <h2>标准法律论证结构图谱</h2>
            <span class="muted">{{ stdProps.length }} 节点 · {{ stdRels.length }} 关系</span>
          </div>
          <div class="mat-graph-stage">
            <GraphCanvas
              :propositions="stdProps"
              :relations="stdRels"
              :active-relation-id="activeRelationId"
            />
          </div>
          <div v-if="stdRels.length" class="mat-rel-list">
            <div
              v-for="r in stdRels"
              :key="r.relId"
              class="mat-rel-item"
              :class="{ active: activeRelationId === r.relId }"
              @click="activeRelationId = activeRelationId === r.relId ? '' : r.relId"
            >
              <span class="mat-rel-id">{{ r.relId }}</span>
              <el-tag size="small" effect="plain">{{ r.type }} · {{ relationLabels[r.type] || r.type }}</el-tag>
              <span class="mat-rel-members">{{ (r.members || []).join(' → ') }}</span>
            </div>
          </div>
        </section>
      </div>
    </template>
  </div>
</template>

<style scoped>
.mat-back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: #0b57d0;
  text-decoration: none;
  margin-bottom: 6px;
}
.mat-meta-card {
  padding: 16px 22px;
}
.mat-meta-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.mat-split-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}
.mat-paper {
  white-space: pre-wrap;
  font-family: 'Noto Serif SC', 'Songti SC', 'SimSun', serif;
  font-size: 15.5px;
  line-height: 2.25;
  padding: 18px 20px;
  border-radius: 14px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  max-height: 68vh;
  overflow-y: auto;
}
.mat-mark {
  padding: 2px 4px;
  border-radius: 6px;
  cursor: pointer;
}
.mat-mark.active {
  box-shadow: 0 0 0 2px #1a73e8;
}
.mat-mark.tone-gm { background: #e8f0fe; color: #174ea6; }
.mat-mark.tone-sf { background: #e6f4ea; color: #137333; }
.mat-mark.tone-gf { background: #e4f7fb; color: #007b83; }
.mat-mark.tone-sm { background: #fef7e0; color: #b06000; }
.mat-mark.tone-empty { background: #f1f3f4; color: #3c4043; }
.mat-mark-badge {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
}
.mat-graph-stage {
  height: 390px;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  overflow: hidden;
}
.mat-rel-list {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 220px;
  overflow-y: auto;
}
.mat-rel-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-radius: 10px;
  border: 1px solid #e8eaed;
  background: #fafbfc;
  font-size: 13px;
  cursor: pointer;
}
.mat-rel-item.active {
  border-color: #1a73e8;
  background: #f0f6ff;
}
.mat-rel-id {
  font-weight: 700;
  color: #174ea6;
}
.mat-rel-members {
  color: #3c4043;
}
@media (max-width: 1000px) {
  .mat-split-grid {
    grid-template-columns: 1fr;
  }
}
</style>
