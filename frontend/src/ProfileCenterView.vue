<script setup>
import { ref } from 'vue'
import {
  UserRound,
  Mail,
  ShieldCheck,
  GraduationCap,
  CheckCircle2,
  Pencil,
  Save,
  Bell
} from 'lucide-vue-next'

const editing = ref(false)
const savedTip = ref(false)

// Aligned with backend User entity & Google Account fields
const profile = ref({
  username: 'lin_student',
  realName: '林同学',
  email: 'lin.law@nju.edu.cn',
  emailVerified: true,
  role: 'student',
  canCreateTask: false,
  studentNo: '241250018',
  department: '法学院 · 2024级法学本科',
  mentor: '王老师',
  notifyMistake: true,
  notifyDeadline: true
})

function saveProfile() {
  editing.value = false
  savedTip.value = true
  setTimeout(() => {
    savedTip.value = false
  }, 2500)
}
</script>

<template>
  <div style="display: flex; flex-direction: column; gap: 20px; max-width: 920px; margin: 0 auto;">
    <!-- Google Account Style Header -->
    <section class="g-card" style="display: flex; align-items: center; justify-content: space-between; gap: 20px; padding: 28px 32px;">
      <div style="display: flex; align-items: center; gap: 20px;">
        <div
          style="width: 72px; height: 72px; border-radius: 999px; background: var(--g-blue); color: #fff; font-size: 28px; font-weight: 600; display: flex; align-items: center; justify-content: center; flex-shrink: 0;"
        >
          {{ profile.realName.slice(0, 1) }}
        </div>
        <div>
          <div style="display: flex; align-items: center; gap: 10px; margin-bottom: 4px;">
            <h2 style="margin: 0; font-size: 22px; font-weight: 600;">{{ profile.realName }}</h2>
            <span class="g-badge g-badge-blue">{{ profile.role === 'student' ? '法学学生' : '授课教师' }}</span>
            <span v-if="profile.emailVerified" class="g-badge g-badge-green">
              <CheckCircle2 :size="12" /> 邮箱已验证
            </span>
          </div>
          <div style="font-size: 13px; color: var(--g-text-muted);">
            @{{ profile.username }} · {{ profile.email }}
          </div>
        </div>
      </div>

      <div style="display: flex; align-items: center; gap: 10px;">
        <span v-if="savedTip" class="g-badge g-badge-green">已保存</span>
        <button
          v-if="!editing"
          class="g-btn-tonal"
          type="button"
          @click="editing = true"
        >
          <Pencil :size="15" /> 编辑资料
        </button>
        <button
          v-else
          class="g-btn-primary"
          type="button"
          @click="saveProfile"
        >
          <Save :size="15" /> 保存更改
        </button>
      </div>
    </section>

    <!-- Card 1: Basic Info (Google Account List Style) -->
    <section class="g-card" style="padding: 0; overflow: hidden;">
      <div style="padding: 18px 24px; border-bottom: 1px solid var(--g-border-subtle); display: flex; align-items: center; gap: 8px;">
        <UserRound :size="18" color="#1a73e8" />
        <h3 style="margin: 0; font-size: 16px; font-weight: 600;">基本信息</h3>
      </div>

      <div class="g-account-row">
        <span class="g-account-label">姓名</span>
        <input v-if="editing" v-model="profile.realName" class="g-search-input" style="max-width: 320px; height: 36px; border-radius: 8px;" />
        <span v-else class="g-account-value">{{ profile.realName }}</span>
      </div>

      <div class="g-account-row">
        <span class="g-account-label">账号（username）</span>
        <span class="g-account-value">{{ profile.username }}</span>
      </div>

      <div class="g-account-row">
        <span class="g-account-label">学号 / 编号</span>
        <input v-if="editing" v-model="profile.studentNo" class="g-search-input" style="max-width: 320px; height: 36px; border-radius: 8px;" />
        <span v-else class="g-account-value">{{ profile.studentNo }}</span>
      </div>

      <div class="g-account-row" style="border-bottom: none;">
        <span class="g-account-label">院系与年级</span>
        <input v-if="editing" v-model="profile.department" class="g-search-input" style="max-width: 320px; height: 36px; border-radius: 8px;" />
        <span v-else class="g-account-value">{{ profile.department }}</span>
      </div>
    </section>

    <!-- Card 2: Contact & Security -->
    <section class="g-card" style="padding: 0; overflow: hidden;">
      <div style="padding: 18px 24px; border-bottom: 1px solid var(--g-border-subtle); display: flex; align-items: center; gap: 8px;">
        <ShieldCheck :size="18" color="#1e8e3e" />
        <h3 style="margin: 0; font-size: 16px; font-weight: 600;">联系信息与账号安全</h3>
      </div>

      <div class="g-account-row">
        <span class="g-account-label"><Mail :size="14" style="vertical-align: -2px; margin-right: 4px;" /> 绑定邮箱</span>
        <input v-if="editing" v-model="profile.email" class="g-search-input" style="max-width: 320px; height: 36px; border-radius: 8px;" />
        <span v-else class="g-account-value">{{ profile.email }}</span>
      </div>

      <div class="g-account-row" style="border-bottom: none;">
        <span class="g-account-label"><GraduationCap :size="14" style="vertical-align: -2px; margin-right: 4px;" /> 指导教师</span>
        <span class="g-account-value">{{ profile.mentor }}</span>
      </div>
    </section>

    <!-- Card 3: Learning Preferences -->
    <section class="g-card" style="padding: 0; overflow: hidden;">
      <div style="padding: 18px 24px; border-bottom: 1px solid var(--g-border-subtle); display: flex; align-items: center; gap: 8px;">
        <Bell :size="18" color="#f9ab00" />
        <h3 style="margin: 0; font-size: 16px; font-weight: 600;">学习与提醒偏好</h3>
      </div>

      <div class="g-account-row">
        <span class="g-account-label">错题自动收录与复盘提醒</span>
        <el-switch v-model="profile.notifyMistake" />
      </div>

      <div class="g-account-row" style="border-bottom: none;">
        <span class="g-account-label">任务截止前 24 小时提醒</span>
        <el-switch v-model="profile.notifyDeadline" />
      </div>
    </section>
  </div>
</template>

<style scoped>
.g-account-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  border-bottom: 1px solid var(--g-border-subtle);
  gap: 16px;
}

.g-account-label {
  font-size: 13px;
  color: var(--g-text-muted);
  min-width: 180px;
}

.g-account-value {
  font-size: 14px;
  font-weight: 500;
  color: var(--g-text-primary);
}
</style>
