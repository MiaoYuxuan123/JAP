<script setup>
import { computed, ref } from 'vue'
const role = ref('student')
const isStudent = computed(() => role.value === 'student')
</script>

<template>
  <div class="shell">
    <aside class="sidebar">
      <div class="brand">⚖ 明法智辩</div>
      <p class="brand-sub">法律案例学习平台</p>
      <nav>
        <a class="active">{{ isStudent ? '学习首页' : '教学首页' }}</a>
        <a>{{ isStudent ? '案例学习' : '案例活动' }}</a>
        <a>{{ isStudent ? '我的作品' : '作品批阅' }}</a>
      </nav>
      <div class="role-picker">
        <label for="role">演示视角</label>
        <select id="role" v-model="role"><option value="student">学生端</option><option value="teacher">教师端</option></select>
      </div>
    </aside>
    <main>
      <header><span>{{ isStudent ? '学生首页' : '教师首页' }}</span><span class="badge">结构原型 · 示例数据</span></header>
      <div class="content" v-if="isStudent">
        <h1>继续你的案例学习</h1>
        <p class="intro">本阶段目标：区分当事人主张与已确认事实，并解释判断依据。</p>
        <div class="grid">
          <section class="card primary"><small>当前学习案例</small><h2>租赁押金争议</h2><p>学习目标：区分主张与事实</p><p>学习进度：2 / 4</p><button>继续分析 →</button></section>
          <section class="card"><small>待处理反馈</small><h2>教师已给出建议</h2><p>回到材料，检查你引用的内容是否属于已确认事实。</p><button class="outline">查看并修订 →</button></section>
        </div>
        <h2 class="section-title">推荐案例</h2>
        <div class="grid"><section class="card"><h3>网络购物纠纷</h3><p>练习材料识别 · 约 30 分钟</p></section><section class="card"><h3>校园借物争议</h3><p>练习依据解释 · 约 25 分钟</p></section></div>
        <h2 class="section-title">我的学习记录</h2>
        <section class="card"><h3>租赁押金争议</h3><p>初稿 → 教师反馈 → 修订稿</p><p>查看自己如何修改判断与依据。</p></section>
      </div>
      <div class="content" v-else>
        <h1>今天的教学工作</h1>
        <p class="intro">从活动发布到反馈修订，了解学生的学习进展。</p>
        <div class="grid">
          <section class="card primary"><small>待批阅作品</small><h2>8 份</h2><p>案例：租赁押金争议</p><button>开始批阅 →</button></section>
          <section class="card"><small>需关注的学生问题</small><h2>常见困惑</h2><p>主张与事实混淆：5 人</p><p>依据与结论缺少解释：3 人</p></section>
        </div>
        <h2 class="section-title">我的案例活动</h2>
        <section class="card"><h3>租赁押金争议｜区分主张与事实</h3><p>进行中 · 24 名学生 · 已提交 16 · 待批阅 8</p><button class="outline">查看活动 →</button></section>
        <h2 class="section-title">最近反馈与修订</h2>
        <section class="card"><div class="row"><b>学生</b><b>当前状态</b><b>下一步</b></div><div class="row"><span>李同学</span><span>已提交初稿</span><span>待反馈</span></div><div class="row"><span>陈同学</span><span>已收到反馈</span><span>待修订</span></div><div class="row"><span>王同学</span><span>已提交修订稿</span><span>查看改动</span></div></section>
      </div>
    </main>
  </div>
</template>
