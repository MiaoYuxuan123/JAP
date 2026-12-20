<template>
  <div class="wb-root" v-loading="loading" @keydown="onWorkbenchKey">
    <!-- 顶部：与协同标注 AnnotateView / SegmentView 统一 M3 顶栏规范 -->
    <header class="wb-header">
      <div class="wb-header-row">
        <div class="wb-header-left">
          <button type="button" class="wb-back-btn" @click="goBack">
            <ArrowLeft :size="15" /> {{ route.query.report || route.query.revise ? '返回批改报告' : workbenchOrigin?.label || (route.params.assignmentId ? '返回教学任务' : isTeacher() ? '返回案例素材库' : '返回案例学习') }}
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

        <!-- 模式即时切换器 -->
        <div v-if="!route.params.assignmentId" class="wb-mode-switcher" role="group" aria-label="实训模式切换">
          <button
            v-for="m in modes"
            :key="m.key"
            type="button"
            class="wb-mode-btn"
            :class="{ active: currentMode === m.key }" :aria-pressed="currentMode === m.key"
            @click="switchMode(m.key)"
          >
            {{ m.label }}
          </button>
        </div>

        <div class="wb-actions">
          <template v-if="route.params.assignmentId && !isReadonly && saveStatusText">
            <button v-if="draftSaveState === 'error'" type="button" class="wb-save-pill error" @click="flushPendingDraft">
              {{ saveStatusText }}
            </button>
            <span v-else role="status" class="wb-save-pill" :class="draftSaveState">{{ saveStatusText }}</span>
          </template>
          <el-switch
            v-model="showPlainChinese"
            active-text="法学语义"
            inactive-text="专业代码"
            size="small"
            class="wb-semantic-switch"
          />
          <button type="button" class="wb-tool-btn" @click="dictDrawer = true">
            <BookOpen :size="15" /> 法源词典
          </button>
          <WorkbenchGuide v-if="!loading && !loadError && !isReadonly && caseData.cleanText"
            :mode="currentMode" :assignment="!!route.params.assignmentId" :relation-quiz="isAssignmentRelationQuiz"
            :auto-start="!route.query.report && !caseData.hasSubmitted && !caseData.draft?.propositions?.length" />
          <button type="button" class="wb-tool-btn assistant-trigger" @click="assistantDrawer = true">
            <MessageCircleQuestion :size="15" /> 类题助手
          </button>
          <template v-if="currentMode !== 'XRAY'">
            <div class="wb-history-buttons">
              <button type="button" class="wb-icon-btn" :disabled="isReadonly || !undoStack.length"
                title="撤销（Ctrl / ⌘ + Z）" aria-label="撤销" aria-keyshortcuts="Control+z Meta+z" @click="undo">
                <Undo2 :size="15" />
              </button>
              <button type="button" class="wb-icon-btn" :disabled="isReadonly || !redoStack.length"
                title="重做（Ctrl / ⌘ + Shift + Z）" aria-label="重做" aria-keyshortcuts="Control+Shift+z Meta+Shift+z Control+y" @click="redo">
                <Redo2 :size="15" />
              </button>
            </div>
            <button
              v-if="isReadonly && caseData.latestSubmissionId"
              type="button"
              class="wb-submit-btn"
              @click="router.push(`/learning/submissions/${caseData.latestSubmissionId}`)"
            >
              查看批改结果 →
            </button>
            <button v-else type="button" class="wb-submit-btn" :disabled="submitting || isReadonly || loading || !!loadError" @click="openSubmitModal">
              <Sparkles :size="15" /> {{ route.params.assignmentId ? '提交作答' : '提交并对照' }}
            </button>
          </template>
          <template v-else>
            <button type="button" class="wb-submit-btn" @click="switchMode('ELEMENT_QUIZ')">
              进入闯关实训 →
            </button>
          </template>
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

    <!-- 主体双栏：左侧卷宗阅读器 + 右侧图谱与工具 -->
    <div v-if="loadError" class="teaching-error" role="alert">
      {{ loadError }} <el-button link type="primary" @click="loadCase">重新加载</el-button>
    </div>
    <main v-else ref="layout" class="wb-main-grid" :style="{ '--paper-ratio': paperRatio + '%' }">
      <!-- 左栏：裁判文书卷宗 -->
      <section class="wb-panel wb-paper-panel">
        <div class="paper-header">
          <div class="paper-title-group">
            <strong>裁判理由原文</strong>
          </div>
          <span v-if="caseData.caseNo" class="case-no-badge">{{ caseData.caseNo }}</span>
          <el-popover placement="bottom-end" trigger="click" :width="260" @show="selectionPopover.visible = false">
            <template #reference>
              <button class="wb-tool-btn reading-options" type="button" aria-label="阅读设置"><Type :size="15" /> 阅读设置</button>
            </template>
            <div class="reading-settings">
              <div v-for="item in readingOptions" :key="item.key" role="group" :aria-label="item.label">
                <strong>{{ item.label }}</strong>
                <button v-for="([label, value]) in item.values" :key="value" type="button"
                  :aria-pressed="reading[item.key] === value" @click="reading[item.key] = value">{{ label }}</button>
              </div>
              <button type="button" @click="resetReading">恢复默认排版</button>
            </div>
          </el-popover>
        </div>

        <div v-if="!isReadonly && currentMode !== 'XRAY'" class="paper-guide">
          <span>{{ revisionHint || modeHint }}</span>
          <button v-if="revisionHint && (hasRange || route.query.rel)" type="button" @click="locateRevision">重新定位</button>
        </div>

        <!-- 透视滤镜：仅说理透视镜模式显示，就近作用于原文 -->
        <div v-if="currentMode === 'XRAY'" class="xray-toolbar">
          <div class="xray-filter-row">
            <span class="filter-title">透视滤镜</span>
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
          </div>
          <div v-if="spotlightPropId" class="xray-tip-row">
            <button type="button" class="clear-spot-btn" @click="clearSpotlight">
              清除聚光 ({{ spotlightPropId }}) ×
            </button>
          </div>
        </div>

        <div v-if="paperNote" class="paper-focus">
          <span class="focus-label">{{ route.params.assignmentId ? '任务说明' : '争议焦点' }}</span>
          <p>{{ paperNote }}</p>
        </div>

        <article
          ref="paperEl"
          class="legal-paper-body"
          tabindex="0" aria-label="裁判理由原文"
          :style="{ fontSize: reading.font + 'px', lineHeight: reading.spacing }"
          @mouseup="onPaperMouseUp"
        >
          <template v-for="(seg, idx) in renderedSegments" :key="idx">
            <span v-if="seg.type === 'plain'" class="plain-seg" :class="{ dimmed: isDimmedPlain, revision: seg.revision }">{{ seg.text }}</span>
            <template v-else>
              <mark
                class="prop-mark"
                :data-prop="seg.prop.propId"
                tabindex="0" role="button"
                @keydown.enter.prevent="selectProp(seg.prop)"
                @keydown.space.prevent="selectProp(seg.prop)"
                :class="[
                  markToneClass(seg.prop.tag),
                  {
                    selected: activePropId === seg.prop.propId,
                    revision: seg.revision,
                    dimmed: isPropDimmed(seg.prop),
                    unlabeled: !seg.prop.tag
                  }
                ]"
                @click.stop="selectProp(seg.prop)"
              ><sup class="prop-badge" :class="markToneClass(seg.prop.tag)">{{ seg.prop.propId }}<em v-if="seg.prop.tag"> · {{ formatTag(seg.prop.tag) }}</em><em v-else-if="!isSegmentationOnly"> · 待定性</em></sup>{{ seg.text }}</mark>
            </template>
          </template>
        </article>

        <!-- XRAY 模式教研室导读 -->
        <div v-if="currentMode === 'XRAY' && caseData.teacherNote" class="expert-note-box">
          <strong>教研室导读</strong>{{ caseData.teacherNote }}
        </div>
      </section>

      <!-- 右栏：实时论证图谱 + 当前模式的构建工具 -->
      <div class="panel-resizer" role="separator" tabindex="0" aria-orientation="vertical"
        aria-label="调整原文宽度" aria-valuemin="35" aria-valuemax="60" :aria-valuenow="paperRatio"
        title="拖动或用左右方向键调整宽度，双击恢复"
        @pointerdown="beginResize" @pointermove="resizePaper" @dblclick="paperRatio = 52"
        @keydown.left.prevent="setRatio(paperRatio - 2)" @keydown.right.prevent="setRatio(paperRatio + 2)"
        @keydown.home.prevent="paperRatio = 35" @keydown.end.prevent="paperRatio = 60" />
      <section class="wb-right-panel">
        <!-- Lv.1 要素定性快筛 -->
        <div v-if="currentMode === 'ELEMENT_QUIZ'" class="wb-panel quiz-panel">
          <div class="quiz-head">
            <div class="quiz-head-title">
              <strong>要素定性闯关</strong>
              <span class="quiz-count">{{ labeledCount }} / {{ propositions.length }}</span>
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
                <span class="tag-pill" :class="markToneClass(activeProp.tag)">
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
                      :title="opt.hint || opt.name"
                      :aria-pressed="activeProp.tag === opt.code"
                      :class="{ selected: activeProp.tag === opt.code }"
                      :disabled="isReadonly"
                      @click="assignTagToActive(opt.code, true)"
                    >
                      <strong>{{ showPlainChinese ? opt.name : opt.code }}</strong>
                    </button>
                  </div>
                </div>
              </div>
            </div>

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
        </div>

        <!-- XRAY / Lv.2 / Lv.3：图谱 + 构建工具 -->
        <template v-else>
          <div class="wb-panel graph-stage-card">
            <div class="graph-stage-head">
              <strong>论证图 <small v-if="propositions.length" class="node-hint">{{ picking ? '点击节点选择或取消成员' : '点击要素定位原文' }}</small></strong>
              <button v-if="canBuild" type="button" class="pick-mode" :aria-pressed="picking" @click="picking = !picking">
                {{ picking ? '退出图选' : '从图中选成员' }}
              </button>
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
                :active-relation-id="picking ? '' : activeRelationId"
                :active-prop-id="activePropId"
                :include-unlinked="canBuild && (picking || !graphRelations.length)"
                :member-ids="relDraft.members" @select-prop="onGraphProp"
                @select-relation="onGraphRelation"
              />
            </div>
          </div>

          <div class="wb-panel tool-card">
            <div class="tool-head">
              <strong>{{ toolHeadTitle }}</strong>
              <span class="tool-count">{{ toolHeadCount }}</span>
            </div>

            <!-- 教学关系专项：固定成员关系类型判别题卡 -->
            <div v-if="currentMode !== 'XRAY' && !isSegmentationOnly && isAssignmentRelationQuiz" class="builder-body">
              <div class="rel-quiz-list">
                <div
                  v-for="r in relations"
                  :key="r.relId"
                  class="rel-quiz-card" :data-rel="r.relId"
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
                    <span class="rel-quiz-status" :class="{ done: Boolean(r.type) }">
                      {{ r.type ? (showPlainChinese ? relationTypeName(r.type) : r.type) : '待判别' }}
                    </span>
                  </div>
                  <div class="rel-quiz-choices">
                    <button
                      v-for="rt in relationTypes"
                      :key="rt.code"
                      type="button"
                      class="rel-quiz-choice-btn"
                      :class="{ selected: r.type === rt.code }"
                      :disabled="isReadonly"
                      @click.stop="setQuizRelationType(r, rt.code)"
                    >
                      <b>{{ rt.code }}<template v-if="showPlainChinese"> {{ rt.label }}</template></b>
                    </button>
                  </div>
                </div>
                <div v-if="!relations.length" class="builder-preview-line" style="text-align: center">暂无待判别的关系题</div>
              </div>
            </div>

            <!-- 自由搭建关系 -->
            <div v-else-if="currentMode !== 'XRAY' && !isSegmentationOnly" class="builder-body">
              <div v-if="currentMode === 'FULL_GRAPH' && activeProp && !isReadonly" class="quick-retag">
                <span>当前选中 <b>{{ activeProp.propId }}</b></span>
                <el-select :model-value="activeProp.tag" aria-label="修改要素性质" @change="assignTagToActive($event)" size="small" style="width: 140px" placeholder="修改性质">
                  <el-option v-for="opt in flatTagOptions" :key="opt.code" :label="`${opt.code} ${opt.name}`" :value="opt.code" />
                </el-select>
                <button type="button" class="del-link" @click.stop="removeMember(activeProp.propId)">删除要素</button>
              </div>

              <div class="rel-type-row">
                <button
                  v-for="rt in relationTypes"
                  :key="rt.code"
                  type="button"
                  class="rel-type-pill"
                  :class="{ active: relDraft.type === rt.code }" :aria-pressed="relDraft.type === rt.code"
                  :disabled="isReadonly"
                  @click="changeDraftRelType(rt.code)"
                >
                  <b>{{ rt.code }}<template v-if="showPlainChinese"> {{ rt.label }}</template></b>
                </button>
              </div>

              <div class="pick-split">
                <div class="pick-col">
                  <div class="pick-col-head">要素</div>
                  <div class="pick-tokens">
                    <button
                      v-for="p in propositions"
                      :key="p.propId"
                      type="button"
                      class="token-btn"
                      :class="[markToneClass(p.tag), { active: relDraft.members.includes(p.propId) }]"
                      :title="p.text"
                      :disabled="isReadonly"
                      :aria-pressed="relDraft.members.includes(p.propId)" @click="toggleDraftMember(p.propId)"
                    >
                      {{ p.propId }} · {{ formatTag(p.tag) || '未定性' }}
                    </button>
                  </div>
                </div>
                <div class="pick-col rel-col">
                  <div class="pick-col-head">关系</div>
                  <div class="pick-tokens">
                    <div v-for="r in relations" :key="r.relId" class="relation-entry">
                      <button type="button" class="token-btn rel-token"
                        :class="{ active: relDraft.members.includes(r.relId) }"
                        :title="blocked.has(r.relId) ? '不能引用自身或依赖当前关系的关系' : humanizeRelation(r)"
                        :disabled="isReadonly || blocked.has(r.relId)" :aria-pressed="relDraft.members.includes(r.relId)"
                        @click="toggleDraftMember(r.relId)">{{ r.relId }}:{{ r.expression || '待判别' }}</button>
                      <template v-if="!isReadonly">
                        <button type="button" :disabled="!!editing" :aria-label="'编辑关系 ' + r.relId" @click="editRelation(r)">编辑</button>
                        <button type="button" :disabled="!!editing" :aria-label="'删除关系 ' + r.relId" @click="removeMember(r.relId)">删除</button>
                      </template>
                    </div>
                    <span v-if="!relations.length" class="pick-empty">暂无</span>
                  </div>
                </div>
              </div>

              <div v-if="!isReadonly" class="draft-preview" role="status">
                <span><b v-if="editing">编辑 {{ editing }} · </b>{{ draftHint }}</span>
                <button v-if="binary && relDraft.members.length === 2" type="button" @click="relDraft.members.reverse()">交换方向</button>
              </div>
              <div class="builder-actions">
                <button v-if="editing" type="button" class="wb-ghost-btn" @click="cancelEdit">取消编辑</button>
                <button type="button" class="wb-ghost-btn" :disabled="isReadonly || !relDraft.members.length" @click="relDraft.members = []">清空所选</button>
                <button type="button" class="wb-primary-btn" :disabled="isReadonly || relDraft.members.length < 2 || (binary && relDraft.members.length !== 2)" @click="addRelationFromDraft">{{ editing ? '保存修改' : '添加关系' }}</button>
              </div>
            </div>

            <!-- 清单：XRAY 标准解析 / 文本切割命题片段 -->
            <div v-else class="list-body">
              <div class="list-scroll">
                <div
                  v-for="p in propositions"
                  :key="p.propId"
                  class="compact-prop-row"
                  :class="{ active: activePropId === p.propId }"
                  @click="selectProp(p)"
                >
                  <b>{{ p.propId }}</b>
                  <span v-if="!isSegmentationOnly" class="tag-pill" :class="markToneClass(p.tag)">{{ formatTag(p.tag) || '未标' }}</span>
                  <span class="cp-text">{{ p.text }}</span>
                  <button v-if="isSegmentationOnly && !isReadonly" type="button" class="del-link" @click.stop="removeMember(p.propId)">删除</button>
                </div>
                <div
                  v-for="r in relations"
                  :key="r.relId"
                  class="compact-rel-row"
                  :class="{ active: activeRelationId === r.relId }"
                  @click="activeRelationId = activeRelationId === r.relId ? '' : r.relId"
                >
                  <b>{{ r.relId }}</b>
                  <code>{{ r.expression || '待判别关系' }}</code>
                  <span class="cp-text">{{ humanizeRelation(r) }}</span>
                  <button v-if="currentMode !== 'XRAY' && !isAssignmentRelationQuiz && !isReadonly" type="button" class="del-link" @click.stop="removeMember(r.relId)">删除</button>
                </div>
              </div>
            </div>
          </div>
        </template>
      </section>
    </main>

    <!-- Lv.3 / 文本切割 划词悬浮定性菜单 -->
    <div
      v-if="selectionPopover.visible"
      class="selection-popover" role="group" aria-label="处理选中文段"
      :style="{ left: `${selectionPopover.x}px`, top: `${selectionPopover.y}px` }"
    >
      <div class="pop-head">
        <span>{{ isSegmentationOnly ? '确认提取为独立命题片段：' : '提取为新要素并选择法律性质：' }}</span>
        <button type="button" aria-label="关闭选段菜单" @click="closeSelection">×</button>
      </div>
      <button type="button" class="assist-chip highlight selection-search" :disabled="assistantBusy" @click="searchSelection">
        <MessageCircleQuestion :size="15" /> 用选中文段查相似案例
      </button>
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
          <b>{{ opt.code }}</b> {{ opt.name }}
        </button>
      </div>
    </div>

    <!-- 提交自评反思弹窗 -->
    <el-dialog v-model="submitModalVisible" :show-close="!submitting" :close-on-click-modal="!submitting" :close-on-press-escape="!submitting" title="确认提交本篇作答" width="min(500px, 94vw)">
      <el-alert v-if="submitWarning" :title="submitWarning" type="warning" :closable="false" show-icon />
      <el-alert v-if="route.params.assignmentId && caseData.allowRetry === false" title="本篇只能提交一次，提交后无法修改。" type="warning" :closable="false" />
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
        <el-form-item v-if="!route.params.assignmentId && !route.params.materialId" label="复盘或疑问（选填）">
          <el-input
            v-model="reflectionNote" :readonly="submitting"
            type="textarea"
            :rows="3"
            placeholder="例如：本案中我对第②句属于法条复述(GM-L)还是法律解释(GM-I)不太确定…"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="submitModalVisible = false">返回继续检查</el-button>
        <el-button type="primary" :loading="submitting" @click="submitAttemptNow">提交并查看批改</el-button>
      </template>
    </el-dialog>

    <!-- 案例库自选练习即时批改结果弹窗 -->
    <el-dialog v-model="practiceResultVisible" title="自选练习即时批改诊断" width="min(600px, 94vw)">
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
            <p v-if="practiceResult.practiceId">第 {{ practiceResult.version }} 次作答已保存，可在「案例学习 → 练习记录」中查看。</p>
          </div>
        </div>
        <div v-if="!(practiceResult.issues || []).length" class="practice-res-perfect">
          全部正确！你已准确掌握本案的标准论证解构。
        </div>
        <div v-else class="practice-res-issues">
          <div v-for="(it, idx) in practiceResult.issues" :key="it.key || idx" class="practice-issue-row">
            <div class="practice-issue-top">
              <el-tag size="small" type="warning">{{ it.type }}</el-tag>
              <span>作答：<b>{{ it.studentAnswer }}</b> → 标准：<b>{{ it.expectedAnswer }}</b></span>
            </div>
            <p class="practice-issue-prompt">“{{ it.prompt }}”</p>
            <p class="practice-issue-reason">{{ it.reason }}</p>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button @click="practiceResultVisible = false; switchMode('XRAY')">查看说理透视镜</el-button>
        <template v-if="practiceResult && !isTeacher()">
          <el-button v-if="practiceResult.issues?.length && practiceResult.totalScore < 100" type="primary" @click="practiceResultVisible = false">订正错题</el-button>
          <el-button v-else type="primary" @click="router.push('/learning/cases')">练习其他案例</el-button>
        </template>
      </template>
    </el-dialog>

    <!-- 类题助手侧边抽屉（自动屏蔽当前考核案例答案，仅检索相似案例与个人历史作答） -->
    <el-drawer v-model="assistantDrawer" title="类题助手" size="min(460px, 100vw)">
      <div class="assist-drawer-body">
        <p class="assist-desc">输入争点、法条或文书片段，查找相似案例和自己的历史作答。检索会排除当前考核案例的答案。</p>

        <div class="assist-quick-chips">
          <button
            v-if="activeProp"
            type="button"
            class="assist-chip highlight"
            :disabled="assistantBusy"
            @click="askQuickQuestion(`请帮我找与以下文句争点相似的案例：「${(activeProp.text || '').slice(0, 60)}」`)"
          >
            检索当前选中句（{{ activeProp.propId }}）的类似案例
          </button>
          <button
            v-for="q in assistantPresets"
            :key="q"
            type="button"
            class="assist-chip"
            :disabled="assistantBusy"
            @click="askQuickQuestion(q)"
          >
            {{ q }}
          </button>
        </div>

        <form class="assist-form" @submit.prevent="askAssistant">
          <el-input
            v-model="assistantQuestion"
            aria-label="检索问题或文书片段"
            :readonly="assistantBusy"
            @input="assistantResult = null; assistantError = ''"
            type="textarea"
            :rows="3"
            maxlength="2000"
            placeholder="例如：如何区分法官对法条的阐释（GM-I）与法律条文原文（GM-L）？"
          />
          <div class="assist-form-actions">
            <el-button v-if="assistantResult" text size="small" @click="assistantResult = null; assistantError = ''">清空结果</el-button>
            <el-button type="primary" native-type="submit" :loading="assistantBusy" :disabled="!assistantQuestion.trim()">
              查找相似案例
            </el-button>
          </div>
        </form>

        <p v-if="assistantError" class="assist-error" role="alert">{{ assistantError }}</p>

        <p v-if="assistantBusy" role="status" class="assist-desc">正在查找相似案例和历史作答…</p>
        <div v-if="assistantResult" class="assist-result" aria-live="polite">
          <div class="assist-res-head">
            <el-tag size="small" :type="assistantResult.mode === 'ai' ? 'success' : 'primary'">
              {{ assistantResult.mode === 'ai' ? 'AI 思路指引' : '相似类题检索' }}
            </el-tag>
            <span v-if="assistantResult.notice" class="assist-notice">{{ assistantResult.notice }}</span>
          </div>
          <p class="assist-answer">{{ assistantResult.answer }}</p>

          <div v-if="(assistantResult.sources || []).length" class="assist-sources">
            <strong>参考来源 · 在新标签页打开</strong>
            <a
              v-for="(src, idx) in assistantResult.sources"
              :key="src.id || src.url || idx"
              :href="resolveSourceHref(src.url)"
              target="_blank"
              rel="noopener noreferrer"
              class="assist-source-card"
            >
              <div class="assist-src-top">
                <span class="assist-src-title">[{{ idx + 1 }}] {{ src.title }}</span>
                <span class="assist-src-score">相似度 {{ Math.round((src.score || 0) * 100) }}%</span>
              </div>
              <p class="assist-src-snippet">{{ src.snippet }}</p>
            </a>
          </div>
          <p v-else class="assist-desc">没有找到相关来源。试试缩短文段，或改用案由和关键行为检索。</p>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="assistantDrawer = false">返回当前文书</el-button>
      </template>
    </el-drawer>

    <!-- 活体法源词典侧边抽屉 -->
    <el-drawer v-model="dictDrawer" title="法学院标签规范与真实文书活体正例" size="min(420px, 100vw)">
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
import { reportContext, reportOrigin, taskContext } from '../../teaching/reportNavigation'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import { ArrowLeft, BookOpen, Type, MessageCircleQuestion, Redo2, Sparkles, Undo2 } from 'lucide-vue-next'
import client from '../../api/client'
import WorkbenchGuide from './WorkbenchGuide.vue'
import GraphCanvas from '../../components/GraphCanvas.vue'
import { formatTime, generateRequestKey, isTeacher, tagLabels } from '../../teaching/shared'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const loadError = ref('')
const submitting = ref(false)
const showPlainChinese = ref(true)
const dictDrawer = ref(false)
const assistantDrawer = ref(false)
const assistantQuestion = ref('')
const assistantBusy = ref(false)
const assistantResult = ref(null)
const assistantError = ref('')
const assistantPresets = [
  '如何区分法律条文(GM-L)与法律解释(GM-I)？',
  '如何区分个别事实(SF)与裁判结论(SM)？',
  '组合(J)与匹配(M)关系怎么嵌套？'
]
const submitModalVisible = ref(false)
const reflectionNote = ref('')
const practiceResultVisible = ref(false)
const practiceResult = ref(null)

