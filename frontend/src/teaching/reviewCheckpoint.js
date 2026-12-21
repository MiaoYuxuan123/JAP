// 当前标签页只记题目标识、答卷版本和已完成题数。结果从服务端复习记录恢复。
export function reviewCheckpoint(userId) {
  const storageKey = 'mingfa:review:v1:' + userId
  function clear() {
    try { sessionStorage.removeItem(storageKey) } catch { /* 隐私模式 */ }
  }
  function read() {
    try {
      const data = JSON.parse(sessionStorage.getItem(storageKey))
      if (Array.isArray(data?.queue) && Number.isInteger(data.done) &&
          data.done > 0 && data.done < data.queue.length &&
          data.queue.every(row => Array.isArray(row) && typeof row[0] === 'string')) {
        return data
      }
    } catch { /* 损坏的记录不影响开始新练习 */ }
    return null
  }
  function save(queue, done) {
    if (!done) return
    if (done >= queue.length) return clear()
    try {
      sessionStorage.setItem(storageKey, JSON.stringify({
        queue: queue.map(item => [item.reviewKey, item.latestSubmissionId]), done
      }))
    } catch { /* 存储受限时仍可继续本轮 */ }
  }
  function resolve(data, items) {
    if (!data) return null
    const lookup = new Map(items.map(item => [item.reviewKey, item]))
    const queue = data.queue.map(([key, version]) => {
      const item = lookup.get(key)
      return item && item.latestSubmissionId === version ? item : null
    })
    if (queue.some(item => !item)) return null
    const completed = queue.slice(0, data.done)
    if (completed.some(item => !item.reviewRecord || Number(item.reviewRecord.submissionId) !== Number(item.latestSubmissionId))) return null
    return { queue, completed }
  }
  return { clear, read, save, resolve }
}
