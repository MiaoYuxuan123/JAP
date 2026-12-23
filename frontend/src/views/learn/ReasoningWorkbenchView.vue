<template>
  <div class="wb-root" v-loading="loading">
    <!-- 顶部：与协同标注 AnnotateView / SegmentView 统一 M3 顶栏规范 -->
    <header class="wb-header">
      <div class="wb-header-row">
        <div class="wb-header-left">
          <button type="button" class="wb-back-btn" @click="goBack">
            <ArrowLeft :size="15" /> {{ route.params.assignmentId ? '返回任务' : '返回案例库' }}
          </button>
          <span class="mf-wb-badge">
            {{ caseData.difficulty || (modes.find(m => m.key === currentMode)?.label) || '法学实训' }}
          </span>
          <div class="wb-title-block">
            <h1 :title="caseData.title">{{ caseData.title }}</h1>
            <span v-if="route.params.assignmentId && caseData.deadline" class="wb-deadline-chip">
              截止 {{ formatTime(caseData.deadline) }}
            </span>
          </div>
        </div>

        <!-- 练习题型单选下拉（明确每次专注一个 Level 独立计分） -->
        <div v-if="!route.params.assignmentId" class="wb-mode-picker">
          <span class="wb-mode-label">练习题型</span>
          <el-select
            :model-value="currentMode"
            class="wb-mode-select"
            popper-class="wb-mode-select-popper"
            aria-label="选择练习题型"
            @change="switchMode"
          >
            <el-option
              v-for="m in modes"
              :key="m.key"
              :value="m.key"
              :label="m.label"
            >
              <div class="wb-mode-option">
                <strong>{{ m.label }}</strong>
                <small>{{ m.desc }}</small>
              </div>
            </el-option>
          </el-select>
        </div>

        <div class="wb-actions">
          <button
            v-if="route.params.assignmentId && !isReadonly && saveStatusText"
            type="button"
            class="wb-save-pill"
            :class="draftSaveState"
            :title="draftSaveState === 'error' ? '点击重试保存草稿' : saveStatusText"
            @click="draftSaveState === 'error' && flushPendingDraft()"
          >
            {{ saveStatusText }}
          </button>
          <button type="button" class="wb-tool-btn" @click="openGuide">
            <BookOpen :size="15" /> 标注指南
          </button>
          <button type="button" class="wb-icon-btn" :disabled="isReadonly || !undoStack.length" title="撤回" aria-label="撤回" @click="undo">
            <Undo2 :size="15" />
          </button>
          <button type="button" class="wb-icon-btn" :disabled="isReadonly || !redoStack.length" title="重做" aria-label="重做" @click="redo">
            <Redo2 :size="15" />
          </button>
          <button
            v-if="isReadonly && caseData.latestSubmissionId"
            type="button"
            class="wb-submit-btn"
            @click="router.push(`/learning/submissions/${caseData.latestSubmissionId}`)"
          >
            查看批改结果 →
          </button>
          <button v-else type="button" class="wb-submit-btn" :disabled="submitting || isReadonly" @click="openSubmitModal">
            <Sparkles :size="15" /> {{ route.params.assignmentId ? '提交作答' : '提交并对照' }}
          </button>
        </div>
      </div>
      <div v-if="isReadonly" class="wb-readonly-bar" role="status">
        <span>当前为只读状态：{{ caseData.readonlyReason || '不可修改当前作答' }}</span>
        <button
          v-if="caseData.latestSubmissionId"
          type="button"
          class="wb-readonly-link"
          @click="router.push(`/learning/submissions/${caseData.latestSubmissionId}`)"
        >
          查看最近一次批改报告 →
        </button>
      </div>
    </header>

    <!-- 主体三栏：左侧要素/关系列表 · 中间原文与当前模式操作区 · 右侧论证逻辑图谱（对齐标注工作台） -->
    <main class="wb-main-grid">
      <!-- 左栏：要素列表 + 关系列表 -->
      <aside class="wb-panel wb-list-panel">
        <div class="wb-list-group wb-prop-group">
          <div class="wb-section-title">
            <h3>要素列表</h3>
            <span class="tonal-tag tone-neutral">{{ propositions.length }}</span>
          </div>
          <div ref="propListBoxEl" class="wb-list-box">
            <div v-if="propositions.length" class="wb-table-head" :class="{ 'with-actions': canDeleteProp }">
              <span>序号</span>
              <span>内容</span>
              <span>类型</span>
              <span v-if="canDeleteProp" />
            </div>
            <div
              v-for="p in propositions"
              :key="p.propId"
              :data-list-prop-id="p.propId"
              class="wb-prop-row"
              :class="{ active: activePropId === p.propId, 'with-actions': canDeleteProp }"
              @click="selectProp(p)"
            >
              <span class="wb-seq">{{ p.propId }}</span>
              <el-tooltip :content="p.text" placement="top" :show-after="260">
                <span class="wb-row-text">{{ p.text }}</span>
              </el-tooltip>
              <span class="wb-tag-cell">
                <span v-if="p.tag" class="tonal-tag" :class="tagTone(p.tag)" :title="formatTagFull(p.tag)">{{ p.tag }}</span>
                <span v-else class="tonal-tag tone-neutral">未标注</span>
              </span>
              <span v-if="canDeleteProp" class="wb-row-actions">
                <button type="button" class="del-link" @click.stop="removeProposition(p.propId)">删除</button>
              </span>
            </div>
            <div v-if="!propositions.length" class="wb-list-empty">暂无要素</div>
          </div>
        </div>

        <div class="wb-list-group wb-rel-group">
          <div class="wb-section-title">
            <h3>关系列表</h3>
            <span class="tonal-tag tone-neutral">{{ relations.length }}</span>
          </div>
          <div class="wb-list-box">
            <div v-if="relations.length" class="wb-table-head" :class="{ 'with-actions': canDeleteRelation }">
              <span>序号</span>
              <span>关系式</span>
              <span>类型</span>
              <span v-if="canDeleteRelation" />
            </div>
            <div
              v-for="r in relations"
              :key="r.relId"
              class="wb-rel-row"
              :class="{ active: activeRelationId === r.relId, 'with-actions': canDeleteRelation }"
              @click="selectRelationRow(r)"
            >
              <span class="wb-seq">{{ r.relId }}</span>
              <el-tooltip :content="r.expression || '待判别关系'" placement="top" :show-after="260">
                <code class="wb-row-code">{{ r.expression || '待判别关系' }}</code>
              </el-tooltip>
              <span class="wb-tag-cell">
                <span class="tonal-tag" :class="relationTone(r.type)">
                  {{ r.type ? relationTypeShort(r.type) : '待判别' }}
                </span>
              </span>
              <span v-if="canDeleteRelation" class="wb-row-actions">
                <button type="button" class="del-link" @click.stop="removeRelation(r.relId)">删除</button>
              </span>
            </div>
            <div v-if="!relations.length" class="wb-list-empty">暂无关系</div>
          </div>
        </div>
      </aside>

      <!-- 中栏：裁判文书原文 + 当前模式的定性 / 关系组装工具 -->
      <div class="wb-center-panel">
      <section class="wb-panel wb-paper-panel">
        <div class="paper-header">
          <div class="paper-title-group">
            <strong>裁判理由原文卷宗</strong>
          </div>
          <span class="case-no-badge">{{ caseData.caseNo }}</span>
        </div>

        <div v-if="caseData.disputeFocus" class="paper-focus">
          <span class="focus-label">争议焦点</span>
          <p>{{ caseData.disputeFocus }}</p>
        </div>

        <article
          ref="paperEl"
          class="source-text legal-paper-body"
          @mouseup="onPaperMouseUp"
        >
          <template v-for="(seg, idx) in renderedSegments" :key="idx">
            <span v-if="seg.type === 'plain'" class="plain-seg">{{ seg.text }}</span>
            <template v-else>
              <mark
                class="annotation-mark"
                :class="[tagTone(seg.prop.tag), { selected: activePropId === seg.prop.propId }]"
                :data-prop-id="seg.prop.propId"
                @click.stop="selectProp(seg.prop)"
              >{{ seg.prop.propId }}</mark><span
                class="annotation-text"
                :class="[tagTone(seg.prop.tag), { selected: activePropId === seg.prop.propId }]"
                :data-prop-id="seg.prop.propId"
                @click.stop="selectProp(seg.prop)"
              >{{ seg.text }}</span>
            </template>
          </template>
        </article>
      </section>

        <!-- Lv.1 要素定性快筛 -->
        <div v-if="currentMode === 'ELEMENT_QUIZ'" class="wb-panel quiz-panel">
          <div class="quiz-head">
            <div class="quiz-head-title">
              <strong>要素定性闯关</strong>
              <span class="tonal-tag tone-neutral">{{ labeledCount }} / {{ propositions.length }}</span>
            </div>
            <div class="quiz-nav-btns">
              <button type="button" class="wb-ghost-btn" @click="stepActiveProp(-1)">← 上一句</button>
              <button type="button" class="wb-ghost-btn" @click="stepActiveProp(1)">下一句 →</button>
            </div>
          </div>
          <div class="quiz-progress-track">
            <i :style="{ width: `${propositions.length ? (labeledCount / propositions.length) * 100 : 0}%` }" />
          </div>

          <div v-if="activeProp" class="quiz-body">
            <div class="active-prop-focus">
              <div class="ap-head">
                <span class="ap-id">{{ activeProp.propId }}</span>
                <span class="tonal-tag" :class="tagTone(activeProp.tag)">
                  {{ activeProp.tag ? formatTagFull(activeProp.tag) : '请选择性质标签' }}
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
                      :class="[tagTone(opt.code), { selected: activeProp.tag === opt.code }]"
                      :disabled="isReadonly"
                      @click="assignTagToActive(opt.code, true)"
                    >
                      <strong>{{ opt.code }}</strong>
                      <span>{{ opt.name }}</span>
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 文本切割之外的模式：关系题卡 或 自由搭建关系 -->
        <div v-else-if="!isSegmentationOnly" class="wb-panel tool-card">
            <div class="tool-head">
              <strong>{{ toolHeadTitle }}</strong>
              <span class="tonal-tag tone-neutral">{{ toolHeadCount }}</span>
            </div>

            <!-- 教学关系专项：固定成员关系类型判别题卡 -->
            <div v-if="isAssignmentRelationQuiz" class="builder-body">
              <div class="rel-quiz-list">
                <div
                  v-for="r in relations"
                  :key="r.relId"
                  class="rel-quiz-card"
                  :class="{ active: activeRelationId === r.relId, answered: Boolean(r.type) }"
                  @click="activeRelationId = r.relId"
                >
                  <div class="rel-quiz-head">
                    <span class="r-seq">{{ r.relId }}</span>
                    <div class="rel-quiz-members">
                      <span v-for="(m, idx) in r.members || []" :key="`${r.relId}-${m}-${idx}`" class="rel-quiz-member-chip">
                        <em v-if="idx > 0" class="rel-quiz-arrow">→</em>
                        <b>{{ m }}</b>
                        <small>{{ memberSummary(m) }}</small>
                      </span>
                    </div>
                    <span class="tonal-tag rel-quiz-status" :class="relationTone(r.type)">
                      {{ r.type ? relationTypeShort(r.type) : '待判别' }}
                    </span>
                  </div>
                  <div class="rel-quiz-choices">
                    <button
                      v-for="rt in relationTypes"
                      :key="rt.code"
                      type="button"
                      class="rel-quiz-choice-btn"
                      :class="[relationTone(rt.code), { selected: r.type === rt.code }]"
                      :disabled="isReadonly"
                      @click.stop="setQuizRelationType(r, rt.code)"
                    >
                      <b>{{ rt.label }} ({{ rt.code }})</b>
                    </button>
                  </div>
                </div>
                <div v-if="!relations.length" class="builder-preview-line" style="text-align: center">暂无待判别的关系题</div>
              </div>
            </div>

            <!-- 自由搭建关系：与协同标注 AnnotateView 保持一致的下拉槽位组装交互 -->
            <div v-else class="builder-body wb-relation-builder">
              <div v-if="currentMode === 'FULL_GRAPH' && activeProp && !isReadonly" class="quick-retag">
                <span>当前选中 <b>{{ activeProp.propId }}</b></span>
                <el-select v-model="activeProp.tag" size="small" style="width: 152px" placeholder="修改标签">
                  <el-option v-for="opt in flatTagOptions" :key="opt.code" :label="`${opt.code} · ${opt.name}`" :value="opt.code" />
                </el-select>
                <button type="button" class="del-link" @click.stop="removeProposition(activeProp.propId)">删除要素</button>
              </div>

              <div class="relation-buttons">
                <el-button
                  v-for="rt in relationTypes"
                  :key="rt.code"
                  :class="{ active: relDraft.type === rt.code }"
                  :disabled="isReadonly"
                  @click="changeDraftRelType(rt.code)"
                >
                  {{ rt.label }} ({{ rt.code }})
                </el-button>
              </div>

              <div class="relation-input-card modern-builder">
                <div class="relation-builder-head">
                  <div class="relation-type-preview" :class="relationTone(relDraft.type)">{{ relDraft.type }}</div>
                  <div>
                    <strong>{{ currentRelationTypeName }}</strong>
                    <span>{{ supportsMultiMember ? '支持多个要素/关系成员' : '请选择两个要素/关系成员' }}</span>
                  </div>
                </div>
                <div ref="memberBuilderEl" class="member-builder">
                  <div v-for="(member, index) in relDraft.members" :key="index" class="member-slot">
                    <span class="member-index">{{ index + 1 }}</span>
                    <el-select
                      v-model="relDraft.members[index]"
                      placeholder="选择要素/关系"
                      class="relation-select"
                      :disabled="isReadonly"
                    >
                      <el-option v-for="item in relationOptions" :key="item.value" :label="item.label" :value="item.value" />
                    </el-select>
                    <el-button
                      v-if="supportsMultiMember && relDraft.members.length > 2"
                      text
                      type="danger"
                      :disabled="isReadonly"
                      @click="removeDraftMember(index)"
                    >
                      删除
                    </el-button>
                  </div>
                  <el-button
                    class="add-member-btn"
                    :disabled="isReadonly || !supportsMultiMember"
                    @click="addDraftMember"
                  >
                    ＋
                  </el-button>
                </div>
                <div class="relation-actions">
                  <el-button :disabled="isReadonly" @click="clearDraftRelation">清空</el-button>
                  <el-button type="primary" :disabled="isReadonly" @click="addRelationFromDraft">确认添加</el-button>
                </div>
              </div>
            </div>
        </div>
      </div>

      <!-- 右栏：论证逻辑图谱 -->
      <section class="wb-panel graph-stage-card">
        <div class="graph-stage-head">
          <strong>论证逻辑图谱</strong>
          <span class="graph-legend">
            <i class="lg lg-s" />支持
            <i class="lg lg-j" />组合与匹配
            <i class="lg lg-a" />反对
          </span>
        </div>
        <div class="graph-canvas-box">
          <GraphCanvas
            :propositions="propositions"
            :relations="graphRelations"
            :active-relation-id="activeRelationId"
          />
        </div>
      </section>
    </main>

    <!-- Lv.3 / 文本切割 划词悬浮定性菜单 -->
    <div
      v-if="selectionPopover.visible"
      class="selection-popover"
      :style="{ left: `${selectionPopover.x}px`, top: `${selectionPopover.y}px` }"
    >
      <div class="pop-head">
        <span>{{ isSegmentationOnly ? '确认提取为独立命题片段：' : '提取为新要素并选择法律性质：' }}</span>
        <button type="button" @click="selectionPopover.visible = false">×</button>
      </div>
      <div v-if="isSegmentationOnly" class="pop-seg-wrap">
        <p class="pop-seg-quote">“{{ selectionPopover.text }}”</p>
        <button type="button" class="wb-primary-btn pop-seg-btn" @click="confirmTextSelection('')">
          确认提取该片段
        </button>
      </div>
      <div v-else class="pop-grid">
        <button
          v-for="opt in flatTagOptions"
          :key="opt.code"
          type="button"
          class="pop-tag-btn"
          @click="confirmTextSelection(opt.code)"
        >
          <strong>{{ opt.code }}</strong>
          <span>{{ opt.name }}</span>
        </button>
      </div>
    </div>

    <!-- 提交自评反思弹窗 -->
    <el-dialog v-model="submitModalVisible" :title="route.params.assignmentId ? '确认提交本案例作答并自动批改' : '提交实训作品并生成专家四色对标报告'" width="500px">
      <p style="margin-top: 0; color: #475569; font-size: 13.5px; line-height: 1.6">
        <template v-if="isSegmentationOnly">
          当前已切分提取 <b>{{ propositions.length }}</b> 个命题片段。提交后系统将按标准语义边界自动批改并生成诊断报告。
        </template>
        <template v-else-if="isAssignmentRelationQuiz">
          当前已判别 <b>{{ answeredRelationCount }} / {{ relations.length }}</b> 道关系题。提交后系统将按标准论证关系自动批改并记录错题。
        </template>
        <template v-else>
          当前已标记 <b>{{ labeledCount }}</b> 个命题要素、构建 <b>{{ graphRelations.length }}</b> 条逻辑关系。提交后系统将立即对照法学院标准标注图谱生成诊断报告。
        </template>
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

    <!-- 案例库自选练习即时批改结果弹窗 -->
    <el-dialog v-model="practiceResultVisible" title="自选练习即时批改诊断" width="600px">
      <template v-if="practiceResult">
        <div class="practice-res-hero">
          <div class="practice-res-score" :class="{ high: practiceResult.totalScore >= 85 }">
            <strong>{{ practiceResult.totalScore }}</strong>
            <span>/ 100 分</span>
          </div>
          <div class="practice-res-meta">
            <div class="practice-res-dims">
              <span v-if="currentMode === 'SEGMENTATION' || currentMode === 'FULL_GRAPH'">切割 {{ practiceResult.segmentScore }}</span>
              <span v-if="currentMode === 'ELEMENT_QUIZ' || currentMode === 'FULL_GRAPH'">标签 {{ practiceResult.labelScore }}</span>
              <span v-if="currentMode === 'RELATION_PUZZLE' || (currentMode === 'FULL_GRAPH' && !(practiceResult.rule || '').includes('无标准关系'))">关系 {{ practiceResult.relationScore }}</span>
            </div>
            <p>{{ practiceResult.rule }}</p>
          </div>
        </div>
        <div v-if="!(practiceResult.issues || []).length" class="practice-res-perfect">
          全部正确！你已准确掌握本案的标准论证解构。
        </div>
        <div v-else class="practice-res-issues">
          <div v-for="(it, idx) in practiceResult.issues" :key="it.key || idx" class="practice-issue-row">
            <div class="practice-issue-top">
              <span class="tonal-tag tone-amber">{{ it.type }}</span>
              <span>作答：<b>{{ it.studentAnswer }}</b> → 标准：<b>{{ it.expectedAnswer }}</b></span>
            </div>
            <p class="practice-issue-prompt">“{{ it.prompt }}”</p>
            <p class="practice-issue-reason">{{ it.reason }}</p>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button v-if="practiceResult?.issues?.length && practiceResult.totalScore < 100" @click="practiceResultVisible = false">订正错题</el-button>
        <el-button v-else @click="router.push('/learning/cases')">练习其他案例</el-button>
        <el-button :type="nextPracticeMode ? '' : 'primary'" @click="openStandardDemo">查看示范标注对照</el-button>
        <el-button v-if="nextPracticeMode" type="primary" @click="startNextPracticeMode">
          继续挑战 {{ nextPracticeMode.label }} →
        </el-button>
      </template>
    </el-dialog>

  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, BookOpen, Redo2, Sparkles, Undo2 } from 'lucide-vue-next'
