<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import client from '../api/client'
import { useRequest } from './shared'
const { busy, error, run } = useRequest()
const classes = ref([]), members = ref([]), selected = ref(null), students = ref([]), keyword = ref(''), studentId = ref(null), visible = ref(false)
const form = reactive({ name: '', archived: false, id: null })
async function load() { await run(async () => { classes.value = await client.get('/teaching/classes'); if (selected.value) { selected.value = classes.value.find(c => c.id === selected.value.id); if (selected.value) members.value = await client.get(`/teaching/classes/${selected.value.id}/members`) } }) }
async function select(c) { selected.value = c; await run(async () => { members.value = await client.get(`/teaching/classes/${c.id}/members`) }) }
function edit(c) { Object.assign(form, c || { name: '', archived: false, id: null }); visible.value = true }
async function save() { await run(async () => { if (form.id) await client.put(`/teaching/classes/${form.id}`, form); else await client.post('/teaching/classes', form); visible.value = false; ElMessage.success('班级已保存') }); await load() }
async function find() { await run(async () => { students.value = await client.get('/teaching/students', { params: { keyword: keyword.value } }) }) }
async function add() { await run(async () => { await client.post(`/teaching/classes/${selected.value.id}/members`, { userId: studentId.value }); studentId.value = null; ElMessage.success('学生已添加；已发布任务可在任务管理中补发') }); await load() }
async function remove(id) { await run(() => client.delete(`/teaching/classes/${selected.value.id}/members/${id}`)); await load() }
onMounted(load)
</script>
<template><div class="teaching-page" v-loading="busy"><header class="teaching-heading"><div><h1>班级与学生</h1><p>管理成员，按班级布置实训。</p></div><el-button type="primary" @click="edit()">创建班级</el-button></header><p v-if="error" class="teaching-error" role="alert">{{ error }}</p>
  <div class="teaching-grid"><article v-for="c in classes" :key="c.id" class="teaching-card"><h2>{{ c.name }}</h2><p>{{ c.studentCount }} 名学生 <el-tag v-if="c.archived" type="info">已归档</el-tag></p><p class="muted">加入码：<code>{{ c.joinCode }}</code></p><div class="teaching-actions"><el-button type="primary" plain @click="select(c)">管理学生</el-button><el-button @click="edit(c)">编辑</el-button><el-button text @click="run(async () => { const result = await client.post(`/teaching/classes/${c.id}/reset-code`); c.joinCode = result.joinCode })">重置加入码</el-button></div></article><div v-if="!classes.length" class="teaching-card teaching-empty">先创建一个班级，再邀请学生加入。</div></div>
  <section v-if="selected" class="teaching-card"><h2>{{ selected.name }} · 学生名单</h2><template v-if="!selected.archived"><form class="teaching-actions" @submit.prevent="find"><el-input v-model="keyword" placeholder="搜索学生姓名或账号" aria-label="学生姓名或账号" style="max-width:260px" /><el-button native-type="submit">查找学生</el-button><el-select v-model="studentId" placeholder="选择学生" style="width:240px"><el-option v-for="u in students" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" /></el-select><el-button :disabled="!studentId" @click="add">添加到班级</el-button></form></template><el-table :data="members" style="margin-top:20px"><el-table-column prop="realName" label="姓名" /><el-table-column prop="username" label="账号" /><el-table-column label="任务完成"><template #default="{ row }">{{ row.completedCount }} / {{ row.taskCount }}</template></el-table-column><el-table-column label="操作"><template #default="{ row }"><el-button text type="danger" :disabled="selected.archived" @click="remove(row.id)">移出班级</el-button></template></el-table-column></el-table></section>
  <el-dialog v-model="visible" :title="form.id ? '编辑班级' : '创建班级'" width="min(480px, 94vw)"><el-form label-position="top"><el-form-item label="班级名称"><el-input v-model="form.name" maxlength="128" /></el-form-item><el-form-item v-if="form.id" label="归档"><el-switch v-model="form.archived" /><span class="muted" style="margin-left:12px">保留历史成绩，停止发布与作答</span></el-form-item></el-form><template #footer><el-button @click="visible = false">取消</el-button><el-button type="primary" :loading="busy" :disabled="!form.name.trim()" @click="save">保存</el-button></template></el-dialog>
</div></template>
