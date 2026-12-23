// 仅传递来源和筛选条件，切换版本时不重复打开评语或旧错题。
function pick(query, keys) {
  const result = {}
  for (const key of keys) {
    if (typeof query[key] === 'string') result[key] = query[key]
  }
  return result
}

export const taskContext = query => pick(query, ['status', 'q', 'sort', 'page', 'classId'])
export const libraryContext = query => pick(query, ['q', 'tag', 'page', 'view', 'node', 'focusOnly'])

export function reportContext(query) {
  const context = pick(query, ['from', 'reviewTask', 'view', 'source', 'historyPage', 'attempt'])
  if (context.from === 'library' || context.from === 'practiceHistory') return { ...context, ...libraryContext(query) }
  return { ...context, ...taskContext(query) }
}

export function reportOrigin(route, teacher) {
  const { from, reviewTask, view, source } = reportContext(route.query)
  const origin = (section, label, query = {}) => ({ section, label, to: { path: section, query } })
  if (from === 'home' || from === 'comments') {
    if (teacher) return origin('/teaching', '返回教学概览', from === 'comments' ? { panel: 'comments' } : {})
    return origin('/learning', '返回首页', { panel: 'recent' })
  }
  if (!teacher && from === 'mistakes') {
    const query = {}
    if (source) query.source = source
    if (reviewTask && reviewTask !== 'ALL') query.assignmentId = reviewTask
    if (view === 'cases' || view === 'practice') query.view = view
    return origin('/learning/mistakes', '返回错题复习', query)
  }
  if (!teacher && from === 'practiceHistory') {
    return origin('/learning/cases', '返回练习记录', {
      ...libraryContext(route.query), tab: 'history', ...pick(route.query, ['historyPage', 'attempt'])
    })
  }
  if (!teacher && from === 'profile') return origin('/learn/profile', '返回素养画像', pick(route.query, ['historyPage', 'attempt']))
  if (from === 'library') {
    return origin(teacher ? '/teaching/materials' : '/learning/cases',
      teacher ? '返回案例素材库' : '返回案例学习', libraryContext(route.query))
  }
  if (route.path.startsWith('/learn/report/') || route.path.startsWith('/learning/practice-reports/') || route.path.startsWith('/learn/workbench/')) {
    if (from === 'history') {
      return {
        section: teacher ? '/teaching/tasks' : '/learning/cases',
        label: '返回历史实训记录',
        to: teacher ? '/teach/history' : '/learn/history'
      }
    }
    return teacher
      ? origin('/teaching/materials', '返回案例素材库')
      : origin('/learning/cases', '返回练习记录', { tab: 'history' })
  }
  return { section: teacher ? '/teaching/tasks' : '/learning/tasks', label: teacher ? '返回答卷统计' : '返回任务详情' }
}

export const isFullScore = score => Number(score) === 100

// 只有最新答卷的错题可以订正。历史版本保留原始诊断，只引导查看最新提交。
export function reportState({ version, latestVersion, latestScore, score, hasIssues, canRetry = true }) {
  const history = Number(latestVersion) > Number(version)
  const complete = isFullScore(score) || !hasIssues
  const notice = history
    ? `正在查看历史版本 V${version}。` + (isFullScore(latestScore)
      ? `最新版本 V${latestVersion} 已获满分，无需再订正。`
      : `最新版本为 V${latestVersion}。`)
    : ''
  return { history, notice, complete, canRevise: !history && !complete && canRetry }
}
