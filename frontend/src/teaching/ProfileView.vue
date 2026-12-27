<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowRight,
  BadgeCheck,
  BookOpen,
  Building2,
  CheckCircle2,
  Compass,
  Lock,
  Mail,
  Pencil,
  RefreshCw,
  RotateCcw,
  Save,
  ShieldCheck,
  Sparkles,
  Upload,
  UserRound,
  Users
} from 'lucide-vue-next'
import { useAuthStore } from '../stores/auth'
import client from '../api/client'
import GoogleAvatar from '../components/GoogleAvatar.vue'
import EmailBindingPanel from '../components/EmailBindingPanel.vue'
import { classroomData, scoreOf } from '../views/learn/utils/literacyMetrics'
import { computeDimensionsAsOf, normalizeAndSortEvents } from '../views/learn/utils/literacyTimeline'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const isAdmin = computed(() => auth.user?.role === 'admin')
const isTeacherRole = computed(() => isAdmin.value || Boolean(auth.user?.canCreateTask))
const isStudent = computed(() => !isTeacherRole.value)
const canJoinClass = computed(() => isStudent.value)
const roleLabel = computed(() => (isAdmin.value ? '管理员' : isTeacherRole.value ? '授课教师' : '学生'))

// ── 姓名编辑状态 ──
const editingName = ref(false)
const nameBusy = ref(false)
const savedNotice = ref('')
const profileError = ref('')
const nameForm = reactive({
  realName: auth.user?.realName || ''
})

// ── 头像编辑状态 ──
const AVATAR_PRESETS = [
  { value: 'preset:0', label: '樱花枝' },
  { value: 'preset:1', label: '晴雪山峦' },
  { value: 'preset:2', label: '落日城景' },
  { value: 'preset:3', label: '静谧星夜' },
  { value: 'preset:4', label: '碧海扬帆' },
  { value: 'preset:5', label: '极光松林' }
]
const avatarDialog = ref(false)
const avatarBusy = ref(false)
const avatarError = ref('')
const avatarDraft = ref('')
const avatarFileInput = ref(null)

// ── 邮箱与密码弹窗状态 ──
const emailDialog = ref(false)
const passwordDialog = ref(false)
const passwordBusy = ref(false)
const passwordError = ref('')
const passwordForm = reactive({
  password: '',
  confirm: ''
})

// ── 班级状态 ──
const classes = ref([])
const classesLoading = ref(false)
const classesLoaded = ref(false)
const classCode = ref('')
const classBusy = ref(false)
const leavingClassId = ref(null)
const classError = ref('')

// ── 学生法理素养状态（三源聚合：课堂作业 + 内置实训 + 自建案例练习） ──
const radarLoading = ref(false)
const radarError = ref('')
const capabilityProfile = ref({})
const rawEvents = ref([])
const teachingMistakes = ref([])
const hasMoreHistory = ref(false)
const hoveredDim = ref('')
const ringsEntered = ref(false)
const displayedOverall = ref(0)
let radarSeq = 0
let disposed = false
let noticeTimer = null
let enterRaf1 = null
let enterRaf2 = null
let countRaf = null

const demoMode = computed(() => String(route.query.literacyDemo || '') === '1')

const userEmail = computed(() => auth.user?.email || '')

const normalizedEvents = computed(() => normalizeAndSortEvents(rawEvents.value))
const hasActivity = computed(
  () => normalizedEvents.value.length > 0 || Number(capabilityProfile.value.attemptCount || 0) > 0
)

// ── 同心圆弧配置：3 项核心百分制能力（外→内）+ 1 项独立进阶特征（抗辩审视） ──
const RING_CENTER = 120
const CORE_RING_DEFS = [
  {
    key: 'element',
    label: '要素定性',
    desc: '规范 / 事实 / 结论判别',
    topic: 'label',
    radius: 93,
    gradId: 'ringGradElement',
    colorStart: '#4e93ff',
    colorEnd: '#1a73e8',
    trackColor: '#e8f0fe',
    accent: '#1a73e8',
    delayMs: 0
  },
  {
    key: 'relation',
    label: '论证连线',
    desc: '支持 / 组合 / 匹配逻辑构建',
    topic: 'relation',
    radius: 74,
    gradId: 'ringGradRelation',
    colorStart: '#34c77b',
    colorEnd: '#137333',
    trackColor: '#e6f4ea',
    accent: '#137333',
    delayMs: 120
  },
  {
    key: 'structure',
    label: '命题切分',
    desc: '原文边界划定准确度',
    topic: 'segment',
    radius: 55,
    gradId: 'ringGradStructure',
    colorStart: '#fbbc04',
    colorEnd: '#e37400',
    trackColor: '#fef7e0',
    accent: '#b06000',
    delayMs: 240
  }
]

const derivedByKey = computed(() => {
  const computedDims = computeDimensionsAsOf(normalizedEvents.value, {
    profile: capabilityProfile.value,
    isLatest: true,
    hasMoreHistory: hasMoreHistory.value
  })
  return new Map(computedDims.map((d) => [d.key, d]))
})

const coreRings = computed(() =>
  CORE_RING_DEFS.map((def) => {
    const derived = derivedByKey.value.get(def.key) || {}
    const profileRaw = capabilityProfile.value?.[`${def.key}Capability`]
    const profileScore = profileRaw != null && Number(profileRaw) > 0 ? scoreOf(profileRaw) : null
    const value = derived.value != null ? derived.value : profileScore
    const assessed = value != null
    const circumference = Number((2 * Math.PI * def.radius).toFixed(2))
    const pct = assessed ? Math.max(4, Math.min(100, value)) : 0
    const targetOffset = Number((circumference * (1 - pct / 100)).toFixed(2))
    const strokeDashoffset = ringsEntered.value && hasActivity.value && assessed ? targetOffset : circumference

    return {
      ...def,
      value,
      assessed,
      caseCount: Number(derived.caseCount || 0),
      circumference,
      strokeDashoffset,
      statusText: !assessed
        ? '暂无数据'
        : value >= 85
          ? '优秀'
          : value >= 65
            ? '良好'
            : '待提高'
    }
  })
)

const overallScore = computed(() => {
  const assessed = coreRings.value.filter((d) => d.assessed && d.value != null)
  if (!assessed.length) return null
  const sum = assessed.reduce((acc, item) => acc + item.value, 0)
  return Math.round(sum / assessed.length)
})

const stageLabel = computed(() => {
  if (overallScore.value == null) return '待评估'
  if (overallScore.value >= 88) return '优秀'
  if (overallScore.value >= 75) return '良好'
  if (overallScore.value >= 60) return '合格'
  return '待提高'
})

