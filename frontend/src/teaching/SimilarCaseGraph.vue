<script setup>
import { computed, ref, watch } from 'vue'
import { BookOpen, Compass, Minus, Plus, Sparkles } from 'lucide-vue-next'
import { tagTone } from './shared'

const props = defineProps({
  graph: { type: Object, default: () => ({ nodes: [], edges: [] }) },
  initialFocusId: { type: [Number, String], default: null },
  teacher: { type: Boolean, default: false },
  casePath: { type: Function, required: true },
  practiceRoute: { type: Function, required: true }
})

// 针对 1~6 个外圈节点的均衡坐标（单位 %，中心在 50, 50）
const STAR_SLOTS = {
  1: [[78, 50]],
  2: [[20, 50], [80, 50]],
  3: [[22, 22], [78, 22], [50, 81]],
  4: [[21, 21], [79, 21], [79, 79], [21, 79]],
  5: [[50, 14], [82, 36], [73, 78], [27, 78], [18, 36]],
  6: [[20, 18], [80, 18], [84, 50], [80, 82], [20, 82], [16, 50]]
}

const emit = defineEmits(['focus'])
const zoom = ref(100)
const focusId = ref(null)
const compareId = ref(null)
const hoveredId = ref(null)

const nodes = computed(() => props.graph?.nodes || [])
const nodeMap = computed(() => new Map(nodes.value.map(n => [String(n.id), n])))

const focusNode = computed(() => {
  if (focusId.value == null) return nodes.value[0] || null
  return nodeMap.value.get(String(focusId.value)) || nodes.value[0] || null
})

function sanitizeKeyword(raw) {
  let term = String(raw || '').trim()
  if (!term) return ''
  // 清理二元延伸产生的残缺前缀/尾字（如「务合同纠纷案」->「合同纠纷」、「务报」丢弃）
  term = term.replace(/^务(?=合同|纠纷)/, '')
  if (/合同纠纷案$/.test(term)) term = term.replace(/案$/, '')
  if (/^(?:务报|纠纷案|合同纠|关系案)$/.test(term)) return ''
  if (term.length < 2) return ''
  return term
}

function cleanKeywordList(list) {
  const out = []
  for (const item of list || []) {
    const clean = sanitizeKeyword(item)
    if (clean && !out.includes(clean)) out.push(clean)
  }
  return out
}

function cleanReasonText(reason) {
  const text = String(reason || '').trim()
  if (!text || /^同含.*结构$/.test(text)) return ''
  const match = text.match(/^共涉「(.+)」$/)
  if (!match) return text
  const terms = cleanKeywordList(match[1].split('、'))
  return terms.length ? `共涉「${terms.join('、')}」` : ''
}

