<template>
  <main class="mf-page" v-loading="loading">
    <div class="mf-section-header">
      <h1 class="mf-page-title">标注指南</h1>
    </div>

    <!-- 五种逻辑关系图示符号速查 -->
    <section class="mf-card" style="margin-bottom: 24px">
      <h3 class="guide-subhead">一、五种法律论证关系与图示符号规范</h3>
      <div class="rel-guide-grid">
        <div
          v-for="r in relationCards"
          :key="r.code"
          class="rel-guide-card"
          :class="[r.code.toLowerCase(), { flipped: flipped[r.code] }]"
          role="button"
          tabindex="0"
          :aria-label="`${r.name}：${r.desc}`"
          @click="flipped = { ...flipped, [r.code]: !flipped[r.code] }"
          @keydown.enter.prevent="flipped = { ...flipped, [r.code]: !flipped[r.code] }"
        >
          <div class="rel-card-inner">
            <div class="rel-face rel-front">
              <div class="rel-symbol-badge">{{ r.symbol }}</div>
              <strong>{{ r.name }}（{{ r.code }}）</strong>
            </div>
            <div class="rel-face rel-back">
              <strong>{{ r.name }}（{{ r.code }}）</strong>
              <p>{{ r.desc }}</p>
              <span class="cue">常见标志词：{{ r.cues }}</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 命题性质标签全景与释义 -->
    <section>
      <h3 class="guide-subhead" style="margin-bottom: 14px">二、命题性质标签</h3>
      <div class="mf-card">
        <div class="tag-groups">
          <div
            v-for="g in tagGroups"
            :key="g.code"
            class="tag-group"
            :class="{ 'is-norm': g.children }"
          >
            <template v-if="g.children">
              <span class="tag-pill" :class="tagTone(g.code)">{{ g.code }} · {{ g.name }}</span>
              <div class="tag-chips">
                <button
                  v-for="t in g.children"
                  :key="t.code"
                  type="button"
                  class="tag-pill tag-chip"
                  :class="[tagTone(t.code), { active: selected === t.code }]"
                  :disabled="!exemplarMap[t.code]"
                  @click="toggleTag(t.code)"
                >
                  {{ t.code }} · {{ t.name }}
                </button>
              </div>
            </template>
            <button
              v-else
              type="button"
              class="tag-pill tag-chip is-leaf"
              :class="[tagTone(g.code), { active: selected === g.code }]"
              :disabled="!exemplarMap[g.code]"
              @click="toggleTag(g.code)"
            >
              {{ g.code }} · {{ g.name }}
            </button>
          </div>
        </div>
      </div>

      <article v-if="selectedItem" class="mf-card tag-detail">
        <div class="tag-detail-top">
          <span class="tag-pill" :class="tagTone(selectedItem.code)">
            {{ selectedItem.code }} · {{ selectedItem.name }}
          </span>
          <span class="tag-detail-role">{{ selectedItem.roleLabel }}</span>
        </div>
        <p class="tag-detail-def">{{ selectedItem.definition }}</p>
        <div class="tag-detail-cue">标志性表述：{{ selectedItem.cueWords }}</div>
        <div v-if="selectedItem.examples?.length" class="tag-detail-examples">
          <div v-for="(ex, i) in selectedItem.examples" :key="i" class="tag-detail-ex">
            <p>“{{ ex.text }}”</p>
            <span>—— 摘自《{{ ex.sourceCase }}》</span>
          </div>
        </div>
      </article>
    </section>
  </main>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import client from '../../api/client'
import { tagLabels } from '../../teaching/shared'

const loading = ref(false)
const exemplars = ref([])
const flipped = ref({})
const selected = ref('')

const exemplarMap = computed(() => Object.fromEntries(exemplars.value.map(e => [e.code, e])))
const selectedItem = computed(() => exemplarMap.value[selected.value] || null)
const tagGroups = computed(() => {
  const nameOf = code => exemplarMap.value[code]?.name || tagLabels[code] || code
  const leaf = code => ({ code, name: nameOf(code) })
  return [
    leaf('SF'),
    leaf('GF'),
    leaf('SM'),
    { code: 'GM', name: nameOf('GM'), children: ['GM-L', 'GM-I', 'GM-C', 'GM-U', 'GM-M', 'GM-O'].map(leaf) }
  ]
})

function toggleTag(code) {
  if (!exemplarMap.value[code]) return
  selected.value = selected.value === code ? '' : code
}

const relationCards = [
  { code: 'S', symbol: '● →', name: '支持关系', desc: '单一命题或组合/匹配结构为另一结论成立提供正面理由。', cues: '因此、所以、据此认定、综上' },
  { code: 'J', symbol: '⊕', name: '组合关系', desc: '多个前提缺一不可，共同合取后方能支撑结论或匹配规范。', cues: '同时、且、综合上述一二三项事实' },
  { code: 'M', symbol: '⊕ →', name: '匹配关系', desc: '本案查明事实/评价（小前提）与法律规范要件（大前提）形成涵摄对应。', cues: '符合…规定之情形、按此约定' },
  { code: 'A', symbol: '○ →', name: '反对关系', desc: '为当事人主张或某一推理不成立提供反驳否定理由。', cues: '不能成立、本院不予采信、于法无据' },
  { code: 'I', symbol: 'P1/P2', name: '同一关系', desc: '前后两个命题在语义上表达同一法律判断的重述。', cues: '亦即、换言之、综上重申' }
]