const centerDisplay = computed(() => {
  const activeRing = coreRings.value.find((r) => r.key === hoveredDim.value)
  if (activeRing) {
    return {
      value: activeRing.assessed ? String(activeRing.value) : '—',
      unit: activeRing.assessed ? '%' : '',
      title: activeRing.label,
      badge: activeRing.statusText,
      tone: scoreTone(activeRing)
    }
  }
  return {
    value: overallScore.value != null ? String(displayedOverall.value) : '—',
    unit: overallScore.value != null ? '%' : '',
    title: '综合法理指数',
    badge: stageLabel.value,
    tone: overallScore.value == null ? 'pending' : overallScore.value >= 85 ? 'good' : overallScore.value >= 65 ? 'mid' : 'low'
  }
})

function animateOverallCount(target) {
  if (countRaf) cancelAnimationFrame(countRaf)
  if (target == null) {
    displayedOverall.value = 0
    return
  }
  const prefersReduced =
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (prefersReduced || typeof requestAnimationFrame !== 'function') {
    displayedOverall.value = target
    return
  }
  const start = performance.now()
  const duration = 680
  const from = 0
  const step = (now) => {
    if (disposed) return
    const t = Math.min(1, (now - start) / duration)
    const eased = 1 - Math.pow(1 - t, 3)
    displayedOverall.value = Math.round(from + (target - from) * eased)
    if (t < 1) {
      countRaf = requestAnimationFrame(step)
    }
  }
  countRaf = requestAnimationFrame(step)
}

function triggerRingEntrance() {
  if (enterRaf1) cancelAnimationFrame(enterRaf1)
  if (enterRaf2) cancelAnimationFrame(enterRaf2)
  ringsEntered.value = false
  if (typeof requestAnimationFrame !== 'function') {
    ringsEntered.value = true
    return
  }
  enterRaf1 = requestAnimationFrame(() => {
    enterRaf2 = requestAnimationFrame(() => {
      if (!disposed) ringsEntered.value = true
    })
  })
}

watch(
  overallScore,
  (val) => {
    animateOverallCount(val)
  },
  { immediate: true }
)

const distinctDocCount = computed(() => {
  const keys = new Set(normalizedEvents.value.map((e) => e.docKey).filter(Boolean))
  return Math.max(keys.size, Number(capabilityProfile.value.completedCases || 0))
})

const totalAttemptCount = computed(() =>
  Math.max(normalizedEvents.value.length, Number(capabilityProfile.value.attemptCount || 0))
)

const unmasteredMistakeCount = computed(() => {
  if (teachingMistakes.value.length) {
    return teachingMistakes.value.filter((m) => !m.mastered).length
  }
  return Array.isArray(capabilityProfile.value.mistakes) ? capabilityProfile.value.mistakes.length : 0
})

function scoreTone(dim) {
  if (!dim.assessed) return 'pending'
  if (dim.value >= 85) return 'good'
  if (dim.value >= 65) return 'mid'
  return 'low'
}

function showSavedNotice(text = '已保存') {
  savedNotice.value = text
  clearTimeout(noticeTimer)
  noticeTimer = setTimeout(() => {
    savedNotice.value = ''
  }, 2600)
}

function startEditName() {
  nameForm.realName = auth.user?.realName || ''
  profileError.value = ''
  editingName.value = true
}

function cancelEditName() {
  nameForm.realName = auth.user?.realName || ''
  profileError.value = ''
  editingName.value = false
}

async function saveName() {
  profileError.value = ''
  const trimmed = nameForm.realName.trim()
  if (!trimmed) {
    profileError.value = '请填写真实姓名。'
    return
  }
  nameBusy.value = true
  try {
    await auth.updateProfile({ realName: trimmed })
    editingName.value = false
    showSavedNotice('姓名已更新')
  } catch (e) {
    profileError.value = e?.response?.data?.message || e?.message || '保存姓名失败，请稍后重试。'
  } finally {
    nameBusy.value = false
  }
}

function openAvatarDialog() {
  avatarDraft.value = auth.user?.avatar || ''
  avatarError.value = ''
  avatarDialog.value = true
}

function triggerAvatarUpload() {
  avatarFileInput.value?.click()
}

function compressAvatarImage(file) {
  return new Promise((resolve, reject) => {
    const allowedTypes = ['image/png', 'image/jpeg', 'image/jpg', 'image/webp', 'image/gif']
    if (!allowedTypes.includes(String(file.type || '').toLowerCase())) {
      reject(new Error('仅支持 JPG、PNG、WebP 或 GIF 格式的图片。'))
      return
    }
    if (file.size > 10 * 1024 * 1024) {
      reject(new Error('原始图片不能超过 10MB，请选择更小的图片。'))
      return
    }
    const objectUrl = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      try {
        const size = 256
        const canvas = document.createElement('canvas')
        canvas.width = size
        canvas.height = size
        const ctx = canvas.getContext('2d')
        if (!ctx) {
          reject(new Error('当前浏览器不支持图片裁剪。'))
          return
        }
        const side = Math.min(img.naturalWidth || img.width, img.naturalHeight || img.height)
        const sx = Math.floor(((img.naturalWidth || img.width) - side) / 2)
        const sy = Math.floor(((img.naturalHeight || img.height) - side) / 2)
        ctx.drawImage(img, sx, sy, side, side, 0, 0, size, size)

        let dataUrl = canvas.toDataURL('image/webp', 0.86)
        if (!dataUrl.startsWith('data:image/webp') || dataUrl.length > 240_000) {
          dataUrl = canvas.toDataURL('image/jpeg', 0.84)
        }
        if (dataUrl.length > 240_000) {
          dataUrl = canvas.toDataURL('image/jpeg', 0.7)
        }
        if (dataUrl.length > 260_000) {
          reject(new Error('图片压缩后仍超出大小限制，请换一张图片。'))
          return
        }
        resolve(dataUrl)
      } catch (err) {
        reject(new Error('图片处理失败，请更换图片后重试。'))
      } finally {
        URL.revokeObjectURL(objectUrl)
      }
    }
    img.onerror = () => {
      URL.revokeObjectURL(objectUrl)
      reject(new Error('无法读取该图片文件，请检查文件是否损坏。'))
    }
    img.src = objectUrl
  })
}

async function onAvatarFileChange(event) {
  const file = event?.target?.files?.[0]
  if (event?.target) event.target.value = ''
  if (!file) return
  avatarError.value = ''
  try {
    avatarDraft.value = await compressAvatarImage(file)
  } catch (e) {
    avatarError.value = e?.message || '图片处理失败，请重试。'
  }
}

async function saveAvatar() {
  if (avatarBusy.value) return
  avatarError.value = ''
  avatarBusy.value = true
  try {
    await auth.updateProfile({ avatar: avatarDraft.value || '' })
    avatarDialog.value = false
    ElMessage.success('头像已更新')
    showSavedNotice('头像已更新')
  } catch (e) {
    avatarError.value = e?.response?.data?.message || e?.message || '保存头像失败，请稍后重试。'
  } finally {
    avatarBusy.value = false
  }
}