// 聚焦查询保留服务端排序，旧全库图谱仍按分数排序。
const neighbors = computed(() => {
  const base = focusNode.value
  if (!base) return []
  const baseKey = String(base.id)
  const byOther = new Map()

  for (const e of props.graph?.edges || []) {
    const src = String(e.source)
    const dst = String(e.target)
    if (src !== baseKey && dst !== baseKey) continue
    const otherKey = src === baseKey ? dst : src
    const otherNode = nodeMap.value.get(otherKey)
    if (!otherNode || otherKey === baseKey) continue
    const score = Number(e.score || 0)
    const prev = byOther.get(otherKey)
    if (!prev || score > prev.score) {
      byOther.set(otherKey, {
        ...e,
        otherId: otherNode.id,
        node: otherNode,
        score,
        pct: Math.round(score * 100)
      })
    }
  }

  const list = [...byOther.values()]
  if (props.graph.hasMore == null) list.sort((a, b) => b.score - a.score)

  const slots = STAR_SLOTS[list.length]
  const maxScore = list[0]?.score || 1
  const minScore = list[list.length - 1]?.score || 0
  const span = Math.max(0.05, maxScore - minScore)

  return list.map((item, idx) => {
    const rows = Math.ceil(list.length / 2)
    const [baseX, baseY] = slots ? slots[idx] : [idx % 2 ? 83 : 17, (Math.floor(idx / 2) + 0.5) * 100 / rows]
    const closeness = list.length > 1 ? (item.score - minScore) / span : 1
    const radialFactor = slots ? 1.0 - closeness * 0.06 : 1
    const x = Number((50 + (baseX - 50) * radialFactor).toFixed(2))
    const y = Number((50 + (baseY - 50) * radialFactor).toFixed(2))
    const cleanedKeywords = cleanKeywordList(item.keywords)
    const cleanReasons = [...new Set((item.reasons || []).map(cleanReasonText).filter(Boolean))]
    const primaryReason = cleanReasons[0]
      || (item.sharedTags?.length ? `同属「${item.sharedTags[0]}」` : '')
      || (item.sharedStatutes?.length ? `共引${item.sharedStatutes[0]}` : '')
      || (cleanedKeywords.length ? `共涉「${cleanedKeywords.slice(0, 2).join('、')}」` : '语义相近')
    return {
      ...item,
      keywords: cleanedKeywords,
      reasons: cleanReasons,
      rank: idx + 1,
      x,
      y,
      primaryReason,
      strokeWidth: Number((1.5 + item.score * 2.8).toFixed(2))
    }
  })
})

const activeNeighbor = computed(() => {
  if (!neighbors.value.length) return null
  return neighbors.value.find(n => String(n.otherId) === String(compareId.value)) || neighbors.value[0]
})

function syncInitialFocus() {
  if (!nodes.value.length) {
    focusId.value = null
    compareId.value = null
    return
  }
  if (props.initialFocusId != null && nodeMap.value.has(String(props.initialFocusId))) {
    focusId.value = nodeMap.value.get(String(props.initialFocusId)).id
  } else if (focusId.value == null || !nodeMap.value.has(String(focusId.value))) {
    focusId.value = nodes.value[0].id
  }
}

watch(() => [props.graph, props.initialFocusId], syncInitialFocus, { immediate: true })

watch(neighbors, (list) => {
  if (!list.length) {
    compareId.value = null
    return
  }
  if (!list.some(item => String(item.otherId) === String(compareId.value))) {
    compareId.value = list[0].otherId
  }
}, { immediate: true })

function setAsFocus(id) {
  if (id == null || !nodeMap.value.has(String(id))) return
  const prevFocus = focusId.value
  focusId.value = nodeMap.value.get(String(id)).id
  emit('focus', focusId.value)
  if (prevFocus != null && String(prevFocus) !== String(id)) {
    compareId.value = prevFocus
  }
}

function strengthClass(pct) {
  if (pct >= 55) return 'is-high'
  if (pct >= 30) return 'is-mid'
  return 'is-low'
}

function shortTitle(title, max = 24) {
  const t = String(title || '')
  return t.length > max ? `${t.slice(0, max - 1)}…` : t
}

function caseSummary(node) {
  const raw = String(node?.snippet || '').replace(/\s+/g, ' ').trim()
  if (!raw) return '暂无案例正文摘要。'
  return raw.length > 110 ? `${raw.slice(0, 110)}…` : raw
}
</script>