const caseData = ref({})
const paperNote = computed(() => {
  const { learningGoal, disputeFocus, caseNo } = caseData.value
  if (route.params.assignmentId) return learningGoal?.trim()
  return disputeFocus !== caseNo ? disputeFocus : ''
})
const propositions = ref([])
const relations = ref([])
const activePropId = ref('')
const activeRelationId = ref('')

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
  { key: 'XRAY', label: '说理透视镜' },
  { key: 'ELEMENT_QUIZ', label: 'Lv.1 要素定性' },
  { key: 'RELATION_PUZZLE', label: 'Lv.2 逻辑拼图' },
  { key: 'FULL_GRAPH', label: 'Lv.3 独立解构' }
]

const xrayFilters = [
  { key: 'ALL', label: '全部显影' },
  { key: 'GM', label: '大前提 GM' },
  { key: 'FACT', label: '事实 SF/GF' },
  { key: 'SM', label: '裁判结论 SM' }
]

const tagGroups = [
  {
    groupTitle: '一、大前提 · 一般规范基石（GM）',
    options: [
      { code: 'GM', name: tagLabels['GM'], hint: '未细分具体法源层级的一般规范判断大前提' },
      { code: 'GM-L', name: tagLabels['GM-L'], hint: '成文法条直接引用或复述' },
      { code: 'GM-I', name: tagLabels['GM-I'], hint: '司法解释或法官对条文的推演阐释' },
      { code: 'GM-C', name: tagLabels['GM-C'], hint: '双方合同条款约定或解释' },
      { code: 'GM-U', name: tagLabels['GM-U'], hint: '交易习惯、行业惯例或民间习俗规范' },
      { code: 'GM-M', name: tagLabels['GM-M'], hint: '诚实信用、公平原则等价值判断' },
      { code: 'GM-O', name: tagLabels['GM-O'], hint: '公司章程、政府批复、政策规章' }
    ]
  },
  {
    groupTitle: '二、小前提 · 案件事实与经验（SF / GF）',
    options: [
      { code: 'SF', name: tagLabels['SF'] },
      { code: 'GF', name: tagLabels['GF'] }
    ]
  },
  {
    groupTitle: '三、裁判结论 · 本案规范评价（SM）',
    options: [
      { code: 'SM', name: tagLabels['SM'] }
    ]
  }
]

