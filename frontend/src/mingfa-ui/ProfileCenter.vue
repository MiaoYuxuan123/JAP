<script setup>
import { ref } from 'vue'
import { Pencil, Save, CheckCircle2 } from 'lucide-vue-next'

const editing = ref(false)
const savedTip = ref(false)

const form = ref({
  username: 'annotator2',
  roleLabel: '学生',
  displayName: '参与者二',
  newPassword: '',
  email: '',
  emailVerified: false
})

function saveProfile() {
  editing.value = false
  form.value.newPassword = ''
  savedTip.value = true
  setTimeout(() => {
    savedTip.value = false
  }, 2500)
}
</script>

<template>
  <div style="max-width: 720px; margin: 0 auto; display: flex; flex-direction: column; gap: 20px;">
    <div style="display: flex; justify-content: space-between; align-items: center;">
      <h2 style="margin: 0; font-size: 24px; font-weight: 700;">个人中心</h2>
      <div style="display: flex; align-items: center; gap: 10px;">
        <span v-if="savedTip" class="g-badge g-badge-green">
          <CheckCircle2 :size="12" /> 已保存
        </span>
        <button v-if="!editing" class="g-btn-tonal" type="button" @click="editing = true">
          <Pencil :size="15" /> 编辑资料
        </button>
        <button v-else class="g-btn-primary" type="button" @click="saveProfile">
          <Save :size="15" /> 保存资料
        </button>
      </div>
    </div>

    <!-- Single-Column Editable Card -->
    <section class="g-card" style="padding: 0; overflow: hidden;">
      <div class="p-row">
        <span class="p-label">账号</span>
        <span class="p-val">{{ form.username }}</span>
      </div>

      <div class="p-row">
        <span class="p-label">身份</span>
        <span class="g-badge g-badge-blue">{{ form.roleLabel }}</span>
      </div>

      <div class="p-row">
        <span class="p-label">姓名</span>
        <input
          v-if="editing"
          v-model="form.displayName"
          class="g-search-input"
          style="max-width: 340px; height: 38px; border-radius: 8px;"
        />
        <span v-else class="p-val">{{ form.displayName }}</span>
      </div>

      <div class="p-row">
        <span class="p-label">绑定邮箱</span>
        <input
          v-if="editing"
          v-model="form.email"
          placeholder="请输入邮箱"
          class="g-search-input"
          style="max-width: 340px; height: 38px; border-radius: 8px;"
        />
        <span v-else class="p-val">{{ form.email || '未绑定' }}</span>
      </div>

      <div v-if="editing" class="p-row" style="border-bottom: none;">
        <span class="p-label">新密码</span>
        <input
          v-model="form.newPassword"
          type="password"
          placeholder="留空则不修改"
          class="g-search-input"
          style="max-width: 340px; height: 38px; border-radius: 8px;"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.p-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 24px;
  border-bottom: 1px solid var(--g-border-subtle);
  gap: 16px;
}

.p-label {
  font-size: 14px;
  color: var(--g-text-muted);
  min-width: 120px;
}

.p-val {
  font-size: 14px;
  font-weight: 500;
  color: var(--g-text-primary);
}
</style>
