<script setup>
import { annotationStyle, annotationLabels } from '../utils/annotationColors'
import { labelFor } from './taskPresentation'
import { computed } from 'vue'
import { isDirectedRelationType } from './diagnosticEngine'

const props = defineProps({
  guide: Object,
  miniGraph: { type: Object, required: true },
  teacher: { type: Boolean, default: false },
  compactNodes: { type: Boolean, default: false }
})

const labels = computed(() => annotationLabels(props.guide))
const nodeName = node => node?.tag ? labelFor(node.tag, props.guide) : node?.tagLabel
const memberMap = computed(() => {
  const m = new Map()
  for (const item of props.miniGraph?.members || []) {
    m.set(item.propId, item)
  }
  return m
})

function buildFlowNodes(rel) {
  if (!rel?.members?.length) return props.miniGraph?.members || []
  return rel.members.map((id) => memberMap.value.get(id) || { propId: id, tag: '', tagLabel: '子关系/命题', text: id })
}

const isDualCompare = computed(() => {
  const k = props.miniGraph?.subkind
  return (k === 'wrong-direction' || k === 'wrong-type') && Boolean(props.miniGraph?.studentRel && props.miniGraph?.expectedRel)
})

const expectedNodes = computed(() => buildFlowNodes(props.miniGraph?.expectedRel))
const studentNodes = computed(() => buildFlowNodes(props.miniGraph?.studentRel))

function isDirectedRel(rel) {
  return Boolean(rel && isDirectedRelationType(rel.type) && (rel.members || []).length === 2)
}

function edgeText(rel, prefix = '') {
  if (!rel) return ''
  const base = `${rel.typeName || rel.type}（${rel.type}）`
  return prefix ? `${prefix}：${base}` : base
}
</script>