const flatTagOptions = tagGroups.flatMap((g) => g.options)

const relationTypes = [
  { code: 'A', label: '反对' },
  { code: 'S', label: '支持' },
  { code: 'M', label: '匹配' },
  { code: 'J', label: '组合' },
  { code: 'I', label: '同一' }
]

const assignmentMode = ref('')
const currentMode = computed(() => {
  if (route.params.assignmentId) return String(assignmentMode.value || route.query.mode || 'FULL_GRAPH').toUpperCase()
  return String(route.query.mode || 'XRAY').toUpperCase()
})
const isReadonly = computed(() => Boolean(route.params.assignmentId && caseData.value.readonly))
const isAssignmentRelationQuiz = computed(() => Boolean(route.params.assignmentId) && String(caseData.value.assignmentMode || '').toUpperCase() === 'RELATION')
const isSegmentationOnly = computed(() => currentMode.value === 'SEGMENTATION')
const graphRelations = computed(() => relations.value.filter((r) => Boolean(r.type)))
const answeredRelationCount = computed(() => relations.value.filter((r) => Boolean(r.type)).length)

const draftSaveState = ref('idle')
const draftSavedAt = ref('')
const saveStatusText = computed(() => {
  if (draftSaveState.value === 'saving') return '正在自动保存…'
  if (draftSaveState.value === 'error') return '保存失败 · 点击重试'
  if (draftSaveState.value === 'saved' && draftSavedAt.value === '已恢复草稿') return draftSavedAt.value
  if (draftSaveState.value === 'saved' && draftSavedAt.value) return `已自动保存 ${draftSavedAt.value}`
  return ''
})

