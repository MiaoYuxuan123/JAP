<template>
  <div class="wb-root" v-loading="loading">
    <!-- 顶部沉浸式实训导航栏 -->
    <header class="wb-topbar">
      <div class="wb-top-left">
        <button type="button" class="wb-back-btn" @click="goBack">
          <ArrowLeft :size="17" /> {{ route.params.assignmentId ? '返回任务' : '返回案例库' }}
        </button>
        <div class="wb-title-block">
          <span class="wb-case-code">{{ caseData.caseCode }} · {{ caseData.difficulty }}</span>
          <h1>{{ caseData.title }}</h1>
        </div>
      </div>

      <!-- 四模式即时切换器 -->
      <div v-if="!route.params.assignmentId" class="wb-mode-switcher" role="tablist" aria-label="实训模式切换">
        <button
          v-for="m in modes"
          :key="m.key"
          type="button"
          class="wb-mode-btn"
          :class="{ active: currentMode === m.key }"
          @click="switchMode(m.key)"
        >
          {{ m.label }}
        </button>
      </div>

      <div class="wb-top-right">
        <el-switch
          v-model="showPlainChinese"
          active-text="法学语义"
          inactive-text="专业代码"
          size="small"
        />
        <button type="button" class="mf-btn-outline" @click="dictDrawer = true">
          <BookOpen :size="15" /> 法源词典
        </button>
        <template v-if="currentMode !== 'XRAY'">
          <button type="button" class="wb-icon-btn" :disabled="!undoStack.length" title="撤回" @click="undo">
            <Undo2 :size="16" />
          </button>
          <button type="button" class="wb-icon-btn" :disabled="!redoStack.length" title="重做" @click="redo">
            <Redo2 :size="16" />
          </button>
          <button type="button" class="mf-btn-primary" :disabled="submitting" @click="openSubmitModal">
            <Sparkles :size="15" /> {{ route.params.assignmentId ? '提交作答' : '提交并对照专家图谱' }}
          </button>
        </template>
        <template v-else>
          <button type="button" class="mf-btn-primary" @click="switchMode('ELEMENT_QUIZ')">
            进入闯关实训 →
          </button>
        </template>
      </div>
    </header>

    <!-- 争议焦点与学习引导条 -->
    <section class="wb-context-bar">
      <div class="ctx-item">
        <strong>本案争议焦点：</strong>{{ caseData.disputeFocus }}
      </div>
      <div class="ctx-item goal">
        <strong>本轮训练脚手架：</strong>{{ currentModeHint }}
      </div>
    </section>

    <!-- XRAY 模式专属：三段论光谱滤镜栏 -->
    <div v-if="currentMode === 'XRAY'" class="xray-filter-bar">
      <span class="filter-title"><Sparkles :size="15" /> 说理透视滤镜：</span>
      <button
        v-for="f in xrayFilters"
        :key="f.key"
        type="button"
        class="xray-pill"
        :class="{ active: xrayLayer === f.key }"
        @click="setXrayFilter(f.key)"
      >
        {{ f.label }}
      </button>
      <span class="xray-tip">💡 点击原文中任意黄色/橙色「裁判结论(SM)」，右侧图谱将自动聚光追踪其完整上游三段论推理链！</span>
      <button v-if="spotlightPropId" type="button" class="clear-spot-btn" @click="clearSpotlight">
        清除聚光 ({{ spotlightPropId }}) ×
      </button>
    </div>

    <!-- 主体双栏工作台：左侧沉浸卷宗阅读器 + 右侧实时同步图谱与交互面板 -->
    <main class="wb-main-grid">
      <!-- 左栏：类纸张裁判文书卷宗 -->
      <section class="wb-paper-panel">
        <div class="paper-header">
          <div>
            <strong>裁判理由原文卷宗</strong>
            <span v-if="currentMode === 'FULL_GRAPH'" class="paper-hint">鼠标划选文句即可提取论证要素（自动按文序编号）</span>
            <span v-else-if="currentMode === 'ELEMENT_QUIZ'" class="paper-hint">点击高亮文句，在右侧为其判定法源或事实性质（已完成 {{ labeledCount }}/{{ propositions.length }}）</span>
            <span v-else class="paper-hint">点击任意高亮命题可在右侧论证图谱中联动定位</span>
          </div>
          <span class="case-no-badge">{{ caseData.caseNo }}</span>
        </div>

        <article
          ref="paperEl"
          class="legal-paper-body"
          @mouseup="onPaperMouseUp"
        >
          <template v-for="(seg, idx) in renderedSegments" :key="idx">
            <span v-if="seg.type === 'plain'" class="plain-seg" :class="{ dimmed: isDimmedPlain }">{{ seg.text }}</span>
            <mark
              v-else
              class="prop-mark"
              :class="[
                markToneClass(seg.prop.tag),
                {
                  selected: activePropId === seg.prop.propId,
                  dimmed: isPropDimmed(seg.prop),
                  unlabeled: !seg.prop.tag
                }
              ]"
              @click.stop="selectProp(seg.prop)"
            >
              <sup class="prop-badge">
                {{ seg.prop.propId }}
                <em v-if="seg.prop.tag">· {{ formatTag(seg.prop.tag) }}</em>
                <em v-else>· 待定性</em>
              </sup>{{ seg.text }}</mark>
          </template>
        </article>

        <!-- XRAY 模式专家导读卡 -->
        <div v-if="currentMode === 'XRAY' && caseData.teacherNote" class="expert-note-box">
          <strong>🎓 法学院教研室导读：</strong>{{ caseData.teacherNote }}
        </div>
      </section>

      <!-- 右栏：根据当前模式自适应呈现最清爽的工具与实时论证图谱 -->
      <section class="wb-right-panel">
        <!-- 模式 A：Lv.1 要素定性快筛卡片面板 -->
        <div v-if="currentMode === 'ELEMENT_QUIZ'" class="quiz-panel mf-card">
          <div class="quiz-progress-head">
            <strong>要素定性闯关进度：{{ labeledCount }} / {{ propositions.length }}</strong>
            <div class="quiz-nav-btns">
              <button type="button" class="mf-btn-outline" @click="stepActiveProp(-1)">← 上一句</button>
              <button type="button" class="mf-btn-outline" @click="stepActiveProp(1)">下一句 →</button>
            </div>
          </div>

          <div v-if="activeProp" class="active-prop-focus">
            <div class="ap-head">
              <span class="ap-id">{{ activeProp.propId }}</span>
              <span class="tag-pill" :class="markToneClass(activeProp.tag)">
                {{ activeProp.tag ? formatTagFull(activeProp.tag) : '请选择下方性质标签' }}
              </span>
            </div>
            <p class="ap-text">“{{ activeProp.text }}”</p>

            <div class="tag-groups">
              <div v-for="grp in tagGroups" :key="grp.groupTitle" class="tag-group-block">
                <span class="grp-title">{{ grp.groupTitle }}</span>
                <div class="grp-options">
                  <button
                    v-for="opt in grp.options"
                    :key="opt.code"
                    type="button"
                    class="tag-choice-btn"
                    :class="{ selected: activeProp.tag === opt.code }"
                    @click="assignTagToActive(opt.code, true)"
                  >
                    <strong>{{ showPlainChinese ? opt.name : opt.code }}</strong>
                    <small>{{ opt.hint }}</small>
                  </button>
                </div>
              </div>
            </div>
          </div>

          <!-- 底部紧凑总览芯片 -->
          <div class="prop-chips-grid">
            <button
              v-for="p in propositions"
              :key="p.propId"
              type="button"
              class="mini-prop-chip"
              :class="{ done: !!p.tag, current: activePropId === p.propId }"
              @click="selectProp(p)"
            >
              {{ p.propId }} {{ p.tag || '?' }}
            </button>
          </div>
        </div>

        <!-- 模式 B：XRAY / Lv.2 逻辑拼图 / Lv.3 全真解构 —— 顶部切换「实时论证图谱 / 逻辑关系积木器 / 要素清单」 -->
        <template v-else>
          <!-- 实时同步论证图画布（彻底取消手动刷新按钮，数据变更即刻自动布局渲染！） -->
          <div class="graph-stage-card mf-card">
            <div class="graph-stage-head">
              <div>
                <strong>实时法律论证结构图谱</strong>
                <span class="sub-hint">● 支持(S) &nbsp; ⊕ 组合(J)/匹配(M) &nbsp; ○ 反对(A)</span>
              </div>
              <div class="right-subtabs">
                <button
                  v-if="currentMode !== 'XRAY'"
                  type="button"
                  class="subtab-btn"
                  :class="{ active: builderTab === 'relation' }"
                  @click="builderTab = 'relation'"
                >
                  ＋ 搭建关系 ({{ relations.length }})
                </button>
                <button
                  type="button"
                  class="subtab-btn"
                  :class="{ active: builderTab === 'list' }"
                  @click="builderTab = 'list'"
                >
                  要素与关系表 ({{ propositions.length }})
                </button>
              </div>
            </div>

            <div class="graph-canvas-box">
              <GraphCanvas
                :propositions="propositions"
                :relations="relations"
                :active-relation-id="activeRelationId"
              />
            </div>
          </div>

          <!-- 下半区：点选式逻辑关系搭积木器（支持嵌套关系！）或清单管理 -->
          <div v-if="currentMode !== 'XRAY' && builderTab === 'relation'" class="builder-card mf-card">
            <div class="builder-head">
              <strong>点选式论证关系构建器（支持嵌套组合与涵摄）</strong>
              <span class="builder-preview">{{ draftPreviewText }}</span>
            </div>

            <!-- 第一步：选关系语义 -->
            <div class="rel-type-row">
              <button
                v-for="rt in relationTypes"
                :key="rt.code"
                type="button"
                class="rel-type-pill"
                :class="{ active: relDraft.type === rt.code }"
                @click="changeDraftRelType(rt.code)"
              >
                <b>{{ rt.symbol }} {{ showPlainChinese ? rt.label : rt.code }}</b>
                <small>{{ rt.tip }}</small>
              </button>
            </div>

            <!-- 第二步：点选参与该关系的要素或已有子关系（直观支持 M(R1, P2) / S(R2, P6)！） -->
            <div class="member-pick-area">
              <div class="pick-label">
                依次点击选择成员（已选：
                <span v-if="!relDraft.members.length" class="muted">尚未选择</span>
                <span v-for="(m, idx) in relDraft.members" :key="m" class="picked-token" @click="toggleDraftMember(m)">
                  {{ idx > 0 ? (relDraft.type === 'J' || relDraft.type === 'I' ? ' ＋ ' : ' ➔ ') : '' }}<b>{{ m }}</b> ×
                </span>
                ）：
              </div>
              <div class="pick-tokens">
                <button
                  v-for="p in propositions"
                  :key="p.propId"
                  type="button"
                  class="token-btn"
                  :class="[markToneClass(p.tag), { active: relDraft.members.includes(p.propId) }]"
                  :title="p.text"
                  @click="toggleDraftMember(p.propId)"
                >
                  {{ p.propId }} · {{ formatTag(p.tag) || '未定性' }}
                </button>
                <button
                  v-for="r in relations"
                  :key="r.relId"
                  type="button"
                  class="token-btn rel-token"
                  :class="{ active: relDraft.members.includes(r.relId) }"
                  :title="`嵌套引用子关系 ${r.expression}`"
                  @click="toggleDraftMember(r.relId)"
                >
                  🔗 {{ r.relId }}:{{ r.expression }}
                </button>
              </div>
            </div>

            <div class="builder-actions">
              <button type="button" class="mf-btn-outline" @click="relDraft.members = []">清空所选</button>
              <button type="button" class="mf-btn-primary" @click="addRelationFromDraft">
                添加关系并同步图谱
              </button>
            </div>

            <!-- 已建关系精简条 -->
            <div v-if="relations.length" class="rel-mini-list">
              <div
                v-for="r in relations"
                :key="r.relId"
                class="rel-mini-item"
                :class="{ active: activeRelationId === r.relId }"
                @click="activeRelationId = activeRelationId === r.relId ? '' : r.relId"
              >
                <span class="r-seq">{{ r.relId }}</span>
                <code>{{ r.expression }}</code>
                <span class="r-human">{{ humanizeRelation(r) }}</span>
                <button type="button" class="del-link" @click.stop="removeRelation(r.relId)">删除</button>
              </div>
            </div>
          </div>

          <!-- 要素与关系清单视图（XRAY 下默认展示完整标准解析列表） -->
          <div v-else class="builder-card mf-card list-mode-card">
            <div class="list-tabs-head">
              <strong>结构化命题与关系明细（点击高亮图谱与原文）</strong>
              <span v-if="currentMode === 'FULL_GRAPH' && activeProp" class="quick-retag">
                当前选中 {{ activeProp.propId }}：
                <el-select v-model="activeProp.tag" size="small" style="width: 150px" placeholder="修改性质">
                  <el-option v-for="opt in flatTagOptions" :key="opt.code" :label="`${opt.code} ${opt.name}`" :value="opt.code" />
                </el-select>
                <el-button link type="danger" @click="removeProposition(activeProp.propId)">删除要素</el-button>
              </span>
            </div>
            <div class="compact-scroll">
              <div
                v-for="p in propositions"
                :key="p.propId"
                class="compact-prop-row"
                :class="{ active: activePropId === p.propId }"
                @click="selectProp(p)"
              >
                <b>{{ p.propId }}</b>
                <span class="tag-pill" :class="markToneClass(p.tag)">{{ formatTag(p.tag) || '未标' }}</span>
                <span class="cp-text">{{ p.text }}</span>
              </div>
              <div
                v-for="r in relations"
                :key="r.relId"
                class="compact-rel-row"
                :class="{ active: activeRelationId === r.relId }"
                @click="activeRelationId = activeRelationId === r.relId ? '' : r.relId"
              >
                <b>{{ r.relId }}</b>
                <code>{{ r.expression }}</code>
                <span class="cp-text">{{ humanizeRelation(r) }}</span>
                <button v-if="currentMode !== 'XRAY'" type="button" class="del-link" @click.stop="removeRelation(r.relId)">删除</button>
              </div>
            </div>
          </div>
        </template>
      </section>
    </main>

    <!-- Lv.3 划词悬浮定性菜单 -->
    <div
      v-if="selectionPopover.visible"
      class="selection-popover"
      :style="{ left: `${selectionPopover.x}px`, top: `${selectionPopover.y}px` }"
    >
      <div class="pop-head">
        <span>提取为新要素并选择法律性质：</span>
        <button type="button" @click="selectionPopover.visible = false">×</button>
      </div>
      <div class="pop-grid">
        <button
          v-for="opt in flatTagOptions"
          :key="opt.code"
          type="button"
          class="pop-tag-btn"
          @click="confirmTextSelection(opt.code)"
        >
          <b>{{ opt.code }}</b> {{ opt.name }}
        </button>
      </div>
    </div>

    <!-- 提交自评反思弹窗 -->
    <el-dialog v-model="submitModalVisible" title="提交实训作品并生成专家四色对标报告" width="500px">
      <p style="margin-top: 0; color: #475569; font-size: 13.5px; line-height: 1.6">
        当前已标记 <b>{{ labeledCount }}</b> 个命题要素、构建 <b>{{ relations.length }}</b> 条逻辑关系。提交后系统将立即对照南京大学法学院标准标注图谱生成<strong>绿/红/黄/灰四色差异诊断</strong>。
      </p>
      <el-form label-position="top">
        <el-form-item label="简短复盘或存疑记录（选填，培养元认知反思习惯）">
          <el-input
            v-model="reflectionNote"
            type="textarea"
            :rows="3"
            placeholder="例如：本案中我对第②句属于法条复述(GM-L)还是法律解释(GM-I)不太确定…"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitModalVisible = false">返回继续检查</el-button>
        <el-button type="primary" :loading="submitting" @click="submitAttemptNow">立即提交并对标 →</el-button>
      </template>
    </el-dialog>

    <!-- 活体法源词典侧边抽屉 -->
    <el-drawer v-model="dictDrawer" title="法学院标签规范与真实文书活体正例" size="420px">
      <div class="drawer-dict-list">
        <div v-for="d in caseData.tagDictionary || []" :key="d.code" class="drawer-dict-card">
          <div style="display: flex; justify-content: space-between; margin-bottom: 6px">
            <span class="tag-pill" :class="markToneClass(d.code)">{{ d.code }} · {{ d.name }}</span>
            <small style="color: #64748b">{{ d.roleLabel }}</small>
          </div>
          <p style="margin: 0 0 6px; font-size: 13px; color: #334155">{{ d.definition }}</p>
          <div style="font-size: 12px; color: #1d4ed8; margin-bottom: 6px">标志词：{{ d.cueWords }}</div>
          <div v-for="(ex, i) in d.examples || []" :key="i" class="drawer-ex">
            “{{ ex.text }}” <span>——《{{ ex.sourceCase }}》</span>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, BookOpen, Redo2, Sparkles, Undo2 } from 'lucide-vue-next'
