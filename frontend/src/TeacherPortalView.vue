<script setup>
import { ref } from 'vue'
import {
  Users,
  FileText,
  Download,
  Plus,
  TrendingUp,
  CheckCircle2,
  AlertCircle,
  BookOpen
} from 'lucide-vue-next'

const props = defineProps({
  activeTab: { type: String, default: 'home' } // 'home' | 'cases' | 'tasks' | 'profile'
})

const exportTip = ref('')

const teacherStats = [
  { label: '授课班级学生', value: '64 人', color: '#1a73e8' },
  { label: '本周任务提交率', value: '89%', color: '#1e8e3e' },
  { label: '班级平均分', value: '84.2 分', color: '#f9ab00' },
  { label: '高频共性错题', value: '3 类', color: '#d93025' }
]

const materials = [
  { id: 1, title: '（2024）京0105民初12840号 · 房屋租赁合同解除纠纷', tag: '合同纠纷', level: '基础', used: 64 },
  { id: 2, title: '（2024）沪0104民初6612号 · 医疗损害责任因果关系案', tag: '侵权责任', level: '进阶', used: 58 },
  { id: 3, title: '（2023）浙01刑终412号 · 夜间入户防卫过当边界案', tag: '正当防卫', level: '进阶', used: 42 }
]

const teacherTasks = [
  { id: 1, title: '第 6 周实训 · 房屋租赁合同解除纠纷', submitted: '57 / 64', avgScore: 86.5, status: '进行中' },
  { id: 2, title: '第 5 周实训 · 医疗损害责任因果关系案', submitted: '64 / 64', avgScore: 81.2, status: '已截止' }
]

const students = [
  { id: 1, name: '林同学', no: '241250018', completed: '14 篇', avg: '87.5 分', weak: '论证构建（Attack）' },
  { id: 2, name: '陈同学', no: '241250021', completed: '13 篇', avg: '84.0 分', weak: '标签判别' },
  { id: 3, name: '张同学', no: '241250035', completed: '12 篇', avg: '79.5 分', weak: '要素划分' }
]

