import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { getDefaultRoute } from '../utils/defaultRoute'
import { updatePagePrivacy } from '../utils/pagePrivacy'

const routes = [
  {
    path: '/',
    redirect: () => {
      const auth = useAuthStore()
      if (!auth.isLoggedIn) return '/login'
      return getDefaultRoute(auth)
    }
  },
  { path: '/login', component: () => import('../views/LoginView.vue'), meta: { public: true } },
  { path: '/register', component: () => import('../views/RegisterView.vue'), meta: { public: true } },
  { path: '/learning', component: () => import('../teaching/HomeView.vue') },
  { path: '/learning/cases', component: () => import('../teaching/LibraryView.vue') },
  { path: '/learning/cases/:id', component: () => import('../teaching/MaterialView.vue') },
  { path: '/learning/tasks', component: () => import('../teaching/TaskView.vue') },
  { path: '/learning/mistakes', component: () => import('../teaching/MistakeReviewView.vue') },
  { path: '/learning/tasks/:id', component: () => import('../teaching/WorkbenchView.vue') },
  { path: '/learning/submissions/:id', component: () => import('../teaching/SubmissionView.vue') },
  { path: '/account', component: () => import('../teaching/ProfileView.vue') },
  { path: '/teaching', component: () => import('../teaching/HomeView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/materials', component: () => import('../teaching/LibraryView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/materials/new', component: () => import('../teaching/MaterialView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/materials/:id', component: () => import('../teaching/MaterialView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/tasks', component: () => import('../teaching/TaskView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/tasks/:id', component: () => import('../teaching/WorkbenchView.vue'), meta: { teachingOnly: true } },
  { path: '/teaching/classes', component: () => import('../teaching/ManagementView.vue'), meta: { teachingOnly: true } },
  { path: '/verify-email', component: () => import('../views/VerifyEmailView.vue'), meta: { public: true } },
  { path: '/reset-password', component: () => import('../views/ResetPasswordView.vue'), meta: { public: true } },

  // === 明法智辩 2.0：法学论证能力实训与说理透视核心路由 ===
  { path: '/learn', redirect: '/learning' },
  { path: '/learn/history', component: () => import('../views/learn/StudentHubView.vue') },
  { path: '/learn/cases', redirect: () => (useAuthStore().user?.role === 'admin' || useAuthStore().user?.canCreateTask) ? '/teaching/materials' : '/learning/cases' },
  { path: '/learn/assignment/:assignmentId/cases/:caseId', component: () => import('../views/learn/ReasoningWorkbenchView.vue'), meta: { immersive: true } },
  { path: '/learn/material/:materialId', component: () => import('../views/learn/ReasoningWorkbenchView.vue'), meta: { immersive: true } },
  { path: '/learn/workbench/:caseCode', component: () => import('../views/learn/ReasoningWorkbenchView.vue'), meta: { immersive: true } },
  { path: '/learn/report/:attemptId', component: () => import('../views/learn/DiagnosticReportView.vue') },
  { path: '/learn/profile', component: () => import('../views/learn/LiteracyProfileView.vue') },
  { path: '/learn/guide', component: () => import('../views/learn/InteractiveGuideView.vue') },
  { path: '/teach', redirect: '/teaching' },
  { path: '/teach/history', component: () => import('../views/teach/TeacherHubView.vue'), meta: { teachingOnly: true } },

  // === 独立模块：多人协同标注 / 裁定 / 后台资源维护 ===
  { path: '/documents', component: () => import('../views/DocumentsView.vue') },
  { path: '/configs', component: () => import('../views/ConfigsView.vue') },
  { path: '/users', component: () => import('../views/UsersView.vue') },
  { path: '/mail-settings', component: () => import('../views/admin/MailSettingsView.vue'), meta: { adminOnly: true } },
  { path: '/dashboard', redirect: () => getDefaultRoute(useAuthStore()) },
  { path: '/tasks', component: () => import('../views/TaskListEntry.vue') },
  { path: '/tasks/create', component: () => import('../views/creator/TaskCreateView.vue'), meta: { creatorOnly: true } },
  { path: '/tasks/create/documents', component: () => import('../views/creator/TaskDocumentPickerView.vue'), meta: { creatorOnly: true } },
  { path: '/tasks/create/members', component: () => import('../views/creator/TaskMemberPickerView.vue'), meta: { creatorOnly: true } },
  { path: '/tasks/:taskId/documents/add', component: () => import('../views/creator/TaskDocumentPickerView.vue'), meta: { creatorOnly: true } },
  { path: '/tasks/:taskId/members/add', component: () => import('../views/creator/TaskMemberPickerView.vue'), meta: { creatorOnly: true } },
  { path: '/configs/versions/:id/view', component: () => import('../views/GuideConfigView.vue') },
  { path: '/tasks/:id', redirect: (to) => ({ path: '/tasks', query: { taskId: to.params.id } }) },
  { path: '/tasks/:id/data', component: () => import('../views/DataSelectView.vue') },
  { path: '/annotate/:taskId/:dataId', component: () => import('../views/AnnotateView.vue'), meta: { fullscreen: true } },
  { path: '/segment/:taskId/:dataId', component: () => import('../views/SegmentView.vue'), meta: { fullscreen: true } },
  { path: '/segment-review/:taskId', component: () => import('../views/SegmentReviewView.vue'), meta: { fullscreen: true } },
  { path: '/annotate/:taskId/:dataId/graph', component: () => import('../views/GraphEditorView.vue'), meta: { fullscreen: true } },
  { path: '/review/:taskId/compare', component: () => import('../views/ReviewView.vue'), meta: { fullscreen: true } },
  { path: '/review/:taskId', component: () => import('../views/ReviewView.vue'), meta: { fullscreen: true } },
  { path: '/results/:taskId', component: () => import('../views/ResultsView.vue'), meta: { fullscreen: true } }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  if (to.path === '/learning/tasks' && to.query.tab === 'mistakes') {
    const { tab, ...query } = to.query
    return { path: '/learning/mistakes', query, hash: to.hash, replace: true }
  }
  const auth = useAuthStore()
  if (!to.meta.public) auth.ensureSession()
  if (auth.isLoggedIn && /^\/(learning|teaching|account|learn|teach)(\/|$)/.test(to.path)) {
    try { await auth.syncIdentity() } catch (e) { if (e.response?.status === 401) auth.clearLocalSession() }
  }
  if (!to.meta.public && !auth.isLoggedIn) {
    return to.path === '/login' ? true : { path: '/login', query: { redirect: to.fullPath } }
  }
  if (['/login', '/register'].includes(to.path) && auth.isLoggedIn) return getDefaultRoute(auth)
  if (auth.user?.role === 'admin' || auth.user?.canCreateTask) {
    if (to.path === '/learning') return '/teaching'
    if (to.path === '/learning/mistakes' || to.path === '/learn/history') return '/teaching/tasks'
  }
  if (to.meta.teachingOnly && auth.user?.role !== 'admin' && !auth.user?.canCreateTask) return getDefaultRoute(auth)
  if ((to.meta.adminOnly || ['/users', '/documents', '/configs'].includes(to.path)) && auth.user?.role !== 'admin') {
    if (to.path === '/mail-settings') return '/tasks'
    return getDefaultRoute(auth)
  }
  if (to.meta.creatorOnly && !auth.user?.canCreateTask) {
    return getDefaultRoute(auth)
  }
  return true
})

router.afterEach((to) => updatePagePrivacy(to.path))

export default router