import client from '../../api/client'
import GraphCanvas from '../../components/GraphCanvas.vue'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const submitting = ref(false)
const showPlainChinese = ref(true)
const dictDrawer = ref(false)
const submitModalVisible = ref(false)
const reflectionNote = ref('')

const caseData = ref({})
const propositions = ref([])
const relations = ref([])
const activePropId = ref('')
const activeRelationId = ref('')
const builderTab = ref('relation')

const undoStack = ref([])
const redoStack = ref([])

// XRAY 透视滤镜与结论溯源聚光状态
const xrayLayer = ref('ALL')
const spotlightPropId = ref('')

const selectionPopover = reactive({
  visible: false,
  x: 0,
  y: 0,
  startPos: 0,
  endPos: 0,
  text: ''
})

const relDraft = reactive({
  type: 'S',
  members: []
})

const modes = [
  { key: 'XRAY', label: '👁 说理透视镜' },
  { key: 'ELEMENT_QUIZ', label: 'Lv.1 要素定性' },
  { key: 'RELATION_PUZZLE', label: 'Lv.2 逻辑拼图' },
  { key: 'FULL_GRAPH', label: 'Lv.3 独立解构' }
]

const xrayFilters = [
  { key: 'ALL', label: '全部要素显影' },
  { key: 'GM', label: '仅看大前提（GM 规范）' },
  { key: 'FACT', label: '仅看小前提（SF/GF 事实）' },
  { key: 'SM', label: '仅看裁判结论（SM 定性）' }
]