import client from '../../api/client'
import GraphCanvas from '../../components/GraphCanvas.vue'
import { formatTime, generateRequestKey, isTeacher, relationTone, tagTone } from '../../teaching/shared'
import { findDuplicateRelation, formatRelationExpression } from '../../utils/reviewHelpers'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const submitting = ref(false)
const submitModalVisible = ref(false)
const cleanPracticeSnapshot = ref('')
const reflectionNote = ref('')
const practiceResultVisible = ref(false)
const practiceResult = ref(null)

const caseData = ref({})
const propositions = ref([])
const relations = ref([])
const activePropId = ref('')
const activeRelationId = ref('')

const undoStack = ref([])
const redoStack = ref([])

const selectionPopover = reactive({
  visible: false,
  x: 0,
  y: 0,
  startPos: 0,
  endPos: 0,
  text: ''
})

const memberBuilderEl = ref(null)
const relDraft = reactive({
  type: 'S',
  members: ['', '']
})

const modes = [
  { key: 'ELEMENT_QUIZ', label: 'Lv.1 要素定性', desc: '给定命题片段，仅练习标注标签（独立计分）' },
  { key: 'RELATION_PUZZLE', label: 'Lv.2 逻辑拼图', desc: '给定要素与标签，仅练习搭建关系（独立计分）' },
  { key: 'FULL_GRAPH', label: 'Lv.3 独立解构', desc: '空白原文，完整练习切分、标签与关系（综合计分）' }
]

