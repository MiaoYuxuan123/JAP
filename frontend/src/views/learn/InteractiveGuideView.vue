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

    <!-- 活体命题性质词典 -->
    <section>
      <h3 class="guide-subhead" style="margin-bottom: 14px">二、命题性质双语映射与真实文书活体例句</h3>
      <div class="dict-grid">
        <article v-for="item in exemplars" :key="item.code" class="mf-card dict-card">
          <div class="dict-top">
            <span class="tag-pill" :class="tagTone(item.code)">{{ item.code }} · {{ item.name }}</span>
            <span class="role-badge">{{ item.roleLabel }}</span>
          </div>
          <p class="dict-def">{{ item.definition }}</p>
          <div class="dict-cue">标志性表述：{{ item.cueWords }}</div>
          <div v-if="item.examples?.length" class="dict-examples">
            <div v-for="(ex, i) in item.examples" :key="i" class="dict-ex-item">
              <p>“{{ ex.text }}”</p>
              <span>—— 摘自《{{ ex.sourceCase }}》</span>
            </div>
          </div>
        </article>
      </div>
    </section>
  </main>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import client from '../../api/client'

const loading = ref(false)
const exemplars = ref([])
const flipped = ref({})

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

.dict-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 18px;
}
.dict-card {
  display: flex;
  flex-direction: column;
}
.dict-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}
.role-badge {
  font-size: 12px;
  color: var(--mf-muted);
  font-weight: 600;
}
.dict-def {
  margin: 0 0 8px;
  font-size: 13.5px;
  color: #2c3e5d;
  line-height: 1.55;
}
.dict-cue {
  font-size: 12px;
  color: #1d4ed8;
  background: #f3f8ff;
  padding: 6px 10px;
  border-radius: 7px;
  margin-bottom: 10px;
}
.dict-examples {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: auto;
}
.dict-ex-item {
  padding: 9px 11px;
  border-radius: 8px;
  background: #f9fbfd;
  border-left: 3px solid #93c5fd;
}
.dict-ex-item p {
  margin: 0 0 4px;
  font-size: 12.5px;
  color: #1e293b;
  line-height: 1.5;
}
.dict-ex-item span {
  font-size: 11.5px;
  color: #64748b;
}
@media (max-width: 900px) {
  .dict-grid {
    grid-template-columns: 1fr;
  }
}
</style>