const tagGroups = [
  {
    groupTitle: '一、大前提 · 一般规范基石（GM）',
    options: [
      { code: 'GM-L', name: '法律条文', hint: '成文法条直接引用或复述' },
      { code: 'GM-I', name: '法律解释', hint: '司法解释或法官对条文的推演阐释' },
      { code: 'GM-C', name: '合同及解释', hint: '双方合同条款约定或解释' },
      { code: 'GM-M', name: '道德与公序良俗', hint: '诚实信用、公平原则等价值判断' },
      { code: 'GM-O', name: '其他规范判断', hint: '公司章程、政府批复、政策规章' }
    ]
  },
  {
    groupTitle: '二、小前提 · 案件事实与经验（SF / GF）',
    options: [
      { code: 'SF', name: '个别事实判断', hint: '本案查明的具体行为、证据或诉辩主张' },
      { code: 'GF', name: '一般事实判断', hint: '社会常识、交易经验法则' }
    ]
  },
  {
    groupTitle: '三、裁判结论 · 本案规范评价（SM）',
    options: [
      { code: 'SM', name: '个别规范判断', hint: '构成违约、系劳动关系、本院不予支持等定性结论' }
    ]
  }
]

const flatTagOptions = tagGroups.flatMap((g) => g.options)

const relationTypes = [
  { code: 'J', symbol: '⊕', label: '组合合取', tip: '多前提共同成立（可多选）' },
  { code: 'M', symbol: '⊕→', label: '要件涵摄', tip: '事实/组合 ➔ 匹配规范' },
  { code: 'S', symbol: '●→', label: '支持推导', tip: '理由/匹配 ➔ 支持结论' },
  { code: 'A', symbol: '○→', label: '反对驳斥', tip: '反驳依据 ➔ 否定对象' },
  { code: 'I', symbol: '＝', label: '语义同一', tip: '前后重述同一判断' }
]