function tagTone(code) {
  if (code.startsWith('GM')) return 'tag-gm'
  if (code === 'SF') return 'tag-sf'
  if (code === 'GF') return 'tag-gf'
  return 'tag-sm'
}

onMounted(async () => {
  loading.value = true
  try {
    const res = await client.get('/training/exemplars')
    exemplars.value = Array.isArray(res) ? res : (res?.data?.data || res?.data || [])
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.guide-subhead {
  margin: 0 0 14px;
  font-size: 18px;
  color: var(--mf-navy);
}
.rel-guide-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}
.rel-guide-card {
  position: relative;
  height: 164px;
  perspective: 900px;
  cursor: pointer;
  outline: none;
}
.rel-card-inner {
  position: absolute;
  inset: 0;
  transform-style: preserve-3d;
  transition: transform 0.45s ease;
}
.rel-guide-card:hover .rel-card-inner,
.rel-guide-card:focus-visible .rel-card-inner,
.rel-guide-card.flipped .rel-card-inner {
  transform: rotateY(180deg);
}
.rel-face {
  position: absolute;
  inset: 0;
  backface-visibility: hidden;
  -webkit-backface-visibility: hidden;
  border-radius: 14px;
  border: 1px solid #e3e8ef;
  background: #fff;
  transition: box-shadow 0.2s ease;
}
.rel-guide-card:hover .rel-face {
  box-shadow: 0 6px 18px rgba(60, 64, 67, 0.12);
}
.rel-front {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
}
.rel-front strong {
  font-size: 15px;
  font-weight: 600;
  color: #202124;
}
.rel-back {
  transform: rotateY(180deg);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
  padding: 14px 16px;
}
.rel-back strong {
  font-size: 13px;
  font-weight: 600;
  color: #202124;
}
.rel-back p {
  margin: 0;
  font-size: 12px;
  color: #3c4043;
  line-height: 1.55;
}
.rel-back .cue {
  font-size: 11.5px;
  color: #5f6368;
}
.rel-symbol-badge {
  width: 52px;
  height: 52px;
  border-radius: 14px;
  display: grid;
  place-items: center;
  font-weight: 800;
  font-size: 15px;
  letter-spacing: 0.02em;
  background: #e8f0fe;
  color: #1a73e8;
}
.rel-guide-card.j .rel-symbol-badge { background: #e6f4ea; color: #1e8e3e; }
.rel-guide-card.m .rel-symbol-badge { background: #c6ece6; color: #0b6b62; }
.rel-guide-card.a .rel-symbol-badge { background: #fce8e6; color: #d93025; }
.rel-guide-card.i .rel-symbol-badge { background: #f3e8fd; color: #681da8; }
@media (max-width: 1180px) {
  .rel-guide-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 760px) {
  .rel-guide-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.tag-groups {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr)) minmax(0, 2fr);
  gap: 12px;
}
.tag-group {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 104px;
  padding: 14px 16px;
  border-radius: 12px;
  background: #f8fafd;
}
.tag-group:not(.is-norm) {
  justify-content: center;
}
.tag-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.tag-pill.tag-chip {
  border-radius: 999px;
  padding: 7px 13px;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
  transition: box-shadow 0.15s ease;
}
.tag-pill.tag-chip.is-leaf {
  padding: 9px 16px;
  font-size: 13.5px;
}
.tag-pill.tag-chip:hover:not(:disabled) {
  box-shadow: 0 2px 8px rgba(29, 78, 216, 0.16);
}
.tag-pill.tag-chip:disabled {
  opacity: 0.45;
  cursor: default;
}
.tag-pill.tag-chip.active {
  color: #fff;
}
.tag-pill.tag-chip.active.tag-gm {
  background: #1d4ed8;
  border-color: #1d4ed8;
}
.tag-pill.tag-chip.active.tag-sf {
  background: #047857;
  border-color: #047857;
}
.tag-pill.tag-chip.active.tag-gf {
  background: #0f766e;
  border-color: #0f766e;
}
.tag-pill.tag-chip.active.tag-sm {
  background: #c2410c;
  border-color: #c2410c;
}
.tag-detail {
  margin-top: 16px;
}
.tag-detail-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.tag-detail-role {
  font-size: 12px;
  color: var(--mf-muted);
  font-weight: 600;
}
.tag-detail-def {
  margin: 0 0 8px;
  font-size: 13.5px;
  color: #2c3e5d;
  line-height: 1.55;
}
.tag-detail-cue {
  font-size: 12px;
  color: #1d4ed8;
  background: #f3f8ff;
  padding: 6px 10px;
  border-radius: 7px;
  margin-bottom: 10px;
}
.tag-detail-examples {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.tag-detail-ex {
  padding: 9px 11px;
  border-radius: 8px;
  background: #f9fbfd;
  border-left: 3px solid #93c5fd;
}
.tag-detail-ex p {
  margin: 0 0 4px;
  font-size: 12.5px;
  color: #1e293b;
  line-height: 1.5;
}
.tag-detail-ex span {
  font-size: 11.5px;
  color: #64748b;
}
@media (max-width: 960px) {
  .tag-groups {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 560px) {
  .tag-groups {
    grid-template-columns: 1fr;
  }
}
</style>
