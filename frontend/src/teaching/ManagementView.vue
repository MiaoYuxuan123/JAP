<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import client from '../api/client'
import { useRequest } from './shared'

const { busy, error, run } = useRequest()
const classes = ref([]), members = ref([]), selected = ref(null), students = ref([]), keyword = ref(''), studentId = ref(null)
const membersLoading = ref(false), loadedClassId = ref(null), memberBusy = ref(false), memberError = ref('')
let memberRequestSeq = 0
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
  await load()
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
    await client.put(`/teaching/classes/${c.id}`, { name: c.name, joinCode: c.joinCode || '', archived: nextArchived })
    ElMessage.success(nextArchived ? '班级已归档（历史记录已保留）' : '班级已恢复')
  })
  await load()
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
  await load()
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
    ElMessage.success('学生已添加；已发布任务可在任务管理中补发')
    await load()
  } catch (e) {
    memberError.value = e.response?.data?.message || '添加学生失败，请重试'
  } finally {
    memberBusy.value = false
  }
}

async function remove(id) {
  if (!rosterReady.value || memberBusy.value) return
  const targetClassId = selected.value.id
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
      <div>
        <h1>班级与学生</h1>
        <p class="muted">管理教学班级与成员名单；结课后可使用「归档」完整保留学生作业与成绩记录。</p>
      </div>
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

      <article v-for="c in classes" :key="c.id" class="teaching-card class-manage-card" :class="{ 'is-archived': c.archived }">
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
          <div class="class-card-head">
            <h2>{{ c.name }}</h2>
            <span v-if="c.archived" class="tonal-tag tone-neutral">已归档</span>
          </div>
          <p class="class-count">{{ c.studentCount }} 名学生</p>
          <div class="class-code">
            <span>加入码</span>
            <code>{{ c.joinCode }}</code>
            <el-button text @click="copyCode(c.joinCode)">复制</el-button>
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
      <div v-if="!classes.length && !creating" class="teaching-card teaching-empty">先创建一个班级，再把加入码发给学生。</div>
    </div>

    <section v-if="selected" class="teaching-card" v-loading="membersLoading || memberBusy">
      <div class="teaching-heading">
        <div>
          <h2>{{ selected.name }} · 学生名单（{{ rosterReady ? members.length : '加载中' }}）</h2>
          <p v-if="selected.archived" class="muted">该班级已归档，当前仅可查看名单；恢复班级后可继续增删学生。</p>
        </div>
      </div>
      <p v-if="memberError" class="teaching-error" role="alert">{{ memberError }}</p>

      <form v-if="!selected.archived" class="teaching-actions" @submit.prevent="find">
        <el-input v-model="keyword" clearable placeholder="按姓名或账号过滤学生" aria-label="学生姓名或账号" style="max-width:240px" />
        <el-button native-type="submit" :disabled="membersLoading">刷新列表</el-button>
        <el-select v-model="studentId" filterable clearable :disabled="!rosterReady" placeholder="直接选择待添加的学生" style="width:260px">
          <el-option v-for="u in availableStudents" :key="u.id" :label="`${u.realName}（${u.username}）`" :value="u.id" />
        </el-select>
        <el-button type="primary" :disabled="!rosterReady || !studentId || memberBusy" @click="add">添加到班级</el-button>
      </form>
      <el-table :data="rosterReady ? pagedMembers : []" style="margin-top:20px">
        <el-table-column prop="realName" label="姓名" />
        <el-table-column prop="username" label="账号" />
        <el-table-column label="任务完成">
          <template #default="{ row }">{{ row.completedCount }} / {{ row.taskCount }}</template>
        </el-table-column>
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button text type="danger" :disabled="selected.archived || !rosterReady || memberBusy" @click="remove(row.id)">移出班级</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination v-if="members.length" v-model:current-page="memberPage" :page-size="memberPageSize" :total="members.length" layout="prev, pager, next, jumper" background class="teaching-pager" style="margin-top:14px" />
    </section>
  </div>
</template>

<style scoped>
.class-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.class-card-head h2 {
  margin: 0 0 8px !important;
}
.class-manage-card.is-archived {
  background: #f8f9fa;
  border-style: dashed;
}
</style>