<template>
  <div class="analogy-shell">
    <!-- 顶部一体化控制栏 -->
    <div class="analogy-toolbar">
      <div class="analogy-picker">
        <label class="analogy-label" for="analogy-base-select">基准案例</label>
        <el-select
          id="analogy-base-select"
          :model-value="focusId"
          @update:model-value="setAsFocus"
          filterable
          size="default"
          placeholder="搜索或选择一篇基准案例"
          class="analogy-select"
        >
          <el-option
            v-for="n in nodes"
            :key="n.id"
            :label="n.title"
            :value="n.id"
          >
            <div class="analogy-opt-row">
              <span class="analogy-opt-title">{{ n.title }}</span>
              <span v-if="n.tags?.length" class="analogy-opt-tag">{{ n.tags[0] }}</span>
            </div>
          </el-option>
        </el-select>
        <span v-if="focusNode" class="star-count-pill">已匹配 {{ neighbors.length }} 篇</span>
      </div>
    </div>

    <div v-if="!nodes.length" class="analogy-empty">
      暂无可建立相似关联的案例，请先发布或新增示范案例。
    </div>

    <!-- 一体化等高双栏：左图谱/列表 + 右详情对比 -->
    <section v-else class="analogy-main">
      <!-- 左侧：星型焦点图 -->
      <div class="star-pane">
        <div class="star-viewport">
            <div
              class="star-stage"
              role="region"
              aria-label="相似案例星型焦点图"
              :style="{
                zoom: zoom / 100,
                '--stage-height': Math.max(520, Math.ceil(neighbors.length / 2) * 142) + 'px'
              }"
            >
              <div class="star-ring star-ring-outer" aria-hidden="true" />
              <div class="star-ring star-ring-inner" aria-hidden="true" />

              <svg class="star-lines" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
                <line
                  v-for="item in neighbors"
                  :key="`line-${item.otherId}`"
                  x1="50"
                  y1="50"
                  :x2="item.x"
                  :y2="item.y"
                  vector-effect="non-scaling-stroke"
                  :stroke-width="String(activeNeighbor?.otherId) === String(item.otherId) ? item.strokeWidth + 1.2 : item.strokeWidth"
                  class="star-line"
                  :class="{
                    active: String(activeNeighbor?.otherId) === String(item.otherId),
                    hovered: String(hoveredId) === String(item.otherId)
                  }"
                />
              </svg>

              <!-- 中心基准案例卡片（深蓝实底，与外圈白卡明确区分） -->
              <div v-if="focusNode" class="star-center-node">
                <div class="star-center-top">
                  <span class="star-center-badge">基准案例</span>
                  <span class="star-center-stat">{{ focusNode.propCount || 0 }} 要素 · {{ focusNode.relCount || 0 }} 关系</span>
                </div>
                <strong class="star-center-title" :title="focusNode.title">{{ shortTitle(focusNode.title, 26) }}</strong>
                <div v-if="focusNode.tags?.length" class="star-center-tags">
                  <span v-for="t in focusNode.tags.slice(0, 2)" :key="t" class="center-tag-pill">{{ t }}</span>
                </div>
              </div>

              <!-- 外圈相似案例卡片 -->
              <button
                v-for="item in neighbors"
                :key="item.otherId"
                type="button"
                class="star-sat-node"
                :class="{
                  active: String(activeNeighbor?.otherId) === String(item.otherId),
                  hovered: String(hoveredId) === String(item.otherId)
                }"
                :style="{ left: `${item.x}%`, top: `${item.y}%` }"
                @click="compareId = item.otherId"
                @dblclick="setAsFocus(item.otherId)"
                @mouseenter="hoveredId = item.otherId"
                @mouseleave="hoveredId = null"
              >
                <div class="sat-top">
                  <span class="sat-rank">Top {{ item.rank }}</span>
                  <strong class="sat-score" :class="strengthClass(item.pct)">{{ item.pct }}%</strong>
                </div>
                <span class="sat-title" :title="item.node.title">{{ shortTitle(item.node.title, 24) }}</span>
                <span class="sat-reason" :title="item.primaryReason">{{ item.primaryReason }}</span>
              </button>

              <div v-if="focusNode && !neighbors.length" class="star-empty-tip">
                当前案例暂无高相似关联案例，可切换其他基准案例查看。
              </div>
            </div>
          </div>

          <!-- 悬浮底栏：左下角图例 + 右下角缩放 -->
          <div class="star-overlay-bar">
            <div class="star-legend">
              <span><i class="lg-chip base" /> 基准案例</span>
              <span><i class="lg-chip active" /> 当前预览</span>
            </div>
            <div class="zoom-controls">
              <button type="button" class="zoom-btn" aria-label="缩小图谱" :disabled="zoom <= 60" @click="zoom -= 20">
                <Minus :size="13" />
              </button>
              <button type="button" class="zoom-btn zoom-val" aria-label="复位图谱" @click="zoom = 100">{{ zoom }}%</button>
              <button type="button" class="zoom-btn" aria-label="放大图谱" :disabled="zoom >= 180" @click="zoom += 20">
                <Plus :size="13" />
              </button>
            </div>
          </div>
      </div>

      <!-- 右侧：等高详情与对比栏 -->
      <aside class="compare-pane">
        <template v-if="focusNode && activeNeighbor">
          <div class="compare-scroll">
            <div class="compare-head">
              <div class="compare-head-top">
                <span class="compare-rank-badge">最相似 Top {{ activeNeighbor.rank }}</span>
                <span class="compare-score-pill" :class="strengthClass(activeNeighbor.pct)">
                  相似度 {{ activeNeighbor.pct }}%
                </span>
              </div>
              <h3 class="compare-title">{{ activeNeighbor.node.title }}</h3>
              <p v-if="activeNeighbor.node.caseNo" class="compare-caseno">{{ activeNeighbor.node.caseNo }}</p>
              <div v-if="activeNeighbor.node.tags?.length" class="compare-tags">
                <el-tag
                  v-for="t in activeNeighbor.node.tags"
                  :key="t"
                  size="small"
                  :class="['case-tag', tagTone(t)]"
                  disable-transitions
                >
                  {{ t }}
                </el-tag>
              </div>
            </div>

            <section class="compare-section">
              <h4>相似依据</h4>
              <div class="reason-chips">
                <span v-for="r in activeNeighbor.reasons" :key="r" class="reason-chip">{{ r }}</span>
                <span v-if="!activeNeighbor.reasons?.length && activeNeighbor.keywords?.length" class="reason-chip">
                  共涉「{{ activeNeighbor.keywords.slice(0, 3).join('、') }}」
                </span>
                <span v-if="!activeNeighbor.reasons?.length && !activeNeighbor.keywords?.length" class="reason-chip muted-chip">
                  {{ activeNeighbor.primaryReason }}
                </span>
              </div>
            </section>

            <section class="compare-section">
              <h4>案情与说理摘要</h4>
              <p class="compare-summary">{{ caseSummary(activeNeighbor.node) }}</p>
            </section>

            <section class="compare-section">
              <h4>结构规模对比</h4>
              <div class="scale-compare-grid">
                <div class="scale-box">
                  <span class="scale-label">基准案例</span>
                  <strong>{{ focusNode.propCount || 0 }} 要素 · {{ focusNode.relCount || 0 }} 关系</strong>
                </div>
                <div class="scale-box is-target">
                  <span class="scale-label">当前相似案</span>
                  <strong>{{ activeNeighbor.node.propCount || 0 }} 要素 · {{ activeNeighbor.node.relCount || 0 }} 关系</strong>
                </div>
              </div>
            </section>
          </div>

          <div class="compare-actions">
            <RouterLink :to="casePath(activeNeighbor.otherId)" class="action-link">
              <el-button size="small" type="primary" plain>
                <BookOpen :size="13" style="margin-right: 4px" /> {{ teacher ? '查看 / 维护' : '查看示范标注' }}
              </el-button>
            </RouterLink>
            <RouterLink
              v-if="!teacher && activeNeighbor.node.hasStandard"
              :to="practiceRoute(activeNeighbor.node, 'ELEMENT_QUIZ')"
              class="action-link"
            >
              <el-button size="small" type="primary">
                <Sparkles :size="13" style="margin-right: 4px" /> 自选练习
              </el-button>
            </RouterLink>
          </div>
        </template>

        <div v-else-if="focusNode" class="compare-empty">
          <Compass :size="28" class="compare-empty-icon" />
          <h3>{{ focusNode.title }}</h3>
          <p class="compare-empty-desc">当前案例暂未匹配到高相似案例，可直接查看示范标注或切换其他基准案例。</p>
          <div class="compare-actions compare-actions--center">
            <RouterLink :to="casePath(focusNode.id)" class="action-link">
              <el-button size="small" type="primary" plain>{{ teacher ? '查看 / 维护' : '查看示范标注' }}</el-button>
            </RouterLink>
          </div>
        </div>
      </aside>
    </section>
  </div>
