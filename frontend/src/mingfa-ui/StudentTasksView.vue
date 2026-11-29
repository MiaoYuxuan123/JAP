<script setup>
import { computed, ref } from 'vue'
import { Search, ArrowRight, ChevronDown, FileText, BookOpen, Check, X, ClipboardList } from 'lucide-vue-next'
import './student-tasks.css'

const tasks = [
  { id: 1, type: '文书标注', title: '校园服务合同争议', description: '从原文中划分具有独立含义的论证片段。', meta: '2 篇文书 · 11 月 20 日截止', status: '待切割', tab: 'pending', action: '开始切割' },
  { id: 2, type: '文书标注', title: '网络购物纠纷分析', description: '切割已提交，等待其他成员完成后统一裁定。', meta: '1 篇文书 · 切割阶段', status: '等待裁定', tab: 'waiting', action: '查看我的提交' },
  { id: 3, type: '论证实训', title: '民间借贷的论证结构', description: '最终裁定已确认，可回顾个人标注与统一成果。', meta: '1 篇文书 · 已有教师反馈', status: '已完成', tab: 'done', action: '查看成果' },
  { id: 4, type: '文书标注', title: '劳动报酬争议', description: '识别事实与依据，完成文书论证片段标注。', meta: '2 篇文书 · 11 月 24 日截止', status: '待切割', tab: 'pending', action: '开始切割' },
  { id: 5, type: '论证实训', title: '交通事故责任分析', description: '比较不同论证路径，整理裁定理由。', meta: '1 篇文书 · 已有教师反馈', status: '已完成', tab: 'done', action: '查看成果' },
  { id: 6, type: '文书标注', title: '商品退货纠纷', description: '切割已提交，等待小组统一裁定。', meta: '1 篇文书 · 切割阶段', status: '等待裁定', tab: 'waiting', action: '查看我的提交' },
]
const activeTab = ref('all')
const search = ref('')
const sort = ref('recent')
const page = ref(1)
const selected = ref(null)
const tabs = [ ['all','全部任务'], ['pending','待我处理'], ['waiting','等待裁定'], ['done','已完成'] ]
const filtered = computed(() => {
  let rows = tasks.filter(task => (activeTab.value === 'all' || task.tab === activeTab.value) && `${task.title}${task.type}${task.description}`.includes(search.value.trim()))
  return sort.value === 'recent' ? rows : [...rows].reverse()
})
const pageCount = computed(() => Math.max(1, Math.ceil(filtered.value.length / 3)))
const visible = computed(() => filtered.value.slice((page.value - 1) * 3, page.value * 3))
function setTab(tab) { activeTab.value = tab; page.value = 1 }
function openTask(task) { selected.value = task }
</script>

<template>
  <main class="student-tasks">
    <div class="tasks-heading">
      <div><h2>我的任务</h2><p>完成文书标注，在比较与反馈中理解法律论证。</p></div>
      <label class="tasks-search"><Search :size="23" /><input v-model="search" type="search" placeholder="搜索任务" aria-label="搜索任务" @input="page = 1" /></label>
    </div>

    <section class="current-task">
      <span class="current-task-label">当前任务</span>
      <div class="current-task-main">
        <div><h3>房屋租赁纠纷的事实与论证分析</h3><p>学习目标：识别论证要素，解释事实与结论之间的关系。</p><span>当前文书 1 / 3&nbsp; · &nbsp;11 月 18 日截止</span></div>
        <button type="button" class="task-primary" @click="openTask({ title: '房屋租赁纠纷的事实与论证分析', type: '文书标注', status: '进行中', description: '识别论证要素，解释事实与结论之间的关系。', meta: '当前文书 1 / 3 · 11 月 18 日截止', action: '继续标注' })">继续标注 <ArrowRight :size="25" /></button>
      </div>
      <div class="task-steps" aria-label="任务进度">
        <div class="task-step finished"><span class="step-node"><Check :size="21" /></span><strong>独立切割</strong></div>
        <div class="step-connector finished"></div>
        <div class="task-step finished"><span class="step-node"><Check :size="21" /></span><strong>切割裁定</strong></div>
        <div class="step-connector finished"></div>
        <div class="task-step current"><span class="step-node"></span><strong>要素与关系</strong></div>
        <div class="step-connector"></div>
        <div class="task-step"><span class="step-node"></span><strong>最终裁定</strong></div>
      </div>
    </section>

    <div class="task-controls">
      <div class="task-tabs" role="tablist" aria-label="任务状态"><button v-for="[key,label] in tabs" :key="key" type="button" role="tab" :aria-selected="activeTab === key" :class="{ active: activeTab === key }" @click="setTab(key)">{{ label }}</button></div>
      <label class="task-sort"><select v-model="sort" aria-label="任务排序"><option value="recent">最近更新</option><option value="oldest">最早更新</option></select><ChevronDown :size="18" /></label>
    </div>

    <div v-if="visible.length" class="task-card-grid">
      <article v-for="task in visible" :key="task.id" class="task-card">
        <div class="task-card-top"><span class="task-kind"><FileText v-if="task.type === '文书标注'" :size="25" /><BookOpen v-else :size="25" />{{ task.type }}</span><span class="task-status" :class="task.tab">{{ task.status }}</span></div>
        <h3>{{ task.title }}</h3><p>{{ task.description }}</p><span class="task-meta">{{ task.meta }}</span>
        <div class="task-card-actions"><button type="button" class="task-link" @click="openTask(task)">{{ task.tab === 'done' ? '学习记录' : '任务详情' }}</button><button type="button" class="task-outline" :class="{ dark: task.tab === 'waiting' }" @click="openTask(task)">{{ task.action }}</button></div>
      </article>
    </div>
    <div v-else class="tasks-empty"><ClipboardList :size="28" /><span>没有找到符合条件的任务</span></div>
    <div class="task-pagination"><button type="button" :disabled="page === 1" @click="page--">上一页</button><button v-for="n in pageCount" :key="n" type="button" :class="{ active: page === n }" @click="page = n">{{ n }}</button><button type="button" :disabled="page === pageCount" @click="page++">下一页</button></div>

    <div v-if="selected" class="task-dialog-backdrop" @click.self="selected = null"><section class="task-dialog" role="dialog" aria-modal="true" :aria-label="selected.title"><button class="dialog-close" type="button" aria-label="关闭" @click="selected = null"><X :size="22" /></button><span class="dialog-kind">{{ selected.type }} · {{ selected.status }}</span><h2>{{ selected.title }}</h2><p>{{ selected.description }}</p><div class="dialog-meta">{{ selected.meta }}</div><button class="task-primary" type="button" @click="selected = null">{{ selected.action === '查看成果' ? '查看学习记录' : selected.action || '返回任务' }} <ArrowRight :size="21" /></button></section></div>
  </main>
</template>
