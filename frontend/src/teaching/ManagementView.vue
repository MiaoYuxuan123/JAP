<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, ElTable, ElTableColumn } from 'element-plus'
import client from '../api/client'
import { useRequest } from './shared'

const { busy, error, run } = useRequest()
const classes = ref([]), members = ref([]), selected = ref(null), students = ref([]), keyword = ref(''), studentId = ref(null)
const membersLoading = ref(false), loadedClassId = ref(null), memberBusy = ref(false), memberError = ref('')
let memberRequestSeq = 0
const creating = ref(false), editingId = ref(null)
const memberPage = ref(1), memberPageSize = 10
const roster = ref(null)
const rosterSearch = ref('')
const filteredMembers = computed(() => {
  const term = rosterSearch.value.trim().toLowerCase()
  return members.value.filter(m => `${m.realName} ${m.username}`.toLowerCase().includes(term))
})
watch(rosterSearch, () => { memberPage.value = 1 })
const pagedMembers = computed(() => filteredMembers.value.slice((memberPage.value - 1) * memberPageSize, memberPage.value * memberPageSize))
watch(() => filteredMembers.value.length, n => { const max = Math.max(1, Math.ceil(n / memberPageSize)); if (memberPage.value > max) memberPage.value = max })
const form = reactive({ name: '', joinCode: '', id: null })
const codePattern = /^[A-Za-z0-9]{4,32}$/

const codeReady = computed(() => {
  const value = form.joinCode.trim()
  if (!value) return !form.id
  return codePattern.test(value)
})

const memberIdSet = computed(() => new Set(members.value.map(m => String(m.id))))
const availableStudents = computed(() => students.value.filter(u => !memberIdSet.value.has(String(u.id))))
const rosterReady = computed(() => Boolean(selected.value && loadedClassId.value === selected.value.id && !membersLoading.value))

async function loadClassMembers(classId) {
  const seq = ++memberRequestSeq
  membersLoading.value = true
  memberError.value = ''
  if (loadedClassId.value !== classId) {
    members.value = []
    students.value = []
    loadedClassId.value = null
  }
  try {
    const [mList, sList] = await Promise.all([
      client.get(`/teaching/classes/${classId}/members`),
      client.get('/teaching/students', { params: { keyword: keyword.value } })
    ])
    if (seq !== memberRequestSeq || selected.value?.id !== classId) return
    members.value = mList || []
    students.value = sList || []
    loadedClassId.value = classId
  } catch (e) {
    if (seq !== memberRequestSeq || selected.value?.id !== classId) return
    memberError.value = e.response?.data?.message || '学生名单加载失败，请重试'
  } finally {
    if (seq === memberRequestSeq) membersLoading.value = false
  }
}

async function load() {
  await run(async () => {
    classes.value = await client.get('/teaching/classes')
    if (selected.value) {
      selected.value = classes.value.find(c => c.id === selected.value.id) || null
      if (!selected.value) {
        memberRequestSeq++
        members.value = []
        students.value = []
        loadedClassId.value = null
      }
    }
  })
  if (selected.value) await loadClassMembers(selected.value.id)
}
async function select(c) {
  selected.value = c
  keyword.value = ''
  rosterSearch.value = ''
  nextTick(() => roster.value?.scrollIntoView({ block: 'start' }))
  studentId.value = null
  memberPage.value = 1
  await loadClassMembers(c.id)
}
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
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    crypto.getRandomValues(bytes)
    form.joinCode = Array.from(bytes, b => chars[b % chars.length]).join('')
  } else {
    form.joinCode = Array.from({ length: 8 }, () => chars[Math.floor(Math.random() * chars.length)]).join('')
  }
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
  if (!error.value) await load()
}

async function toggleArchive(c) {
  const nextArchived = !c.archived
  try {
    await ElMessageBox.confirm(
      nextArchived
        ? `归档「${c.name}」后，学生成绩和历史提交将完整保留，但无法继续加入学生或发布新任务；随时可以恢复。`
        : `恢复「${c.name}」后，学生可继续加入班级并接收新任务。`,
      nextArchived ? '归档班级' : '恢复班级',
      { type: nextArchived ? 'warning' : 'info', confirmButtonText: nextArchived ? '确认归档' : '确认恢复', cancelButtonText: '取消' }
    )
  } catch { return }
  await run(async () => {
    await client.put(`/teaching/classes/${c.id}`, { archived: nextArchived })
    ElMessage.success(nextArchived ? '班级已归档（历史记录已保留）' : '班级已恢复')
  })
  if (!error.value) await load()
}

