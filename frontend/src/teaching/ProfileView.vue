<script setup>
import { reactive, ref, watch } from 'vue'
import { useAuthStore } from '../stores/auth'
import { Camera, UserRound, BadgeCheck, Mail, Phone, Building2, Lock, Pencil, Save, CheckCircle2 } from 'lucide-vue-next'
import GoogleAvatar from '../components/GoogleAvatar.vue'
import EmailBindingPanel from '../components/EmailBindingPanel.vue'

const auth = useAuthStore()
const editing = ref(false)
const busy = ref(false)
const saved = ref(false)
const error = ref('')
const emailDialog = ref(false)

const form = reactive({
  realName: auth.user?.realName || '',
  email: auth.user?.email || '',
  phone: '',
  department: '',
  password: ''
})

watch(() => auth.user, (user) => {
  if (user) {
    form.realName = user.realName || ''
    form.email = user.email || form.email
  }
}, { immediate: true })

async function save() {
  error.value = ''
  saved.value = false
  if (!form.realName.trim()) {
    error.value = '请先填写您的姓名后再保存。'
    return
  }
  busy.value = true
  try {
    await auth.updateProfile({
      realName: form.realName.trim(),
      password: form.password || undefined
    })
    form.password = ''
    editing.value = false
    saved.value = true
    setTimeout(() => { saved.value = false }, 2500)
  } catch {
    error.value = '保存资料没有成功，请检查填写内容后重试，或刷新页面再试。'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div style="max-width: 760px; margin: 0 auto; padding: 8px 0 32px; display: flex; flex-direction: column; gap: 18px;">
    <div style="display: flex; justify-content: space-between; align-items: center;">
      <h1 style="margin: 0; font-size: 24px; font-weight: 600; color: #1f1f1f;">个人信息</h1>
      <div style="display: flex; align-items: center; gap: 10px;">
        <span v-if="saved" style="display: inline-flex; align-items: center; gap: 4px; font-size: 13px; color: #1e8e3e; background: #e6f4ea; padding: 4px 12px; border-radius: 999px;">
          <CheckCircle2 :size="14" /> 已保存
        </span>
        <button
          v-if="!editing"
          type="button"
          style="height: 36px; padding: 0 16px; border-radius: 999px; border: 1px solid #dadce0; background: #fff; color: #1a73e8; font-size: 14px; font-weight: 500; cursor: pointer; display: inline-flex; align-items: center; gap: 6px;"
          @click="editing = true"
        >
          <Pencil :size="15" /> 编辑资料
        </button>
        <button
          v-else
          type="button"
          :disabled="busy || !form.realName.trim()"
          style="height: 36px; padding: 0 18px; border-radius: 999px; border: none; background: #1a73e8; color: #fff; font-size: 14px; font-weight: 500; cursor: pointer; display: inline-flex; align-items: center; gap: 6px;"
          @click="save"
        >
          <Save :size="15" /> {{ busy ? '保存中...' : '保存更改' }}
        </button>
      </div>
    </div>

    <p v-if="error" style="margin: 0; color: #d93025; font-size: 13px;">{{ error }}</p>

    <!-- Single Unified Google Account Personal Info Card -->
    <section style="background: #ffffff; border: 1px solid #dadce0; border-radius: 16px; overflow: hidden;">
      <!-- Profile Picture Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <Camera :size="18" color="#5f6368" />
          <span class="g-info-label">头像</span>
        </div>
        <GoogleAvatar :seed="auth.user?.username || 'user'" :size="52" />
      </div>

      <!-- Name Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <UserRound :size="18" color="#5f6368" />
          <span class="g-info-label">姓名</span>
        </div>
        <input v-if="editing" v-model="form.realName" class="g-info-input" maxlength="64" />
        <span v-else class="g-info-val">{{ form.realName || '未设置' }}</span>
      </div>

      <!-- Role / Username Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <BadgeCheck :size="18" color="#5f6368" />
          <span class="g-info-label">账号与身份</span>
        </div>
        <span class="g-info-val">
          {{ auth.user?.username }} · {{ auth.user?.role === 'admin' ? '管理员' : auth.user?.canCreateTask ? '教师' : '学生' }}
        </span>
      </div>

      <!-- Email Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <Mail :size="18" color="#5f6368" />
          <span class="g-info-label">邮箱</span>
        </div>
        <input
          v-if="editing"
          class="g-info-input g-info-input-clickable"
          :value="form.email"
          readonly
          placeholder="点击修改邮箱（需验证）"
          @click="emailDialog = true"
        />
        <span v-else class="g-info-val" :style="{ color: form.email ? '#1f1f1f' : '#80868b' }">
          {{ form.email || '未设置' }}
        </span>
      </div>

      <!-- Phone Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <Phone :size="18" color="#5f6368" />
          <span class="g-info-label">电话</span>
        </div>
        <input v-if="editing" v-model="form.phone" class="g-info-input" placeholder="请输入联系电话" />
        <span v-else class="g-info-val" :style="{ color: form.phone ? '#1f1f1f' : '#80868b' }">
          {{ form.phone || '未设置' }}
        </span>
      </div>

      <!-- Department Row -->
      <div class="g-info-row">
        <div class="g-info-left">
          <Building2 :size="18" color="#5f6368" />
          <span class="g-info-label">院系 / 班级</span>
        </div>
        <input v-if="editing" v-model="form.department" class="g-info-input" placeholder="例如：法学院 2024级" />
        <span v-else class="g-info-val" :style="{ color: form.department ? '#1f1f1f' : '#80868b' }">
          {{ form.department || '未设置' }}
        </span>
      </div>

      <!-- Password Row -->
      <div class="g-info-row" style="border-bottom: none;">
        <div class="g-info-left">
          <Lock :size="18" color="#5f6368" />
          <span class="g-info-label">密码</span>
        </div>
        <input
          v-if="editing"
          v-model="form.password"
          type="password"
          class="g-info-input"
          placeholder="留空则不修改"
          autocomplete="new-password"
        />
        <span v-else class="g-info-val" style="color: #80868b;">••••••••</span>
      </div>
    </section>

    <el-dialog v-model="emailDialog" title="修改邮箱" width="460px" @closed="auth.syncIdentity().catch(() => {})">
      <EmailBindingPanel :active="emailDialog && auth.isLoggedIn" />
    </el-dialog>
  </div>
</template>

<style scoped>
.g-info-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  border-bottom: 1px solid #eceef0;
  gap: 16px;
}

.g-info-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 160px;
}

.g-info-label {
  font-size: 13px;
  font-weight: 500;
  color: #5f6368;
}

.g-info-val {
  font-size: 14px;
  color: #1f1f1f;
}

.g-info-input {
  width: 100%;
  max-width: 340px;
  height: 36px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid #dadce0;
  font-size: 14px;
  color: #1f1f1f;
  outline: none;
}

.g-info-input:focus {
  border-color: #1a73e8;
}

.g-info-input-clickable {
  cursor: pointer;
}
</style>