<template>
  <div class="mrg-wrap" :class="{ 'is-compact-nodes': compactNodes }">
    <!-- 情形 1：方向错误 / 类型错误 → 左右双图对照 -->
    <div v-if="isDualCompare" class="mrg-dual-grid">
      <div class="mrg-panel is-wrong">
        <div class="mrg-panel-head">
          <span class="mrg-dot wrong" />
          <strong>{{ teacher ? '学生连线' : '我的连线' }}</strong>
        </div>

        <template v-if="isDirectedRel(miniGraph.studentRel)">
          <div class="mrg-node" :style="annotationStyle(studentNodes[0]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ studentNodes[0]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(studentNodes[0]) }}</span>
            </div>
            <p class="mrg-node-text" :title="studentNodes[0]?.text">{{ studentNodes[0]?.text }}</p>
          </div>

          <div class="mrg-arrow-row is-wrong">
            <svg width="24" height="28" viewBox="0 0 24 28" aria-hidden="true">
              <line x1="12" y1="2" x2="12" y2="21" stroke="currentColor" stroke-width="2.2" />
              <polyline points="6,16 12,23 18,16" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span class="mrg-edge-pill is-wrong">{{ edgeText(miniGraph.studentRel) }}</span>
          </div>

          <div class="mrg-node" :style="annotationStyle(studentNodes[1]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ studentNodes[1]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(studentNodes[1]) }}</span>
            </div>
            <p class="mrg-node-text" :title="studentNodes[1]?.text">{{ studentNodes[1]?.text }}</p>
          </div>
        </template>

        <template v-else>
          <div class="mrg-multi-badge is-wrong">{{ edgeText(miniGraph.studentRel) }}</div>
          <div class="mrg-multi-nodes">
            <div v-for="n in studentNodes" :key="n.propId" class="mrg-node compact" :style="annotationStyle(n.tag, labels)">
              <div class="mrg-node-meta">
                <span class="mrg-id">{{ n.propId }}</span>
                <span class="mrg-tag">{{ nodeName(n) }}</span>
              </div>
              <p class="mrg-node-text" :title="n.text">{{ n.text }}</p>
            </div>
          </div>
        </template>
      </div>

      <div class="mrg-panel is-gold">
        <div class="mrg-panel-head">
          <span class="mrg-dot gold" />
          <strong>参考标准连线</strong>
        </div>

        <template v-if="isDirectedRel(miniGraph.expectedRel)">
          <div class="mrg-node" :style="annotationStyle(expectedNodes[0]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ expectedNodes[0]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(expectedNodes[0]) }}</span>
            </div>
            <p class="mrg-node-text" :title="expectedNodes[0]?.text">{{ expectedNodes[0]?.text }}</p>
          </div>

          <div class="mrg-arrow-row is-gold">
            <svg width="24" height="28" viewBox="0 0 24 28" aria-hidden="true">
              <line x1="12" y1="2" x2="12" y2="21" stroke="currentColor" stroke-width="2.2" />
              <polyline points="6,16 12,23 18,16" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span class="mrg-edge-pill is-gold">{{ edgeText(miniGraph.expectedRel) }}</span>
          </div>

          <div class="mrg-node" :style="annotationStyle(expectedNodes[1]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ expectedNodes[1]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(expectedNodes[1]) }}</span>
            </div>
            <p class="mrg-node-text" :title="expectedNodes[1]?.text">{{ expectedNodes[1]?.text }}</p>
          </div>
        </template>

        <template v-else>
          <div class="mrg-multi-badge is-gold">{{ edgeText(miniGraph.expectedRel) }}</div>
          <div class="mrg-multi-nodes">
            <div v-for="n in expectedNodes" :key="n.propId" class="mrg-node compact" :style="annotationStyle(n.tag, labels)">
              <div class="mrg-node-meta">
                <span class="mrg-id">{{ n.propId }}</span>
                <span class="mrg-tag">{{ nodeName(n) }}</span>
              </div>
              <p class="mrg-node-text" :title="n.text">{{ n.text }}</p>
            </div>
          </div>
        </template>
      </div>
    </div>

    <!-- 情形 2：遗漏关系 / 多余连线 → 单图直观呈现 -->
    <div v-else class="mrg-single-panel" :class="miniGraph.subkind === 'extra' ? 'is-wrong' : 'is-missed'">
      <template v-if="isDirectedRel(miniGraph.subkind === 'extra' ? miniGraph.studentRel : miniGraph.expectedRel)">
        <template v-for="pair in [miniGraph.subkind === 'extra' ? { nodes: studentNodes, rel: miniGraph.studentRel, prefix: '多余连线' } : { nodes: expectedNodes, rel: miniGraph.expectedRel, prefix: '遗漏的关系' }]" :key="pair.prefix">
          <div class="mrg-node" :style="annotationStyle(pair.nodes[0]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ pair.nodes[0]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(pair.nodes[0]) }}</span>
              <span class="mrg-role-hint">依据 / 前提</span>
            </div>
            <p class="mrg-node-text" :title="pair.nodes[0]?.text">{{ pair.nodes[0]?.text }}</p>
          </div>

          <div class="mrg-arrow-row" :class="miniGraph.subkind === 'extra' ? 'is-wrong' : 'is-missed'">
            <svg width="26" height="32" viewBox="0 0 26 32" aria-hidden="true">
              <line
                x1="13" y1="2" x2="13" y2="24"
                stroke="currentColor"
                stroke-width="2.4"
                :stroke-dasharray="miniGraph.subkind === 'extra' ? 'none' : '4 3'"
              />
              <polyline points="7,19 13,26 19,19" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span class="mrg-edge-pill" :class="miniGraph.subkind === 'extra' ? 'is-wrong' : 'is-missed'">
              {{ edgeText(pair.rel, pair.prefix) }}
            </span>
          </div>

          <div class="mrg-node" :style="annotationStyle(pair.nodes[1]?.tag, labels)">
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ pair.nodes[1]?.propId }}</span>
              <span class="mrg-tag">{{ nodeName(pair.nodes[1]) }}</span>
              <span class="mrg-role-hint">指向 / 结论</span>
            </div>
            <p class="mrg-node-text" :title="pair.nodes[1]?.text">{{ pair.nodes[1]?.text }}</p>
          </div>
        </template>
      </template>

      <template v-else>
        <div class="mrg-multi-head">
          <span class="mrg-edge-pill" :class="miniGraph.subkind === 'extra' ? 'is-wrong' : 'is-missed'">
            {{ edgeText(miniGraph.subkind === 'extra' ? miniGraph.studentRel : miniGraph.expectedRel, miniGraph.subkind === 'extra' ? '多余连线' : '遗漏的关系') }}
          </span>
        </div>
        <div class="mrg-multi-nodes">
          <div
            v-for="n in (miniGraph.subkind === 'extra' ? studentNodes : expectedNodes)"
            :key="n.propId"
            class="mrg-node compact"
            :style="annotationStyle(n.tag, labels)"
          >
            <div class="mrg-node-meta">
              <span class="mrg-id">{{ n.propId }}</span>
              <span class="mrg-tag">{{ nodeName(n) }}</span>
            </div>
            <p class="mrg-node-text" :title="n.text">{{ n.text }}</p>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.mrg-wrap {
  width: 100%;
}