</template>

<style scoped>
.analogy-shell {
  display: flex;
  flex-direction: column;
  background: #ffffff;
}

/* 顶部一体化工具条 */
.analogy-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 14px;
  padding: 10px 18px;
  background: #ffffff;
  border-bottom: 1px solid #e2e8f0;
}

.analogy-picker {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1 1 360px;
  min-width: 240px;
}

.analogy-label {
  flex: none;
  font-size: 12.5px;
  font-weight: 600;
  color: #4b5e77;
}

.analogy-select {
  flex: 1;
  max-width: 390px;
}

.analogy-opt-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.analogy-opt-title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.analogy-opt-tag {
  flex: none;
  font-size: 11px;
  color: #5f6368;
  background: #f1f3f4;
  padding: 1px 7px;
  border-radius: 3px;
}

.star-count-pill {
  flex: none;
  font-size: 12px;
  font-weight: 600;
  color: #1555aa;
  background: #eef4fd;
  border: 1px solid #d2e2f8;
  padding: 3px 9px;
  border-radius: 4px;
}

.analogy-empty {
  padding: 48px 20px;
  text-align: center;
  color: #60738a;
  font-size: 13.5px;
}

/* 等高一体化双栏 */
.analogy-main {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) 368px;
  align-items: stretch;
  height: min(560px, 72vh);
  min-height: 490px;
}