const toolHeadTitle = computed(() => {
  if (currentMode.value === 'XRAY') return '要素与关系清单'
  if (isSegmentationOnly.value) return '已切分命题片段'
  if (isAssignmentRelationQuiz.value) return '关系题卡'
  return '论证关系'
})
const toolHeadCount = computed(() => {
  if (currentMode.value === 'XRAY' || isSegmentationOnly.value) return propositions.value.length
  if (isAssignmentRelationQuiz.value) return `${answeredRelationCount.value}/${relations.value.length}`
  return relations.value.length
})

const activeProp = computed(() => propositions.value.find((p) => p.propId === activePropId.value) || propositions.value[0] || null)

const labeledCount = computed(() => propositions.value.filter((p) => Boolean(p.tag)).length)

function resetSelection() {
  cancelEdit()
  activeRelationId.value = ''
  selectionPopover.visible = false
  if (!propositions.value.some(p => p.propId === activePropId.value)) activePropId.value = propositions.value[0]?.propId || ''
}

function snapshotState() {
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  if (undoStack.value.length > 30) undoStack.value.shift()
  redoStack.value = []
}

function onWorkbenchKey(event) {
  if (event.defaultPrevented || event.isComposing || event.altKey || event.target.isContentEditable ||
      event.target.closest('input, textarea, select, [role="textbox"], [role="dialog"]') ||
      submitting.value || isReadonly.value || currentMode.value === 'XRAY') return
  if (event.key === 'Escape' && selectionPopover.visible) {
    event.preventDefault()
    closeSelection()
    return
  }
  if (!event.ctrlKey && !event.metaKey) return
  const key = event.key.toLowerCase()
  if (key !== 'z' && key !== 'y') return
  event.preventDefault()
  if (key === 'y' || event.shiftKey) redo()
  else undo()
}

function canChangeHistory() {
  if (editing.value || relDraft.members.length) {
    ElMessage.info('请先完成关系编辑或清空已选成员，再撤销或重做')
    return false
  }
  return !isReadonly.value && !submitting.value
}

function undo() {
  if (!undoStack.value.length || !canChangeHistory()) return
  redoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const prev = JSON.parse(undoStack.value.pop())
  propositions.value = prev.propositions
  relations.value = prev.relations
  resetSelection()
}

