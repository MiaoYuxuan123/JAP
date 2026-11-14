<script setup>
import { computed, ref } from 'vue'
import LoginView from './LoginView.vue'
import BrandLogo from './BrandLogo.vue'
import DashboardIcon from './DashboardIcon.vue'
import CaseIllustration from './CaseIllustration.vue'

const savedRole = sessionStorage.getItem('mingfa-demo-role')
const role = ref(savedRole === 'teacher' ? 'teacher' : 'student')
const loggedIn = ref(savedRole === 'student' || savedRole === 'teacher')
const isStudent = computed(() => role.value === 'student')


function login(selectedRole) {
  role.value = selectedRole
  loggedIn.value = true
  sessionStorage.setItem('mingfa-demo-role', selectedRole)
}
function logout() {
  loggedIn.value = false
  sessionStorage.removeItem('mingfa-demo-role')
}

function goTo(id) { document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }) }
</script>

<template>
  <LoginView v-if="!loggedIn" @login="login" />
  <div v-else class="dashboard-shell" :class="isStudent ? 'student-shell' : 'teacher-shell'">
    <aside class="dashboard-sidebar">
      <div class="dashboard-brand">
        <BrandLogo />
        <div><strong>明法智辩</strong><span v-if="isStudent">大学生法律案例学习平台</span></div>
      </div>
      <nav class="dashboard-nav" :aria-label="isStudent ? '学生导航' : '教师导航'">
        <button class="active" type="button" @click="goTo('top')"><DashboardIcon name="home" :size="26" />{{ isStudent ? '首页' : '教学首页' }}</button>
        <button type="button" @click="goTo('section-a')"><DashboardIcon :name="isStudent ? 'book' : 'document'" :size="26" />{{ isStudent ? '案例学习' : '案例活动' }}</button>
        <button type="button" @click="goTo('section-b')"><DashboardIcon :name="isStudent ? 'document' : 'pencil'" :size="26" />{{ isStudent ? '我的作品' : '作品批阅' }}</button>
      </nav>
      <div class="sidebar-bottom">
        <button class="sidebar-logout" type="button" @click="logout">退出登录 <span>↗</span></button>
      </div>
    </aside>

    <div class="dashboard-main" id="top">
      <header class="dashboard-topbar">
        <h1>{{ isStudent ? '学生首页' : '教师首页' }}</h1>
        <div class="topbar-right">
          <span class="avatar"><DashboardIcon name="user" :size="23" /></span>
          <span class="topbar-role">{{ isStudent ? '学生' : '教师' }}</span>
          <span class="chevron">⌄</span>
        </div>
      </header>

      <main class="dashboard-content student-home" v-if="isStudent">
        <section class="welcome-block">
          <h2>继续你的案例学习</h2>
          <p>本阶段学习目标：在具体案例中，学会识别当事人的主张、梳理客观事实，并区分二者的关系。</p>
        </section>

        <div class="student-feature-grid">
          <section class="feature-card current-case">
            <div class="case-illustration"><CaseIllustration /></div>
            <div class="feature-body">
              <span class="eyebrow">当前学习案例</span>
              <h3>租赁押金争议</h3>
              <p class="detail-line"><DashboardIcon name="target" :size="23" class="round-icon" /> 学习目标：<b>区分主张与事实</b></p>
              <div class="progress-line"><DashboardIcon name="layers" :size="23" class="round-icon" /><span>学习进度：<b>2/4</b></span></div>
              <div class="progress-track"><span></span></div>
            </div>
            <button class="primary-button case-cta" type="button" @click="goTo('section-a')">继续分析 <span>›</span></button>
          </section>
          <section class="feature-card feedback-card">
            <div class="card-heading"><span class="bubble-icon"><DashboardIcon name="chat" :size="24" /></span><h3>待处理反馈</h3></div>
            <p class="feedback-source">来自教师的反馈 · 《租赁押金争议（初稿）》</p>
            <blockquote>对“押金性质”的法律分析较为简略，建议结合合同约定与相关法律规定，进一步明确押金的法律性质及返还条件。</blockquote>
            <button class="outline-button feedback-cta" type="button" @click="goTo('section-b')">查看并修订 <span>›</span></button>
          </section>
        </div>

        <section id="section-a" class="dashboard-section">
          <h2>推荐案例</h2>
          <div class="recommend-grid">
            <button class="recommend-card" type="button" @click="goTo('section-a')">
              <span class="case-icon shopping"><DashboardIcon name="cart" :size="48" /></span>
              <span class="recommend-text"><strong>网络购物纠纷</strong><span>消费者在网络平台购买商品后，因商品质量问题与商家产生退换货争议。</span><span class="case-meta"><em>难度：<b>中等</b></em><em><DashboardIcon name="clock" :size="17" /> 预计学习时长：约40分钟</em></span></span>
              <span class="card-arrow">›</span>
            </button>
            <button class="recommend-card" type="button" @click="goTo('section-a')">
              <span class="case-icon campus"><DashboardIcon name="books" :size="48" /></span>
              <span class="recommend-text"><strong>校园借物争议</strong><span>同学间出借笔记本电脑，因使用过程中设备损坏，就赔偿责任产生争议。</span><span class="case-meta"><em>难度：<b class="basic">基础</b></em><em><DashboardIcon name="clock" :size="17" /> 预计学习时长：约30分钟</em></span></span>
              <span class="card-arrow">›</span>
            </button>
          </div>
        </section>

        <section id="section-b" class="dashboard-section learning-section">
          <h2>我的学习记录</h2>
          <div class="learning-card">
            <div class="learning-title"><span class="document-icon"><DashboardIcon name="document" :size="27" /></span><strong>《租赁押金争议》分析报告</strong><span class="update-tag">最近更新：2025-01-20</span></div>
            <div class="learning-timeline"><span><span class="timeline-dot"></span> 初稿</span><i></i><span><span class="timeline-dot amber"></span> 教师反馈</span><i></i><span><DashboardIcon name="check" :size="23" /> 修订稿</span></div>
            <div class="learning-stages">
              <div><strong>初稿 <small>2025-01-18</small></strong><p>我认为房东应当返还押金。承租人已按合同约定履行了主要义务，房东以“房屋存在轻微损耗”为由扣留押金，缺乏充分依据。</p></div>
              <div class="highlight"><strong>教师反馈 <small>2025-01-19</small></strong><p>对“押金性质”的分析较为简略。请结合合同约定，说明返还条件，并核对房屋损耗的具体情况。</p></div>
              <div><strong>修订稿 <small>2025-01-20</small></strong><p>我补充了合同中的押金约定，并区分正常使用损耗与应由承租人承担的损坏，再说明押金是否应返还。</p></div>
            </div>
          </div>
        </section>
      </main>

      <main class="dashboard-content teacher-home" v-else>
        <section class="welcome-block">
          <h2>今天的教学工作</h2>
          <p>从活动发布到反馈修订，掌握学生的学习进展。</p>
        </section>
        <div class="teacher-feature-grid">
          <section class="feature-card review-card">
            <span class="review-illustration"><CaseIllustration variant="review" /></span>
            <div><h3>待批阅作品</h3><p class="review-count"><strong>8</strong> 份</p><p class="case-label">案例：<b>租赁押金争议</b></p></div>
            <button class="primary-button" type="button" @click="goTo('section-b')">开始批阅 <span>→</span></button>
          </section>
          <section class="feature-card concern-card">
            <div class="card-heading"><span class="warning-icon"><DashboardIcon name="warning" :size="28" /></span><h3>需关注的学生问题</h3></div>
            <div class="concern-row"><strong>主张与事实混淆</strong><span><b>5</b> 人</span></div>
            <div class="concern-row"><strong>依据与结论缺少解释</strong><span><b>3</b> 人</span></div>
          </section>
        </div>

        <section id="section-a" class="dashboard-section teacher-activities">
          <h2>我的案例活动</h2>
          <div class="activity-row">
            <span class="activity-icon"><DashboardIcon name="scale" :size="43" /></span>
            <div class="activity-info"><h3>租赁押金争议｜区分主张与事实</h3><div><span class="running-tag">进行中</span><span><DashboardIcon name="group" :size="18" /> 24 名学生</span><span><DashboardIcon name="document" :size="18" /> 已提交 <b>16</b></span><span><DashboardIcon name="pencil" :size="18" /> 待批阅 <b>8</b></span></div></div>
            <button class="primary-button" type="button" @click="goTo('section-a')">查看活动 <span>→</span></button>
          </div>
          <button class="create-activity" type="button" @click="goTo('section-a')"><span>＋</span> 创建案例活动</button>
        </section>

        <section id="section-b" class="dashboard-section teacher-revisions">
          <h2>最近反馈与修订</h2>
          <div class="revision-table">
            <div class="table-head"><span>学生</span><span>当前状态</span><span>下一步</span></div>
            <div class="table-row"><strong>李同学</strong><span><em class="status submitted"><DashboardIcon name="document" :size="18" /> 已提交初稿</em></span><button type="button" @click="goTo('section-a')">待反馈</button></div>
            <div class="table-row"><strong>陈同学</strong><span><em class="status feedback"><DashboardIcon name="chat" :size="18" /> 已收到反馈</em></span><button type="button" @click="goTo('section-a')">待修订</button></div>
            <div class="table-row"><strong>王同学</strong><span><em class="status revised"><DashboardIcon name="pencil" :size="18" /> 已提交修订稿</em></span><button type="button" @click="goTo('section-a')">查看改动 →</button></div>
          </div>
        </section>
      </main>
    </div>
  </div>
</template>
