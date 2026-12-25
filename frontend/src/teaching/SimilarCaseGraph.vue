<script setup>
import { computed, ref, watch } from 'vue'
import { ArrowRightLeft, BookOpen, Compass, Sparkles } from 'lucide-vue-next'
import { tagTone } from './shared'

const props = defineProps({
  graph: { type: Object, default: () => ({ nodes: [], edges: [] }) },
  initialFocusId: { type: [Number, String], default: null },
  teacher: { type: Boolean, default: false },
  casePath: { type: Function, required: true },
  practiceRoute: { type: Function, required: true }
})

// 针对 1~6 个外圈节点的无重叠平衡坐标（单位 %，中心在 50, 50）
const STAR_SLOTS = {
  1: [[81, 50]],
  2: [[17, 50], [83, 50]],
  3: [[20, 21], [80, 21], [50, 84]],
  4: [[19, 20], [81, 20], [81, 80], [19, 80]],
  5: [[50, 14], [83, 34], [76, 83], [24, 83], [17, 34]],
  6: [[19, 17], [81, 17], [85, 50], [81, 83], [19, 83], [15, 50]]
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
    const [baseX, baseY] = slots ? slots[idx] : [idx % 2 ? 84 : 16, (Math.floor(idx / 2) + 0.5) * 100 / rows]
    const closeness = list.length > 1 ? (item.score - minScore) / span : 1
    const radialFactor = slots ? 1.0 - closeness * 0.09 : 1
    const x = Number((50 + (baseX - 50) * radialFactor).toFixed(2))
    const y = Number((50 + (baseY - 50) * radialFactor).toFixed(2))
    const cleanReasons = (item.reasons || []).filter(r => !/^同含.*结构$/.test(String(r)))
    const primaryReason = cleanReasons[0]
      || (item.sharedTags?.length ? `同属「${item.sharedTags[0]}」` : '')
      || (item.sharedStatutes?.length ? `共引${item.sharedStatutes[0]}` : '')
      || (item.keywords?.length ? `共涉「${item.keywords.slice(0, 2).join('、')}」` : '语义相近')
    return {
      ...item,
      reasons: cleanReasons,
      rank: idx + 1,
      x,
      y,
      primaryReason,
      strokeWidth: Number((1.6 + item.score * 3.4).toFixed(2))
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

function shortTitle(title, max = 18) {
  const t = String(title || '')
  return t.length > max ? `${t.slice(0, max - 1)}…` : t
}

function caseSummary(node) {
  const raw = String(node?.snippet || '').replace(/\s+/g, ' ').trim()
  if (!raw) return '暂无案例正文摘要。'
  return raw.length > 130 ? `${raw.slice(0, 130)}…` : raw
}
</script>

<template>
  <div class="analogy-shell">
    <!-- 顶部极简控制条：只选定基准案例 -->
    <section class="teaching-card analogy-toolbar">
      <div class="analogy-picker">
        <label class="analogy-label" for="analogy-base-select">基准案例</label>
        <el-select
          id="analogy-base-select"
          :model-value="focusId"
          @update:model-value="setAsFocus"
          filterable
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
      </div>
      <span v-if="focusNode" class="star-count-pill">已匹配 {{ neighbors.length }} 篇相似案例</span>
      <div class="zoom-controls">
        <el-button size="small" aria-label="缩小图谱" :disabled="zoom <= 60" @click="zoom -= 20">−</el-button>
        <el-button size="small" aria-label="复位图谱" @click="zoom = 100">{{ zoom }}%</el-button>
        <el-button size="small" aria-label="放大图谱" :disabled="zoom >= 180" @click="zoom += 20">+</el-button>
      </div>
    </section>

    <div v-if="!nodes.length" class="teaching-card teaching-empty">
      暂无可建立相似关联的案例，请先发布或新增示范案例。
    </div>

    <!-- 主体：左星型焦点图 + 右精简相似案例卡 -->
    <section v-else class="analogy-main">
      <!-- 左侧：星型焦点图谱 -->
      <div class="teaching-card star-card">
        <div class="star-viewport">
        <div class="star-stage" role="region" aria-label="相似案例星型焦点图"
          :style="{ zoom: zoom / 100, '--stage-height': Math.max(510, Math.ceil(neighbors.length / 2) * 138) + 'px' }">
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

          <!-- 中心基准案例卡片 -->
          <div v-if="focusNode" class="star-center-node">
            <div class="star-center-top">
              <span class="star-center-badge">当前基准</span>
              <span class="star-center-stat">{{ focusNode.propCount || 0 }} 要素 · {{ focusNode.relCount || 0 }} 关系</span>
            </div>
            <strong class="star-center-title" :title="focusNode.title">{{ shortTitle(focusNode.title, 22) }}</strong>
            <div v-if="focusNode.tags?.length" class="star-center-tags">
              <span v-for="t in focusNode.tags.slice(0, 2)" :key="t" class="tonal-tag" :class="tagTone(t)">{{ t }}</span>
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
            <span class="sat-title" :title="item.node.title">{{ shortTitle(item.node.title, 18) }}</span>
            <span class="sat-reason" :title="item.primaryReason">{{ item.primaryReason }}</span>
          </button>

          <div v-if="focusNode && !neighbors.length" class="star-empty-tip">
            当前案例暂无高相似关联案例，可换一篇基准案例查看。
          </div>
        </div>

        </div>
        <div class="star-footer-legend">
          <span><i class="lg-chip base" /> 中心：当前基准案例</span>
          <span><i class="lg-chip active" /> 蓝框：右侧正在预览的相似案例</span>
        </div>
      </div>

      <!-- 右侧：精简相似案例预览卡 -->
      <aside class="teaching-card compare-card">
        <template v-if="focusNode && activeNeighbor">
          <div class="compare-head">
            <div class="compare-head-top">
              <span class="compare-rank-badge">最相似 Top {{ activeNeighbor.rank }}</span>
              <strong class="compare-total-score" :class="strengthClass(activeNeighbor.pct)">
                相似度 {{ activeNeighbor.pct }}%
              </strong>
            </div>
            <h3 class="compare-title">{{ activeNeighbor.node.title }}</h3>
            <p v-if="activeNeighbor.node.caseNo" class="muted compare-caseno">{{ activeNeighbor.node.caseNo }}</p>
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

          <section v-if="activeNeighbor.reasons?.length || activeNeighbor.keywords?.length" class="compare-section">
            <h4>相似点</h4>
            <div class="reason-chips">
              <span v-for="r in activeNeighbor.reasons" :key="r" class="reason-chip">{{ r }}</span>
              <span v-if="!activeNeighbor.reasons?.length && activeNeighbor.keywords?.length" class="reason-chip">
                共涉「{{ activeNeighbor.keywords.slice(0, 3).join('、') }}」
              </span>
            </div>
          </section>

          <section class="compare-section">
            <h4>案情与说理摘要</h4>
            <p class="compare-summary">{{ caseSummary(activeNeighbor.node) }}</p>
            <span class="compare-meta-line">
              包含 {{ activeNeighbor.node.propCount || 0 }} 个要素 · {{ activeNeighbor.node.relCount || 0 }} 条论证关系
            </span>
          </section>

          <div class="compare-actions">
            <RouterLink :to="casePath(activeNeighbor.otherId)">
              <el-button size="small" type="primary" plain>
                <BookOpen :size="13" style="margin-right: 4px" /> {{ teacher ? '查看 / 维护' : '查看示范标注' }}
              </el-button>
            </RouterLink>
            <RouterLink
              v-if="!teacher && activeNeighbor.node.hasStandard"
              :to="practiceRoute(activeNeighbor.node, 'ELEMENT_QUIZ')"
            >
              <el-button size="small" type="primary">
                <Sparkles :size="13" style="margin-right: 4px" /> 自选练习
              </el-button>
            </RouterLink>
            <el-button size="small" plain @click="setAsFocus(activeNeighbor.otherId)">
              <ArrowRightLeft :size="13" style="margin-right: 4px" /> 设为新基准
            </el-button>
          </div>
        </template>

        <div v-else-if="focusNode" class="compare-empty">
          <Compass :size="28" class="compare-empty-icon" />
          <h3>{{ focusNode.title }}</h3>
          <p class="muted">当前案例暂未匹配到高相似案例，可直接查看示范标注或切换其他基准案例。</p>
          <div class="compare-actions" style="justify-content: center">
            <RouterLink :to="casePath(focusNode.id)">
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
  gap: 16px;
}

.analogy-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 16px;
  padding: 12px 18px !important;
}