/* 左侧画布区 */
.star-pane {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: #f6f9fd;
  border-right: 1px solid #e2e8f0;
  overflow: hidden;
}

.star-viewport {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.star-stage {
  position: relative;
  width: 100%;
  min-width: 640px;
  height: 100%;
  min-height: var(--stage-height);
  background:
    radial-gradient(circle at 50% 50%, rgba(255, 255, 255, 0.92) 0%, rgba(244, 248, 253, 0.95) 68%, #eef3fa 100%);
  overflow: hidden;
}

.star-ring {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  aspect-ratio: 1 / 1;
  border-radius: 999px;
  border: 1px dashed rgba(130, 152, 180, 0.34);
  pointer-events: none;
}

.star-ring-inner {
  height: 52%;
}

.star-ring-outer {
  height: 82%;
}

.star-lines {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.star-line {
  stroke: #c7d4e5;
  stroke-linecap: round;
  transition: stroke 0.16s ease, stroke-width 0.16s ease;
}

.star-line.hovered {
  stroke: #60a5fa;
}

.star-line.active {
  stroke: #1a73e8;
}

/* 中心基准卡片：深蓝实底，一眼识别 */
.star-center-node {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  width: 218px;
  max-width: 31%;
  padding: 12px 14px;
  border-radius: 6px;
  background: linear-gradient(145deg, #1b66d2 0%, #1551a8 100%);
  border: 1px solid #134896;
  color: #ffffff;
  box-shadow: 0 10px 24px rgba(21, 81, 168, 0.24), 0 2px 6px rgba(15, 23, 42, 0.08);
  z-index: 4;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.star-center-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.star-center-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 7px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.2);
  color: #ffffff;
  letter-spacing: 0.02em;
}

.star-center-stat {
  font-size: 11px;
  color: rgba(235, 243, 255, 0.9);
  white-space: nowrap;
}

.star-center-title {
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.4;
  color: #ffffff;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.star-center-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.center-tag-pill {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 7px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.16);
  color: #f4f8ff;
  font-size: 11px;
  font-weight: 500;
}

/* 外圈相似案例卡片 */
.star-sat-node {
  position: absolute;
  transform: translate(-50%, -50%);
  width: 200px;
  max-width: 28%;
  padding: 10px 12px;
  border-radius: 6px;
  border: 1px solid #d4dfec;
  background: #ffffff;
  box-shadow: 0 3px 10px rgba(15, 23, 42, 0.06);
  text-align: left;
  cursor: pointer;
  z-index: 3;
  display: flex;
  flex-direction: column;
  gap: 5px;
  transition: transform 0.16s ease, border-color 0.16s ease, box-shadow 0.16s ease, background-color 0.16s ease;
}

.star-sat-node:hover,
.star-sat-node.hovered {
  border-color: #7eb0f5;
  box-shadow: 0 6px 16px rgba(26, 115, 232, 0.12);
  transform: translate(-50%, -50%) translateY(-2px);
  z-index: 5;
}

.star-sat-node.active {
  border: 1.5px solid #1a73e8;
  background: #f2f7ff;
  box-shadow: 0 0 0 3px rgba(26, 115, 232, 0.14), 0 6px 16px rgba(26, 115, 232, 0.14);
  z-index: 5;
}

.sat-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.sat-rank {
  font-size: 11px;
  font-weight: 600;
  color: #4f647e;
  background: #f1f5fa;
  padding: 1px 6px;
  border-radius: 3px;
}

.star-sat-node.active .sat-rank {
  background: #d7e7fd;
  color: #1555aa;
}

.sat-score {
  font-size: 12.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.sat-score.is-high,
.rank-score.is-high {
  color: #137333;
}

.sat-score.is-mid,
.rank-score.is-mid {
  color: #1555aa;
}

.sat-score.is-low,
.rank-score.is-low {
  color: #546880;
}

.sat-title {
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.38;
  color: #1b2a3d;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.sat-reason {
  font-size: 11px;
  line-height: 1.35;
  color: #60738a;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.star-empty-tip {
  position: absolute;
  left: 50%;
  bottom: 52px;
  transform: translateX(-50%);
  padding: 7px 14px;
  border-radius: 4px;
  background: #ffffff;
  border: 1px solid #d5dfe9;
  font-size: 12.5px;
  color: #5c708a;
  white-space: nowrap;
}

/* 画布底部悬浮图例 + 缩放 */
.star-overlay-bar {
  position: absolute;
  left: 12px;
  right: 12px;
  bottom: 10px;
  z-index: 6;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  pointer-events: none;
}

.star-legend {
  pointer-events: auto;
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 14px;
  padding: 5px 10px;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid #dce4ef;
  backdrop-filter: blur(4px);
  font-size: 11.5px;
  color: #4f647e;
}

.star-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.lg-hint {
  color: #7b8ea5;
  padding-left: 8px;
  border-left: 1px solid #e2e8f0;
}

.lg-chip {
  width: 11px;
  height: 11px;
  border-radius: 2px;
  display: inline-block;
}

.lg-chip.base {
  background: #185bc2;
}

.lg-chip.active {
  background: #f2f7ff;
  border: 1.5px solid #1a73e8;
}

.zoom-controls {
  pointer-events: auto;
  display: inline-flex;
  align-items: center;
  background: rgba(255, 255, 255, 0.94);
  border: 1px solid #d5dfe9;
  border-radius: 4px;
  overflow: hidden;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.06);
}

.zoom-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  min-width: 28px;
  padding: 0 7px;
  border: 0;
  border-right: 1px solid #e2e8f0;
  background: transparent;
  color: #314762;
  font: 500 12px/1 var(--g-font, inherit);
  cursor: pointer;
  transition: background 0.14s ease, color 0.14s ease;
}

.zoom-btn:last-child {
  border-right: 0;
}

.zoom-btn:hover:not(:disabled) {
  background: #eef4fd;
  color: #1555aa;
}

.zoom-btn:disabled {
  opacity: 0.4;
  cursor: default;
}

.zoom-val {
  min-width: 46px;
  font-variant-numeric: tabular-nums;
}

/* 右侧详情与对比栏（等高、操作沉底） */
.compare-pane {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: #ffffff;
}

.compare-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.compare-head {
  padding-bottom: 11px;
  border-bottom: 1px solid #ebeff5;
}

.compare-head-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.compare-rank-badge {
  font-size: 11.5px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 3px;
  background: #e8f0fe;
  color: #1555aa;
}

.compare-score-pill {
  font-size: 12.5px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.compare-score-pill.is-high {
  color: #137333;
}

.compare-score-pill.is-mid {
  color: #1555aa;
}

.compare-score-pill.is-low {
  color: #546880;
}

.compare-title {
  margin: 0 0 5px !important;
  font-size: 15.5px;
  font-weight: 600;
  line-height: 1.45;
  color: #1b2a3d;
  text-wrap: balance;
}

.compare-caseno {
  margin: 0 0 10px !important;
  font-size: 12px;
  color: #66788e;
}

.compare-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.compare-section {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.compare-section h4 {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: #66788e;
}

.reason-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.reason-chip {
  font-size: 12px;
  font-weight: 500;
  color: #1555aa;
  background: #eef4fd;
  border: 1px solid #d5e4fa;
  padding: 3px 9px;
  border-radius: 4px;
}

.muted-chip {
  color: #52657c;
  background: #f3f6fa;
  border-color: #dce3ec;
}

.compare-summary {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: #2f4056;
  padding: 9px 11px;
  border-radius: 5px;
  background: #f8fafd;
  border: 1px solid #e6ecf4;
}

.scale-compare-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.scale-box {
  padding: 8px 10px;
  border-radius: 5px;
  background: #f8fafd;
  border: 1px solid #e4ebf3;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.scale-box.is-target {
  background: #f3f7fe;
  border-color: #cfe0f7;
}

.scale-label {
  font-size: 11px;
  color: #66788e;
}

.scale-box strong {
  font-size: 12px;
  font-weight: 600;
  color: #1f2f44;
}

.compare-actions {
  flex: none;
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  padding: 12px 18px;
  border-top: 1px solid #e6ecf4;
  background: #fafcfe;
}

.compare-actions--center {
  justify-content: center;
  border-top: 0;
  background: transparent;
}

.action-link {
  text-decoration: none;
}

.compare-empty {
  flex: 1;
  padding: 32px 18px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.compare-empty-icon {
  color: #94a3b8;
}

.compare-empty h3 {
  margin: 0;
  font-size: 15px;
  color: #1b2a3d;
}

.compare-empty-desc {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: #66788e;
}

@media (max-width: 1080px) {
  .analogy-main {
    grid-template-columns: 1fr;
    height: auto;
    min-height: 0;
  }

  .star-pane {
    border-right: 0;
    border-bottom: 1px solid #e2e8f0;
    height: 480px;
  }

  .compare-scroll {
    overflow: visible;
  }
}

@media (max-width: 720px) {
  .star-pane {
    height: auto;
  }

  .star-stage {
    min-width: 0;
    min-height: 0;
    height: auto;
    padding: 14px 14px 54px;
    display: flex;
    flex-direction: column;
    gap: 10px;
  }

  .star-ring,
  .star-lines {
    display: none;
  }

  .star-center-node,
  .star-sat-node {
    position: static;
    transform: none !important;
    width: 100%;
    max-width: 100%;
  }

  .lg-hint {
    display: none;
  }
}
</style>