const tagGroups = [
  {
    groupTitle: '一、大前提 · 一般规范基石（GM）',
    options: [
      { code: 'GM', name: '一般规范', hint: '未细分具体法源层级的一般规范判断大前提' },
      { code: 'GM-L', name: '法律条文', hint: '成文法条直接引用或复述' },
      { code: 'GM-I', name: '法律解释', hint: '司法解释或法官对条文的推演阐释' },
      { code: 'GM-C', name: '合同及解释', hint: '双方合同条款约定或解释' },
      { code: 'GM-U', name: '习惯与惯例', hint: '交易习惯、行业惯例或民间习俗规范' },
      { code: 'GM-M', name: '道德与公序良俗', hint: '诚实信用、公平原则等价值判断' },
      { code: 'GM-O', name: '其他规范判断', hint: '公司章程、政府批复、政策规章' }
    ]
  },
  {
    groupTitle: '二、小前提 · 案件事实与经验（SF / GF）',
    options: [
      { code: 'SF', name: '个别事实判断' },
      { code: 'GF', name: '一般事实判断' }
    ]
  },
  {
    groupTitle: '三、裁判结论 · 本案规范评价（SM）',
    options: [
      { code: 'SM', name: '个别规范判断' }
    ]
  }
]

const flatTagOptions = tagGroups.flatMap((g) => g.options)

const relationTypes = [
  { code: 'S', label: '支持' },
  { code: 'J', label: '组合' },
  { code: 'M', label: '匹配' },
  { code: 'A', label: '反对' },
  { code: 'I', label: '同一' }
]
const supportsMultiMember = computed(() => ['J', 'I'].includes(relDraft.type))
const currentRelationTypeName = computed(() => relationTypes.find((rt) => rt.code === relDraft.type)?.label || '关系')
const relationOptions = computed(() => [
  ...propositions.value.map((p) => ({
    label: `${p.propId} ${(p.text || '').slice(0, 12)}`,
    value: p.propId
  })),
  ...relations.value.map((r) => ({
    label: `${r.relId} ${formatRelationExpression(r, relations.value, propositions.value)}`,
    value: r.relId
  }))
])

const assignmentMode = ref('')
const currentMode = computed(() => {
  if (route.params.assignmentId) return String(assignmentMode.value || route.query.mode || 'FULL_GRAPH').toUpperCase()
  const raw = String(route.query.mode || 'ELEMENT_QUIZ').toUpperCase()
  return raw === 'XRAY' ? 'ELEMENT_QUIZ' : raw
})
const nextPracticeMode = computed(() => {
  if (route.params.assignmentId) return null
  const idx = modes.findIndex((m) => m.key === currentMode.value)
  return idx >= 0 && idx < modes.length - 1 ? modes[idx + 1] : null
})
const isReadonly = computed(() => Boolean(route.params.assignmentId && caseData.value.readonly))
const isAssignmentRelationQuiz = computed(() => Boolean(route.params.assignmentId) && String(caseData.value.assignmentMode || '').toUpperCase() === 'RELATION')
const isSegmentationOnly = computed(() => currentMode.value === 'SEGMENTATION')
const canDeleteProp = computed(() => !isReadonly.value && (isSegmentationOnly.value || currentMode.value === 'FULL_GRAPH'))
const canDeleteRelation = computed(() => !isReadonly.value && !isAssignmentRelationQuiz.value && currentMode.value !== 'ELEMENT_QUIZ')
const graphRelations = computed(() => relations.value.filter((r) => Boolean(r.type)))
const answeredRelationCount = computed(() => relations.value.filter((r) => Boolean(r.type)).length)

const draftSaveState = ref('idle')
const draftSavedAt = ref('')
const saveStatusText = computed(() => {
  if (draftSaveState.value === 'saving') return '正在自动保存…'
  if (draftSaveState.value === 'error') return '保存失败 · 点击重试'
  if (draftSaveState.value === 'saved' && draftSavedAt.value) return `已自动保存 ${draftSavedAt.value}`
  return ''
})