.analogy-picker {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1 1 320px;
  min-width: 240px;
}

.analogy-label {
  flex: none;
  font-size: 13px;
  font-weight: 600;
  color: #3c4043;
}

.analogy-select {
  flex: 1;
  max-width: 440px;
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
  border-radius: 999px;
}

.star-count-pill {
  flex: none;
  font-size: 12px;
  font-weight: 600;
  color: #1967d2;
  background: #e8f0fe;
  padding: 4px 10px;
  border-radius: 999px;
}

.analogy-main {
  display: grid;
  grid-template-columns: minmax(0, 1.48fr) minmax(320px, 0.92fr);
  gap: 18px;
  align-items: start;
}

.star-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.star-viewport {
  overflow:auto;
  max-height:65vh;
}
.star-stage {
  position: relative;
  width: 100%;
  min-width:640px;
  height: var(--stage-height);
  border-radius: 16px;
  border: 1px solid #e2e8f0;
  background: radial-gradient(circle at 50% 50%, #ffffff 0%, #f8fbff 60%, #f1f5fb 100%);
  overflow: hidden;
}

.star-ring {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  border-radius: 999px;
  border: 1px dashed rgba(148, 163, 184, 0.35);
  pointer-events: none;
}

.star-ring-inner {
  width: 44%;
  height: 54%;
}

.star-ring-outer {
  width: 74%;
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
  stroke: #cbd5e1;
  stroke-linecap: round;
  transition: stroke 0.18s ease, stroke-width 0.18s ease;
}

.star-line.hovered {
  stroke: #60a5fa;
}

.star-line.active {
  stroke: #1a73e8;
}

.star-center-node {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  width: 214px;
  max-width: 34%;
  padding: 12px 14px;
  border-radius: 14px;
  background: #ffffff;
  border: 2px solid #1a73e8;
  box-shadow: 0 10px 26px rgba(26, 115, 232, 0.15);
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
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
  background: #1a73e8;
  color: #ffffff;
}

.star-center-stat {
  font-size: 11px;
  color: #5f6368;
  white-space: nowrap;
}

.star-center-title {
  font-size: 13.5px;
  line-height: 1.4;
  color: #1f1f1f;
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

.star-center-tags .tonal-tag {
  height: 20px;
  padding: 0 7px;
  font-size: 11px;
}

.star-sat-node {
  position: absolute;
  transform: translate(-50%, -50%);
  width: 184px;
  max-width: 29%;
  padding: 10px 12px;
  border-radius: 12px;
  border: 1.5px solid #dbe4f0;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.06);
  text-align: left;
  cursor: pointer;
  z-index: 3;
  display: flex;
  flex-direction: column;
  gap: 5px;
  transition: transform 0.18s ease, border-color 0.18s ease, box-shadow 0.18s ease, background-color 0.18s ease;
}

.star-sat-node:hover,
.star-sat-node.hovered {
  border-color: #60a5fa;
  box-shadow: 0 6px 18px rgba(26, 115, 232, 0.13);
  transform: translate(-50%, -50%) translateY(-2px);
  z-index: 5;
}

.star-sat-node.active {
  border-color: #1a73e8;
  background: #f4f8ff;
  box-shadow: 0 0 0 3px rgba(26, 115, 232, 0.14), 0 6px 18px rgba(26, 115, 232, 0.14);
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
  color: #475569;
  background: #f1f5f9;
  padding: 1px 7px;
  border-radius: 999px;
}

.star-sat-node.active .sat-rank {
  background: #d2e3fc;
  color: #174ea6;
}

.sat-score {
  font-size: 13px;
  font-weight: 700;
}

.sat-score.is-high,
.compare-total-score.is-high {
  color: #137333;
}

.sat-score.is-mid,
.compare-total-score.is-mid {
  color: #1967d2;
}

.sat-score.is-low,
.compare-total-score.is-low {
  color: #5f6368;
}

.sat-title {
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.38;
  color: #202124;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.sat-reason {
  font-size: 11px;
  line-height: 1.35;
  color: #5f6368;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.star-empty-tip {
  position: absolute;
  left: 50%;
  bottom: 24px;
  transform: translateX(-50%);
  padding: 8px 14px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  font-size: 12.5px;
  color: #5f6368;
  white-space: nowrap;
}

.star-footer-legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 16px;
  font-size: 12px;
  color: #5f6368;
}

.star-footer-legend span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.lg-chip {
  width: 12px;
  height: 12px;
  border-radius: 4px;
  display: inline-block;
}

.lg-chip.base {
  background: #1a73e8;
}

.lg-chip.active {
  background: #f4f8ff;
  border: 1.5px solid #1a73e8;
}

/* 右侧精简预览卡 */
.compare-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.compare-head {
  padding-bottom: 14px;
  border-bottom: 1px solid #eef0f3;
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
  padding: 2px 9px;
  border-radius: 999px;
  background: #e8f0fe;
  color: #1967d2;
}

.compare-total-score {
  font-size: 13px;
  font-weight: 700;
}

.compare-title {
  margin: 0 0 4px !important;
  font-size: 16.5px;
  line-height: 1.45;
  color: #1f1f1f;
}

.compare-caseno {
  margin: 0 0 10px !important;
  font-size: 12px;
}

.compare-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.compare-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.compare-section h4 {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: #5f6368;
}

.reason-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.reason-chip {
  font-size: 12px;
  font-weight: 500;
  color: #174ea6;
  background: #eef4fe;
  padding: 3px 10px;
  border-radius: 999px;
}

.compare-summary {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: #3c4043;
  padding: 10px 12px;
  border-radius: 10px;
  background: #f8fafc;
  border: 1px solid #eef0f3;
}

.compare-meta-line {
  font-size: 12px;
  color: #5f6368;
}

.compare-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 4px;
}

.compare-actions a {
  text-decoration: none;
}

.compare-empty {
  padding: 28px 12px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.compare-empty-icon {
  color: #94a3b8;
}

.compare-empty h3 {
  margin: 0;
  font-size: 15px;
}

@media (max-width: 1120px) {
  .analogy-main {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .star-stage {
    min-width:0;
    height: auto;
    padding: 16px;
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
}
</style>
