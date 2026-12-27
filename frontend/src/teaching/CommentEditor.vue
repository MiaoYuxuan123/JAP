<script setup>
import { computed, nextTick, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { MessageSquareText } from 'lucide-vue-next'
import client from '../api/client'
import { usePendingChanges } from './usePendingChanges'

const props = defineProps({ submission: { type: Object, required: true }, history: Boolean })
const emit = defineEmits(['saved'])
const route = useRoute()
const router = useRouter()
const open = ref(route.query.focus === 'write')
const input = ref(null)
const comment = ref(props.submission.teacherComment || '')
const sending = ref('')
const error = ref('')
const original = computed(() => props.submission.teacherComment || '')
const dirty = computed(() => comment.value.trim() !== original.value.trim())
const canSend = computed(() => dirty.value && !!comment.value.trim() && !sending.value)
const continuous = computed(() => route.query.from === 'comments' && !props.history)
usePendingChanges(dirty, computed(() => !!sending.value), '离开后，未发送的评语将丢失。')

const suggestions = [
  ['切分范围', '请检查每个片段能否独立表达一个完整的意思，注意保留否定词和限定条件。'],
  ['要素标签', '请区分本案发生的事实、适用的规范和法院作出的结论，再核对标签。'],
  ['推理方向', '试着用“因为……所以……”读一遍这条推理，核对依据和结论的位置。'],
  ['补充说明', '请结合文书原句，说明你这样标注的理由。']
]
function append(text) {
  const next = [comment.value.trimEnd(), text].filter(Boolean).join('\n')
  if (next.length > 5000) return ElMessage.warning('插入后将超过 5000 字，请先精简评语')
  comment.value = next
  nextTick(() => input.value?.focus())
}
async function save(advance) {
  if (!canSend.value) return
  const text = comment.value.trim()
  error.value = ''
  sending.value = advance ? 'next' : 'save'
  let target
  try {
    await client.post(`/teaching/submissions/${props.submission.id}/comment`, { comment: text, previous: original.value })
    comment.value = text
    emit('saved', text)
    if (advance) {
      const next = await client.get('/teaching/dashboard/next-comment')
      target = next.id
        ? { path: `/learning/submissions/${next.id}`, query: { from: 'comments', focus: 'write' } }
        : { path: '/teaching', query: { panel: 'comments' } }
      ElMessage.success(next.id ? '已通知学生，已切换到下一份答卷' : '已通知学生，全部答卷已点评')
    } else {
      ElMessage.success('评语已保存并通知学生')
    }
    open.value = false
  } catch (e) {
    error.value = comment.value === original.value
      ? '评语已保存，暂时无法加载下一份。请返回教学概览继续点评。'
      : e.response?.data?.message || e.message || '发送失败，请重试'
  } finally {
    sending.value = ''
  }
  if (target) await router.replace(target)
}
</script>

<template>
  <button type="button" class="mf-ghost-btn sub-action-pill" @click="open = true">
    <MessageSquareText :size="15" /> {{ dirty ? '继续编辑（未发送）' : original ? '编辑评语' : '写评语' }}
  </button>
  <el-drawer v-model="open" @opened="input?.focus()" title="教师评语" size="min(480px, 96vw)"
    :show-close="!sending" :close-on-click-modal="!sending" :close-on-press-escape="!sending">
    <div class="comment-drawer-body">
      <div class="recipient">
        <strong>{{ submission.studentName || '学生 #' + submission.userId }} · {{ submission.className }}</strong>
        <span>{{ submission.title }}</span>
        <span>{{ history ? '历史答卷' : '答卷' }} V{{ submission.version }} · {{ submission.totalScore }} 分</span>
      </div>
      <div>
        <p>插入评语后可继续编辑</p>
        <div class="suggestions">
          <button v-for="[label, text] in suggestions" :key="label" type="button" :disabled="!!sending"
            :title="text" @click="append(text)">{{ label }}</button>
        </div>
      </div>
      <el-input ref="input" v-model="comment" type="textarea" :rows="7" maxlength="5000"
        :readonly="!!sending" show-word-limit aria-label="教师评语" placeholder="指出具体片段、判断依据或下一步建议…"/>
      <p v-if="error" role="alert" class="teaching-error">{{ error }}</p>
      <p v-else role="status">保存后将通知学生。{{ dirty ? '收起后可在本页继续编辑。' : '' }}</p>
      <div class="comment-drawer-footer">
        <el-button :disabled="!!sending" @click="open = false">收起</el-button>
        <el-button :type="continuous ? 'default' : 'primary'" :loading="sending === 'save'" :disabled="!canSend" @click="save(false)">保存并通知学生</el-button>
        <el-button v-if="continuous" type="primary" :loading="sending === 'next'" :disabled="!canSend" @click="save(true)">保存并继续</el-button>
      </div>
    </div>
  </el-drawer>
</template>

<style scoped>
.comment-drawer-body, .recipient { display: grid; gap: 16px; min-width: 0; overflow-wrap: anywhere; }
.recipient { padding: 14px; background: #f0f6ff; border-radius: 12px; gap: 5px; line-height: 1.5; }
.recipient strong { color: #164c93; }
.recipient span, p { font-size: 14px; line-height: 1.6; }
p { margin: 0; }
.suggestions, .comment-drawer-footer { display: flex; flex-wrap: wrap; gap: 8px; }
.suggestions { margin-top: 8px; }
.suggestions button { border-radius: var(--g-radius-control); background: white; color: #174ea6; border: 1px solid #c2d5ef; padding: 7px 12px; cursor: pointer; }
.suggestions button:hover { background: #edf4ff; }
.comment-drawer-footer { justify-content: flex-end; }
.comment-drawer-footer .el-button { margin: 0; min-height: 38px; }
</style>