function redo() {
  if (!redoStack.value.length || !canChangeHistory()) return
  undoStack.value.push(JSON.stringify({ propositions: propositions.value, relations: relations.value }))
  const next = JSON.parse(redoStack.value.pop())
  propositions.value = next.propositions
  relations.value = next.relations
  resetSelection()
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

const revisionHint = computed(() => ({
  boundary: '核对所划片段的起止位置，删除后可重新划选。',
  missed: '检查标出的原句，补上遗漏的要素。',
  extra: '核对原句，删除多划的片段。',
  label: '结合上下文，重新判断标出语句的性质。',
  relation: '核对关系成员、类型和方向。'
})[route.query.issue] || '')
const modeHint = computed(() => {
  if (isSegmentationOnly.value) return '划选原文中的完整命题，再确认提取。点击右侧片段可回到原文。'
  if (currentMode.value === 'ELEMENT_QUIZ') return '选择高亮语句的法律性质。点击原文中的其他句子可切换。'
  if (isAssignmentRelationQuiz.value) return '对照原文，逐条判断成员之间的关系。'
  if (!propositions.value.length) return '先划选原文，再为选段选择性质。标出两个要素后可以建立关系。'
  return '点击原文标记可查看或修改要素。建立关系时，按顺序选择成员。'
})
const hasRange = computed(() => Boolean(revisionHint.value && Number(route.query.start) >= 0 &&
  Number(route.query.end) > Number(route.query.start) && Number(route.query.end) <= caseData.value.cleanText?.length))

function revealProp(id) {
  const mark = [...(paperEl.value?.querySelectorAll('[data-prop]') || [])].find(el => el.dataset.prop === id)
  mark?.scrollIntoView({ block: 'nearest' })
}

function locateRevision() {
  const target = paperEl.value?.querySelector('.revision')
  if (hasRange.value && target) {
    const hit = propositions.value.find(p => p.startPos < Number(route.query.end) && p.endPos > Number(route.query.start))
    if (hit) activePropId.value = hit.propId
    target.scrollIntoView({ block: 'center' })
  }
  if (isAssignmentRelationQuiz.value && route.query.rel) {
    const row = [...document.querySelectorAll('.rel-quiz-card')].find(el => el.dataset.rel === route.query.rel)
    if (row) {
      activeRelationId.value = route.query.rel
      row.scrollIntoView({ block: 'nearest' })
    }
  }
}

const renderedSegments = computed(() => {
  const text = caseData.value.cleanText || ''
  if (!text) return []
  const sorted = [...propositions.value]
    .filter((p) => typeof p.startPos === 'number' && typeof p.endPos === 'number' && p.endPos > p.startPos)
    .sort((a, b) => a.startPos - b.startPos)

  const out = []
  const from = Number(route.query.start)
  const to = Number(route.query.end)
  function plain(start, end) {
    if (!hasRange.value || from >= end || to <= start) {
      out.push({ type: 'plain', text: text.slice(start, end) })
      return
    }
    if (start < from) out.push({ type: 'plain', text: text.slice(start, from) })
    out.push({ type: 'plain', revision: true, text: text.slice(Math.max(start, from), Math.min(end, to)) })
    if (to < end) out.push({ type: 'plain', text: text.slice(to, end) })
  }
  let cursor = 0
  for (const p of sorted) {
    const start = Math.max(cursor, Math.min(text.length, p.startPos))
    const end = Math.max(start, Math.min(text.length, p.endPos))
    if (start > cursor) {
      plain(cursor, start)
    }
    if (end > start) {
      out.push({ type: 'prop', text: text.slice(start, end), prop: p, revision: hasRange.value && start < to && end > from })
    }
    cursor = end
  }
  if (cursor < text.length) {
    plain(cursor, text.length)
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
  revealProp(prop.propId)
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
  revealProp(activePropId.value)
}

function assignTagToActive(code, autoAdvance = false) {
  if (!activeProp.value || isReadonly.value) return
  snapshotState()
  activeProp.value.tag = code
  if (autoAdvance) {
    const nextUnlabeled = propositions.value.find((p) => !p.tag)
    if (nextUnlabeled) selectProp(nextUnlabeled)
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
    selectionPopover.visible = false
    ElMessage.warning('所选范围与已有论证要素重叠，请先删除或避开已有片段')
    sel.removeAllRanges()
    return
  }

  selectionPopover.startPos = offsetRange.startPos
  selectionPopover.endPos = offsetRange.endPos
  selectionPopover.text = (caseData.value.cleanText || '').slice(offsetRange.startPos, offsetRange.endPos)
  selectionPopover.x = Math.max(8, Math.min(window.innerWidth - 328, event.clientX - 120))
  selectionPopover.y = Math.max(8, Math.min(window.innerHeight - 348, event.clientY + 12))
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

function closeSelection() {
  selectionPopover.visible = false
  window.getSelection()?.removeAllRanges()
  paperEl.value?.focus({ preventScroll: true })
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
    else activePropId.value = newId
    p.propId = newId
    p.sequenceNo = i + 1
  })
  relations.value.forEach((r) => {
    r.members = (r.members || []).map((m) => idMap.get(m) || m)
    Object.assign(r, normalizeRelationRow(r, r.sequenceNo - 1))
  })
  relDraft.members = relDraft.members.map(id => idMap.get(id) || id)
  propositions.value = nextList
  closeSelection()
}

async function removeMember(id) {
  if (isReadonly.value || isAssignmentRelationQuiz.value) return
  const removed = dependents(id)
  if (removed.size > 1) {
    try {
      await ElMessageBox.confirm(`以下关系也会删除：${[...removed].slice(1).join('、')}。删除后可撤销。`, `删除 ${id}？`, {
        confirmButtonText: '一起删除', cancelButtonText: '保留', type: 'warning'
      })
    } catch { return }
  }
  snapshotState()
  propositions.value = propositions.value.filter(p => !removed.has(p.propId))
  relations.value = relations.value.filter(r => !removed.has(r.relId))
  relations.value.forEach((r, idx) => { r.sequenceNo = idx + 1 })
  resetSelection()
}

function relationTypeName(code) {
  const found = relationTypes.find((rt) => rt.code === code)
  return found ? `${found.code} ${found.label}` : code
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

// 关系构建器逻辑
const layout = ref(null)
const readingOptions = [
  { key: 'font', label: '字号', values: [['标准', 16.5], ['大', 19], ['特大', 22]] },
  { key: 'spacing', label: '行距', values: [['紧凑', 1.75], ['标准', 2.1], ['宽松', 2.45]] }
]
const readingKey = `mingfa:reading:v1:${useAuthStore().user?.id ?? 'guest'}`
const paperRatio = ref(52)
const reading = reactive({ font: 16.5, spacing: 2.1 })
function resetReading() {
  paperRatio.value = 52
  reading.font = 16.5
  reading.spacing = 2.1
}
try {
  const saved = JSON.parse(localStorage.getItem(readingKey) || '{}')
  if (Number.isFinite(saved?.ratio)) setRatio(saved.ratio)
  for (const { key, values } of readingOptions) {
    if (values.some(([, value]) => value === saved?.[key])) reading[key] = saved[key]
  }
} catch { /* 存储不可用时保留本页设置 */ }
let readingFrame
function persistReading() {
  cancelAnimationFrame(readingFrame)
  try { localStorage.setItem(readingKey, JSON.stringify({ ...reading, ratio: paperRatio.value })) } catch { /* 仅在当前页面生效 */ }
}
watch([reading, paperRatio], () => {
  cancelAnimationFrame(readingFrame)
  readingFrame = requestAnimationFrame(persistReading)
})
onBeforeUnmount(() => cancelAnimationFrame(readingFrame))
function setRatio(value) {
  paperRatio.value = Math.min(60, Math.max(35, Math.round(value)))
}
function beginResize(event) {
  if (event.button === 0) event.currentTarget.setPointerCapture(event.pointerId)
}
function resizePaper(event) {
  if (!event.currentTarget.hasPointerCapture(event.pointerId)) return
  const rect = layout.value.getBoundingClientRect()
  setRatio(100 * (event.clientX - rect.left - 23) / (rect.width - 32))
}

const editing = ref('')
const picking = ref(false)
const canBuild = computed(() => !isReadonly.value && !isAssignmentRelationQuiz.value &&
  ['FULL_GRAPH', 'RELATION_PUZZLE'].includes(currentMode.value))
function onGraphProp(prop) {
  selectProp(prop)
  if (canBuild.value && picking.value) toggleDraftMember(prop.propId)
}

function onGraphRelation(id) {
  if (!canBuild.value || !picking.value) return
  if (blocked.value.has(id)) {
    ElMessage.info('不能选择当前关系或引用它的关系，否则会形成循环。')
    return
  }
  if (graphRelations.value.some(r => r.relId === id)) toggleDraftMember(id)
}

function dependents(id) {
  const ids = new Set([id])
  for (const member of ids) {
    for (const rel of relations.value) {
      if (rel.members?.includes(member)) ids.add(rel.relId)
    }
  }
  return ids
}
const blocked = computed(() => editing.value ? dependents(editing.value) : new Set())
function editRelation(rel) {
  if (!canBuild.value || editing.value) return
  if (relDraft.members.length) {
    ElMessage.info('请先添加当前关系或清空所选成员。')
    return
  }
  editing.value = rel.relId
  activeRelationId.value = rel.relId
  relDraft.type = rel.type
  relDraft.members = [...rel.members]
}
function cancelEdit() {
  editing.value = ''
  relDraft.members = []
  picking.value = false
}

const binary = computed(() => !['J', 'I'].includes(relDraft.type))
const draftHint = computed(() => {
  const count = relDraft.members.length
  if (binary.value && count > 2) return '此关系只能选两个成员，请取消多余成员。'
  if (count >= 2) return humanizeRelation(relDraft)
  const prompt = binary.value ? '按方向选择两个成员' : '至少选择两个成员，可继续添加'
  return count ? `已选 ${relDraft.members[0]}，请再选一个成员` : prompt
})

function changeDraftRelType(code) {
  relDraft.type = code
}

function toggleDraftMember(id) {
  if (blocked.value.has(id)) return
  const idx = relDraft.members.indexOf(id)
  if (idx >= 0) {
    relDraft.members.splice(idx, 1)
    return
  }
  if (relDraft.type !== 'J' && relDraft.type !== 'I' && relDraft.members.length >= 2) {
    ElMessage.info('只能选择两个成员。先点击已选成员取消，再选择新成员。')
  } else {
    relDraft.members.push(id)
    revealProp(id)
  }
}

function addRelationFromDraft() {
  if (isReadonly.value) return
  if (binary.value && relDraft.members.length > 2) return
  if (relDraft.members.length < 2) {
    ElMessage.warning('请至少选择 2 个要素或子关系成员')
    return
  }
  const expr = `${relDraft.type}(${relDraft.members.join(', ')})`
  if (relDraft.members.some(id => blocked.value.has(id))) return
  if (relations.value.some(r => r.relId !== editing.value && r.type === relDraft.type &&
    r.members.length === relDraft.members.length && r.members.every((m,i) =>
      binary.value ? m === relDraft.members[i] : relDraft.members.includes(m)))) {
    ElMessage.info('该逻辑关系已存在')
    return
  }
  snapshotState()
  if (editing.value) {
    const index = relations.value.findIndex(r => r.relId === editing.value)
    const original = relations.value[index]
    relations.value[index] = normalizeRelationRow({ ...original, type: relDraft.type, members: relDraft.members }, index)
    activeRelationId.value = original.relId
    cancelEdit()
    ElMessage.success('关系已更新')
    return
  }
  const maxId = relations.value.reduce((max, r) => Math.max(max, Number(String(r.relId).slice(1)) || 0), 0)
  const relId = `R${maxId + 1}`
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
  cancelEdit()
}

function humanizeRelation(r) {
  const m = r.members || []
  if (!r.type) return `待判别关系：${m.join(' → ')}`
  const map = {
    J: `${m.join(' 与 ')} 共同合取`,
    M: `${m[0]} 涵摄匹配规范 ${m[1]}`,
    S: `${m[0]} 支持结论 ${m[1]}`,
    A: `${m[0]} 反驳否定 ${m[1]}`,
    I: `${m.join(' 与 ')} 语义同一`
  }
  return map[r.type] || r.expression || `${r.type}(${m.join(', ')})`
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

function switchMode(nextMode) {
  if (route.params.assignmentId || nextMode === currentMode.value) return
  if (route.params.materialId) {
    router.replace({ path: `/learn/material/${route.params.materialId}`, query: { ...route.query, mode: nextMode, revise: undefined } })
    return
  }
  router.replace({ path: `/learn/workbench/${route.params.caseCode}`, query: { ...route.query, mode: nextMode, revise: undefined } })
}

const workbenchOrigin = computed(() => route.query.from
  ? reportOrigin(route, isTeacher())
  : null)

function goBack() {
  if (route.params.caseCode && /^\d+$/.test(String(route.query.revise))) {
    return router.push({ path: `/learn/report/${route.query.revise}`, query: reportContext(route.query) })
  }
  if (route.params.assignmentId && /^\d+$/.test(String(route.query.report))) {
    router.push({ path: `/learning/submissions/${route.query.report}`, query: { ...reportContext(route.query), index: route.query.index } })
    return
  }
  if (workbenchOrigin.value?.to) return router.push(workbenchOrigin.value.to)
  if (route.params.assignmentId) { router.push({ path: '/learning/tasks', query: taskContext(route.query) }); return }
  router.push(isTeacher() ? '/teaching/materials' : '/learning/cases')
}

function resolveSourceHref(url) {
  if (!url) return '#'
  return router.resolve(url).href
}

function searchSelection() {
  assistantDrawer.value = true
  askQuickQuestion(selectionPopover.text.trim().slice(0, 2000))
}

function askQuickQuestion(text) {
  if (assistantBusy.value) return
  assistantQuestion.value = text
  askAssistant()
}

async function askAssistant() {
  const q = assistantQuestion.value.trim()
  if (!q || assistantBusy.value) return
  const seq = loadSeq
  assistantResult.value = null
  assistantBusy.value = true
  assistantError.value = ''
  try {
    const payload = { question: q }
    if (route.params.assignmentId) payload.assignmentId = Number(route.params.assignmentId)
    if (route.params.materialId) payload.materialId = Number(route.params.materialId)
    if (route.params.caseCode) payload.caseCode = String(route.params.caseCode)
    const result = await client.post('/teaching/assistant', payload, { timeout: 12000 })
    if (seq === loadSeq) assistantResult.value = result
  } catch (e) {
    if (seq !== loadSeq) return
    assistantError.value = e.response?.data?.message || '类题助手暂时没有响应，请稍后再试。'
  } finally {
    if (seq === loadSeq) assistantBusy.value = false
  }
}

const hydrating = ref(false)
const activeDraftScope = ref(null)
let draftTimer = null
let pendingDraft = null
let inFlightSave = null
let loadSeq = 0
let submissionKey = ''
let practiceBaseline = ''
function practiceState() {
  return JSON.stringify([propositions.value, relations.value, reflectionNote.value])
}
function uncommittedEdits() {
  if (loading.value || loadError.value || isReadonly.value || currentMode.value === 'XRAY') return ''
  if (!route.params.assignmentId && practiceBaseline && practiceState() !== practiceBaseline) {
    return '自主练习尚未提交，离开后将丢失本次修改。'
  }
  if (editing.value) {
    const original = relations.value.find(r => r.relId === editing.value)
    if (original?.type === relDraft.type && JSON.stringify(original.members) === JSON.stringify(relDraft.members)) return ''
    return '当前关系的修改尚未确认，离开后将丢失这部分修改。'
  }
  return relDraft.members.length ? '已选成员尚未添加为关系，离开后将清空这次选择。' : ''
}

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
  const seq = ++loadSeq
  reflectionNote.value = ''
  assistantDrawer.value = false
  assistantBusy.value = false
  assistantQuestion.value = ''
  assistantError.value = ''
  assistantResult.value = null
  selectionPopover.visible = false
  if (pendingDraft || inFlightSave) {
    await flushPendingDraft()
  }
  if (seq !== loadSeq) return
  loadError.value = ''
  loading.value = true
  hydrating.value = true
  activeDraftScope.value = null
  spotlightPropId.value = ''
  activeRelationId.value = ''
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
      const [mat, exemplarsRes] = await Promise.all([
        client.get(`/teaching/materials/${matId}`),
        client.get('/training/exemplars').catch(() => [])
      ])
      if (seq !== loadSeq) return
      const exemplars = Array.isArray(exemplarsRes) ? exemplarsRes : (exemplarsRes?.data || [])
      const stdProps = (mat.standard?.propositions || []).map((p) => ({ ...p }))
      const stdRels = (mat.standard?.relations || []).map((r, i) => normalizeRelationRow(r, i))
      caseData.value = {
        id: mat.id,
        title: mat.title,
        caseCode: mat.seedCode || `CASE-${mat.id}`,
        caseNo: mat.caseNo || '',
        difficulty: (mat.tags || [])[0] || '示范案例',
        cleanText: mat.body || '',
        disputeFocus: (mat.tags || []).length ? `核心议题：${mat.tags.join(' · ')}` : (mat.caseNo || ''),
        tagDictionary: exemplars
      }
      if (currentMode.value === 'XRAY') {
        propositions.value = stdProps
        relations.value = stdRels
      } else if (currentMode.value === 'ELEMENT_QUIZ') {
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
      return
    }
    const code = route.params.caseCode
    const res = await client.get(`/training/cases/${code}`, { params: { mode: currentMode.value } })
    if (seq !== loadSeq) return
    const data = res?.caseCode ? res : (res?.data?.data || res?.data || {})
    caseData.value = data

    if (route.query.revise && currentMode.value !== 'XRAY') {
      if (!/^\d+$/.test(String(route.query.revise))) throw new Error('答卷编号无效')
      const previous = await client.get(`/training/attempts/${route.query.revise}`)
      if (seq !== loadSeq) return
      if (previous.caseCode !== code || previous.trainingMode !== currentMode.value) {
        loadError.value = '该答卷与当前案例或练习模式不匹配，请从批改报告重新进入。'
        return
      }
      propositions.value = previous.studentPropositions || []
      relations.value = previous.studentRelations || []
      ElMessage.success('已载入上次答卷，可在原有标注上订正')
    } else {
      propositions.value = (data.propositions || []).map((p) => ({ ...p }))
      relations.value = (data.relations || []).map((r) => ({ ...r }))
    }

    activePropId.value = propositions.value[0]?.propId || ''
  } catch (error) {
    if (seq === loadSeq) loadError.value = error.response?.data?.message || '文书加载失败，请检查网络后重试。'
  } finally {
    // 初始化写入的数据不应触发草稿保存。
    await nextTick()
    if (seq === loadSeq) {
      loading.value = false
      hydrating.value = false
      if (!route.params.assignmentId) practiceBaseline = practiceState()
      if (revisionHint.value) await nextTick(locateRevision)
    }
  }
}

const submitWarning = computed(() => {
  if (currentMode.value === 'ELEMENT_QUIZ') {
    const left = propositions.value.length - labeledCount.value
    if (left) return `还有 ${left} 句未选择标签。`
  }
  if (isAssignmentRelationQuiz.value) {
    const left = relations.value.length - answeredRelationCount.value
    if (left) return `还有 ${left} 条关系未判断。`
  } else if (relDraft.members.length) return '当前选中的成员还没有添加为关系，提交时不会包含这条关系。'
  if (currentMode.value === 'FULL_GRAPH' && !relations.value.length) return '尚未建立论证关系，请核对是否遗漏。'
  return ''
})

function openSubmitModal() {
  if (editing.value) {
    ElMessage.warning('请先保存关系修改或取消编辑。')
    return
  }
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
  if (isReadonly.value || submitting.value) return
  submitting.value = true
  try {
    if (route.params.assignmentId) {
      const targetAssignmentId = activeDraftScope.value?.assignmentId || String(route.params.assignmentId)
      const targetCaseId = activeDraftScope.value?.caseId || String(route.params.caseId)
      clearTimeout(draftTimer)
      draftTimer = null
      if (inFlightSave) await inFlightSave
      const res = await client.post(`/teaching/assignments/${targetAssignmentId}/cases/${targetCaseId}/submissions`, {
        requestKey: submissionKey ||= generateRequestKey(),
        propositions: propositions.value,
        relations: relations.value
      })
      pendingDraft = null
      cancelEdit()
      submitModalVisible.value = false
      ElMessage.success('已提交，可以查看批改结果')
      router.push({ path: `/learning/submissions/${res.id}`, query: reportContext(route.query) })
      return
    }
    if (route.params.materialId) {
      const res = await client.post(`/teaching/materials/${route.params.materialId}/practice`, {
        trainingMode: currentMode.value,
        propositions: propositions.value,
        relations: relations.value
      })
      submitModalVisible.value = false
      practiceBaseline = practiceState()
      cancelEdit()
      practiceResult.value = res
      practiceResultVisible.value = true
      ElMessage.success('已完成标准解构比对诊断！')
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
    practiceBaseline = practiceState()
    cancelEdit()
    submitModalVisible.value = false
    ElMessage.success('已完成法学院专家图谱比对诊断！')
    router.push({ path: `/learn/report/${report.attemptId}`, query: reportContext(route.query) })
  } catch (error) {
    if (pendingDraft) await flushPendingDraft()
    ElMessage.error(error.response?.data?.message || '未能确认提交结果，请检查网络和任务状态。')
  } finally {
    submitting.value = false
  }
}

watch([propositions, relations], () => {
  submissionKey = ''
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

async function confirmDraftOnLeave() {
  if (submitting.value) {
    ElMessage.info('正在提交，请稍候再离开')
    return false
  }
  const message = uncommittedEdits()
  if (message) {
    try {
      await ElMessageBox.confirm(message, '还有未完成的操作', {
        confirmButtonText: '放弃并离开', cancelButtonText: '继续作答', type: 'warning', autofocus: false
      })
    } catch { return false }
  }
  if (!pendingDraft && !inFlightSave) return true
  await flushPendingDraft()
  if (!pendingDraft) return true
  try {
    await ElMessageBox.confirm('最新修改还没有保存。离开后，这些修改将丢失。', '草稿保存失败', {
      confirmButtonText: '留在此页',
      cancelButtonText: '放弃修改并离开',
      distinguishCancelAndClose: true,
      type: 'warning'
    })
  } catch (action) {
    if (action === 'cancel') {
      pendingDraft = null
      return true
    }
  }
  return false
}

onBeforeRouteUpdate(confirmDraftOnLeave)
onBeforeRouteLeave(confirmDraftOnLeave)

function handleBeforeUnload(event) {
  if (submitting.value || pendingDraft || inFlightSave || uncommittedEdits()) {
    event.preventDefault()
    event.returnValue = ''
  }
}

onMounted(() => window.addEventListener('beforeunload', handleBeforeUnload))
onBeforeUnmount(() => {
  ++loadSeq
  window.removeEventListener('beforeunload', handleBeforeUnload)
  if (pendingDraft) flushPendingDraft()
})
// App 按完整路径重建工作台，避免旧实例在跳转时再次请求下一页数据。
onMounted(loadCase)
</script>

<style scoped>
/* ===== 工作台整体：对齐协同标注 M3 全屏顶栏 + 双栏工作区 ===== */
.wb-root {
  height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 0;
  padding: 0;
  background: #f8f9fa;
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

/* 分段式模式切换器 */
.wb-mode-switcher {
  flex: none;
  display: flex;
  gap: 2px;
  padding: 3px;
  border-radius: 999px;
  background: #f1f3f4;
}
.wb-mode-btn {
  border: 0;
  border-radius: 999px;
  padding: 6px 14px;
  background: transparent;
  color: #5f6368;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}
.wb-mode-btn:hover {
  color: #202124;
}
.wb-mode-btn.active {
  background: #fff;
  color: #0b57d0;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(60, 64, 67, 0.25);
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
.wb-history-buttons { display: flex; gap: 4px; }
.wb-semantic-switch {
  margin-right: 2px;
  flex-shrink: 0;
}
.wb-actions :deep(.guide-trigger),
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

/* ===== 主体双栏 ===== */
.wb-main-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, var(--paper-ratio)) 14px minmax(0, 1fr);
  gap: 0;
  padding: 14px 16px 16px;
}

.wb-panel {
  background: #fff;
  border: 1px solid #dadce0;
  border-radius: 16px;
}

/* ===== 左栏：卷宗 ===== */
.wb-paper-panel {
  min-height: 0;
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
  padding: 10px 18px;
  flex-wrap: wrap;
  border-bottom: 1px solid #eceef0;
}
.reading-options { margin-left: auto; }
.reading-settings { display: grid; gap: 12px; }
.reading-settings > div { display: flex; gap: 6px; align-items: center; justify-content: space-between; }
.reading-settings button {
  min-height: 34px; min-width: 50px; font-size: 13px;
  border-radius: 9px; border: 1px solid #dadce0; background: #fff; cursor: pointer;
}
.reading-settings button:hover { background: #f1f6fe; }
.reading-settings button[aria-pressed="true"] { color: #174ea6; background: #e8f0fe; border-color: #6395df; }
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
  max-width: 100%;
  overflow-wrap: anywhere;
  flex: 0 1 auto;
  padding: 3px 10px;
  border-radius: 8px;
  background: #f1f3f4;
  color: #5f6368;
  font-size: 11.5px;
  font-family: ui-monospace, "Roboto Mono", monospace;
}

/* 透视滤镜工具条 */
.xray-toolbar {
  flex: none;
  padding: 10px 20px;
  border-bottom: 1px solid #eceef0;
  background: #f8f9fa;
}
.xray-filter-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.filter-title {
  font-size: 12px;
  font-weight: 600;
  color: #5f6368;
  margin-right: 2px;
}
.xray-pill {
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #3c4043;
  padding: 4px 12px;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.14s ease;
}
.xray-pill:hover {
  background: #f1f3f4;
}
.xray-pill.active {
  background: #e8f0fe;
  border-color: #e8f0fe;
  color: #0b57d0;
  font-weight: 600;
}
.xray-tip-row {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 8px;
}
.clear-spot-btn {
  flex: none;
  border: 0;
  border-radius: 999px;
  background: #fce8e6;
  color: #b3261e;
  padding: 4px 12px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.clear-spot-btn:hover {
  background: #f6d3d0;
}

/* 争议焦点 */
.paper-focus {
  flex: none;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 14px 20px 0;
  padding: 10px 14px;
  border-radius: 12px;
  background: #fef7e0;
}
.focus-label {
  flex: none;
  padding: 1px 8px;
  border-radius: 999px;
  background: #fff;
  color: #b06000;
  font-size: 11.5px;
  font-weight: 700;
  line-height: 20px;
}
.paper-focus p {
  max-height: 15vh;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  margin: 0;
  font-size: 13px;
  line-height: 20px;
  color: #5f6368;
}

/* 正文 */
.legal-paper-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 24px 26px;
  font-family: "Songti SC", "STSong", "SimSun", serif;
  font-size: 16.5px;
  line-height: 2.1;
  color: #202124;
  white-space: pre-wrap;
  letter-spacing: 0.01em;
}
.plain-seg.dimmed {
  opacity: 0.25;
}
.prop-mark {
  background: #d3e3fd;
  color: inherit;
  padding: 1px 9px 1px 0;
  border-radius: 999px;
  cursor: pointer;
  transition: background 0.15s ease;
  box-decoration-break: clone;
  -webkit-box-decoration-break: clone;
}
.prop-mark:hover {
  background: #c2d7fb;
}
.prop-mark.tag-gm {
  background: #d3e3fd;
}
.prop-mark.tag-sf {
  background: #ceead6;
}
.prop-mark.tag-gf {
  background: #c6ece6;
}
.prop-mark.tag-sm {
  background: #fde293;
}
.prop-mark.unlabeled {
  background: #fdd663;
}
.prop-mark.selected {
  box-shadow: 0 0 0 2px #1a73e8;
}
.prop-mark.dimmed {
  opacity: 0.22;
  filter: grayscale(0.7);
}
.prop-badge {
  font-family: system-ui, sans-serif;
  font-size: 11px;
  font-weight: 700;
  line-height: 1.5;
  color: #fff;
  background: #1a73e8;
  border-radius: 999px;
  padding: 3.5px 9px;
  margin: 0 8px 0 0;
  vertical-align: 1px;
  white-space: nowrap;
  user-select: none;
}
.prop-badge em {
  font-style: normal;
  font-weight: 500;
  color: rgba(255, 255, 255, 0.85);
}
.prop-badge.tag-sf {
  background: #1e8e3e;
}
.prop-badge.tag-gf {
  background: #0b6b62;
}
.prop-badge.tag-sm {
  background: #b06000;
}
.prop-badge.tag-empty {
  background: #5f6368;
}

.expert-note-box {
  flex: none;
  margin: 0 20px 18px;
  padding: 11px 16px;
  border-radius: 12px;
  background: #f8f9fa;
  font-size: 13px;
  line-height: 1.65;
  color: #5f6368;
}
.expert-note-box strong {
  display: block;
  margin-bottom: 2px;
  color: #0b57d0;
  font-size: 12px;
}

/* ===== 右栏 ===== */
.wb-right-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 图谱卡 */
.graph-stage-card {
  flex: none;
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
  padding: 12px 18px;
  border-bottom: 1px solid #eceef0;
}
.graph-stage-head strong {
  font-size: 14px;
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
  background: #1a73e8;
}
.graph-legend .lg-a {
  background: #d93025;
}
.graph-canvas-box :deep(.graph-canvas:not(:fullscreen)) { height: 100%; }
.graph-canvas-box :deep(.graph-canvas:not(:fullscreen) .graph-canvas-viewport-wrap),
.graph-canvas-box :deep(.graph-canvas:not(:fullscreen) .graph-canvas-flow) { min-height: 0; }
.graph-canvas-box :deep(.graph-canvas:not(:fullscreen) .graph-side-toolbar) { top: 6px; gap: 3px; padding: 4px; }
.graph-canvas-box :deep(.graph-canvas:not(:fullscreen) .graph-tool-btn) { height: 30px; }
.graph-canvas-box {
  height: clamp(180px, 26vh, 260px);
  padding: 6px 8px;
  background: #fff;
}

/* 工具卡 */
.tool-card {
  flex: 1;
  min-height: 0;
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
.tool-count {
  padding: 1px 9px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-size: 12px;
  font-weight: 600;
}

/* 关系搭建 */
.builder-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px 16px 14px;
}
.rel-type-row {
  flex: none;
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
}
.rel-type-pill {
  padding: 8px 6px;
  border-radius: 10px;
  border: 1px solid #dadce0;
  background: #fff;
  cursor: pointer;
  text-align: center;
  transition: all 0.14s ease;
}
.rel-type-pill:hover {
  background: #f8f9fa;
}
.rel-type-pill.active {
  background: #e8f0fe;
  border-color: #1a73e8;
}
.rel-type-pill b {
  display: block;
  font-size: 12px;
  color: #202124;
}
.rel-type-pill.active b {
  color: #0b57d0;
}
.pick-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  column-gap: 12px;
  padding: 8px 10px;
  background: #f8f9fa;
  border-radius: 10px;
}
.pick-col {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
}
.pick-col.rel-col {
  border-left: 1px solid #e7e9ec;
  padding-left: 12px;
}
.pick-col-head {
  flex: none;
  margin-bottom: 6px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #9aa0a6;
}
.pick-tokens {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-wrap: wrap;
  align-content: flex-start;
  gap: 6px;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 2px;
}
.pick-empty {
  font-size: 12px;
  color: #9aa0a6;
}
.token-btn .rel-del {
  margin-left: 6px;
  font-size: 12px;
  line-height: 1;
  opacity: 0.55;
  transition: opacity 0.12s ease;
}
.token-btn .rel-del:hover {
  opacity: 1;
}
.token-btn {
  border: 1px solid transparent;
  background: #f1f3f4;
  color: #3c4043;
  border-radius: 999px;
  padding: 4px 10px;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}
.token-btn.tag-gm {
  background: #e8f0fe;
  color: #0b57d0;
}
.token-btn.tag-sf {
  background: #e6f4ea;
  color: #137333;
}
.token-btn.tag-gf {
  background: #e0f7f6;
  color: #0b6b62;
}
.token-btn.tag-sm {
  background: #fef7e0;
  color: #b06000;
}
.token-btn.active {
  outline: 2px solid #1a73e8;
  outline-offset: 1px;
}
.token-btn.rel-token {
  background: #f3e8fd;
  color: #681da8;
}
.builder-actions {
  flex: none;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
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
.builder-actions button:disabled {
  background: #edf0f4;
  color: #606974;
  border-color: transparent;
  cursor: not-allowed;
}
.wb-primary-btn:hover {
  background: #1765cc;
}
.compact-rel-row code {
  flex: none;
  font-size: 11px;
  color: #681da8;
  background: #f3e8fd;
  border-radius: 6px;
  padding: 1px 6px;
}
.cp-text {
  flex: 1 1 120px;
  min-width: 0;
  color: #3c4043;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 要素列表 */
.list-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 12px 10px;
}
.quick-retag {
  flex: none;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 6px 10px;
  font-size: 12.5px;
  color: #5f6368;
}
.quick-retag b {
  color: #0b57d0;
}
.list-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.compact-prop-row,
.compact-rel-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 8px;
  border-radius: 8px;
  font-size: 12.5px;
  cursor: pointer;
}
.compact-prop-row:hover,
.compact-rel-row:hover {
  background: #f8f9fa;
}
.compact-prop-row.active,
.compact-rel-row.active {
  background: #e8f0fe;
}
.compact-prop-row b,
.compact-rel-row b {
  flex: none;
  min-width: 24px;
  font-size: 11.5px;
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
  flex: 1;
  min-height: 0;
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
.quiz-count {
  padding: 1px 9px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #0b57d0;
  font-size: 12px;
  font-weight: 600;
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
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}
.tag-choice-btn {
  text-align: left;
  padding: 7px 10px;
  border-radius: 10px;
  border: 1px solid #dadce0;
  background: #fff;
  cursor: pointer;
  transition: all 0.14s ease;
}
.tag-choice-btn:hover {
  background: #f8f9fa;
  border-color: #c7cbd1;
}
.tag-choice-btn.selected {
  border-color: #1a73e8;
  background: #e8f0fe;
}
.tag-choice-btn strong {
  display: block;
  font-size: 12.5px;
  color: #202124;
}
.tag-choice-btn.selected strong {
  color: #0b57d0;
}
.prop-chips-grid {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.mini-prop-chip {
  border: 1px solid #dadce0;
  border-radius: 999px;
  background: #fff;
  color: #5f6368;
  padding: 3px 10px;
  font-size: 11.5px;
  cursor: pointer;
}
.mini-prop-chip.done {
  background: #e6f4ea;
  border-color: #e6f4ea;
  color: #137333;
  font-weight: 600;
}
.mini-prop-chip.current {
  outline: 2px solid #1a73e8;
  outline-offset: 1px;
}

/* ===== 划词菜单 ===== */
.selection-search {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}
.selection-popover {
  position: fixed;
  box-sizing: border-box;
  width: min(320px, 100vw - 16px);
  max-height: min(340px, 100vh - 16px);
  overflow-y: auto;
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
  padding: 7px 10px;
  border-radius: 10px;
  border: 1px solid #dadce0;
  background: #fff;
  font-size: 12px;
  color: #3c4043;
  text-align: left;
  cursor: pointer;
}
.pop-tag-btn b {
  color: #0b57d0;
  margin-right: 3px;
}
.pop-tag-btn:hover {
  background: #e8f0fe;
  border-color: #1a73e8;
}

/* ===== 词典抽屉 ===== */
.drawer-dict-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.drawer-dict-card {
  padding: 12px;
  border-radius: 12px;
  border: 1px solid #eceef0;
  background: #f8f9fa;
}
.drawer-ex {
  font-size: 12px;
  color: #3c4043;
  background: #fff;
  padding: 6px 8px;
  border-radius: 8px;
  margin-top: 4px;
  border-left: 2px solid #a8c7fa;
}
.drawer-ex span {
  color: #80868b;
}

/* 细滚动条 */
.builder-body::-webkit-scrollbar,
.list-scroll::-webkit-scrollbar,
.quiz-body::-webkit-scrollbar,
.legal-paper-body::-webkit-scrollbar,
.pick-tokens::-webkit-scrollbar {
  width: 8px;
}
.builder-body::-webkit-scrollbar-thumb,
.list-scroll::-webkit-scrollbar-thumb,
.quiz-body::-webkit-scrollbar-thumb,
.legal-paper-body::-webkit-scrollbar-thumb,
.pick-tokens::-webkit-scrollbar-thumb {
  background: #dadce0;
  border-radius: 999px;
}
.builder-body::-webkit-scrollbar-track,
.list-scroll::-webkit-scrollbar-track,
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

@media (max-width: 1080px) {
  .wb-root {
    height: auto;
    overflow: visible;
  }
  .wb-main-grid {
    gap: 14px;
    grid-template-columns: 1fr;
  }
  .wb-paper-panel {
    min-height: 420px;
  }
  .wb-right-panel {
    min-height: 520px;
  }
  .tool-card {
    min-height: 420px;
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
    width: 100%;
    border-radius: 14px;
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .wb-mode-btn { min-height: 34px; padding: 4px; border-radius: 10px; }
  .wb-main-grid { padding: 10px 8px; }
  .wb-paper-panel { min-height: 360px; }
  .wb-header-left { gap: 6px; }
  .wb-actions {
    justify-content: flex-start;
    gap: 6px;
  }
  .wb-actions .wb-semantic-switch { order: -1; }
  .wb-actions .wb-submit-btn { order: -1; }
  .wb-actions .wb-save-pill { flex-basis: 100%; }
  .wb-actions :deep(.guide-trigger), .wb-actions .wb-tool-btn { padding: 0 8px; font-size: 12px; gap: 4px; }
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
  display: inline-flex;
  align-items: center;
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
  font-size: 12px;
  padding: 2px 9px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #5f6368;
  font-weight: 600;
}
.rel-quiz-status.done {
  background: #e8f0fe;
  color: #174ea6;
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
  background: #1a73e8;
  border-color: #1a73e8;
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
.assist-chip:disabled { cursor: wait; opacity: .65; }
.assist-drawer-body {
  overflow-wrap: anywhere;
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.assist-desc {
  margin: 0;
  font-size: 13px;
  color: #5f6368;
  line-height: 1.55;
}
.assist-quick-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.assist-chip {
  padding: 5px 10px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #f8f9fa;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
  text-align: left;
}
.assist-chip:hover {
  border-color: #1a73e8;
  color: #0b57d0;
  background: #f0f6ff;
}
.assist-chip.highlight {
  background: #e8f0fe;
  border-color: #a8c7fa;
  color: #174ea6;
  font-weight: 500;
}
.assist-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.assist-form-actions {
  flex-wrap: wrap;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
}
.assist-error {
  margin: 0;
  padding: 10px 12px;
  border-radius: 10px;
  background: #fce8e6;
  color: #b3261e;
  font-size: 13px;
}
.assist-result {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid #e8eaed;
}
.assist-res-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.assist-notice {
  font-size: 12px;
  color: #b06000;
}
.assist-answer {
  margin: 0;
  padding: 12px 14px;
  border-radius: 12px;
  background: #f5f9ff;
  border: 1px solid #d2e3fc;
  font-size: 13.5px;
  line-height: 1.65;
  color: #1f1f1f;
  white-space: pre-wrap;
}
.assist-sources {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.assist-sources strong {
  font-size: 12.5px;
  color: #5f6368;
}
.assist-source-card {
  display: block;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid #e0e3e7;
  background: #fff;
  text-decoration: none;
  color: inherit;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.assist-source-card:hover {
  border-color: #1a73e8;
  box-shadow: 0 2px 8px rgba(26, 115, 232, 0.08);
}
.assist-src-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
}
.assist-src-title {
  font-size: 13px;
  font-weight: 600;
  color: #0b57d0;
}
.assist-src-score {
  flex: none;
  font-size: 11.5px;
  padding: 1px 7px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #174ea6;
  font-weight: 600;
}
.assist-src-snippet {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.node-hint { font-weight: 400; color: #526174; }
.paper-guide, .draft-preview {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex: none;
  font-size: 13px;
  line-height: 1.6;
  background: #edf4ff;
  color: #174680;
  padding: 8px 16px;
  overflow-wrap: anywhere;
}
.draft-preview { border-radius: 8px; padding: 6px 10px; }
.paper-guide button, .draft-preview button {
  border: none;
  background: transparent;
  color: #0b57d0;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
}
.legal-paper-body .revision { background: #fff1c2; box-shadow: inset 0 -2px #b06000; }
.wb-root :is(button, mark):focus-visible { outline: 2px solid #0b57d0; outline-offset: -2px; }
.pick-split { min-height: 94px; }
.pick-col-head { color: #505966; }
.builder-body > :not(.pick-split) { flex-shrink: 0; }
@media (max-width: 640px) {
  .paper-header { padding: 8px 12px; gap: 4px; }
  .paper-header .case-no-badge { order: 1; }
  .legal-paper-body { padding: 12px 14px 22px; }
  .wb-actions, .quick-retag, .builder-actions { flex-wrap: wrap; }
  .wb-right-panel, .wb-paper-panel { min-width: 0; }
  .wb-paper-panel { max-height: 70vh; }
  .rel-type-row { grid-template-columns: repeat(auto-fit, minmax(72px, 1fr)); }
}
.panel-resizer { cursor: col-resize; touch-action: none; display: grid; place-items: center; }
.panel-resizer::after { content: ''; width: 4px; height: 52px; background: #bdc7d5; border-radius: 4px; }
.panel-resizer:is(:hover,:active,:focus-visible)::after { background: #1558bd; }
.pick-mode, .relation-entry button:not(.token-btn) { color: #1558bd; background: white; border: 0; cursor: pointer; padding: 4px; font-size: 13px; }
.pick-mode { border: 1px solid #bdd2ee; border-radius: 8px; padding: 5px 9px; }
.pick-mode[aria-pressed=true] { background: #1558bd; color: white; }
.relation-entry { display: flex; flex-wrap: wrap; align-items: center; max-width: 100%; }
.relation-entry .token-btn { max-width: 100%; white-space: normal; overflow-wrap: anywhere; }
.relation-entry button:disabled { cursor: not-allowed; opacity: .55; }
.graph-stage-head, .builder-actions { flex-wrap: wrap; }
.wb-right-panel, .graph-stage-card, .tool-card { min-width: 0; }
@media (max-width: 1080px) { .panel-resizer { display: none; } }
</style>
