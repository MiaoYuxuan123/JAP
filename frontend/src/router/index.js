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
  { path: '/verify-email', component: () => import('../views/VerifyEmailView.vue'), meta: { public: true } },
  { path: '/reset-password', component: () => import('../views/ResetPasswordView.vue'), meta: { public: true } },

  // === 明法智辩 2.0：法学论证能力实训与说理透视核心路由 ===
  { path: '/learn', component: () => import('../views/learn/StudentHubView.vue') },
  { path: '/learn/cases', component: () => import('../views/learn/CaseLibraryView.vue') },
  { path: '/learn/workbench/:caseCode', component: () => import('../views/learn/ReasoningWorkbenchView.vue'), meta: { immersive: true } },
  { path: '/learn/report/:attemptId', component: () => import('../views/learn/DiagnosticReportView.vue') },
  { path: '/learn/profile', component: () => import('../views/learn/LiteracyProfileView.vue') },
  { path: '/learn/guide', component: () => import('../views/learn/InteractiveGuideView.vue') },
  { path: '/teach', component: () => import('../views/teach/TeacherHubView.vue') },

  // === 原平台完整保留路由：双人同案思辨 / 科研协同标注与裁定 / 后台资源维护 ===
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

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (!to.meta.public) auth.ensureSession()
  if (!to.meta.public && !auth.isLoggedIn) {
    return to.path === '/login' ? true : { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && auth.isLoggedIn) return getDefaultRoute(auth)
  if ((to.meta.adminOnly || ['/users', '/documents', '/configs'].includes(to.path)) && auth.user?.role !== 'admin') {
    return getDefaultRoute(auth)
  }
  if (to.meta.creatorOnly && !auth.user?.canCreateTask) {
    return getDefaultRoute(auth)
  }
  return true
})

router.afterEach((to) => updatePagePrivacy(to.path))

export default router
