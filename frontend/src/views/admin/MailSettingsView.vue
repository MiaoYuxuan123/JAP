<template>
  <el-card v-loading="loading" class="mail-settings">
    <div class="mail-heading">
      <div><h2>邮件服务</h2><p>配置系统邮箱验证和密码找回使用的 SMTP 服务。</p></div>
      <el-button :disabled="busy" @click="load">重新加载</el-button>
    </div>
    <div v-if="status.source" class="mail-status" aria-live="polite">
      <el-tag>{{ status.source === 'DATABASE' ? '平台保存' : '环境变量' }}</el-tag>
      <span>{{ status.hasPassword ? '已保存授权码' : '未保存授权码' }}</span>
      <span>{{ status.available ? '邮件服务可用' : '邮件服务不可用' }}</span>
      <span>版本 {{ status.revision }}</span>
    </div>
    <el-alert v-if="status.problem" :title="status.problem" type="warning" :closable="false" show-icon />
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <el-alert v-if="message" :title="message" type="success" :closable="false" show-icon />
    <el-form :model="form" label-position="top" @submit.prevent="save">
      <el-form-item label="启用邮件功能"><el-switch v-model="form.enabled" :disabled="busy" /></el-form-item>
      <div class="mail-fields">
        <el-form-item label="产品名称"><el-input v-model="form.productName" :disabled="busy" maxlength="128" /></el-form-item>
        <el-form-item label="网站公开地址"><el-input v-model="form.publicBaseUrl" :disabled="busy" maxlength="2048" placeholder="https://platform.example 或 http://198.51.100.10:8086" /></el-form-item>
        <el-form-item label="发件邮箱"><el-input v-model="form.fromAddress" :disabled="busy" maxlength="254" /></el-form-item>
        <el-form-item label="SMTP主机"><el-input v-model="form.smtpHost" :disabled="busy" maxlength="255" placeholder="填写主机名或IP，不含协议和路径" /></el-form-item>
        <el-form-item label="端口"><el-input-number v-model="form.smtpPort" :disabled="busy" :min="1" :max="65535" :precision="0" /></el-form-item>
        <el-form-item label="加密模式">
          <el-select v-model="form.securityMode" :disabled="busy">
            <el-option label="SSL（常用465）" value="SSL" /><el-option label="STARTTLS（常用587）" value="STARTTLS" /><el-option label="无加密" value="NONE" />
          </el-select>
        </el-form-item>
        <el-form-item label="SMTP身份认证"><el-switch v-model="form.smtpAuth" :disabled="busy" /></el-form-item>
        <el-form-item label="SMTP账号"><el-input v-model="form.smtpUsername" :disabled="busy" maxlength="254" autocomplete="off" /></el-form-item>
        <el-form-item label="授权码" class="mail-secret">
          <el-input v-model="form.password" type="password" :disabled="busy" maxlength="2048" autocomplete="new-password" />
          <p class="field-help">不会回显已有授权码。留空保留同一SMTP主机和账号下可读取的既有授权码；修改主机或账号且开启认证时，请重新输入授权码。</p>
        </el-form-item>
      </div>
      <p class="field-help">关闭时可保存尚未完成的配置；开启时需要完整SMTP配置、产品名称和网站公开地址。端口与加密模式以邮箱服务商设置为准。</p>
      <el-button type="primary" :loading="saving" :disabled="busy" @click="save">保存</el-button>
      <span v-if="dirty" class="field-help unsaved">有未保存修改，请先保存后测试</span>
    </el-form>
    <div class="mail-test">
      <h3>发送测试邮件</h3>
      <p class="field-help">使用最近已保存的配置，可在邮件功能关闭时测试SMTP。SMTP接受不保证送达，请检查收件箱及垃圾邮件。</p>
      <el-form label-position="top" @submit.prevent="sendTest">
        <el-form-item label="测试收件邮箱"><el-input v-model="recipient" :disabled="busy" maxlength="254" /></el-form-item>
        <el-button :loading="testing" :disabled="busy" @click="sendTest">发送测试邮件</el-button>
      </el-form>
    </div>
  </el-card>
</template>

<script setup>
import { onMounted } from 'vue'
import { useAdminMailSettings } from '../../composables/useAdminMailSettings'
const { form, status, loading, saving, testing, error, message, recipient, dirty, busy, load, save, sendTest } = useAdminMailSettings()
onMounted(load)
</script>

<style scoped>
.mail-settings { max-width: 1040px; margin: 0 auto; }
.mail-heading { display: flex; justify-content: space-between; align-items: center; gap: 16px; }
.mail-heading h2 { margin: 0 0 8px; }
.mail-heading p, .field-help { color: var(--el-text-color-secondary); font-size: 14px; line-height: 1.6; }
.mail-status { display: flex; flex-wrap: wrap; gap: 16px; align-items: center; margin: 16px 0; }
.el-alert { margin-bottom: 16px; }
.mail-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 24px; }
.mail-secret { grid-column: 1 / -1; }
.field-help { margin: 8px 0; }
.unsaved { margin-left: 16px; }
.mail-test { margin-top: 32px; border-top: 1px solid var(--el-border-color); padding-top: 16px; }
.mail-test .el-form { max-width: 480px; }
@media (max-width: 680px) { .mail-fields { grid-template-columns: 1fr; } .mail-heading { align-items: flex-start; } }
</style>
