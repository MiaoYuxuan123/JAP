<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { Camera, UserRound, BadgeCheck, Mail, Building2, Lock, Pencil, Save, CheckCircle2, Users } from 'lucide-vue-next'
import client from '../api/client'
import { isTeacher } from './shared'
import GoogleAvatar from '../components/GoogleAvatar.vue'
import EmailBindingPanel from '../components/EmailBindingPanel.vue'

const auth = useAuthStore()
const editing = ref(false)
const busy = ref(false)
const saved = ref(false)
const error = ref('')
const emailDialog = ref(false)
const teacher = isTeacher()
const canJoinClass = !teacher && auth.user?.role !== 'admin'

const classDialog = ref(false)
const classes = ref([])
const classesLoaded = ref(false)
const classCode = ref('')
const classBusy = ref(false)
const classError = ref('')

const form = reactive({
  realName: auth.user?.realName || '',
  email: auth.user?.email || '',
  password: ''
})

const classSummary = computed(() => {
  if (!classesLoaded.value) return '查看所属班级'
  if (!classes.value.length) return teacher ? '暂无班级' : '暂未加入班级'
  return classes.value.map(c => c.name).join('、')
})

function cancelEdit() {
  form.realName = auth.user?.realName || ''
  form.password = ''
  error.value = ''
  editing.value = false
}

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

function onDepartmentRowClick() {
  if (!editing.value) openClasses()
}

async function openClasses() {
  classDialog.value = true
  classError.value = ''
  await loadClasses()
}

async function loadClasses() {
  try {
    classes.value = await client.get('/teaching/classes') || []
    classesLoaded.value = true
  } catch {
    classError.value = '班级信息加载失败，请稍后重试。'
  }
}

async function joinClass() {
  const code = classCode.value.trim()
  if (!code || classBusy.value) return
  classBusy.value = true
  classError.value = ''
  try {
    await client.post('/teaching/classes/join', { code })
    classCode.value = ''
    ElMessage.success('已加入班级')
    await loadClasses()
  } catch {
    classError.value = '加入失败，请检查班级码是否正确。'
  } finally {
    classBusy.value = false
  }
}
onMounted(() => {
  loadClasses()
})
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
        <template v-else>
          <button
            type="button"
            :disabled="busy"
            style="height: 36px; padding: 0 16px; border-radius: 999px; border: 1px solid #dadce0; background: #fff; color: #5f6368; font-size: 14px; font-weight: 500; cursor: pointer;"
            @click="cancelEdit"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="busy || !form.realName.trim()"
            style="height: 36px; padding: 0 18px; border-radius: 999px; border: none; background: #1a73e8; color: #fff; font-size: 14px; font-weight: 500; cursor: pointer; display: inline-flex; align-items: center; gap: 6px;"
            @click="save"
          >
            <Save :size="15" /> {{ busy ? '保存中...' : '保存更改' }}
          </button>
        </template>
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

      <!-- Class Row -->
      <div class="g-info-row g-info-row-clickable" @click="openClasses">
        <div class="g-info-left">
          <Building2 :size="18" color="#5f6368" />
          <span class="g-info-label">所属班级</span>
        </div>
        <div class="g-info-right">
          <span class="g-info-val" :style="{ color: classes.length ? '#1f1f1f' : '#80868b' }">
            {{ classSummary }}
          </span>
          <button type="button" class="g-class-chip" @click.stop="openClasses">
            <Users :size="14" /> 我的班级
          </button>
        </div>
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

    <el-dialog v-model="classDialog" title="我的班级" width="480px" class="g-class-dialog">
      <p v-if="classError" class="g-class-error">{{ classError }}</p>
      <div v-if="classes.length" class="g-class-list">
        <div v-for="c in classes" :key="c.id" class="g-class-item">
          <strong>{{ c.name }}</strong>
          <span>{{ c.studentCount ?? 0 }} 名同学</span>
        </div>
      </div>
      <p v-else-if="classesLoaded" class="g-class-empty">
        {{ teacher ? '暂无班级。' : '还没有加入班级，输入教师提供的班级码即可加入。' }}
      </p>
      <form v-if="canJoinClass" class="g-class-join" @submit.prevent="joinClass">
        <el-input v-model="classCode" placeholder="输入教师提供的班级码" maxlength="32" clearable />
        <el-button type="primary" native-type="submit" :disabled="!classCode.trim()" :loading="classBusy">加入班级</el-button>
      </form>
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

.g-info-row-clickable {
  cursor: pointer;
  transition: background 0.15s ease;
}

.g-info-row-clickable:hover {
  background: #f8f9fa;
}

.g-info-right {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.g-info-right .g-info-input {
  max-width: 280px;
}

.g-class-chip {
  flex: none;
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid #dadce0;
  background: #fff;
  color: #1a73e8;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.g-class-chip:hover {
  background: #f1f3f4;
}

.g-class-error {
  margin: 0 0 12px;
  color: #d93025;
  font-size: 13px;
}

.g-class-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 16px;
}

.g-class-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  background: #f8f9fa;
  border: 1px solid #eceef0;
  border-radius: 12px;
}

.g-class-item strong {
  font-size: 14px;
  color: #1f1f1f;
}

.g-class-item span {
  font-size: 13px;
  color: #5f6368;
  white-space: nowrap;
}

.g-class-empty {
  margin: 0 0 16px;
  color: #5f6368;
  font-size: 13px;
}

.g-class-join {
  display: flex;
  gap: 10px;
}

.g-class-join :deep(.el-input) {
  flex: 1;
}

.g-class-join :deep(.el-button) {
  flex: none;
  border-radius: 999px;
}

:global(.g-class-dialog .el-input__wrapper) {
  border-radius: 999px;
}

:global(.g-class-dialog .el-input__wrapper.is-focus),
:global(.g-class-dialog .el-input__wrapper:focus-within) {
  outline: 2px solid #1a73e8;
  outline-offset: 2px;
  box-shadow: 0 0 0 1px #dadce0 inset !important;
}
</style>