const assignmentMode = ref('')
const currentMode = computed(() => {
  if (route.params.assignmentId) return String(assignmentMode.value || route.query.mode || 'FULL_GRAPH').toUpperCase()
  return String(route.query.mode || 'XRAY').toUpperCase()
})

const currentModeHint = computed(() => {
  return {
    XRAY: '已加载法学院标准标注与论证图谱。使用上方滤镜观察大前提与小前提分布，点击结论句可逆向追踪法官推理链。',
    ELEMENT_QUIZ: '系统已为你切分好核心文句，请专注判断每句话属于成文法条(GM-L)、法律解释(GM-I)、个案事实(SF)还是裁判结论(SM)。',
    RELATION_PUZZLE: '核心要素与标签已就绪！请在右侧使用「组合(J) → 匹配(M) → 支持(S) / 反对(A)」还原法官的论证拓扑图。',
    FULL_GRAPH: '全真独立解构模式：在左侧原文划选文句提取要素，并在右侧构建完整三段论论证图，提交后对照法学院标准图谱。'
  }[currentMode.value]
})

const activeProp = computed(() => propositions.value.find((p) => p.propId === activePropId.value) || propositions.value[0] || null)

const labeledCount = computed(() => propositions.value.filter((p) => Boolean(p.tag)).length)

function snapshotState() {
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  if (undoStack.value.length > 30) undoStack.value.shift()
  redoStack.value = []
}

function undo() {
  if (!undoStack.value.length) return
  redoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const prev = JSON.parse(undoStack.value.pop())
  propositions.value = prev.propositions
  relations.value = prev.relations
}

function redo() {
  if (!redoStack.value.length) return
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const next = JSON.parse(redoStack.value.pop())
  propositions.value = next.propositions
  relations.value = next.relations
}

// 计算结论溯源聚光灯命中的上游要素集合
const spotlightPropSet = computed(() => {
  if (!spotlightPropId.value) return null
  const keepProps = new Set([spotlightPropId.value])
  const relById = new Map(relations.value.map((r) => [r.relId, r]))

  // 找到所有指向 targetId 的关系并递归向上收集叶子命题
  function collectLeaves(memberId, seen = new Set()) {
    if (seen.has(memberId)) return
    seen.add(memberId)
    if (memberId.startsWith('P')) {
      keepProps.add(memberId)
      return
    }
    const r = relById.get(memberId)
    if (r) {
      ;(r.members || []).forEach((m) => collectLeaves(m, seen))
    }
  }

  let changed = true
  const visitedRel = new Set()
  while (changed) {
    changed = false
    for (const r of relations.value) {
      if (visitedRel.has(r.relId)) continue
      const mems = r.members || []
      if (mems.length >= 2) {
        const target = mems[mems.length - 1]
        if (keepProps.has(target) || visitedRel.has(target)) {
          visitedRel.add(r.relId)
          mems.forEach((m) => collectLeaves(m))
          if (!activeRelationId.value) activeRelationId.value = r.relId
          changed = true
        }
      }
    }
  }
  return keepProps
})

const isDimmedPlain = computed(() => currentMode.value === 'XRAY' && (xrayLayer.value !== 'ALL' || Boolean(spotlightPropId.value)))

function isPropDimmed(prop) {
  if (currentMode.value !== 'XRAY') return false
  if (spotlightPropSet.value && !spotlightPropSet.value.has(prop.propId)) return true
  if (xrayLayer.value === 'GM') return !String(prop.tag || '').startsWith('GM')
  if (xrayLayer.value === 'FACT') return !['SF', 'GF'].includes(prop.tag)
  if (xrayLayer.value === 'SM') return prop.tag !== 'SM'
  return false
}

function setXrayFilter(key) {
  xrayLayer.value = key
  spotlightPropId.value = ''
  activeRelationId.value = ''
}

function clearSpotlight() {
  spotlightPropId.value = ''
  activeRelationId.value = ''
}

const renderedSegments = computed(() => {
  const text = caseData.value.cleanText || ''
  if (!text) return []
  const sorted = [...propositions.value]
    .filter((p) => typeof p.startPos === 'number' && typeof p.endPos === 'number' && p.endPos > p.startPos)
    .sort((a, b) => a.startPos - b.startPos)

  const out = []
  let cursor = 0
  for (const p of sorted) {
    const start = Math.max(cursor, Math.min(text.length, p.startPos))
    const end = Math.max(start, Math.min(text.length, p.endPos))
    if (start > cursor) {
      out.push({ type: 'plain', text: text.slice(cursor, start) })
    }
    if (end > start) {
      out.push({ type: 'prop', text: text.slice(start, end), prop: p })
    }
    cursor = end
  }
  if (cursor < text.length) {
    out.push({ type: 'plain', text: text.slice(cursor) })
  }
  return out
})

