<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { BookOpen, ChevronDown, ClipboardList, FolderOpen, GraduationCap, Home, Library, Menu, Microscope, Settings, Users, UserRound } from 'lucide-vue-next'

const props = defineProps({ user: { type: Object, required: true } })
const route = useRoute()
const expanded = reactive({ teaching:true, research:false, admin:false })
const showMobile = ref(false)
const teacher = computed(() => props.user.role === 'admin' || props.user.canCreateTask)
const home = computed(() => teacher.value ? '/teaching' : '/learning')
const groups = computed(() => {
  const entries = [
    { id:'research', name:'标注模块', icon:Microscope, links:[['/tasks','科研标注',ClipboardList]] },
    { id:'teaching', name:'教学模块', icon:GraduationCap, links:[
      [home.value + '/tasks','教学任务',ClipboardList],
      [teacher.value ? '/teaching/materials' : '/learning/cases','案例库',Library],
      teacher.value ? ['/teaching/classes','班级与学生',Users] : ['/learning/mistakes','错题复习',BookOpen]
    ] }
  ]
  if (props.user.role === 'admin') entries.push({ id:'admin', name:'系统管理', icon:Settings, links:[
    ['/documents','文书管理',FolderOpen], ['/configs','标签与指南',BookOpen],
    ['/users','账号管理',Users], ['/mail-settings','邮件服务',Settings]
  ] })
  return entries
})
const active = path => route.path === path || route.path.startsWith(path + '/')
const current = computed(() => groups.value.find(group => group.links.some(([path]) => active(path)))?.id)
watch(() => route.fullPath, () => {
  if (current.value) expanded[current.value] = true
  showMobile.value = false
}, { immediate:true })
</script>

<template>
  <nav class="g-rail module-nav" aria-label="主导航">
    <button type="button" class="mobile-menu" :aria-expanded="showMobile" @click="showMobile=!showMobile"><Menu :size="18"/>导航</button>
    <div class="nav-stack" :class="{ opened:showMobile }">
      <RouterLink :to="home" class="g-nav-item" :class="{active:route.path===home}"><Home :size="19"/>首页</RouterLink>
      <section v-for="group in groups" :key="group.id">
        <button type="button" class="g-nav-item group" :class="{active:!expanded[group.id] && current===group.id}"
          :aria-expanded="expanded[group.id]" :aria-controls="'nav-'+group.id" @click="expanded[group.id]=!expanded[group.id]">
          <component :is="group.icon" :size="19"/>{{ group.name }}
          <ChevronDown class="chevron" :size="16"/>
        </button>
        <div v-show="expanded[group.id]" :id="'nav-'+group.id">
          <RouterLink v-for="[path,label,icon] in group.links" :key="path" class="g-nav-item child" :class="{active:active(path)}" :to="path">
            <component :is="icon" :size="16"/>{{ label }}
          </RouterLink>
        </div>
      </section>
      <RouterLink class="g-nav-item account" :class="{active:active('/account')}" to="/account"><UserRound :size="19"/>个人中心</RouterLink>
    </div>
  </nav>
</template>

<style scoped>
.teaching-shell .module-nav {background:#f1f5fa;padding:14px 0;border-right:1px solid #dce4ef}
.nav-stack {display:flex;flex-direction:column;flex:1;gap:5px}
.module-nav .g-nav-item {width:100%;gap:11px;flex-shrink:0;color:#384f69}
.module-nav .g-nav-item:hover {background:#e6eef8}
.module-nav .active {box-shadow:inset 3px 0 #235ead;background:#dceafa;color:#164f98}
.module-nav .child {padding-left:41px;height:40px}
.module-nav .group {font-weight:600;font-size:15px}
.chevron {margin-left:auto}
[aria-expanded=false] .chevron {transform:rotate(-90deg)}
.account {margin-top:auto;border-top:1px solid #dce4ef}
.mobile-menu {display:none}
@media(max-width:900px){
  .teaching-shell .module-nav {padding:0;flex-direction:column}
  .mobile-menu {display:flex;align-items:center;gap:8px;padding:9px 16px;border:0;background:none;color:#314762}
  .nav-stack:not(.opened){display:none}
}
</style>