function openPasswordDialog() {
  passwordForm.password = ''
  passwordForm.confirm = ''
  passwordError.value = ''
  passwordDialog.value = true
}

async function savePassword() {
  passwordError.value = ''
  const pwd = passwordForm.password
  if (!pwd || pwd.length < 6 || pwd.length > 128) {
    passwordError.value = '新密码长度需在 6–128 位之间。'
    return
  }
  if (pwd !== passwordForm.confirm) {
    passwordError.value = '两次输入的新密码不一致，请重新确认。'
    return
  }
  passwordBusy.value = true
  try {
    await auth.updateProfile({
      realName: (auth.user?.realName || nameForm.realName || '').trim(),
      password: pwd
    })
    passwordDialog.value = false
    passwordForm.password = ''
    passwordForm.confirm = ''
    ElMessage.success('登录密码已更新')
    showSavedNotice('密码已更新')
  } catch (e) {
    passwordError.value = e?.response?.data?.message || e?.message || '修改密码失败，请稍后重试。'
  } finally {
    passwordBusy.value = false
  }
}

async function loadClasses() {
  classesLoading.value = true
  classError.value = ''
  try {
    classes.value = (await client.get('/teaching/classes', { _silentError: true })) || []
    classesLoaded.value = true
  } catch (e) {
    classError.value = e?.response?.data?.message || '班级信息加载失败，请稍后重试。'
  } finally {
    classesLoading.value = false
  }
}

async function joinClass() {
  const code = classCode.value.trim()
  if (!code || classBusy.value || leavingClassId.value !== null) return
  classBusy.value = true
  classError.value = ''
  try {
    await client.post('/teaching/classes/join', { code })
    classCode.value = ''
    ElMessage.success('已加入班级')
    await loadClasses()
  } catch (e) {
    classError.value = e?.response?.data?.message || '加入失败，请检查班级码是否正确。'
  } finally {
    classBusy.value = false
  }
}