function formatTag(code) {
  if (!code) return ''
  if (!showPlainChinese.value) return code
  const found = flatTagOptions.find((o) => o.code === code)
  return found ? found.name : code
}

function formatTagFull(code) {
  const found = flatTagOptions.find((o) => o.code === code)
  return found ? `${found.code} · ${found.name}` : code
}

function markToneClass(tag) {
  if (!tag) return 'tag-empty'
  if (tag.startsWith('GM')) return 'tag-gm'
  if (tag === 'SF') return 'tag-sf'
  if (tag === 'GF') return 'tag-gf'
  return 'tag-sm'
}

function selectProp(prop) {
  activePropId.value = prop.propId
  if (currentMode.value === 'XRAY') {
    // 若在透视模式下点击结论或任意命题，自动触发其上游推理链聚光追踪
    spotlightPropId.value = spotlightPropId.value === prop.propId ? '' : prop.propId
    const hitRel = relations.value.find((r) => (r.members || []).includes(prop.propId))
    activeRelationId.value = hitRel ? hitRel.relId : ''
  }
}

function stepActiveProp(delta) {
  if (!propositions.value.length) return
  const idx = propositions.value.findIndex((p) => p.propId === activePropId.value)
  const next = (idx + delta + propositions.value.length) % propositions.value.length
  activePropId.value = propositions.value[next].propId
}

function assignTagToActive(code, autoAdvance = false) {
  if (!activeProp.value) return
  snapshotState()
  activeProp.value.tag = code
  if (autoAdvance) {
    const nextUnlabeled = propositions.value.find((p) => !p.tag)
    if (nextUnlabeled) activePropId.value = nextUnlabeled.propId
  }
}

// Lv.3 原文划词创建新命题要素（基于字符精确偏移）
const paperEl = ref(null)
function onPaperMouseUp(event) {
  if (currentMode.value !== 'FULL_GRAPH') return
  const sel = window.getSelection()
  if (!sel || sel.isCollapsed || !paperEl.value) {
    selectionPopover.visible = false
    return
  }
  const range = sel.getRangeAt(0)
  if (!paperEl.value.contains(range.commonAncestorContainer)) return

  // 计算相对于纯文本卷宗的字符偏移（忽略上标徽章文字！）
  const offsetRange = computeCleanTextRange(paperEl.value, range)
  if (!offsetRange || offsetRange.endPos - offsetRange.startPos < 2) {
    selectionPopover.visible = false
    return
  }

  // 检查是否与已有要素重叠
  const overlap = propositions.value.some(
    (p) => Math.max(p.startPos, offsetRange.startPos) < Math.min(p.endPos, offsetRange.endPos)
  )
  if (overlap) {
    ElMessage.warning('所选范围与已有论证要素重叠，请先删除或避开已有片段')
    sel.removeAllRanges()
    return
  }

  selectionPopover.startPos = offsetRange.startPos
  selectionPopover.endPos = offsetRange.endPos
  selectionPopover.text = (caseData.value.cleanText || '').slice(offsetRange.startPos, offsetRange.endPos)
  selectionPopover.x = Math.min(window.innerWidth - 340, Math.max(20, event.clientX - 120))
  selectionPopover.y = Math.min(window.innerHeight - 240, Math.max(70, event.clientY + 12))
  selectionPopover.visible = true
}

function computeCleanTextRange(root, domRange) {
  let charIndex = 0
  let startPos = -1
  let endPos = -1

  function walk(node) {
    if (node.nodeType === Node.ELEMENT_NODE && node.classList?.contains('prop-badge')) {
      return
    }
    if (node.nodeType === Node.TEXT_NODE) {
      const len = node.nodeValue.length
      if (node === domRange.startContainer) {
        startPos = charIndex + domRange.startOffset
      }
      if (node === domRange.endContainer) {
        endPos = charIndex + domRange.endOffset
      }
      charIndex += len
      return
    }
    for (const child of node.childNodes) {
      walk(child)
    }
  }
  walk(root)
  if (startPos < 0 || endPos <= startPos) return null
  // 自动去除首尾标点空白
  const full = caseData.value.cleanText || ''
  while (startPos < endPos && /[\s，。；、：]/.test(full[startPos])) startPos++
  while (endPos > startPos && /[\s，。；、：]/.test(full[endPos - 1])) endPos--
  return endPos > startPos ? { startPos, endPos } : null
}

function confirmTextSelection(tagCode) {
  snapshotState()
  const nextList = [
    ...propositions.value,
    {
      propId: 'TEMP',
      startPos: selectionPopover.startPos,
      endPos: selectionPopover.endPos,
      text: selectionPopover.text,
      tag: tagCode
    }
  ].sort((a, b) => a.startPos - b.startPos)

  // 按原文顺序自动重排 P1..Pn 并同步修正关系中的引用 ID
  const idMap = new Map()
  nextList.forEach((p, i) => {
    const newId = `P${i + 1}`
    if (p.propId !== 'TEMP') idMap.set(p.propId, newId)
    p.propId = newId
    p.sequenceNo = i + 1
  })
  relations.value.forEach((r) => {
    r.members = (r.members || []).map((m) => idMap.get(m) || m)
    r.expression = `${r.type}(${r.members.join(', ')})`
  })

  propositions.value = nextList
  selectionPopover.visible = false
  window.getSelection()?.removeAllRanges()
}

function removeProposition(propId) {
  snapshotState()
  propositions.value = propositions.value.filter((p) => p.propId !== propId)
  relations.value = relations.value.filter((r) => !(r.members || []).includes(propId))
  if (activePropId.value === propId) {
    activePropId.value = propositions.value[0]?.propId || ''
  }
}

// 关系构建器逻辑
function changeDraftRelType(code) {
  relDraft.type = code
  if (code !== 'J' && code !== 'I' && relDraft.members.length > 2) {
    relDraft.members = relDraft.members.slice(0, 2)
  }
}