function triggerExport(name) {
  exportTip.value = `已导出「${name}」成绩与标注数据`
  setTimeout(() => { exportTip.value = '' }, 2500)
}
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px;">
    <!-- 1. Teacher Home Overview -->
    <template v-if="props.activeTab === 'home'">
      <section
        class="g-card"
        style="background: linear-gradient(135deg, #e8f0fe 0%, #ffffff 70%, #e6f4ea 100%); padding: 26px 30px; display: flex; justify-content: space-between; align-items: center;"
      >
        <div>
          <span class="g-badge g-badge-blue" style="margin-bottom: 10px;">教师教学概览</span>
          <h2 style="margin: 0 0 6px; font-size: 24px; font-weight: 700;">欢迎回来，王老师</h2>
          <p style="margin: 0; font-size: 13px; color: var(--g-text-secondary);">
            2024级法学本科（1）班 · 本周实训整体进展良好
          </p>
        </div>
        <button class="g-btn-primary" type="button" @click="triggerExport('本周教学总览')">
          <Download :size="16" /> 导出教学报告
        </button>
      </section>

      <div v-if="exportTip" class="g-badge g-badge-green" style="align-self: flex-start; padding: 8px 14px;">
        <CheckCircle2 :size="14" /> {{ exportTip }}
      </div>

      <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 16px;">
        <div
          v-for="s in teacherStats"
          :key="s.label"
          class="g-card"
          style="padding: 18px 20px; border-top: 3px solid;"
          :style="{ borderTopColor: s.color }"
        >
          <div style="font-size: 13px; font-weight: 600;" :style="{ color: s.color }">{{ s.label }}</div>
          <div style="font-size: 28px; font-weight: 700; margin-top: 8px;">{{ s.value }}</div>
        </div>
      </div>

      <div class="g-card" style="display: flex; flex-direction: column; gap: 12px;">
        <h3 style="margin: 0; font-size: 16px; font-weight: 600;">班级共性薄弱点预警</h3>
        <div style="display: flex; gap: 12px; flex-wrap: wrap;">
          <div class="g-badge g-badge-red" style="padding: 8px 14px; font-size: 13px;">
            <AlertCircle :size="14" /> 反驳关系（Attack）识别错误率 32%
          </div>
          <div class="g-badge g-badge-amber" style="padding: 8px 14px; font-size: 13px;">
            <TrendingUp :size="14" /> 司法鉴定意见要素归类错误率 21%
          </div>
        </div>
      </div>
    </template>

    <!-- 2. Case Materials Library -->
    <template v-else-if="props.activeTab === 'cases'">
      <div style="display: flex; justify-content: space-between; align-items: center;">
        <h2 style="margin: 0; font-size: 22px; font-weight: 700;">案例素材库</h2>
        <button class="g-btn-primary" type="button"><Plus :size="16" /> 导入裁判文书</button>
      </div>

      <div style="display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 16px;">
        <article v-for="m in materials" :key="m.id" class="g-card" style="display: flex; flex-direction: column; gap: 12px;">
          <div style="display: flex; justify-content: space-between;">
            <span class="g-badge g-badge-blue">{{ m.tag }}</span>
            <span class="g-badge g-badge-gray">{{ m.level }}</span>
          </div>
          <h3 style="margin: 0; font-size: 16px; font-weight: 600; line-height: 1.45;">{{ m.title }}</h3>
          <div style="font-size: 12px; color: var(--g-text-muted); display: flex; align-items: center; gap: 6px;">
            <BookOpen :size="14" /> 已被 {{ m.used }} 名学生实训
          </div>
        </article>
      </div>
    </template>

    <!-- 3. Task Management & Export -->
    <template v-else-if="props.activeTab === 'tasks'">
      <div style="display: flex; justify-content: space-between; align-items: center;">
        <h2 style="margin: 0; font-size: 22px; font-weight: 700;">任务管理与导出</h2>
        <button class="g-btn-primary" type="button"><Plus :size="16" /> 发布新实训任务</button>
      </div>

      <div v-if="exportTip" class="g-badge g-badge-green" style="align-self: flex-start; padding: 8px 14px;">
        <CheckCircle2 :size="14" /> {{ exportTip }}
      </div>

      <div style="display: flex; flex-direction: column; gap: 14px;">
        <article v-for="t in teacherTasks" :key="t.id" class="g-card" style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 14px;">
          <div>
            <span class="g-badge" :class="t.status === '进行中' ? 'g-badge-blue' : 'g-badge-green'" style="margin-bottom: 6px;">{{ t.status }}</span>
            <h3 style="margin: 0 0 4px; font-size: 16px; font-weight: 600;">{{ t.title }}</h3>
            <div style="font-size: 13px; color: var(--g-text-secondary);">
              提交人数：<strong>{{ t.submitted }}</strong> · 班级均分：<strong>{{ t.avgScore }}</strong>
            </div>
          </div>
          <button class="g-btn-tonal" type="button" @click="triggerExport(t.title)">
            <Download :size="15" /> 导出成绩与标注
          </button>
        </article>
      </div>
    </template>

    <!-- 4. Class & Students -->
    <template v-else>
      <div style="display: flex; justify-content: space-between; align-items: center;">
        <h2 style="margin: 0; font-size: 22px; font-weight: 700;">班级与学生管理</h2>
        <span class="g-badge g-badge-blue"><Users :size="14" /> 2024级法学本科（1）班</span>
      </div>

      <div class="g-card" style="padding: 0; overflow: hidden;">
        <div
          v-for="stu in students"
          :key="stu.id"
          style="display: flex; justify-content: space-between; align-items: center; padding: 16px 24px; border-bottom: 1px solid var(--g-border-subtle);"
        >
          <div>
            <strong style="font-size: 15px;">{{ stu.name }}</strong>
            <span style="font-size: 12px; color: var(--g-text-muted); margin-left: 8px;">{{ stu.no }}</span>
          </div>
          <div style="display: flex; align-items: center; gap: 16px; font-size: 13px;">
            <span>已完成 <strong>{{ stu.completed }}</strong></span>
            <span>均分 <strong style="color: var(--g-blue-text);">{{ stu.avg }}</strong></span>
            <span class="g-badge g-badge-amber">薄弱：{{ stu.weak }}</span>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