async function leaveClass(c) {
  if (!isStudent.value || classBusy.value || classesLoading.value || leavingClassId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定退出「${c.name}」吗？退出后将不再收到该班的新任务。已分配的任务、答卷和成绩都会保留。${c.archived ? '该班已归档，暂时无法重新加入。' : ''}`,
      '退出班级',
      { type: 'warning', confirmButtonText: '确认退出', cancelButtonText: '取消', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  if (disposed) return
  leavingClassId.value = c.id
  classError.value = ''
  try {
    await client.delete(`/teaching/classes/${c.id}/membership`, { _silentError: true })
    classes.value = classes.value.filter(item => item.id !== c.id)
    ElMessage.success(`已退出「${c.name}」`)
  } catch (e) {
    classError.value = e?.response?.data?.message || '退出班级失败，请稍后重试。'
  } finally {
    leavingClassId.value = null
  }
}

async function loadRadarData() {
  if (!isStudent.value) return
  const seq = ++radarSeq
  radarLoading.value = true
  radarError.value = ''
  hasMoreHistory.value = false
  ringsEntered.value = false
  try {
    if (demoMode.value) {
      const demo = classroomData()
      if (disposed || seq !== radarSeq) return
      capabilityProfile.value = demo.capabilityProfile || {}
      rawEvents.value = demo.events || []
      teachingMistakes.value = demo.teachingMistakes || []
      triggerRingEntrance()
      return
    }

    const [dashRes, eventsRes, mistakesRes] = await Promise.allSettled([
      client.get('/training/dashboard', { _silentError: true }),
      client.get('/training/literacy/events', { params: { limit: 60 }, _silentError: true }),
      client.get('/teaching/mistakes', { _silentError: true })
    ])
    if (disposed || seq !== radarSeq) return

    const dashOk = dashRes.status === 'fulfilled'
    const eventsOk = eventsRes.status === 'fulfilled'
    if (!dashOk && !eventsOk) {
      throw dashRes.reason || eventsRes.reason
    }

    if (dashOk) {
      const d = dashRes.value
      const data = d?.capabilityProfile ? d : d?.data?.data || d?.data || {}
      capabilityProfile.value = data.capabilityProfile || {}
      if (!eventsOk) {
        rawEvents.value = Array.isArray(data.myAttempts) ? data.myAttempts : []
        hasMoreHistory.value = Number(capabilityProfile.value.attemptCount || 0) > rawEvents.value.length
      }
    }

    if (eventsOk) {
      const ev = eventsRes.value
      const evData = Array.isArray(ev?.events) ? ev : ev?.data?.data || ev?.data || {}
      rawEvents.value = Array.isArray(evData.events) ? evData.events : []
      hasMoreHistory.value = Boolean(evData.hasMore && evData.nextCursor)
    }

    teachingMistakes.value =
      mistakesRes.status === 'fulfilled' && Array.isArray(mistakesRes.value) ? mistakesRes.value : []

    triggerRingEntrance()
  } catch (e) {
    if (disposed || seq !== radarSeq) return
    radarError.value = e?.response?.data?.message || '素养概览加载失败，请稍后重试。'
  } finally {
    if (!disposed && seq === radarSeq) radarLoading.value = false
  }
}

function goMistakes(topic = '') {
  const query = {}
  if (topic) query.topic = topic
  router.push({ path: '/learning/mistakes', query })
}

watch(
  () => auth.user,
  (user) => {
    if (user && !editingName.value) {
      nameForm.realName = user.realName || ''
    }
  },
  { immediate: true }
)

watch(demoMode, () => {
  if (isStudent.value) loadRadarData()
})

onMounted(() => {
  loadClasses()
  if (isStudent.value) loadRadarData()
})

onBeforeUnmount(() => {
  disposed = true
  clearTimeout(noticeTimer)
  if (enterRaf1) cancelAnimationFrame(enterRaf1)
  if (enterRaf2) cancelAnimationFrame(enterRaf2)
  if (countRaf) cancelAnimationFrame(countRaf)
})
</script>

<template>
  <div class="profile-page" :class="{ 'is-student': isStudent }">
    <!-- 顶部：纯净个人身份摘要卡（修改操作统一收口于下方「账号与安全」） -->
    <header class="profile-hero">
      <div class="hero-identity">
        <div class="hero-avatar-wrap">
          <GoogleAvatar
            :seed="auth.user?.username || 'user'"
            :avatar="auth.user?.avatar || ''"
            :size="64"
            class="hero-avatar"
          />
          <button
            type="button"
            class="avatar-edit-btn"
            aria-label="更换头像"
            title="更换头像"
            @click="openAvatarDialog"
          >
            <Pencil :size="12" />
          </button>
        </div>
        <div class="hero-text">
          <div class="hero-name-line">
            <h1 class="hero-name">{{ auth.user?.realName || auth.user?.username || '未命名用户' }}</h1>
            <span class="role-badge" :class="isAdmin ? 'is-admin' : isTeacherRole ? 'is-teacher' : 'is-student'">
              <BadgeCheck :size="13" />
              {{ roleLabel }}
            </span>
            <span v-if="savedNotice" class="saved-pill" role="status">
              <CheckCircle2 :size="13" />
              {{ savedNotice }}
            </span>
          </div>
        </div>
      </div>
    </header>

    <p v-if="profileError" class="profile-alert" role="alert">{{ profileError }}</p>

    <!-- 主体：学生双栏 Bento（左：同心圆弧素养仪表盘 / 右：班级+账号安全）；教师/管理员清爽双卡 -->
    <div class="profile-grid" :class="{ 'has-radar': isStudent }">
      <!-- 左栏：学生法理素养概览 -->
      <section v-if="isStudent" class="bento-card radar-card" aria-label="法理素养概览">
        <div class="card-head">
          <div>
            <h2 class="card-title">法理素养概览</h2>
            <p class="card-sub">汇总课堂作业、实训与自主练习成绩</p>
          </div>
          <span v-if="hasActivity" class="stage-summary-pill" :class="`tone-${centerDisplay.tone}`">
            {{ stageLabel }}
          </span>
        </div>

        <div v-if="radarLoading" class="radar-skeleton">
          <el-skeleton :rows="6" animated />
        </div>

        <div v-else-if="radarError" class="radar-error-box" role="alert">
          <p>{{ radarError }}</p>
          <button type="button" class="p-btn p-btn-outline" @click="loadRadarData">
            <RefreshCw :size="14" />
            重新加载
          </button>
        </div>

        <template v-else>
          <!-- 主舞台：左侧同心能量环 + 右侧精简维度列表 -->
          <div class="literacy-stage">
            <div class="rings-panel">
              <svg
                viewBox="0 0 240 240"
                class="rings-svg"
                role="img"
                aria-label="三项核心法理能力同心圆弧仪表盘"
              >
                <defs>
                  <linearGradient
                    v-for="ring in coreRings"
                    :id="ring.gradId"
                    :key="ring.gradId"
                    x1="0%"
                    y1="0%"
                    x2="100%"
                    y2="100%"
                  >
                    <stop offset="0%" :stop-color="ring.colorStart" />
                    <stop offset="100%" :stop-color="ring.colorEnd" />
                  </linearGradient>
                </defs>

                <!-- 极细慢速旋转外圈刻度装饰 -->
                <circle
                  :cx="RING_CENTER"
                  :cy="RING_CENTER"
                  r="109"
                  class="rings-ambient-orbit"
                  :class="{ 'is-spinning': hasActivity }"
                />

                <!-- 三道同心能力环（从 12 点钟方向顺时针展开） -->
                <g
                  v-for="ring in coreRings"
                  :key="ring.key"
                  class="ring-group"
                  :class="{
                    'is-active': hoveredDim === ring.key,
                    'is-dimmed': hoveredDim && hoveredDim !== ring.key
                  }"
                  @mouseenter="hoveredDim = ring.key"
                  @mouseleave="hoveredDim = ''"
                >
                  <!-- 背景灰轨 -->
                  <circle
                    :cx="RING_CENTER"
                    :cy="RING_CENTER"
                    :r="ring.radius"
                    class="ring-track"
                    :stroke="ring.trackColor"
                  />
                  <!-- 动态进度弧 -->
                  <circle
                    v-if="hasActivity && ring.assessed"
                    :cx="RING_CENTER"
                    :cy="RING_CENTER"
                    :r="ring.radius"
                    class="ring-arc"
                    :class="`ring-color-${ring.key}`"
                    :stroke="`url(#${ring.gradId})`"
                    :stroke-dasharray="ring.circumference"
                    :stroke-dashoffset="ring.strokeDashoffset"
                    :style="{ transitionDelay: `${ring.delayMs}ms` }"
                    :transform="`rotate(-90 ${RING_CENTER} ${RING_CENTER})`"
                  />
                </g>

                <!-- 中心柔光底盘 -->
                <circle :cx="RING_CENTER" :cy="RING_CENTER" r="42" class="rings-core-plate" />
              </svg>

              <!-- 中心实时聚焦读数（随悬停切换综合分 / 分项分） -->
              <div class="rings-center-readout" aria-live="polite">
                <div class="center-value" :class="`tone-${centerDisplay.tone}`">
                  <strong>{{ centerDisplay.value }}</strong>
                  <small v-if="centerDisplay.unit">{{ centerDisplay.unit }}</small>
                </div>
                <span class="center-label">{{ centerDisplay.title }}</span>
                <span class="center-badge" :class="`tone-${centerDisplay.tone}`">{{ centerDisplay.badge }}</span>
              </div>
            </div>

            <!-- 右侧：3 项核心能力精简可视化行 -->
            <div class="dim-stack">
              <div
                v-for="ring in coreRings"
                :key="ring.key"
                class="dim-row"
                :class="{ 'is-active': hoveredDim === ring.key }"
                tabindex="0"
                @mouseenter="hoveredDim = ring.key"
                @mouseleave="hoveredDim = ''"
                @focus="hoveredDim = ring.key"
                @blur="hoveredDim = ''"
              >
                <div class="dim-row-head">
                  <span class="dim-dot" :class="`dot-${ring.key}`" aria-hidden="true" />
                  <div class="dim-row-titles">
                    <div class="dim-row-name-line">
                      <span class="dim-row-name">{{ ring.label }}</span>
                    </div>
                    <span class="dim-row-desc">{{ ring.desc }}</span>
                  </div>
                  <div class="dim-row-right">
                    <span class="dim-row-score" :class="'tone-' + scoreTone(ring)">
                      {{ ring.assessed ? `${ring.value}%` : '待评估' }}
                    </span>
                  </div>
                </div>
                <div class="dim-bar-track" aria-hidden="true">
                  <span
                    class="dim-bar-fill"
                    :class="`bar-${ring.key}`"
                    :style="{
                      width: ringsEntered && hasActivity && ring.assessed ? `${ring.value}%` : '0%',
                      transitionDelay: `${ring.delayMs}ms`
                    }"
                  />
                </div>
              </div>
            </div>

            <!-- 零提交空态引导浮层 -->
            <div v-if="!hasActivity" class="radar-empty-overlay">
              <div class="radar-empty-inner">
                <span class="empty-icon-wrap"><Sparkles :size="18" /></span>
                <strong>暂无评估数据</strong>
                <p>提交作答后可查看各项能力得分。</p>
                <button type="button" class="p-btn p-btn-primary" @click="router.push('/learning/cases')">
                  <Compass :size="15" />
                  前往案例库练习
                </button>
              </div>
            </div>
          </div>

          <!-- 底部三项精简核心指标 -->
          <div class="radar-kpi-strip">
            <div class="kpi-cell">
              <span class="kpi-label">已解构文书</span>
              <strong class="kpi-val">{{ distinctDocCount }} <small>篇</small></strong>
            </div>
            <div class="kpi-cell">
              <span class="kpi-label">累计提交与订正</span>
              <strong class="kpi-val">{{ totalAttemptCount }} <small>轮</small></strong>
            </div>
            <button type="button" class="kpi-cell kpi-cell-btn" @click="goMistakes()">
              <span class="kpi-label">待巩固错题</span>
              <strong class="kpi-val" :class="{ 'has-mistakes': unmasteredMistakeCount > 0 }">
                {{ unmasteredMistakeCount }} <small>项</small>
                <ArrowRight :size="14" class="kpi-arrow" />
              </strong>
            </button>
          </div>
        </template>
      </section>

      <!-- 右栏：我的班级 + 账号与安全 -->
      <div class="side-stack">
        <!-- 我的班级卡片（学生与教师可见） -->
        <section v-if="!isAdmin" class="bento-card class-card" aria-label="我的班级">
          <div class="card-head compact">
            <div class="card-head-title-row">
              <Building2 :size="17" class="card-head-icon" />
              <h2 class="card-title">我的班级</h2>
              <span v-if="classesLoaded" class="count-pill">{{ classes.length }}</span>
            </div>
            <button
              v-if="isTeacherRole"
              type="button"
              class="text-link-btn"
              @click="router.push('/teaching/classes')"
            >
              管理班级
              <ArrowRight :size="14" />
            </button>
          </div>

          <p v-if="classError" class="inline-error" role="alert">{{ classError }}</p>

          <div v-if="classesLoading && !classesLoaded" class="class-skeleton">
            <el-skeleton :rows="2" animated />
          </div>

          <div v-else-if="classes.length" class="class-list">
            <div v-for="c in classes" :key="c.id" class="class-item">
              <div class="class-item-left">
                <Users :size="15" class="class-item-icon" />
                <strong :title="c.name">{{ c.name }}</strong>
              </div>
              <span class="class-member-count">{{ c.studentCount ?? 0 }} 名同学</span>
              <el-button
                v-if="isStudent"
                link type="danger"
                :aria-label="`退出班级：${c.name}`"
                :loading="leavingClassId === c.id"
                :disabled="classesLoading || classBusy || leavingClassId !== null"
                @click="leaveClass(c)"
              >退出班级</el-button>
            </div>
          </div>

          <p v-else class="class-empty">
            {{ isTeacherRole ? '暂无班级，可前往「班级与学生」创建。' : '尚未加入班级，请输入教师提供的班级码。' }}
          </p>

          <form v-if="canJoinClass" class="class-join-form" @submit.prevent="joinClass">
            <el-input
              v-model="classCode"
              placeholder="输入教师提供的班级码"
              maxlength="32"
              clearable
              aria-label="班级码"
            />
            <el-button
              type="primary"
              native-type="submit"
              :disabled="!classCode.trim() || leavingClassId !== null"
              :loading="classBusy"
            >
              加入班级
            </el-button>
          </form>
        </section>

        <!-- 账号与安全卡片 -->
        <section class="bento-card account-card" aria-label="账号与安全">
          <div class="card-head compact">
            <div class="card-head-title-row">
              <ShieldCheck :size="17" class="card-head-icon" />
              <h2 class="card-title">账号与安全</h2>
            </div>
          </div>

          <div class="info-list">
            <!-- 真实姓名 -->
            <div class="info-row">
              <div class="info-key">
                <UserRound :size="16" class="info-icon" />
                <span>真实姓名</span>
              </div>
              <form v-if="editingName" class="inline-name-form" @submit.prevent="saveName">
                <input
                  v-model="nameForm.realName"
                  type="text"
                  class="profile-input"
                  maxlength="64"
                  aria-label="真实姓名"
                  placeholder="请输入真实姓名"
                />
                <div class="inline-name-actions">
                  <button type="button" class="p-btn p-btn-ghost p-btn-sm" :disabled="nameBusy" @click="cancelEditName">
                    取消
                  </button>
                  <button
                    type="submit"
                    class="p-btn p-btn-primary p-btn-sm"
                    :disabled="nameBusy || !nameForm.realName.trim()"
                  >
                    <Save :size="13" />
                    {{ nameBusy ? '保存中…' : '保存' }}
                  </button>
                </div>
              </form>
              <div v-else class="info-val-wrap">
                <span class="info-val">{{ auth.user?.realName || '未设置' }}</span>
                <button type="button" class="row-action-btn" data-testid="edit-name-btn" @click="startEditName">修改</button>
              </div>
            </div>

            <!-- 登录账号 -->
            <div class="info-row">
              <div class="info-key">
                <BookOpen :size="16" class="info-icon" />
                <span>登录账号</span>
              </div>
              <span class="info-val mono">{{ auth.user?.username || '-' }}</span>
            </div>

            <!-- 绑定邮箱（默认态直接可操作） -->
            <div class="info-row">
              <div class="info-key">
                <Mail :size="16" class="info-icon" />
                <span>安全邮箱</span>
              </div>
              <div class="info-val-wrap">
                <span class="info-val" :class="{ 'is-muted': !userEmail }">
                  {{ userEmail || '未绑定（用于找回密码）' }}
                </span>
                <button type="button" class="row-action-btn" @click="emailDialog = true">
                  {{ userEmail ? '更换' : '去绑定' }}
                </button>
              </div>
            </div>

            <!-- 登录密码 -->
            <div class="info-row is-last">
              <div class="info-key">
                <Lock :size="16" class="info-icon" />
                <span>登录密码</span>
              </div>
              <div class="info-val-wrap">
                <span class="info-val is-muted">••••••••</span>
                <button type="button" class="row-action-btn" data-testid="edit-password-btn" @click="openPasswordDialog">修改</button>
              </div>
            </div>
          </div>
        </section>
      </div>
    </div>

    <!-- 邮箱绑定与更换弹窗 -->
    <el-dialog
      v-model="emailDialog"
      title="安全邮箱设置"
      width="min(460px, 92vw)"
      @closed="auth.syncIdentity().catch(() => {})"
    >
      <EmailBindingPanel :active="emailDialog && auth.isLoggedIn" />
    </el-dialog>

    <!-- 独立修改密码弹窗（含二次确认与长度校验） -->
    <el-dialog v-model="passwordDialog" title="修改登录密码" width="min(440px, 92vw)" class="pwd-dialog">
      <el-form label-position="top" @submit.prevent="savePassword">
        <p v-if="passwordError" class="inline-error" role="alert">{{ passwordError }}</p>
        <el-form-item label="新密码">
          <el-input
            v-model="passwordForm.password"
            type="password"
            show-password
            maxlength="128"
            placeholder="请输入 6–128 位新密码"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input
            v-model="passwordForm.confirm"
            type="password"
            show-password
            maxlength="128"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          />
        </el-form-item>
        <p class="pwd-hint">修改成功后将自动更新当前登录凭证，无需重新登录。</p>
        <div class="pwd-actions">
          <el-button :disabled="passwordBusy" @click="passwordDialog = false">取消</el-button>
          <el-button
            type="primary"
            native-type="submit"
            :loading="passwordBusy"
            :disabled="!passwordForm.password || !passwordForm.confirm"
          >
            确认修改
          </el-button>
        </div>
      </el-form>
    </el-dialog>

    <!-- 更换头像弹窗 -->
    <el-dialog
      v-model="avatarDialog"
      title="更换头像"
      width="440px"
      append-to-body
      destroy-on-close
      :close-on-click-modal="!avatarBusy"
    >
      <div class="avatar-dialog-body">
        <div class="avatar-preview-row">
          <GoogleAvatar
            :seed="auth.user?.username || 'user'"
            :avatar="avatarDraft"
            :size="84"
            class="avatar-preview-circle"
          />
          <div class="avatar-upload-col">
            <input
              ref="avatarFileInput"
              type="file"
              accept="image/png,image/jpeg,image/webp,image/gif"
              class="sr-only-input"
              @change="onAvatarFileChange"
            />
            <div class="avatar-upload-actions">
              <button type="button" class="p-btn p-btn-outline p-btn-sm" :disabled="avatarBusy" @click="triggerAvatarUpload">
                <Upload :size="14" />
                上传自定义图片
              </button>
              <button
                type="button"
                class="p-btn p-btn-outline p-btn-sm"
                :disabled="avatarBusy || !avatarDraft"
                @click="avatarDraft = ''"
              >
                <RotateCcw :size="13" />
                恢复默认
              </button>
            </div>
            <p class="avatar-upload-hint">支持 JPG / PNG / WebP / GIF，自动居中裁剪为正方形头像</p>
          </div>
        </div>

        <div class="avatar-preset-section">
          <span class="avatar-preset-title">或选择内置插画头像</span>
          <div class="avatar-preset-grid">
            <button
              v-for="preset in AVATAR_PRESETS"
              :key="preset.value"
              type="button"
              class="avatar-preset-item"
              :class="{ 'is-selected': avatarDraft === preset.value }"
              :disabled="avatarBusy"
              @click="avatarDraft = preset.value"
            >
              <GoogleAvatar :seed="auth.user?.username || 'user'" :avatar="preset.value" :size="44" />
              <span>{{ preset.label }}</span>
            </button>
          </div>
        </div>

        <p v-if="avatarError" class="pwd-error" role="alert">{{ avatarError }}</p>

        <div class="pwd-actions">
          <el-button :disabled="avatarBusy" @click="avatarDialog = false">取消</el-button>
          <el-button type="primary" :loading="avatarBusy" @click="saveAvatar">保存头像</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.profile-page {
  max-width: 820px;
  margin: 0 auto;
  padding: 4px 0 36px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.profile-page.is-student {
  max-width: 1140px;
}

/* ── 顶部紧凑身份卡 ── */
.profile-hero {
  background: #ffffff;
  border: 1px solid #dfe3e8;
  border-radius: 20px;
  padding: 20px 24px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.hero-identity {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  flex: 1;
}

.hero-avatar-wrap {
  position: relative;
  display: inline-flex;
  flex: none;
}

.hero-avatar {
  flex: none;
}

.avatar-edit-btn {
  position: absolute;
  top: -3px;
  right: -3px;
  width: 24px;
  height: 24px;
  padding: 0;
  border-radius: 999px;
  border: 1.5px solid #ffffff;
  background: #f8fafc;
  color: #3c4043;
  box-shadow: 0 1px 4px rgba(15, 23, 42, 0.18);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease, transform 0.15s ease, box-shadow 0.15s ease;
}

.avatar-edit-btn:hover {
  background: #e8f0fe;
  color: #1a73e8;
  transform: scale(1.06);
  box-shadow: 0 2px 6px rgba(26, 115, 232, 0.24);
}

.avatar-edit-btn:focus-visible {
  outline: 2px solid #1a73e8;
  outline-offset: 2px;
}

.sr-only-input {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.avatar-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.avatar-preview-row {
  display: flex;
  align-items: center;
  gap: 16px;
}

.avatar-preview-circle {
  box-shadow: 0 0 0 3px #e8f0fe;
}

.avatar-upload-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.avatar-upload-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.avatar-upload-hint {
  margin: 0;
  font-size: 12px;
  color: #5f6368;
  line-height: 1.45;
}

.avatar-preset-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.avatar-preset-title {
  font-size: 12.5px;
  font-weight: 500;
  color: #5f6368;
}

.avatar-preset-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.avatar-preset-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 10px 8px;
  border-radius: 12px;
  border: 1px solid #e8eaed;
  background: #fafbfc;
  color: #3c4043;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, box-shadow 0.15s ease;
}

.avatar-preset-item:hover:not(:disabled) {
  border-color: #aecbfa;
  background: #f4f8ff;
}

.avatar-preset-item.is-selected {
  border-color: #1a73e8;
  background: #e8f0fe;
  color: #1967d2;
  font-weight: 600;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.14);
}

.hero-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.hero-name-line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.hero-name {
  margin: 0;
  font-family: var(--g-font);
  font-size: 22px;
  font-weight: 600;
  color: #1f1f1f;
  line-height: 1.25;
}

.role-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
}

.role-badge.is-student {
  background: #e8f0fe;
  color: #1967d2;
}

.role-badge.is-teacher {
  background: #e6f4ea;
  color: #137333;
}

.role-badge.is-admin {
  background: #f3e8fd;
  color: #7627bb;
}

.saved-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
  border-radius: 999px;
  background: #e6f4ea;
  color: #137333;
  font-size: 12px;
  font-weight: 500;
}

/* ── 统一按钮体系 ── */
.p-btn {
  height: 36px;
  padding: 0 16px;
  border-radius: var(--g-radius-control);
  font-size: 13.5px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease, opacity 0.15s ease;
}

.p-btn:disabled {
  opacity: 0.48;
  cursor: not-allowed;
}

.p-btn-sm {
  height: 32px;
  padding: 0 12px;
  font-size: 13px;
}

.p-btn-primary {
  background: #1a73e8;
  color: #ffffff;
}

.p-btn-primary:hover:not(:disabled) {
  background: #1557b0;
}

.p-btn-outline {
  background: #ffffff;
  border-color: #dadce0;
  color: #3c4043;
}

.p-btn-outline:hover:not(:disabled) {
  background: #f1f3f4;
  border-color: #c6cacf;
}

.p-btn-ghost {
  background: transparent;
  color: #5f6368;
}

.p-btn-ghost:hover:not(:disabled) {
  background: #f1f3f4;
  color: #1f1f1f;
}

.profile-alert {
  margin: 0;
  padding: 11px 16px;
  border-radius: 12px;
  background: #fce8e6;
  color: #b3261e;
  font-size: 13.5px;
}

/* ── 主体 Bento 网格 ── */
.profile-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 18px;
  align-items: start;
}