function toggleDraftMember(id) {
  const idx = relDraft.members.indexOf(id)
  if (idx >= 0) {
    relDraft.members.splice(idx, 1)
    return
  }
  if (relDraft.type !== 'J' && relDraft.type !== 'I' && relDraft.members.length >= 2) {
    relDraft.members.splice(1, 1, id)
  } else {
    relDraft.members.push(id)
  }
}

const draftPreviewText = computed(() => {
  const m = relDraft.members
  if (!m.length) return '请先选择关系类型，再依次点选下方要素或子关系芯片'
  if (relDraft.type === 'J') return `将 [${m.join(' + ')}] 组合成共同前提 ⊕`
  if (relDraft.type === 'M') return m.length < 2 ? `已选小前提 ${m[0]}，请再点击目标大前提(GM)` : `将 ${m[0]} 涵摄匹配至规范 ${m[1]}`
  if (relDraft.type === 'A') return m.length < 2 ? `已选反驳理由 ${m[0]}，请再点击被反驳对象` : `用 ${m[0]} 反驳否定 ${m[1]}`
  if (relDraft.type === 'I') return `标记 [${m.join(' = ')}] 为语义同一判断`
  return m.length < 2 ? `已选理由 ${m[0]}，请再点击被支持的结论` : `由理由 ${m[0]} 支持推导出结论 ${m[1]}`
})

function addRelationFromDraft() {
  if (relDraft.members.length < 2) {
    ElMessage.warning('请至少选择 2 个要素或子关系成员')
    return
  }
  const expr = `${relDraft.type}(${relDraft.members.join(', ')})`
  if (relations.value.some((r) => r.expression === expr)) {
    ElMessage.info('该逻辑关系已存在')
    return
  }
  snapshotState()
  const relId = `R${relations.value.length + 1}`
  relations.value.push({
    relId,
    sequenceNo: relations.value.length + 1,
    type: relDraft.type,
    relationType: relDraft.type,
    members: [...relDraft.members],
    source: relDraft.members[0],
    target: relDraft.members[1],
    expression: expr,
    formula: expr
  })
  activeRelationId.value = relId
  relDraft.members = []
}

function removeRelation(relId) {
  snapshotState()
  relations.value = relations.value.filter((r) => r.relId !== relId && !(r.members || []).includes(relId))
  relations.value.forEach((r, idx) => {
    r.sequenceNo = idx + 1
  })
  if (activeRelationId.value === relId) activeRelationId.value = ''
}

function humanizeRelation(r) {
  const m = r.members || []
  const map = {
    J: `${m.join(' 与 ')} 共同合取`,
    M: `${m[0]} 涵摄匹配规范 ${m[1]}`,
    S: `${m[0]} 支持结论 ${m[1]}`,
    A: `${m[0]} 反驳否定 ${m[1]}`,
    I: `${m.join(' 与 ')} 语义同一`
  }
  return map[r.type] || r.expression
}

function switchMode(nextMode) {
  if (route.params.assignmentId) return
  router.replace({ path: `/learn/workbench/${route.params.caseCode}`, query: { ...route.query, mode: nextMode } })
}

function goBack() {
  if (route.params.assignmentId) { router.push('/learning/tasks'); return }
  router.push('/learning/cases')
}

const hydrating = ref(false)
let draftTimer = null
async function loadCase() {
  loading.value = true
  hydrating.value = true
  spotlightPropId.value = ''
  activeRelationId.value = ''
  undoStack.value = []
  redoStack.value = []
  try {
    if (route.params.assignmentId) {
      const data = await client.get(`/teaching/assignments/${route.params.assignmentId}/cases/${route.params.caseId}`)
      assignmentMode.value = data.lockedMode || 'FULL_GRAPH'
      caseData.value = data
      const draft = data.draft
      propositions.value = (draft?.propositions?.length || draft?.relations?.length) ? (draft.propositions || []) : (data.propositions || [])
      relations.value = (draft?.propositions?.length || draft?.relations?.length) ? (draft.relations || []) : (data.relations || [])
      activePropId.value = propositions.value[0]?.propId || ''
      builderTab.value = currentMode.value === 'XRAY' ? 'list' : 'relation'
      return
    }
    const code = route.params.caseCode
    const res = await client.get(`/training/cases/${code}`, { params: { mode: currentMode.value } })
    const data = res?.caseCode ? res : (res?.data?.data || res?.data || {})
    caseData.value = data

    // 检查是否是从诊断报告页点击「带草稿二次订正」跳转过来的
    const reviseCache = sessionStorage.getItem(`mingfa-revise-${code}`)
    if (reviseCache && currentMode.value !== 'XRAY') {
      const parsed = JSON.parse(reviseCache)
      sessionStorage.removeItem(`mingfa-revise-${code}`)
      propositions.value = parsed.propositions || []
      relations.value = parsed.relations || []
      ElMessage.success('已载入你上次提交的草稿，请对照刚才的四色诊断完成订正！')
    } else {
      propositions.value = (data.propositions || []).map((p) => ({ ...p }))
      relations.value = (data.relations || []).map((r) => ({ ...r }))
    }

    activePropId.value = propositions.value[0]?.propId || ''
    builderTab.value = currentMode.value === 'XRAY' ? 'list' : 'relation'
  } finally {
    loading.value = false
    hydrating.value = false
  }
}

function openSubmitModal() {
  if (!propositions.value.length) {
    ElMessage.warning('请先至少提取并标注 1 个命题要素再提交')
    return
  }
  submitModalVisible.value = true
}

async function submitAttemptNow() {
  submitting.value = true
  try {
    if (route.params.assignmentId) {
      const res = await client.post(`/teaching/assignments/${route.params.assignmentId}/cases/${route.params.caseId}/submissions`, {
        requestKey: crypto.randomUUID(),
        propositions: propositions.value,
        relations: relations.value
      })
      submitModalVisible.value = false
      ElMessage.success('已提交，可以查看批改结果')
      router.push(`/learning/submissions/${res.id}`)
      return
    }
    const payload = {
      caseCode: caseData.value.caseCode,
      taskId: route.query.taskId ? Number(route.query.taskId) : null,
      trainingMode: currentMode.value,
      propositions: propositions.value,
      relations: relations.value,
      reflectionNote: reflectionNote.value
    }
    const res = await client.post('/training/attempts', payload)
    const report = res?.attemptId ? res : (res?.data?.data || res?.data)
    submitModalVisible.value = false
    ElMessage.success('已完成法学院专家图谱比对诊断！')
    router.push(`/learn/report/${report.attemptId}`)
  } finally {
    submitting.value = false
  }
}