async function removeClass(c) {
  try {
    await ElMessageBox.confirm(`删除「${c.name}」后，班里的学生、任务和提交记录会一并删除，且无法恢复。如仅需结课封存，建议改用「归档」。`, '删除班级', { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' })
  } catch { return }
  await run(async () => {
    await client.delete(`/teaching/classes/${c.id}`)
    if (selected.value?.id === c.id) { selected.value = null; members.value = [] }
    if (editingId.value === c.id) cancelEdit()
    ElMessage.success('班级已删除')
  })
  if (!error.value) await load()
}

async function copyCode(value) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(value)
      ElMessage.success('加入码已复制')
      return
    }
    const ta = document.createElement('textarea')
    ta.value = value
    ta.setAttribute('readonly', '')
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    const ok = document.execCommand('copy')
    document.body.removeChild(ta)
    if (ok) ElMessage.success('加入码已复制')
    else ElMessage.warning('复制失败，请手动选择加入码')
  } catch {
    ElMessage.warning('复制失败，请手动选择加入码')
  }
}

async function find() {
  if (!selected.value) return
  studentId.value = null
  await loadClassMembers(selected.value.id)
}

async function add() {
  if (!rosterReady.value || !studentId.value || memberBusy.value) return
  const targetClassId = selected.value.id
  const targetStudentId = studentId.value
  memberBusy.value = true
  memberError.value = ''
  try {
    await client.post(`/teaching/classes/${targetClassId}/members`, { userId: targetStudentId })
    if (selected.value?.id === targetClassId) studentId.value = null
    ElMessage.success('学生已添加；已发布任务可在教学任务中补发')
    await load()
  } catch (e) {
    memberError.value = e.response?.data?.message || '添加学生失败，请重试'
  } finally {
    memberBusy.value = false
  }
}

async function remove(row) {
  if (!rosterReady.value || memberBusy.value) return
  const targetClassId = selected.value.id
  const id = row.id
  try {
    await ElMessageBox.confirm(`将“${row.realName || row.username}”移出“${selected.value.name}”？已发布的任务和提交记录会保留。`,
      '移出学生', { type: 'warning', confirmButtonText: '移出班级', cancelButtonText: '取消' })
  } catch { return }
  if (selected.value?.id !== targetClassId) return
  memberBusy.value = true
  memberError.value = ''
  try {
    await client.delete(`/teaching/classes/${targetClassId}/members/${id}`)
    await load()
  } catch (e) {
    memberError.value = e.response?.data?.message || '移出学生失败，请重试'
  } finally {
    memberBusy.value = false
  }
}
onMounted(load)
</script>