.profile-grid.has-radar {
  grid-template-columns: minmax(0, 1.48fr) minmax(320px, 1fr);
}

.side-stack .account-card { order: -1; }
.side-stack {
  display: flex;
  flex-direction: column;
  gap: 18px;
  min-width: 0;
}

.bento-card {
  background: #ffffff;
  border: 1px solid #dfe3e8;
  border-radius: 20px;
  padding: 20px 22px;
  min-width: 0;
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.card-head.compact {
  align-items: center;
  margin-bottom: 14px;
}

.card-head-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-head-icon {
  color: #1a73e8;
  flex: none;
}

.card-title {
  margin: 0;
  font-family: var(--g-font);
  font-size: 16px;
  font-weight: 600;
  color: #1f1f1f;
  line-height: 1.35;
}

.card-sub {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: #5f6368;
  line-height: 1.5;
}

.count-pill {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 20px;
  padding: 0 7px;
  border-radius: 999px;
  background: #f1f3f4;
  color: #444746;
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.stage-summary-pill {
  flex: none;
  height: 28px;
  padding: 0 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  background: #f1f3f4;
  color: #5f6368;
}

.stage-summary-pill.tone-good {
  background: #e6f4ea;
  color: #137333;
}

.stage-summary-pill.tone-mid {
  background: #e8f0fe;
  color: #1967d2;
}

.stage-summary-pill.tone-low {
  background: #fef7e0;
  color: #b06000;
}

.text-link-btn {
  border: none;
  background: transparent;
  color: #1967d2;
  font-size: 13px;
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: var(--g-radius-control);
}

.text-link-btn:hover {
  background: #e8f0fe;
}

/* ── 方案一：同心圆弧能量环 + 精简右侧明细 ── */
.radar-skeleton {
  padding: 12px 0;
}

.radar-error-box {
  padding: 28px 16px;
  text-align: center;
  color: #5f6368;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.radar-error-box p {
  margin: 0;
  font-size: 13.5px;
  color: #b3261e;
}

.literacy-stage {
  position: relative;
  display: grid;
  grid-template-columns: 236px minmax(0, 1fr);
  gap: 20px;
  align-items: center;
  padding: 14px 16px;
  margin-bottom: 16px;
  border-radius: 18px;
  background: radial-gradient(circle at 22% 50%, #f5f9ff 0%, #fafcff 52%, #ffffff 100%);
  border: 1px solid #e8eef7;
}

.rings-panel {
  position: relative;
  width: 236px;
  height: 236px;
  margin: 0 auto;
  display: grid;
  place-items: center;
}

.rings-svg {
  width: 236px;
  height: 236px;
  display: block;
  overflow: visible;
}

.rings-ambient-orbit {
  fill: none;
  stroke: #d7e3f4;
  stroke-width: 1;
  stroke-dasharray: 2 8;
  transform-origin: 120px 120px;
}

.rings-ambient-orbit.is-spinning {
  animation: orbitSpin 42s linear infinite;
}

@keyframes orbitSpin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

.ring-group {
  cursor: default;
  transition: opacity 0.24s ease;
}

.ring-group.is-dimmed {
  opacity: 0.26;
}

.ring-track {
  fill: none;
  stroke-width: 13;
  transition: stroke-width 0.22s ease;
}

.ring-arc {
  fill: none;
  stroke-width: 13;
  stroke-linecap: round;
  transition:
    stroke-dashoffset 0.9s cubic-bezier(0.22, 1, 0.36, 1),
    stroke-width 0.22s ease,
    filter 0.22s ease;
}

.ring-group.is-active .ring-track,
.ring-group.is-active .ring-arc {
  stroke-width: 15;
}

.ring-group.is-active .ring-color-element {
  filter: drop-shadow(0 0 6px rgba(26, 115, 232, 0.34));
}

.ring-group.is-active .ring-color-relation {
  filter: drop-shadow(0 0 6px rgba(19, 115, 51, 0.3));
}

.ring-group.is-active .ring-color-structure {
  filter: drop-shadow(0 0 6px rgba(227, 116, 0, 0.3));
}

.rings-core-plate {
  fill: rgba(255, 255, 255, 0.92);
  stroke: #eef3fa;
  stroke-width: 1;
}

.rings-center-readout {
  position: absolute;
  inset: 0;
  pointer-events: none;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  text-align: center;
  padding: 0 38px;
}

.center-value {
  display: inline-flex;
  align-items: baseline;
  gap: 1px;
  line-height: 1.05;
  font-variant-numeric: tabular-nums;
  transition: color 0.18s ease;
}

.center-value strong {
  font-size: 26px;
  font-weight: 700;
  letter-spacing: -0.02em;
}

.center-value small {
  font-size: 12px;
  font-weight: 600;
  opacity: 0.78;
}

.center-value.tone-good {
  color: #137333;
}

.center-value.tone-mid {
  color: #174ea6;
}

.center-value.tone-low {
  color: #b06000;
}

.center-value.tone-pending {
  color: #80868b;
}

.center-label {
  font-size: 11px;
  font-weight: 600;
  color: #5f6368;
  margin-top: 2px;
}

.center-badge {
  margin-top: 3px;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 600;
  background: #f1f3f4;
  color: #5f6368;
  max-width: 108px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.center-badge.tone-good {
  background: #e6f4ea;
  color: #137333;
}

.center-badge.tone-mid {
  background: #e8f0fe;
  color: #1967d2;
}

.center-badge.tone-low {
  background: #fef7e0;
  color: #b06000;
}

/* ── 右侧：3 项核心能力行 ── */
.dim-stack {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.dim-row {
  text-align: left;
  background: #ffffff;
  border: 1px solid #eceff4;
  border-radius: 14px;
  padding: 11px 13px;
  cursor: default;
  display: flex;
  flex-direction: column;
  gap: 8px;
  outline: none;
  transition: background-color 0.16s ease, border-color 0.16s ease, box-shadow 0.16s ease;
}

.dim-row:hover,
.dim-row.is-active {
  background: #f5f9ff;
  border-color: #a8c7fa;
  box-shadow: 0 3px 10px rgba(26, 115, 232, 0.08);
}

.dim-row-head {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.dim-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  flex: none;
}

.dim-dot.dot-element {
  background: #1a73e8;
  box-shadow: 0 0 0 3px #e8f0fe;
}

.dim-dot.dot-relation {
  background: #1e8e3e;
  box-shadow: 0 0 0 3px #e6f4ea;
}

.dim-dot.dot-structure {
  background: #e37400;
  box-shadow: 0 0 0 3px #fef7e0;
}

.dim-row-titles {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.dim-row-name-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dim-row-name {
  font-size: 13.5px;
  font-weight: 600;
  color: #1f1f1f;
}

.dim-row-desc {
  font-size: 12px;
  color: #5f6368;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.weak-tag {
  padding: 1px 7px;
  border-radius: 999px;
  background: #fef7e0;
  color: #b06000;
  font-size: 11px;
  font-weight: 500;
}

.dim-row-right {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: none;
}

.dim-row-score {
  font-size: 15px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.dim-row-score.tone-good {
  color: #137333;
}

.dim-row-score.tone-mid {
  color: #1967d2;
}

.dim-row-score.tone-low {
  color: #b06000;
}

.dim-row-score.tone-pending {
  font-size: 12px;
  font-weight: 500;
  color: #80868b;
}

.dim-bar-track {
  height: 4px;
  border-radius: 999px;
  background: #edf1f7;
  overflow: hidden;
}

.dim-bar-fill {
  display: block;
  height: 100%;
  border-radius: 999px;
  transition: width 0.85s cubic-bezier(0.22, 1, 0.36, 1);
}

.dim-bar-fill.bar-element {
  background: linear-gradient(90deg, #4e93ff, #1a73e8);
}

.dim-bar-fill.bar-relation {
  background: linear-gradient(90deg, #34c77b, #137333);
}

.dim-bar-fill.bar-structure {
  background: linear-gradient(90deg, #fbbc04, #e37400);
}

/* 零提交引导浮层 */
.radar-empty-overlay {
  position: absolute;
  inset: 0;
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: blur(3px);
  border-radius: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 20px;
}

.radar-empty-inner {
  max-width: 310px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.empty-icon-wrap {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: #e8f0fe;
  color: #1967d2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.radar-empty-inner strong {
  font-size: 15px;
  color: #1f1f1f;
}

.radar-empty-inner p {
  margin: 0 0 6px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #5f6368;
}

/* ── 底部三项核心指标 ── */
.radar-kpi-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  padding-top: 14px;
  border-top: 1px solid #eceef0;
}

.kpi-cell {
  background: #f8f9fa;
  border: 1px solid transparent;
  border-radius: var(--g-radius-control);
  padding: 10px 12px;
  text-align: left;
}

.kpi-cell-btn {
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.kpi-cell-btn:hover {
  background: #eef4ff;
  border-color: #c2d7fa;
}

.kpi-label {
  display: block;
  font-size: 12px;
  color: #5f6368;
  margin-bottom: 4px;
}

.kpi-val {
  display: inline-flex;
  align-items: baseline;
  gap: 3px;
  font-size: 18px;
  font-weight: 700;
  color: #1f1f1f;
  font-variant-numeric: tabular-nums;
}

.kpi-val small {
  font-size: 12px;
  font-weight: 500;
  color: #5f6368;
}

.kpi-val.has-mistakes {
  color: #b06000;
}

.kpi-arrow {
  margin-left: 4px;
  color: #1967d2;
  align-self: center;
}

/* ── 右栏：我的班级 ── */
.inline-error {
  margin: 0 0 12px;
  padding: 8px 12px;
  border-radius: 10px;
  background: #fce8e6;
  color: #b3261e;
  font-size: 12.5px;
}

.class-skeleton {
  padding: 6px 0 10px;
}

.class-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 14px;
}

.class-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 11px 14px;
  border-radius: 12px;
  background: #f8f9fa;
  border: 1px solid #eceef0;
}

.class-item-left {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.class-item-icon {
  color: #1a73e8;
  flex: none;
}

.class-item strong {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f1f;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.class-member-count {
  font-size: 12.5px;
  color: #5f6368;
  white-space: nowrap;
}

.class-empty {
  margin: 0 0 14px;
  padding: 12px 14px;
  border-radius: 12px;
  background: #f8f9fa;
  font-size: 13px;
  color: #5f6368;
  line-height: 1.55;
}

.class-join-form {
  display: flex;
  gap: 8px;
  align-items: center;
}

.class-join-form :deep(.el-input) {
  flex: 1;
}

.class-join-form :deep(.el-input__wrapper) {
  border-radius: var(--g-radius-control);
}

.class-join-form :deep(.el-button) {
  flex: none;
  border-radius: var(--g-radius-control);
}

/* ── 右栏：账号与安全 ── */
.info-list {
  display: flex;
  flex-direction: column;
}

.info-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 13px 0;
  border-bottom: 1px solid #eceef0;
}

.info-row.is-last {
  border-bottom: none;
  padding-bottom: 2px;
}

.info-key {
  display: flex;
  align-items: center;
  gap: 10px;
  color: #5f6368;
  font-size: 13.5px;
  font-weight: 500;
  white-space: nowrap;
}

.info-icon {
  color: #747775;
  flex: none;
}

.info-val-wrap {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  min-width: 0;
  flex: 1;
}

.info-val {
  font-size: 14px;
  color: #1f1f1f;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.info-val.mono {
  font-family: var(--font-mono, monospace);
  color: #3c4043;
}

.info-val.is-muted {
  color: #80868b;
}

.row-action-btn {
  flex: none;
  height: 28px;
  padding: 0 11px;
  border-radius: var(--g-radius-control);
  border: 1px solid #dadce0;
  background: #ffffff;
  color: #1967d2;
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.row-action-btn:hover {
  background: #e8f0fe;
  border-color: #c2d7fa;
}

.inline-name-form {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.profile-input {
  width: 100%;
  max-width: 240px;
  height: 36px;
  padding: 0 12px;
  border-radius: 10px;
  border: 1px solid #c6cacf;
  font-size: 14px;
  color: #1f1f1f;
  background: #ffffff;
  outline: none;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.profile-input:focus {
  border-color: #1a73e8;
  box-shadow: 0 0 0 2px rgba(26, 115, 232, 0.16);
}

.inline-name-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

/* ── 修改密码弹窗 ── */
.pwd-hint {
  margin: -4px 0 16px;
  font-size: 12.5px;
  color: #5f6368;
}

.pwd-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

:global(.pwd-dialog .el-input__wrapper) {
  border-radius: var(--g-radius-control) !important;
}

@media (prefers-reduced-motion: reduce) {
  .rings-ambient-orbit.is-spinning {
    animation: none;
  }
  .ring-arc,
  .dim-bar-fill,
  .dim-row {
    transition: none;
  }
}

/* ── 响应式 ── */
@media (max-width: 1020px) {
  .profile-grid.has-radar .side-stack { display: contents; }
  .profile-grid.has-radar {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 680px) {
  .literacy-stage {
    grid-template-columns: 1fr;
    gap: 16px;
  }

  .profile-hero {
    padding: 16px;
  }

  .bento-card {
    padding: 16px;
  }

  .radar-kpi-strip {
    grid-template-columns: 1fr;
  }

  .info-row {
    flex-direction: column;
    align-items: flex-start;
  }

  .info-val-wrap,
  .inline-name-form {
    width: 100%;
    justify-content: space-between;
    align-items: stretch;
  }

  .profile-input {
    max-width: none;
  }
}
</style>