watch([propositions, relations], () => {
  if (!route.params.assignmentId || hydrating.value || loading.value) return
  clearTimeout(draftTimer)
  draftTimer = setTimeout(() => {
    client.put(`/teaching/assignments/${route.params.assignmentId}/cases/${route.params.caseId}/draft`, {
      propositions: propositions.value,
      relations: relations.value
    }).catch(() => {})
  }, 800)
}, { deep: true })
watch(() => [route.params.caseCode, route.params.assignmentId, route.params.caseId, route.query.mode], loadCase, { immediate: true })
</script>

<style scoped>
.wb-root {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--mf-bg);
}
.wb-topbar {
  height: 62px;
  padding: 0 22px;
  background: #ffffff;
  border-bottom: 1px solid var(--mf-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  position: sticky;
  top: 0;
  z-index: 30;
}
.wb-top-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}
.wb-back-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  border: 1px solid var(--mf-border);
  background: #f8fbff;
  color: var(--mf-navy);
  border-radius: 9px;
  padding: 7px 12px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}
.wb-case-code {
  font-size: 11px;
  font-weight: 700;
  color: #1769f5;
  display: block;
}
.wb-title-block h1 {
  margin: 0;
  font-size: 16.5px;
  color: var(--mf-navy);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 320px;
}

.wb-mode-switcher {
  display: flex;
  gap: 4px;
  background: #edf3fc;
  padding: 4px;
  border-radius: 10px;
}
.wb-mode-btn {
  border: 0;
  background: transparent;
  padding: 6px 12px;
  border-radius: 7px;
  font-size: 12.5px;
  font-weight: 700;
  color: #475b7c;
  cursor: pointer;
}
.wb-mode-btn.active {
  background: #101d43;
  color: #fff;
}

.wb-top-right {
  display: flex;
  align-items: center;
  gap: 8px;
}
.wb-icon-btn {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  border: 1px solid var(--mf-border);
  background: #fff;
  display: grid;
  place-items: center;
  cursor: pointer;
  color: var(--mf-navy);
}
.wb-icon-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.wb-context-bar {
  background: #eef4ff;
  border-bottom: 1px solid #d7e5fb;
  padding: 9px 24px;
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  font-size: 13px;
  color: #243b63;
}
.wb-context-bar .goal {
  color: #0f4ec2;
}

.xray-filter-bar {
  background: #101d43;
  color: #e2ecff;
  padding: 8px 24px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 12.5px;
}
.filter-title {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-weight: 700;
  color: #93c5fd;
}
.xray-pill {
  border: 1px solid rgba(255, 255, 255, 0.2);
  background: rgba(255, 255, 255, 0.08);
  color: #fff;
  padding: 4px 11px;
  border-radius: 999px;
  font-size: 12px;
  cursor: pointer;
}
.xray-pill.active {
  background: #2563eb;
  border-color: #60a5fa;
  font-weight: 700;
}
.xray-tip {
  margin-left: auto;
  color: #cbd5e1;
  font-size: 12px;
}
.clear-spot-btn {
  border: 0;
  border-radius: 99px;
  background: #f59e0b;
  color: #fff;
  padding: 3px 10px;
  font-size: 12px;
  font-weight: 700;
  cursor: pointer;
}

.wb-main-grid {
  flex: 1;
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(420px, 0.95fr);
  gap: 18px;
  padding: 18px 22px 26px;
  align-items: start;
}

.wb-paper-panel {
  background: #ffffff;
  border: 1px solid var(--mf-border);
  border-radius: 16px;
  box-shadow: var(--mf-shadow-sm);
  padding: 22px 28px;
  max-height: calc(100vh - 155px);
  overflow-y: auto;
}
.paper-header {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  padding-bottom: 14px;
  margin-bottom: 16px;
  border-bottom: 1px solid #edf2fa;
}
.paper-header strong {
  font-size: 16px;
  color: var(--mf-navy);
  margin-right: 10px;
}
.paper-hint {
  font-size: 12.5px;
  color: #2563eb;
}
.case-no-badge {
  font-size: 12px;
  color: var(--mf-muted);
}

.legal-paper-body {
  font-family: "Songti SC", "STSong", "SimSun", serif;
  font-size: 17.5px;
  line-height: 2.15;
  color: #1e293b;
  white-space: pre-wrap;
  letter-spacing: 0.01em;
}
.plain-seg.dimmed {
  opacity: 0.32;
}
.prop-mark {
  background: #f1f6fe;
  color: inherit;
  padding: 2px 4px;
  border-radius: 5px;
  border-bottom: 2px solid #93c5fd;
  cursor: pointer;
  transition: all 0.15s ease;
}
.prop-mark.tag-gm {
  background: rgba(37, 99, 235, 0.09);
  border-bottom-color: #2563eb;
}
.prop-mark.tag-sf,
.prop-mark.tag-gf {
  background: rgba(5, 150, 105, 0.09);
  border-bottom-color: #059669;
}
.prop-mark.tag-sm {
  background: rgba(217, 119, 6, 0.12);
  border-bottom-color: #d97706;
}
.prop-mark.unlabeled {
  background: #fef9c3;
  border-bottom: 2px dashed #ca8a04;
}
.prop-mark.selected {
  box-shadow: 0 0 0 2px #1769f5;
  background: rgba(23, 105, 245, 0.16);
}
.prop-mark.dimmed {
  opacity: 0.2;
  filter: grayscale(0.8);
}
.prop-badge {
  font-family: system-ui, sans-serif;
  font-size: 11px;
  font-weight: 800;
  color: #1e40af;
  background: #ffffff;
  border: 1px solid #cbd5e1;
  border-radius: 99px;
  padding: 0 6px;
  margin-right: 3px;
  vertical-align: 2px;
  user-select: none;
}
.prop-badge em {
  font-style: normal;
  font-weight: 600;
}

.expert-note-box {
  margin-top: 20px;
  padding: 13px 16px;
  border-radius: 12px;
  background: #f5f9ff;
  border-left: 4px solid #1769f5;
  font-size: 13.5px;
  line-height: 1.65;
  color: #243b63;
}