.mrg-dual-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.mrg-panel,
.mrg-single-panel {
  border-radius: 14px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.mrg-panel.is-wrong,
.mrg-single-panel.is-wrong {
  background: #fff9f9;
  border: 1px solid #f4c7c3;
}

.mrg-panel.is-gold {
  background: #f4fbf6;
  border: 1px solid #b7dfc0;
}

.mrg-single-panel.is-missed {
  background: #f8fafd;
  border: 1px dashed #d93025;
}

.mrg-panel-head {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  color: #3c4043;
  margin-bottom: 4px;
}

.mrg-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.mrg-dot.wrong { background: #d93025; }
.mrg-dot.gold { background: #1e8e3e; }

.mrg-node {
  border-radius: 10px;
  padding: 10px 12px;
  background: #ffffff;
  border: 1px solid #dadce0;
  border-left-width: 3.5px;
}

.mrg-node { border-left-color:var(--tone-fg); background:var(--tone-bg); }

.mrg-node-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 4px;
}

.mrg-id {
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--tone-fg);
  color: white;
  font-size: 11.5px;
  font-weight: 700;
}

.mrg-tag {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--tone-fg);
}

.mrg-role-hint {
  margin-left: auto;
  font-size: 11px;
  color: #80868b;
}

.mrg-node-text {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.55;
  color: #202124;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.mrg-wrap.is-compact-nodes .mrg-panel,
.mrg-wrap.is-compact-nodes .mrg-single-panel {
  padding: 12px 14px;
}

.mrg-wrap.is-compact-nodes .mrg-node {
  padding: 8px 11px;
}

.mrg-wrap.is-compact-nodes .mrg-node-meta {
  margin-bottom: 0;
}

.mrg-wrap.is-compact-nodes .mrg-node-text {
  display: none;
}

.mrg-wrap.is-compact-nodes .mrg-multi-nodes {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.mrg-wrap.is-compact-nodes .mrg-multi-nodes .mrg-node {
  flex: 0 1 auto;
}

.mrg-arrow-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 2px 0;
}

.mrg-arrow-row.is-wrong { color: #d93025; }
.mrg-arrow-row.is-missed { color: #d93025; }
.mrg-arrow-row.is-gold { color: #137333; }

.mrg-edge-pill {
  padding: 3px 11px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.mrg-edge-pill.is-wrong {
  background: #fce8e6;
  color: #b3261e;
}

.mrg-edge-pill.is-missed {
  background: #fce8e6;
  color: #b3261e;
  border: 1px dashed #e57373;
}

.mrg-edge-pill.is-gold {
  background: #e6f4ea;
  color: #137333;
}

.mrg-multi-head {
  display: flex;
  justify-content: flex-start;
  margin-bottom: 6px;
}

.mrg-multi-badge {
  align-self: flex-start;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  margin-bottom: 4px;
}

.mrg-multi-badge.is-wrong { background: #fce8e6; color: #b3261e; }
.mrg-multi-badge.is-gold { background: #e6f4ea; color: #137333; }

.mrg-multi-nodes {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
  gap: 8px;
}

@media (max-width: 760px) {
  .mrg-dual-grid {
    grid-template-columns: 1fr;
  }
}
</style>
