import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import client from '../api/client'

export const isUnread = m => !(m.isRead || m.read)
export function messageGroup(m) {
  if (m.type?.startsWith('TEACHING_')) return 'teaching'
  return m.taskId ? 'research' : 'home'
}
export function groupKey(m) {
  return m.taskId ? [messageGroup(m), m.taskId, m.type].join(':') : 'message:' + m.id
}
const sameId = (a, b) => a != null && b != null && String(a) === String(b)

export const useNoticesStore = defineStore('notices', () => {
  const items = ref([]), error = ref(false), tasks = ref([])
  let generation = 0, pending, loaded = false
  const clean = computed(() => {
    const byId = new Map(tasks.value.map(t => [String(t.id),t]))
    return items.value.filter(m => {
      const task = messageGroup(m) === 'teaching' && byId.get(String(m.taskId))
      return ![m.title, m.content, task?.title, task?.className].some(s => /\btest\d*\b/i.test(s || ''))
    })
  })
  const threads = computed(() => {
    const list = [...clean.value]
    list.sort((a, b) => {
      const unreadDiff = Number(isUnread(b)) - Number(isUnread(a))
      if (unreadDiff) return unreadDiff
      return new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime() || Number(b.id) - Number(a.id)
    })
    const groups = new Map()
    for (const m of list) {
      const key = groupKey(m)
      if (!groups.has(key)) groups.set(key, { key, source: messageGroup(m), messages: [], unread: 0 })
      const thread = groups.get(key)
      thread.messages.push(m)
      if (isUnread(m)) thread.unread++
    }
    return [...groups.values()]
  })
  const unreadCounts = computed(() => {
    const counts = { all:0, teaching:0, research:0, home:0 }
    for (const thread of threads.value) {
      if (!thread.unread) continue
      counts[thread.source]++
      counts.all++
    }
    return counts
  })
  function reset() {
    generation++
    loaded = false
    items.value = []
    tasks.value = []
    error.value = false
    pending = null
  }
  function load() {
    if (pending) return pending
    const id = generation
    error.value = false
    pending = client.get('/messages').then(data => {
      if (generation !== id) return
      loaded = true
      // Read receipts are monotonic for a message ID within this login.
      const seen = new Set(items.value.filter(m => !isUnread(m)).map(m => String(m.id)))
      items.value = [...new Map((data.list || []).map(m => [String(m.id),m])).values()]
        .map(m => seen.has(String(m.id)) ? { ...m, isRead:true, read:true } : m)
    }).catch(() => { if (generation === id) error.value = true })
      .finally(() => { if (generation === id) pending = null })
    return pending
  }
  async function mark(matches) {
    const key = generation
    const ids = new Set(matches.map(m => m.id))
    if (!ids.size) return
    if (ids.size === 1) await client.put('/messages/' + matches[0].id + '/read')
    else await client.put('/messages/read-selected', [...ids])
    if (key !== generation) return
    for (const m of items.value) if (ids.has(m.id)) m.isRead = m.read = true
    error.value = false
  }
  function readOne(id) {
    return mark(items.value.filter(m => sameId(m.id, id) && isUnread(m)))
  }
  function read(id) {
    const target = items.value.find(m => sameId(m.id, id))
    if (!target) return
    return mark(items.value.filter(m => isUnread(m) && groupKey(m) === groupKey(target)
      && String(m.dataId ?? '') === String(target.dataId ?? '')
      && String(m.taskDocumentId ?? '') === String(target.taskDocumentId ?? '')))
  }
  async function autoRead(taskId, matches) {
    if (!taskId) return
    const key = generation
    if (pending || (!loaded && !items.value.length)) await load()
    if (key !== generation) return
    try {
      await mark(items.value.filter(m => isUnread(m) && sameId(m.taskId, taskId) && matches(m)))
    } catch {
      // A failed receipt must not interrupt the task or remove its badge.
      if (key === generation) error.value = true
    }
  }
  function readAll(source = 'all') {
    const matches = clean.value.filter(m => isUnread(m) && (source === 'all' || messageGroup(m) === source))
    return mark(matches)
  }
  function viewTask(module, taskId) {
    return autoRead(taskId, m => messageGroup(m) === module && !m.dataId && !m.taskDocumentId)
  }
  function viewComment(taskId, submissionId) {
    return autoRead(taskId, m => m.type === 'TEACHING_COMMENT' && sameId(m.dataId, submissionId))
  }
  function viewDocument(taskId, dataId) {
    return autoRead(taskId, m => messageGroup(m) === 'research' &&
      ((!m.dataId && !m.taskDocumentId) || sameId(m.dataId, dataId)))
  }
  return { items, tasks, error, clean, threads, unreadCounts, load, reset, read, readOne, readAll, viewTask, viewComment, viewDocument }
})
