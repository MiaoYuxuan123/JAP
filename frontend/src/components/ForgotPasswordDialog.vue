<template>
  <el-dialog :model-value="modelValue" title="忘记密码" width="min(440px, 92vw)" append-to-body @update:model-value="$emit('update:modelValue', $event)">
    <p>请输入在个人中心已绑定并验证的邮箱。</p>
    <el-form @submit.prevent="send">
      <el-form-item label="已验证邮箱">
        <el-input v-model="email" type="email" autocomplete="email" :maxlength="254" @keyup.enter="send" />
      </el-form-item>
      <el-alert v-if="message" :title="message" type="success" :closable="false" />
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <p>未绑定邮箱或无法收信？请联系管理员核验身份并重置密码。</p>
      <el-button type="primary" :loading="busy" :disabled="cooldown > 0" @click="send">{{ cooldown ? `${cooldown} 秒后可重发` : '发送重置邮件' }}</el-button>
    </el-form>
  </el-dialog>
</template>

<script setup>
import { ref } from 'vue'
import { useEmailRecovery } from '../composables/useEmailRecovery'
defineProps({ modelValue: Boolean })
defineEmits(['update:modelValue'])
const email = ref('')
const { busy, error, message, cooldown, requestReset } = useEmailRecovery()
const send = () => requestReset(email.value)
</script>