/* 右栏布局 */
.wb-right-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: calc(100vh - 155px);
  overflow-y: auto;
}
.quiz-progress-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14px;
}
.quiz-nav-btns {
  display: flex;
  gap: 8px;
}
.active-prop-focus {
  padding: 14px;
  border-radius: 12px;
  background: #f8fbff;
  border: 1px solid #dbe7f8;
}
.ap-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.ap-id {
  font-weight: 800;
  font-size: 16px;
  color: var(--mf-navy);
}
.ap-text {
  margin: 0 0 14px;
  font-size: 15px;
  line-height: 1.65;
  color: #1e293b;
  font-weight: 600;
}
.tag-groups {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.grp-title {
  display: block;
  font-size: 12px;
  font-weight: 700;
  color: var(--mf-muted);
  margin-bottom: 6px;
}
.grp-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.tag-choice-btn {
  text-align: left;
  padding: 9px 11px;
  border-radius: 10px;
  border: 1px solid #d5e2f4;
  background: #fff;
  cursor: pointer;
  transition: all 0.14s ease;
}
.tag-choice-btn:hover {
  border-color: #1769f5;
  background: #f2f7ff;
}
.tag-choice-btn.selected {
  border-color: #1769f5;
  background: #e7f0ff;
  box-shadow: inset 0 0 0 1px #1769f5;
}
.tag-choice-btn strong {
  display: block;
  font-size: 13.5px;
  color: var(--mf-navy);
}
.tag-choice-btn small {
  font-size: 11.5px;
  color: #64748b;
}
.prop-chips-grid {
  margin-top: 14px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.mini-prop-chip {
  border: 1px solid #dbe4f0;
  background: #f8fafc;
  border-radius: 7px;
  padding: 4px 9px;
  font-size: 12px;
  cursor: pointer;
}
.mini-prop-chip.done {
  background: #ecfdf5;
  border-color: #a7f3d0;
  color: #047857;
  font-weight: 700;
}
.mini-prop-chip.current {
  box-shadow: 0 0 0 2px #1769f5;
}

.graph-stage-card {
  padding: 14px 16px;
}
.graph-stage-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.sub-hint {
  display: block;
  font-size: 11.5px;
  color: var(--mf-muted);
}
.right-subtabs {
  display: flex;
  gap: 6px;
}
.subtab-btn {
  border: 1px solid #d5e2f4;
  background: #f8fbff;
  border-radius: 8px;
  padding: 5px 10px;
  font-size: 12px;
  font-weight: 700;
  color: #36507d;
  cursor: pointer;
}
.subtab-btn.active {
  background: #1769f5;
  border-color: #1769f5;
  color: #fff;
}
.graph-canvas-box {
  height: 320px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid #e5edf8;
  background: #fafcff;
}

.builder-card {
  padding: 14px 16px;
}
.builder-head {
  margin-bottom: 10px;
}
.builder-preview {
  display: block;
  font-size: 12.5px;
  color: #1d4ed8;
  margin-top: 3px;
}
.rel-type-row {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
  margin-bottom: 10px;
}
.rel-type-pill {
  padding: 7px 6px;
  border-radius: 8px;
  border: 1px solid #dbe5f3;
  background: #fff;
  cursor: pointer;
  text-align: center;
}
.rel-type-pill.active {
  background: #eaf2ff;
  border-color: #1769f5;
  color: #0f4ec2;
}
.rel-type-pill b {
  display: block;
  font-size: 12.5px;
}
.rel-type-pill small {
  font-size: 10.5px;
  color: #64748b;
}

.pick-label {
  font-size: 12.5px;
  margin-bottom: 7px;
  color: #334155;
}
.picked-token {
  color: #1769f5;
  cursor: pointer;
}
.pick-tokens {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  max-height: 115px;
  overflow-y: auto;
  padding: 6px;
  background: #f8fbff;
  border-radius: 8px;
  border: 1px solid #e4edf9;
}
.token-btn {
  border: 1px solid #cbd5e1;
  background: #fff;
  border-radius: 6px;
  padding: 4px 8px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.token-btn.active {
  box-shadow: 0 0 0 2px #1769f5;
}
.token-btn.rel-token {
  background: #f3e8ff;
  border-color: #d8b4fe;
  color: #6b21a8;
}
.builder-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 10px;
}

.rel-mini-list,
.compact-scroll {
  margin-top: 10px;
  max-height: 185px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.rel-mini-item,
.compact-prop-row,
.compact-rel-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 8px;
  background: #f8fafd;
  border: 1px solid #e7eef8;
  font-size: 12.5px;
  cursor: pointer;
}
.rel-mini-item.active,
.compact-prop-row.active,
.compact-rel-row.active {
  border-color: #1769f5;
  background: #eef5ff;
}
.r-human,
.cp-text {
  flex: 1;
  color: #334155;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.del-link {
  border: 0;
  background: none;
  color: #dc2626;
  font-size: 12px;
  cursor: pointer;
}

.selection-popover {
  position: fixed;
  width: 320px;
  background: #ffffff;
  border: 1px solid #bfd3f6;
  border-radius: 12px;
  box-shadow: 0 16px 36px rgba(16, 29, 67, 0.18);
  padding: 12px;
  z-index: 99;
}
.pop-head {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
  font-weight: 700;
  color: var(--mf-navy);
  margin-bottom: 8px;
}
.pop-head button {
  border: 0;
  background: none;
  cursor: pointer;
  font-size: 16px;
}
.pop-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
}
.pop-tag-btn {
  padding: 6px 8px;
  border-radius: 7px;
  border: 1px solid #dce6f5;
  background: #f8fbff;
  font-size: 12px;
  text-align: left;
  cursor: pointer;
}
.pop-tag-btn:hover {
  background: #1769f5;
  color: #fff;
}

.drawer-dict-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.drawer-dict-card {
  padding: 12px;
  border-radius: 10px;
  border: 1px solid #e2eaf6;
  background: #fafcff;
}
.drawer-ex {
  font-size: 12px;
  color: #475569;
  background: #fff;
  padding: 6px 8px;
  border-radius: 6px;
  margin-top: 4px;
  border-left: 2px solid #60a5fa;
}
.drawer-ex span {
  color: #94a3b8;
}

@media (max-width: 1080px) {
  .wb-main-grid {
    grid-template-columns: 1fr;
  }
}
</style>
