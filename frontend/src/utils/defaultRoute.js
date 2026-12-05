/** 登录后按角色返回默认首页路径 */
export function getDefaultRoute(auth) {
  if (auth.user?.role === 'admin') return '/documents'
  if (auth.user?.canCreateTask) return '/teaching'
  return '/learning'
}

/** 任务创建者 / 授课教师 */
export function isCreator(auth) {
  return auth.user?.canCreateTask === true
}

/** 普通用户（法科学生 / 裁定助教） */
export function isParticipant(auth) {
  return auth.user?.role !== 'admin' && !auth.user?.canCreateTask
}

/** 使用统一明法工作台外壳 */
export function usesTaskShell(auth) {
  return isCreator(auth) || isParticipant(auth)
}
