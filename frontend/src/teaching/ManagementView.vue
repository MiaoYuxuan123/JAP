<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { useRequest } from './shared'
const { busy, error, run } = useRequest()
const classes = ref([]), members = ref([]), selected = ref(null), students = ref([]), keyword = ref(''), studentId = ref(null)
const creating = ref(false), editingId = ref(null)
const memberPage = ref(1), memberPageSize = 10
const pagedMembers = computed(() => members.value.slice((memberPage.value - 1) * memberPageSize, memberPage.value * memberPageSize))
watch(() => members.value.length, n => { const max = Math.max(1, Math.ceil(n / memberPageSize)); if (memberPage.value > max) memberPage.value = max })
const form = reactive({ name: '', joinCode: '', id: null })
const codePattern = /^[A-Za-z0-9]{4,32}$/
const codeReady = computed(() => {
  const value = form.joinCode.trim()
  if (!value) return !form.id
  return codePattern.test(value)
})
async function load() {
  await run(async () => {
    classes.value = await client.get('/teaching/classes')
    if (selected.value) {
      selected.value = classes.value.find(c => c.id === selected.value.id) || null
      if (selected.value) members.value = await client.get(`/teaching/classes/${selected.value.id}/members`)
      else members.value = []
    }
  })
}
async function select(c) { selected.value = c; memberPage.value = 1; await run(async () => { members.value = await client.get(`/teaching/classes/${c.id}/members`) }) }
function startCreate() {
  editingId.value = null
  Object.assign(form, { name: '', joinCode: '', id: null })
  creating.value = true
}
function startEdit(c) {
  creating.value = false
  Object.assign(form, { name: c.name, joinCode: c.joinCode || '', id: c.id })
  editingId.value = c.id
}
function cancelEdit() { creating.value = false; editingId.value = null }
function suggestCode() {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'
  const bytes = new Uint8Array(8)
  crypto.getRandomValues(bytes)
  form.joinCode = Array.from(bytes, b => chars[b % chars.length]).join('')
}
async function save() {
  const payload = { name: form.name.trim(), joinCode: form.joinCode.trim() }
  const created = !form.id
  await run(async () => {
    if (form.id) await client.put(`/teaching/classes/${form.id}`, payload)
    else await client.post('/teaching/classes', payload)
    cancelEdit()
    ElMessage.success(created ? '班级已创建，加入码显示在班级卡片上' : '班级已保存')
  })
  await load()
}
async function removeClass(c) {
  try {
    await ElMessageBox.confirm(`删除「${c.name}」后，班里的学生、任务和提交记录会一并删除，且无法恢复。`, '删除班级', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  } catch { return }
  await run(async () => {
    await client.delete(`/teaching/classes/${c.id}`)
    if (selected.value?.id === c.id) { selected.value = null; members.value = [] }
    if (editingId.value === c.id) cancelEdit()
    ElMessage.success('班级已删除')
  })
  await load()
}
async function copyCode(value) {
  try {
    await navigator.clipboard.writeText(value)
    ElMessage.success('加入码已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选择加入码')
  }
}
async function find() { await run(async () => { students.value = await client.get('/teaching/students', { params: { keyword: keyword.value } }) }) }
async function add() { await run(async () => { await client.post(`/teaching/classes/${selected.value.id}/members`, { userId: studentId.value }); studentId.value = null; ElMessage.success('学生已添加；已发布任务可在任务管理中补发') }); await load() }
async function remove(id) { await run(() => client.delete(`/teaching/classes/${selected.value.id}/members/${id}`)); await load() }
onMounted(load)
</script>
<template>
  <div class="teaching-page" v-loading="busy">
    <header class="teaching-heading">
      <div><h1>班级与学生</h1></div>
      <el-button type="primary" @click="startCreate">创建班级</el-button>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
    <div class="class-manage-grid">
      <article v-if="creating" class="teaching-card class-editor">
        <h2>创建班级</h2>
        <el-form label-position="top" @submit.prevent="save">
          <el-form-item label="班级名称">
            <el-input v-model="form.name" maxlength="128" />
          </el-form-item>
          <el-form-item label="加入码">
            <div class="class-code-edit">
              <el-input v-model="form.joinCode" maxlength="32" placeholder="留空则自动生成" />
              <el-button @click="suggestCode">生成新码</el-button>
            </div>
          </el-form-item>
          <p v-if="form.joinCode.trim() && !codePattern.test(form.joinCode.trim())" class="teaching-error">加入码需为 4—32 位字母或数字</p>
          <div class="teaching-actions">
            <el-button @click="cancelEdit">取消</el-button>
            <el-button type="primary" native-type="submit" :loading="busy" :disabled="!form.name.trim() || !codeReady">保存</el-button>
          </div>
        </el-form>
      </article>
      <article v-for="c in classes" :key="c.id" class="teaching-card class-manage-card">
        <template v-if="editingId === c.id">
          <h2>编辑班级</h2>
          <el-form label-position="top" @submit.prevent="save">
            <el-form-item label="班级名称">
              <el-input v-model="form.name" maxlength="128" />
            </el-form-item>
            <el-form-item label="加入码">
              <div class="class-code-edit">
                <el-input v-model="form.joinCode" maxlength="32" />
                <el-button @click="suggestCode">生成新码</el-button>
              </div>
            </el-form-item>
            <p v-if="!codeReady" class="teaching-error">加入码需为 4—32 位字母或数字</p>
            <div class="teaching-actions">
              <el-button @click="cancelEdit">取消</el-button>
              <el-button type="primary" native-type="submit" :loading="busy" :disabled="!form.name.trim() || !codeReady">保存</el-button>
            </div>
          </el-form>
        </template>
        <template v-else>
          <h2>{{ c.name }}</h2>
          <p class="class-count">{{ c.studentCount }} 名学生</p>
          <div class="class-code">
            <span>加入码</span>
            <code>{{ c.joinCode }}</code>
            <el-button text @click="copyCode(c.joinCode)">复制</el-button>
          </div>
          <div class="teaching-actions">
            <el-button type="primary" plain @click="select(c)">管理学生</el-button>
            <el-button @click="startEdit(c)">编辑</el-button>
            <el-button type="danger" plain @click="removeClass(c)">删除</el-button>
          </div>
        </template>
      </article>
      <div v-if="!classes.length && !creating" class="teaching-card teaching-empty">先创建一个班级，再把加入码发给学生。</div>
    </div>
    <section v-if="selected" class="teaching-card">
      <h2>{{ selected.name }} · 学生名单</h2>
      <form class="teaching-actions" @submit.prevent="find">
        <el-input v-model="keyword" placeholder="搜索学生姓名或账号" aria-label="学生姓名或账号" style="max-width:260px" />
        <el-button native-type="submit">查找学生</el-button>
        <el-select v-model="studentId" placeholder="选择学生" style="width:240px">
          <el-option v-for="u in students" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" />
        </el-select>
        <el-button :disabled="!studentId" @click="add">添加到班级</el-button>
      </form>
      <el-table :data="pagedMembers" style="margin-top:20px">
        <el-table-column prop="realName" label="姓名" />
        <el-table-column prop="username" label="账号" />
        <el-table-column label="任务完成">
          <template #default="{ row }">{{ row.completedCount }} / {{ row.taskCount }}</template>
        </el-table-column>
        <el-table-column label="操作">
          <template #default="{ row }"><el-button text type="danger" @click="remove(row.id)">移出班级</el-button></template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="members.length > memberPageSize" v-model:current-page="memberPage" :page-size="memberPageSize" :total="members.length" layout="prev, pager, next, jumper" background class="teaching-pager" style="margin-top:14px" />
    </section>
  </div>
</template>