const toolHeadTitle = computed(() => {
  if (isSegmentationOnly.value) return '已切分命题片段'
  if (isAssignmentRelationQuiz.value) return '关系题卡'
  return '论证关系组装'
})
const toolHeadCount = computed(() => {
  if (isSegmentationOnly.value) return propositions.value.length
  if (isAssignmentRelationQuiz.value) return `${answeredRelationCount.value}/${relations.value.length}`
  return relations.value.length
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
  const found = flatTagOptions.find((o) => o.code === code)
  return found ? found.name : code
}

function formatTagFull(code) {
  const found = flatTagOptions.find((o) => o.code === code)
  return found ? `${found.code} · ${found.name}` : code
}

const propListBoxEl = ref(null)

function scrollPaperToProp(propId, behavior = 'smooth') {
  const container = paperEl.value
  if (!container || !propId) return
  const target = [...container.querySelectorAll('.annotation-text[data-prop-id]')].find((el) => el.dataset.propId === propId)
    || [...container.querySelectorAll('[data-prop-id]')].find((el) => el.dataset.propId === propId)
  if (!target) return
  const containerRect = container.getBoundingClientRect()
  const targetRect = target.getBoundingClientRect()
  const targetCenterInContainer = targetRect.top - containerRect.top + targetRect.height / 2
  const desiredTop = container.scrollTop + targetCenterInContainer - container.clientHeight / 2
  const maxTop = Math.max(0, container.scrollHeight - container.clientHeight)
  const clampedTop = Math.max(0, Math.min(desiredTop, maxTop))
  if (typeof container.scrollTo === 'function') {
    container.scrollTo({ top: clampedTop, behavior })
  } else {
    container.scrollTop = clampedTop
  }
}

function scrollPropRowIntoView(propId) {
  const listBox = propListBoxEl.value
  if (!listBox || !propId) return
  const row = [...listBox.querySelectorAll('[data-list-prop-id]')].find((el) => el.dataset.listPropId === propId)
  if (!row) return
  const listRect = listBox.getBoundingClientRect()
  const rowRect = row.getBoundingClientRect()
  if (rowRect.top < listRect.top) {
    listBox.scrollTop += rowRect.top - listRect.top - 8
  } else if (rowRect.bottom > listRect.bottom) {
    listBox.scrollTop += rowRect.bottom - listRect.bottom + 8
  }
}

function selectProp(prop) {
  const isSame = activePropId.value === prop.propId
  activePropId.value = prop.propId
  if (isSame && currentMode.value === 'ELEMENT_QUIZ') {
    nextTick(() => {
      scrollPaperToProp(prop.propId, 'smooth')
      scrollPropRowIntoView(prop.propId)
    })
  }
}

watch(
  [activePropId, currentMode, loading],
  ([propId, mode, isLoading], [, prevMode, prevLoading]) => {
    if (mode !== 'ELEMENT_QUIZ' || isLoading || !propId) return
    const behavior = prevLoading || prevMode !== 'ELEMENT_QUIZ' ? 'auto' : 'smooth'
    nextTick(() => {
      scrollPaperToProp(propId, behavior)
      scrollPropRowIntoView(propId)
    })
  }
)

function selectRelationRow(rel) {
  activeRelationId.value = activeRelationId.value === rel.relId ? '' : rel.relId
}

function stepActiveProp(delta) {
  if (!propositions.value.length) return
  const idx = propositions.value.findIndex((p) => p.propId === activePropId.value)
  const next = (idx + delta + propositions.value.length) % propositions.value.length
  activePropId.value = propositions.value[next].propId
}

function assignTagToActive(code, autoAdvance = false) {
  if (!activeProp.value || isReadonly.value) return
  snapshotState()
  activeProp.value.tag = code
  if (autoAdvance) {
    const nextUnlabeled = propositions.value.find((p) => !p.tag)
    if (nextUnlabeled) activePropId.value = nextUnlabeled.propId
  }
}

// Lv.3 / 文本切割专项 原文划词创建新命题要素（基于字符精确偏移）
const paperEl = ref(null)
function onPaperMouseUp(event) {
  if (isReadonly.value || (currentMode.value !== 'FULL_GRAPH' && currentMode.value !== 'SEGMENTATION')) return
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
    if (
      node.nodeType === Node.ELEMENT_NODE &&
      (node.classList?.contains('annotation-mark') || node.classList?.contains('prop-badge'))
    ) {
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
  if (isReadonly.value) return
  snapshotState()
  propositions.value = propositions.value.filter((p) => p.propId !== propId)
  relations.value = relations.value.filter((r) => !(r.members || []).includes(propId))
  relDraft.members = relDraft.members.map((m) => (m === propId ? '' : m))
  if (activePropId.value === propId) {
    activePropId.value = propositions.value[0]?.propId || ''
  }
}

function relationTypeShort(code) {
  const found = relationTypes.find((rt) => rt.code === code)
  return found ? found.label : code
}

function memberSummary(memberId) {
  const prop = propositions.value.find((p) => p.propId === memberId)
  if (prop) {
    const txt = prop.text || ''
    return txt.length > 18 ? `${txt.slice(0, 18)}…` : txt
  }
  const rel = relations.value.find((r) => r.relId === memberId)
  if (rel) return rel.type ? `${rel.type}(${(rel.members || []).join(', ')})` : `子关系 (${(rel.members || []).join(', ')})`
  return ''
}

function setQuizRelationType(rel, code) {
  if (isReadonly.value) return
  snapshotState()
  rel.type = code
  rel.relationType = code
  rel.expression = `${code}(${(rel.members || []).join(', ')})`
  rel.formula = rel.expression
  activeRelationId.value = rel.relId
}

// 关系构建器逻辑（对齐协同标注 AnnotateView）
function scrollMemberBuilder(position = 'top') {
  nextTick(() => {
    const el = memberBuilderEl.value
    if (!el) return
    el.scrollTop = position === 'bottom' ? el.scrollHeight : 0
  })
}

function changeDraftRelType(code) {
  relDraft.type = code
  relDraft.members = ['', '']
  scrollMemberBuilder('top')
}

function addDraftMember() {
  if (!supportsMultiMember.value) return
  relDraft.members.push('')
  scrollMemberBuilder('bottom')
}

function removeDraftMember(index) {
  if (relDraft.members.length <= 2) return
  relDraft.members.splice(index, 1)
}

function clearDraftRelation() {
  relDraft.members = ['', '']
  scrollMemberBuilder('top')
}

function addRelationFromDraft() {
  if (isReadonly.value) return
  const members = relDraft.members.filter(Boolean)
  if (members.length < 2 || new Set(members).size !== members.length) {
    ElMessage.warning('请选择至少两个不同的要素或关系')
    return
  }
  if (!supportsMultiMember.value && members.length !== 2) {
    ElMessage.warning('当前关系类型只支持两个成员')
    return
  }
  const relId = `R${relations.value.length + 1}`
  const candidate = {
    relId,
    sequenceNo: relations.value.length + 1,
    type: relDraft.type,
    relationType: relDraft.type,
    members,
    source: members[0],
    target: members[1]
  }
  const duplicate = findDuplicateRelation(candidate, relations.value, propositions.value)
  if (duplicate) {
    const expression = formatRelationExpression(duplicate, relations.value, propositions.value)
    ElMessage.warning(`相同关系已存在（${duplicate.relId}：${expression}），请勿重复标注`)
    return
  }
  const expr = formatRelationExpression(candidate, relations.value, propositions.value)
  snapshotState()
  relations.value.push({
    ...candidate,
    expression: expr,
    formula: expr
  })
  activeRelationId.value = relId
  clearDraftRelation()
}

function removeRelation(relId) {
  if (isReadonly.value || isAssignmentRelationQuiz.value) return
  snapshotState()
  const removed = new Set([relId])
  let changed = true
  while (changed) {
    changed = false
    for (const r of relations.value) {
      if (!removed.has(r.relId) && (r.members || []).some((m) => removed.has(m))) {
        removed.add(r.relId)
        changed = true
      }
    }
  }
  relations.value = relations.value.filter((r) => !removed.has(r.relId))
  relations.value.forEach((r, idx) => {
    r.sequenceNo = idx + 1
  })
  relDraft.members = relDraft.members.map((m) => (removed.has(m) ? '' : m))
  if (removed.has(activeRelationId.value)) activeRelationId.value = ''
}

function normalizeRelationRow(r, idx) {
  const members = Array.isArray(r.members) ? [...r.members] : []
  const type = String(r.type || r.relationType || '').trim()
  const expr = type ? `${type}(${members.join(', ')})` : ''
  return {
    ...r,
    relId: r.relId || `R${idx + 1}`,
    sequenceNo: r.sequenceNo || idx + 1,
    type,
    relationType: type,
    members,
    source: members[0],
    target: members[1],
    expression: expr,
    formula: expr
  }
}

function serializePracticeState() {
  return JSON.stringify({ propositions: propositions.value, relations: relations.value })
}

function markPracticeClean() {
  cleanPracticeSnapshot.value = serializePracticeState()
}

function hasUnsavedPractice() {
  if (route.params.assignmentId || !cleanPracticeSnapshot.value) return false
  return serializePracticeState() !== cleanPracticeSnapshot.value
}

async function switchMode(nextMode) {
  if (route.params.assignmentId || nextMode === currentMode.value) return
  if (hasUnsavedPractice()) {
    try {
      await ElMessageBox.confirm(
        '切换练习模式将清空当前未提交的作答内容，是否继续？',
        '切换练习模式',
        { type: 'warning', confirmButtonText: '确认切换', cancelButtonText: '继续当前练习' }
      )
    } catch {
      return
    }
  }
  if (route.params.materialId) {
    router.replace({ path: `/learn/material/${route.params.materialId}`, query: { ...route.query, mode: nextMode } })
    return
  }
  router.replace({ path: `/learn/workbench/${route.params.caseCode}`, query: { ...route.query, mode: nextMode } })
}

function goBack() {
  if (route.params.assignmentId) { router.push('/learning/tasks'); return }
  router.push(isTeacher() ? '/teaching/materials' : '/learning/cases')
}

function openStandardDemo() {
  practiceResultVisible.value = false
  const matId = route.params.materialId || caseData.value.id
  if (matId) {
    router.push(`${isTeacher() ? '/teaching/materials' : '/learning/cases'}/${matId}`)
    return
  }
  router.push(isTeacher() ? '/teaching/materials' : '/learning/cases')
}

function startNextPracticeMode() {
  if (!nextPracticeMode.value) return
  practiceResultVisible.value = false
  switchMode(nextPracticeMode.value.key)
}

function openGuide() {
  window.open(router.resolve('/learn/guide').href, '_blank', 'noopener')
}

const hydrating = ref(false)
const activeDraftScope = ref(null)
let draftTimer = null
let pendingDraft = null
let inFlightSave = null
let loadSeq = 0

async function flushPendingDraft() {
  clearTimeout(draftTimer)
  draftTimer = null
  let ok = true
  while (inFlightSave || pendingDraft) {
    if (inFlightSave) {
      const prevOk = await inFlightSave
      if (!prevOk) ok = false
      continue
    }
    const task = pendingDraft
    pendingDraft = null
    if (!task) break
    const isSameScope = () =>
      activeDraftScope.value?.assignmentId === task.assignmentId &&
      activeDraftScope.value?.caseId === task.caseId
    if (isSameScope()) draftSaveState.value = 'saving'
    inFlightSave = (async () => {
      try {
        await client.put(`/teaching/assignments/${task.assignmentId}/cases/${task.caseId}/draft`, task.payload)
        if (isSameScope() && !pendingDraft) {
          draftSaveState.value = 'saved'
          draftSavedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
        }
        return true
      } catch {
        if (!pendingDraft) pendingDraft = task
        if (isSameScope()) draftSaveState.value = 'error'
        return false
      } finally {
        inFlightSave = null
      }
    })()
    const savedOk = await inFlightSave
    if (!savedOk) {
      ok = false
      break
    }
  }
  return ok
}

async function loadCase() {
  if (pendingDraft || inFlightSave) {
    await flushPendingDraft()
  }
  const seq = ++loadSeq
  loading.value = true
  hydrating.value = true
  activeDraftScope.value = null
  activeRelationId.value = ''
  relDraft.type = 'S'
  relDraft.members = ['', '']
  undoStack.value = []
  redoStack.value = []
  try {
    if (route.params.assignmentId) {
      const targetAssignmentId = String(route.params.assignmentId)
      const targetCaseId = String(route.params.caseId)
      draftSaveState.value = 'idle'
      draftSavedAt.value = ''
      const data = await client.get(`/teaching/assignments/${targetAssignmentId}/cases/${targetCaseId}`)
      if (seq !== loadSeq) return
      assignmentMode.value = data.lockedMode || 'FULL_GRAPH'
      caseData.value = data
      const saved = (data.draft?.propositions?.length || data.draft?.relations?.length) ? data.draft : (data.lastAnswer || null)
      const baseProps = (data.propositions || []).map((p) => ({ ...p }))
      const baseRels = (data.relations || []).map((r, i) => normalizeRelationRow(r, i))
      if (saved) {
        if (data.assignmentMode === 'LABEL' || data.assignmentMode === 'RELATION') {
          const savedPropMap = new Map((saved.propositions || []).map((p) => [p.propId, p]))
          propositions.value = baseProps.map((p) => ({ ...p, tag: data.assignmentMode === 'RELATION' ? p.tag : (savedPropMap.get(p.propId)?.tag || p.tag || '') }))
        } else {
          propositions.value = (saved.propositions || []).map((p) => ({ ...p }))
        }
        if (data.assignmentMode === 'RELATION') {
          const savedRelMap = new Map((saved.relations || []).map((r) => [r.relId, r]))
          relations.value = baseRels.map((r, i) => {
            const hit = savedRelMap.get(r.relId)
            return normalizeRelationRow({ ...r, type: hit?.type || '', relationType: hit?.type || '' }, i)
          })
        } else {
          relations.value = (saved.relations || []).map((r, i) => normalizeRelationRow(r, i))
        }
        if (data.draft?.propositions?.length || data.draft?.relations?.length) {
          draftSaveState.value = 'saved'
          draftSavedAt.value = '已恢复草稿'
        }
      } else {
        propositions.value = baseProps
        relations.value = baseRels
      }
      activeDraftScope.value = { assignmentId: targetAssignmentId, caseId: targetCaseId }
      activePropId.value = propositions.value[0]?.propId || ''
      return
    }
    if (route.params.materialId) {
      const matId = String(route.params.materialId)
      const mat = await client.get(`/teaching/materials/${matId}`)
      if (seq !== loadSeq) return
      const stdProps = (mat.standard?.propositions || []).map((p) => ({ ...p }))
      const stdRels = (mat.standard?.relations || []).map((r, i) => normalizeRelationRow(r, i))
      caseData.value = {
        id: mat.id,
        title: mat.title,
        caseCode: mat.seedCode || `CASE-${mat.id}`,
        caseNo: mat.caseNo || '',
        difficulty: (mat.tags || [])[0] || '示范案例',
        cleanText: mat.body || '',
        disputeFocus: (mat.tags || []).length ? `核心议题：${mat.tags.join(' · ')}` : (mat.caseNo || '')
      }
      if (currentMode.value === 'ELEMENT_QUIZ') {
        propositions.value = stdProps.map((p) => ({ ...p, tag: '' }))
        relations.value = []
      } else if (currentMode.value === 'RELATION_PUZZLE') {
        propositions.value = stdProps
        relations.value = []
      } else {
        propositions.value = []
        relations.value = []
      }
      activePropId.value = propositions.value[0]?.propId || ''
      markPracticeClean()
      return
    }
    const code = route.params.caseCode
    const res = await client.get(`/training/cases/${code}`, { params: { mode: currentMode.value } })
    if (seq !== loadSeq) return
    const data = res?.caseCode ? res : (res?.data?.data || res?.data || {})
    caseData.value = data

    // 检查是否是从诊断报告页点击「带草稿二次订正」跳转过来的
    const reviseCache = sessionStorage.getItem(`mingfa-revise-${code}`)
    if (reviseCache) {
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
    markPracticeClean()
  } finally {
    if (seq === loadSeq) {
      loading.value = false
      hydrating.value = false
    }
  }
}

function openSubmitModal() {
  if (isReadonly.value) {
    ElMessage.warning(caseData.value.readonlyReason || '当前不可提交')
    return
  }
  if (isAssignmentRelationQuiz.value) {
    if (!answeredRelationCount.value) {
      ElMessage.warning('请先至少完成 1 道关系类型判别再提交')
      return
    }
    submitModalVisible.value = true
    return
  }
  if (currentMode.value === 'RELATION_PUZZLE' && !answeredRelationCount.value) {
    ElMessage.warning('请先至少搭建 1 条论证关系再提交')
    return
  }
  if (currentMode.value === 'ELEMENT_QUIZ' && !labeledCount.value) {
    ElMessage.warning('请先至少为 1 个命题要素选择性质标签再提交')
    return
  }
  if (!propositions.value.length) {
    ElMessage.warning('请先至少提取并标注 1 个命题要素再提交')
    return
  }
  submitModalVisible.value = true
}

async function submitAttemptNow() {
  if (isReadonly.value) return
  submitting.value = true
  try {
    if (route.params.assignmentId) {
      const targetAssignmentId = activeDraftScope.value?.assignmentId || String(route.params.assignmentId)
      const targetCaseId = activeDraftScope.value?.caseId || String(route.params.caseId)
      clearTimeout(draftTimer)
      draftTimer = null
      pendingDraft = null
      if (inFlightSave) await inFlightSave
      const res = await client.post(`/teaching/assignments/${targetAssignmentId}/cases/${targetCaseId}/submissions`, {
        requestKey: generateRequestKey(),
        propositions: propositions.value,
        relations: relations.value
      })
      submitModalVisible.value = false
      ElMessage.success('已提交，可以查看批改结果')
      router.push(`/learning/submissions/${res.id}`)
      return
    }
    if (route.params.materialId) {
      const res = await client.post(`/teaching/materials/${route.params.materialId}/practice`, {
        trainingMode: currentMode.value,
        propositions: propositions.value,
        relations: relations.value
      })
      submitModalVisible.value = false
      markPracticeClean()
      ElMessage.success('已完成标准解构比对诊断！')
      if (res?.practiceId) {
        router.push(`/learning/practice-reports/${res.practiceId}`)
        return
      }
      practiceResult.value = res
      practiceResultVisible.value = true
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
    markPracticeClean()
    ElMessage.success('已完成法学院专家图谱比对诊断！')
    router.push(`/learn/report/${report.attemptId}`)
  } finally {
    submitting.value = false
  }
}

watch([propositions, relations], () => {
  const scope = activeDraftScope.value
  if (!scope || hydrating.value || loading.value || isReadonly.value) return
  pendingDraft = {
    assignmentId: scope.assignmentId,
    caseId: scope.caseId,
    payload: JSON.parse(JSON.stringify({
      propositions: propositions.value,
      relations: relations.value
    }))
  }
  draftSaveState.value = 'saving'
  clearTimeout(draftTimer)
  draftTimer = setTimeout(() => { flushPendingDraft() }, 900)
}, { deep: true })

onBeforeRouteUpdate(async () => {
  if (pendingDraft || inFlightSave) {
    await flushPendingDraft()
  }
})

onBeforeRouteLeave(async () => {
  if (pendingDraft || inFlightSave) {
    const ok = await flushPendingDraft()
    if (!ok) ElMessage.warning('最后一次草稿保存未成功，请检查网络或重新进入确认')
  }
})

function handleBeforeUnload(event) {
  if (pendingDraft || inFlightSave) {
    event.preventDefault()
    event.returnValue = ''
  }
}

onMounted(() => window.addEventListener('beforeunload', handleBeforeUnload))
onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', handleBeforeUnload)
  if (pendingDraft) flushPendingDraft()
})
watch(() => [route.params.caseCode, route.params.materialId, route.params.assignmentId, route.params.caseId, route.query.mode], loadCase, { immediate: true })
</script>

<style scoped>
/* ===== 工作台整体：对齐协同标注 M3 全屏顶栏 + 双栏工作区 ===== */
.wb-root {
  height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 0;
  padding: 0;
  background: #f0f4f9;
  color: #202124;
  overflow: hidden;
}

/* ===== 顶部通栏白色工作条（对齐 AnnotateView / SegmentView） ===== */
.wb-header {
  flex: none;
  background: #fff;
  border-bottom: 1px solid #dadce0;
}
.wb-header-row {
  min-height: 60px;
  padding: 10px 20px;
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.wb-header-left {
  flex: 1 1 300px;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 240px;
}
.wb-back-btn {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 36px;
  padding: 0 16px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #1a73e8;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.wb-back-btn:hover {
  background: #f8f9fa;
  color: #174ea6;
}
.wb-title-block {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.wb-title-block h1 {
  margin: 0;
  font-family: var(--font-body);
  font-size: 16px;
  font-weight: 600;
  color: #202124;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

/* 练习题型下拉选择器 */
.wb-mode-picker {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.wb-mode-label {
  font-size: 12.5px;
  font-weight: 600;
  color: #5f6368;
  white-space: nowrap;
}
.wb-mode-select {
  width: 176px;
}
.wb-mode-select :deep(.el-select__wrapper) {
  height: 36px;
  min-height: 36px;
  border-radius: 999px;
  background: #f8f9fa;
  box-shadow: 0 0 0 1px #dadce0 inset;
}
.wb-mode-select :deep(.el-select__selected-item) {
  font-size: 13px;
  font-weight: 600;
  color: #0b57d0;
}
:global(.wb-mode-select-popper .el-select-dropdown__item) {
  height: auto;
  padding: 8px 14px;
  line-height: 1.4;
}
:global(.wb-mode-select-popper .wb-mode-option) {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
:global(.wb-mode-select-popper .wb-mode-option strong) {
  font-size: 13px;
  font-weight: 600;
  color: #202124;
}
:global(.wb-mode-select-popper .el-select-dropdown__item.is-selected .wb-mode-option strong) {
  color: #0b57d0;
}
:global(.wb-mode-select-popper .wb-mode-option small) {
  font-size: 11.5px;
  color: #5f6368;
  font-weight: 400;
}

.wb-actions {
  margin-left: auto;
  flex: 0 1 auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  flex-wrap: wrap;
}
.wb-tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background 0.15s ease, color 0.15s ease;
}
.wb-tool-btn:hover {
  background: #f8f9fa;
  color: #174ea6;
}
.wb-icon-btn {
  width: 36px;
  height: 36px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  display: grid;
  place-items: center;
  color: #1a73e8;
  cursor: pointer;
  transition: background 0.15s ease;
}
.wb-icon-btn:hover:not(:disabled) {
  background: #f8f9fa;
}
.wb-icon-btn:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}
.wb-submit-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 20px;
  border: 0;
  border-radius: 999px;
  background: #1a73e8;
  color: #fff;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
  transition: background 0.15s ease;
}
.wb-submit-btn:hover:not(:disabled) {
  background: #1765cc;
}
.wb-submit-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

/* ===== 主体三栏（对齐标注工作台） ===== */
.wb-main-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(250px, 290px) minmax(0, 1fr) minmax(320px, 380px);
  gap: 14px;
  padding: 12px 14px 14px;
}

.wb-panel {
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
}

/* ===== 左栏：要素 / 关系列表 ===== */
.wb-list-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 14px;
  overflow: hidden;
}
.wb-list-group {
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.wb-prop-group { flex: 1 1 58%; }
.wb-rel-group { flex: 1 1 42%; }
.wb-section-title {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.wb-section-title h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #202124;
}
.wb-list-box {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 4px;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  background: #fff;
}
.wb-table-head,
.wb-prop-row,
.wb-rel-row {
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) 92px;
  align-items: center;
  column-gap: 6px;
}
.wb-table-head.with-actions,
.wb-prop-row.with-actions,
.wb-rel-row.with-actions {
  grid-template-columns: 34px minmax(0, 1fr) 92px 34px;
}
.wb-table-head {
  position: sticky;
  top: 0;
  z-index: 2;
  min-height: 30px;
  padding: 0 6px;
  background: #f8f9fa;
  border-bottom: 1px solid #e8eaed;
  color: #5f6368;
  font-size: 12px;
  font-weight: 600;
}
.wb-table-head span:first-child,
.wb-table-head span:nth-child(3) {
  text-align: center;
}
.wb-prop-row,
.wb-rel-row {
  position: relative;
  min-height: 38px;
  padding: 4px 6px;
  border-bottom: 1px solid #f1f3f4;
  border-radius: 6px;
  font-size: 12.5px;
  cursor: pointer;
}
.wb-prop-row:hover,
.wb-rel-row:hover { background: #f8f9fa; }
.wb-prop-row.active,
.wb-rel-row.active { background: #e8f0fe; }
.wb-seq {
  text-align: center;
  font-size: 11.5px;
  font-weight: 600;
  color: #0b57d0;
}
.wb-row-text,
.wb-row-code {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.wb-row-text { color: #202124; }
.wb-row-code {
  font-family: ui-monospace, "Roboto Mono", monospace;
  font-size: 11.5px;
  color: #1967d2;
}
.wb-tag-cell {
  display: flex;
  justify-content: center;
  min-width: 0;
}
.wb-tag-cell .tonal-tag { max-width: 100%; }
.wb-row-actions {
  display: flex;
  justify-content: flex-end;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.15s ease;
}
.wb-prop-row:hover .wb-row-actions,
.wb-rel-row:hover .wb-row-actions {
  opacity: 1;
  pointer-events: auto;
}
.wb-list-empty {
  padding: 28px 8px;
  text-align: center;
  color: #80868b;
  font-size: 12.5px;
}

/* ===== 中栏：原文 + 当前模式工具 ===== */
.wb-center-panel {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* ===== 中栏：卷宗 ===== */
.wb-paper-panel {
  flex: 1;
  min-height: 180px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.paper-header {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 20px;
  border-bottom: 1px solid #eceef0;
}
.paper-title-group {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.paper-title-group strong {
  font-size: 14.5px;
  color: #202124;
}
.case-no-badge {
  flex: none;
  padding: 3px 10px;
  border-radius: 8px;
  background: #f1f3f4;
  color: #5f6368;
  font-size: 11.5px;
  font-family: ui-monospace, "Roboto Mono", monospace;
}

/* 争议焦点 */
.paper-focus {
  flex: none;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 12px 16px 0;
  padding: 8px 12px;
  border-radius: 10px;
  background: #f8f9fa;
  border: 1px solid #e8eaed;
}
.focus-label {
  flex: none;
  padding: 1px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-size: 11.5px;
  font-weight: 600;
  line-height: 20px;
}
.paper-focus p {
  margin: 0;
  font-size: 13px;
  line-height: 20px;
  color: #5f6368;
}

/* 正文（与 AnnotateView 原文展示区配色和划线完全统一） */
.legal-paper-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  margin: 12px 16px 16px;
  padding: 20px 24px;
  background: #fafbfc;
  border: 1px solid #e8eaed;
  border-radius: 12px;
  font-family: var(--font-body);
  font-size: 16px;
  line-height: 1.9;
  color: #202124;
  white-space: pre-wrap;
  word-break: break-word;
}
.legal-paper-body .annotation-mark {
  background: var(--tone-fg, #1967d2);
  color: #fff;
  box-shadow: none;
  cursor: pointer;
  user-select: none;
  transition: box-shadow 0.14s ease, filter 0.14s ease;
}
.legal-paper-body .annotation-mark.tone-neutral {
  background: #64748b;
  color: #fff;
}
.legal-paper-body .annotation-text {
  background: var(--tone-bg, #e8f0fe);
  border-bottom: 0;
  box-shadow: none;
  color: #202124;
  cursor: pointer;
  transition: box-shadow 0.14s ease, filter 0.14s ease;
}
.legal-paper-body .annotation-text.tone-neutral {
  background: #e2e8f0;
}
.legal-paper-body .annotation-mark.selected {
  box-shadow: 0 0 0 2.5px rgba(26, 115, 232, 0.42);
}
.legal-paper-body .annotation-text.selected {
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.34);
}
.legal-paper-body .annotation-mark:hover,
.legal-paper-body .annotation-text:hover {
  filter: brightness(0.97);
}

/* ===== 右栏：论证逻辑图谱 ===== */
.graph-stage-card {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.graph-stage-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 14px 18px;
  border-bottom: 1px solid #eceef0;
}
.graph-stage-head strong {
  font-size: 15px;
  font-weight: 600;
  color: #202124;
}
.graph-legend {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  color: #80868b;
}
.graph-legend .lg {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-left: 6px;
}
.graph-legend .lg-s {
  background: #1e8e3e;
}
.graph-legend .lg-j {
  background: #1967d2;
}
.graph-legend .lg-a {
  background: #b3261e;
}
.graph-canvas-box {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px;
  background: #fff;
}
.graph-canvas-box :deep(.graph-canvas) {
  flex: 1;
  min-height: 0;
  border: 1px solid #e8eaed;
  border-radius: 12px;
}
.graph-canvas-box :deep(.graph-canvas-viewport-wrap),
.graph-canvas-box :deep(.graph-canvas-flow) {
  min-height: 0;
}

/* 工具卡（中栏下方） */
.tool-card {
  flex: 0 1 auto;
  min-height: 0;
  max-height: 54%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.tool-head {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  border-bottom: 1px solid #eceef0;
}
.tool-head strong {
  font-size: 14px;
  color: #202124;
}

/* 关系搭建（与 AnnotateView 对齐） */
.builder-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 16px 14px;
}
.wb-relation-builder {
  overflow: hidden;
}
.wb-relation-builder .relation-buttons {
  flex: none;
  margin-bottom: 0;
}
.wb-relation-builder .relation-buttons :deep(.el-button) {
  height: 36px;
  border-radius: 999px;
  color: #3c4043;
  border-color: #dadce0;
  background: #fff;
  font-weight: 600;
}
.wb-relation-builder .relation-buttons :deep(.el-button:hover) {
  color: #0b57d0;
  border-color: #dadce0;
  background: #f8f9fa;
}
.wb-relation-builder .relation-buttons :deep(.el-button.active) {
  color: #0b57d0;
  border-color: transparent;
  background: #e8f0fe;
  font-weight: 700;
}
.wb-relation-builder .relation-input-card.modern-builder {
  min-height: 170px;
  background: #fff;
  border: 1px solid #e8eaed;
  border-radius: 14px;
}
.wb-relation-builder .relation-builder-head {
  background: #f8f9fa;
  border: 1px solid #e8eaed;
  border-radius: 12px;
}
.wb-relation-builder .relation-type-preview {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
  padding: 0 12px;
  border-radius: 9999px;
  background: var(--tone-bg, #e8f0fe);
  color: var(--tone-fg, #1967d2);
  font-family: var(--font-body);
  font-weight: 700;
}
.wb-relation-builder .relation-builder-head strong {
  font-size: 14px;
  font-weight: 600;
  color: #202124;
}
.wb-relation-builder .relation-builder-head span {
  color: #5f6368;
}
.wb-relation-builder .member-slot {
  border: 1px solid #e8eaed;
  border-radius: 12px;
}
.wb-relation-builder .member-index {
  background: #e8f0fe;
  color: #0b57d0;
  font-weight: 600;
}
.wb-relation-builder .add-member-btn {
  border-color: #dadce0;
  border-radius: 12px;
  color: #1a73e8;
}
.wb-relation-builder .add-member-btn:hover {
  border-color: #dadce0;
  background: #f8f9fa;
}
.wb-relation-builder .relation-actions :deep(.el-button) {
  border-radius: 999px;
}
.wb-ghost-btn {
  height: 32px;
  padding: 0 14px;
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #0b57d0;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
}
.wb-ghost-btn:hover {
  background: #f1f3f4;
}
.wb-primary-btn {
  height: 32px;
  padding: 0 16px;
  border: 0;
  border-radius: 999px;
  background: #1a73e8;
  color: #fff;
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
}
.wb-primary-btn:hover {
  background: #1765cc;
}
.quick-retag {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 6px 2px;
  font-size: 12.5px;
  color: #5f6368;
}
.quick-retag b {
  color: #0b57d0;
}
.del-link {
  flex: none;
  border: 0;
  background: none;
  padding: 0;
  color: #b3261e;
  font-size: 12px;
  cursor: pointer;
}
.del-link:hover {
  text-decoration: underline;
}

/* ===== Lv.1 定性面板 ===== */
.quiz-panel {
  flex: 0 1 auto;
  min-height: 0;
  max-height: 54%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.quiz-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 14px 18px 10px;
}
.quiz-head-title {
  display: flex;
  align-items: center;
  gap: 8px;
}
.quiz-head-title strong {
  font-size: 14.5px;
  color: #202124;
}
.quiz-nav-btns {
  display: flex;
  gap: 6px;
}
.quiz-progress-track {
  flex: none;
  height: 5px;
  margin: 0 18px;
  border-radius: 999px;
  background: #f1f3f4;
  overflow: hidden;
}
.quiz-progress-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: #1a73e8;
  transition: width 0.2s ease;
}
.quiz-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px 18px 16px;
}
.active-prop-focus {
  padding: 12px 14px;
  border-radius: 12px;
  background: #f8f9fa;
}
.ap-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.ap-id {
  padding: 1px 9px;
  border-radius: 6px;
  background: #1a73e8;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
}
.ap-text {
  margin: 0 0 12px;
  font-size: 14px;
  line-height: 1.7;
  color: #202124;
  font-weight: 500;
}
.tag-groups {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.grp-title {
  display: block;
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
}
.grp-options {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(112px, 1fr));
  gap: 8px;
}
.tag-choice-btn {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  text-align: left;
  padding: 8px 11px;
  border-radius: 12px;
  border: 1px solid #dadce0;
  background: #fff;
  cursor: pointer;
  transition: all 0.14s ease;
}
.tag-choice-btn:hover {
  border-color: #1a73e8;
  background: #f8f9fa;
}
.tag-choice-btn.selected,
.tag-choice-btn.selected:hover {
  border-color: transparent;
  background: var(--tone-bg, #e8f0fe);
}
.tag-choice-btn strong {
  display: block;
  font-family: var(--font-body);
  font-size: 13px;
  font-weight: 600;
  color: #202124;
}
.tag-choice-btn span {
  display: block;
  font-size: 11.5px;
  color: #5f6368;
}
.tag-choice-btn.selected strong,
.tag-choice-btn.selected span {
  color: var(--tone-fg, #0b57d0);
}

/* ===== 划词菜单 ===== */
.selection-popover {
  position: fixed;
  width: 320px;
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 14px;
  box-shadow: 0 8px 28px rgba(32, 33, 36, 0.18);
  padding: 12px;
  z-index: 99;
}
.pop-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  font-size: 12.5px;
  font-weight: 600;
  color: #202124;
}
.pop-head button {
  border: 0;
  background: none;
  cursor: pointer;
  font-size: 16px;
  color: #80868b;
  line-height: 1;
}
.pop-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
}
.pop-tag-btn {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 8px 10px;
  border-radius: 12px;
  border: 1px solid #dadce0;
  background: #fff;
  text-align: left;
  cursor: pointer;
  transition: all 0.14s ease;
}
.pop-tag-btn strong {
  font-size: 12.5px;
  font-weight: 600;
  color: #202124;
}
.pop-tag-btn span {
  font-size: 11.5px;
  color: #5f6368;
}
.pop-tag-btn:hover {
  background: #f8f9fa;
  border-color: #1a73e8;
}
.pop-tag-btn:hover strong {
  color: #0b57d0;
}

/* 细滚动条 */
.builder-body::-webkit-scrollbar,
.wb-list-box::-webkit-scrollbar,
.quiz-body::-webkit-scrollbar,
.legal-paper-body::-webkit-scrollbar,
.pick-tokens::-webkit-scrollbar {
  width: 8px;
}
.builder-body::-webkit-scrollbar-thumb,
.wb-list-box::-webkit-scrollbar-thumb,
.quiz-body::-webkit-scrollbar-thumb,
.legal-paper-body::-webkit-scrollbar-thumb,
.pick-tokens::-webkit-scrollbar-thumb {
  background: #dadce0;
  border-radius: 999px;
}
.builder-body::-webkit-scrollbar-track,
.wb-list-box::-webkit-scrollbar-track,
.quiz-body::-webkit-scrollbar-track,
.legal-paper-body::-webkit-scrollbar-track,
.pick-tokens::-webkit-scrollbar-track {
  background: transparent;
}

@media (max-width: 1280px) {
  .wb-header-row {
    gap: 10px 14px;
    padding: 10px 16px;
  }
  .wb-header-left {
    flex: 1 1 100%;
    min-width: 0;
  }
  .wb-actions {
    flex: 1 1 auto;
    width: 100%;
    margin-left: 0;
    padding-top: 8px;
    border-top: 1px solid #f1f3f4;
    justify-content: flex-end;
  }
}

@media (max-width: 1320px) {
  .wb-main-grid {
    grid-template-columns: minmax(230px, 270px) minmax(0, 1fr);
    grid-template-rows: minmax(0, 1fr) minmax(300px, 40%);
  }
  .graph-stage-card {
    grid-column: 1 / -1;
  }
}

@media (max-width: 1100px) {
  .wb-root {
    height: auto;
    min-height: 100vh;
    overflow: visible;
  }
  .wb-main-grid {
    grid-template-columns: 1fr;
    grid-template-rows: none;
    height: auto;
  }
  .wb-list-panel {
    max-height: 420px;
  }
  .wb-paper-panel {
    min-height: 380px;
  }
  .quiz-panel,
  .tool-card {
    max-height: none;
  }
  .graph-stage-card {
    height: 360px;
  }
  .wb-header-row {
    flex-wrap: wrap;
  }
  .wb-actions {
    margin-left: 0;
  }
}

@media (max-width: 640px) {
  .wb-header-row {
    padding: 10px 12px;
    gap: 8px;
  }
  .wb-header-left {
    flex-wrap: wrap;
    gap: 8px;
  }
  .wb-title-block {
    flex: 1 1 100%;
    flex-wrap: wrap;
    gap: 6px;
  }
  .wb-title-block h1 {
    white-space: normal;
    line-height: 1.35;
  }
  .wb-mode-switcher {
    max-width: 100%;
    overflow-x: auto;
  }
  .wb-actions {
    justify-content: flex-start;
    gap: 6px;
  }
  .wb-tool-btn,
  .wb-submit-btn,
  .wb-back-btn {
    height: 32px;
    padding: 0 12px;
    font-size: 12.5px;
  }
  .wb-submit-btn {
    margin-left: auto;
  }
}

.wb-deadline-chip {
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 8px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  white-space: nowrap;
  flex-shrink: 0;
}
.wb-save-pill {
  height: 30px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #f8f9fa;
  color: #5f6368;
  font-size: 12px;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: default;
}
.wb-save-pill.saved {
  color: #137333;
  border-color: #ceead6;
  background: #e6f4ea;
}
.wb-save-pill.error {
  color: #b3261e;
  border-color: #f6aea9;
  background: #fce8e6;
  cursor: pointer;
}
.wb-readonly-bar {
  margin-top: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 20px;
  border-top: 1px solid #fde293;
  border-radius: 0;
  background: #fef7e0;
  border: 1px solid #fde293;
  color: #8f4e00;
  font-size: 13px;
}
.wb-readonly-link {
  border: 0;
  background: none;
  color: #0b57d0;
  font-weight: 600;
  cursor: pointer;
}
.rel-quiz-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.rel-quiz-card {
  border: 1px solid #e0e3e7;
  border-radius: 12px;
  padding: 10px 12px;
  background: #fff;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.rel-quiz-card.active {
  border-color: #1a73e8;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.12);
}
.rel-quiz-card.answered {
  background: #f8fbff;
}
.rel-quiz-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.rel-quiz-members {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  flex: 1;
  min-width: 0;
}
.rel-quiz-member-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: #1f1f1f;
}
.rel-quiz-member-chip small {
  color: #5f6368;
}
.rel-quiz-arrow {
  font-style: normal;
  color: #1a73e8;
  font-weight: 700;
  margin-right: 2px;
}
.rel-quiz-status {
  flex: none;
}
.rel-quiz-choices {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.rel-quiz-choice-btn {
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
}
.rel-quiz-choice-btn:hover:not(:disabled) {
  border-color: #1a73e8;
  color: #0b57d0;
}
.rel-quiz-choice-btn.selected {
  background: var(--tone-fg, #1967d2);
  border-color: var(--tone-fg, #1967d2);
  color: #fff;
}
.pop-seg-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.pop-seg-quote {
  margin: 0;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f8f9fa;
  border: 1px solid #e0e3e7;
  font-size: 12.5px;
  color: #1f1f1f;
  line-height: 1.5;
}
.pop-seg-btn {
  width: 100%;
  justify-content: center;
}
.practice-res-hero {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  border-radius: 12px;
  background: #f5f9ff;
  border: 1px solid #d2e3fc;
  margin-bottom: 14px;
}
.practice-res-score {
  flex: none;
  width: 78px;
  height: 78px;
  border-radius: 50%;
  background: #e8f0fe;
  border: 3px solid #1a73e8;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #0b57d0;
}
.practice-res-score.high {
  background: #e6f4ea;
  border-color: #1e8e3e;
  color: #137333;
}
.practice-res-score strong {
  font-size: 26px;
  line-height: 1;
}
.practice-res-score span {
  font-size: 11px;
  margin-top: 2px;
}
.practice-res-dims {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}
.practice-res-dims span {
  font-size: 12.5px;
  padding: 2px 10px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid #dadce0;
  color: #3c4043;
}
.practice-res-meta p {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
}
.practice-res-perfect {
  padding: 14px 16px;
  border-radius: 10px;
  background: #e6f4ea;
  color: #137333;
  font-weight: 500;
}
.practice-res-issues {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 320px;
  overflow-y: auto;
}
.practice-issue-row {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #e0e3e7;
  background: #fffdf7;
}
.practice-issue-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12.5px;
  margin-bottom: 6px;
}
.practice-issue-prompt {
  margin: 0 0 4px;
  font-size: 13px;
  color: #1f1f1f;
}
.practice-issue-reason {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
}
</style>