<template>
  <div class="teaching-page" v-loading="busy">
    <header class="teaching-heading">
      <h1>班级与学生</h1>
      <el-button type="primary" @click="startCreate">创建班级</el-button>
    </header>
    <p v-if="error" class="teaching-error" role="alert">{{ error }} <el-button link type="primary" @click="load">重新加载</el-button></p>

    <div class="class-manage-list">
      <article v-if="creating" class="class-manage-row class-editor">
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

      <article v-for="c in classes" :key="c.id" class="class-manage-row" :class="{ 'is-editing': editingId === c.id, 'is-archived': c.archived, 'is-selected': selected?.id === c.id }">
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
          <div class="class-row-name">
            <h2>{{ c.name }}</h2>
            <span v-if="c.archived" class="tonal-tag tone-neutral">已归档</span>
          </div>
          <p class="class-count">{{ c.studentCount }} 名学生</p>
          <div class="class-code">
            <span>加入码</span>
            <code>{{ c.joinCode }}</code>
            <el-button size="small" @click="copyCode(c.joinCode)">复制</el-button>
          </div>
          <div class="teaching-actions">
            <el-button type="primary" plain size="small" @click="select(c)">管理学生</el-button>
            <el-button size="small" @click="startEdit(c)">编辑</el-button>
            <el-button size="small" :type="c.archived ? 'success' : 'warning'" plain @click="toggleArchive(c)">
              {{ c.archived ? '恢复班级' : '归档' }}
            </el-button>
            <el-button size="small" type="danger" plain @click="removeClass(c)">删除</el-button>
          </div>
        </template>
      </article>
      <div v-if="!busy && !error && !classes.length && !creating" class="teaching-empty">暂无班级</div>
    </div>

    <section v-if="selected" ref="roster" class="teaching-card roster" v-loading="membersLoading || memberBusy">
      <div class="teaching-heading">
        <div>
          <h2>{{ selected.name }} · 学生名单（{{ rosterReady ? members.length : memberError ? '加载失败' : '加载中' }}）</h2>
          <p v-if="selected.archived" class="muted">该班级已归档，当前仅可查看名单；恢复班级后可继续增删学生。</p>
        </div>
      </div>
      <p v-if="memberError" class="teaching-error" role="alert">{{ memberError }}
        <el-button link type="primary" @click="find">刷新名单</el-button>
      </p>
      <p v-if="!selected.archived" class="roster-note">新成员需要补发以前的任务。<RouterLink :to="{ path: '/teaching/tasks', query: { classId: selected.id, status: 'active' } }">查看进行中的任务</RouterLink>，在「管理」中选择「补发给新成员」。</p>

      <form v-if="!selected.archived" class="teaching-actions" @submit.prevent="find">
        <el-input v-model="keyword" clearable @clear="find" @input="studentId = null" placeholder="按姓名或账号查找新成员" aria-label="学生姓名或账号" style="max-width:240px" />
        <el-button native-type="submit" :disabled="membersLoading">查找学生</el-button>
        <el-select v-model="studentId" filterable clearable :disabled="!rosterReady" placeholder="选择待添加的学生" no-data-text="没有可添加的学生，请更换关键词" style="width:260px">
          <el-option v-for="u in availableStudents" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" />
        </el-select>
        <el-button type="primary" :disabled="!rosterReady || !studentId || memberBusy" @click="add">添加到班级</el-button>
      </form>
      <div class="roster-filter">
        <el-input v-model="rosterSearch" clearable placeholder="在班内查找姓名或账号" aria-label="筛选班内学生" style="max-width:260px" />
        <span v-if="rosterReady" role="status">显示 {{ filteredMembers.length }} / {{ members.length }} 人</span>
      </div>
      <el-table :empty-text="rosterSearch ? '没有匹配的班内学生' : '暂无班级成员'" :data="rosterReady ? pagedMembers : []" style="margin-top:20px">
        <el-table-column prop="realName" label="姓名" />
        <el-table-column prop="username" label="账号" />
        <el-table-column label="任务完成">
          <template #default="{ row }">{{ row.completedCount }} / {{ row.taskCount }}</template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button text type="danger" :disabled="selected.archived || !rosterReady || memberBusy" @click="remove(row)">移出班级</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>
    <el-pagination v-if="selected && filteredMembers.length > memberPageSize" v-model:current-page="memberPage" :page-size="memberPageSize" :total="filteredMembers.length" layout="prev, pager, next" :pager-count="5" background class="teaching-pager page-pagination" />
  </div>
</template>

<style scoped>
.class-manage-list {
  container-type: inline-size;
  background: #fff;
  border: 1px solid #dce2ea;
}
.class-manage-row {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) 90px minmax(220px, 1.2fr) auto;
  align-items: center;
  gap: 12px;
  min-height: 68px;
  padding: 10px 16px;
}
.class-manage-row + .class-manage-row { border-top: 1px solid #e2e8f0; }
.class-manage-row.is-archived { background: #f8f9fa; }
.class-manage-row.is-selected { background: #edf4ff; }
.class-manage-row.is-editing, .class-editor { display: block; padding-block: 16px; }
.class-row-name { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; overflow-wrap: anywhere; }
.class-row-name h2 { margin: 0; font-size: 16px; }
.class-count { margin: 0; }
.class-code { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin: 0; font-size: 14px; }
.class-code code { padding: 3px 6px; background: #edf4ff; color: #174ea6; font-size: 14px; overflow-wrap: anywhere; }
.class-manage-row .teaching-actions { gap: 6px; }
.class-manage-row .el-button + .el-button { margin-left: 0; }
@container (max-width: 820px) {
  .class-manage-row { grid-template-columns: minmax(0, 1fr) auto; }
  .class-manage-row > .class-code, .class-manage-row > .teaching-actions { grid-column: 1 / -1; }
}
.roster { scroll-margin-top: 84px; }
.roster-note { color: #475569; font-size: 14px; }
.roster-note a { color: #174ea6; }
.roster-filter { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; padding-top: 18px; border-top: 1px solid #e2e8f0; margin-top: 18px; color: #475569; font-size: 13px; }
</style>
