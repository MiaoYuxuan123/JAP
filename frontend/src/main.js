import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { makeInstaller } from 'element-plus/es/make-installer.mjs'
import {
  ElAlert, ElBadge, ElButton, ElCard, ElCheckbox, ElCheckboxGroup, ElDialog,
  ElDivider, ElDrawer, ElDropdown, ElDropdownItem, ElDropdownMenu, ElEmpty, ElForm, ElFormItem,
  ElIcon, ElInput, ElInputNumber, ElLoading, ElOption, ElPagination, ElPopover, ElRadioButton,
  ElRadioGroup, ElSelect, ElStep, ElSteps, ElSwitch, ElTabPane, ElTabs, ElTag, ElTooltip
} from 'element-plus'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import 'element-plus/dist/index.css'
import './legacy-styles.css'
import './styles/task-module.css'
import './styles/mingfa-theme.css'
import './styles/google-m3.css'
import './styles/tonal-tags.css'
import './styles/annotation-highlights.css'
import App from './App.vue'
import router from './router'

// 表格、日期选择、上传和操作引导由使用它们的页面随路由加载。
const ElementPlus = makeInstaller([
  ElAlert, ElBadge, ElButton, ElCard, ElCheckbox, ElCheckboxGroup, ElDialog, ElDivider, ElDrawer,
  ElDropdown, ElDropdownItem, ElDropdownMenu, ElEmpty, ElForm, ElFormItem, ElIcon, ElInput,
  ElInputNumber, ElLoading, ElOption, ElPagination, ElPopover, ElRadioButton, ElRadioGroup,
  ElSelect, ElStep, ElSteps, ElSwitch, ElTabPane, ElTabs, ElTag, ElTooltip
])

createApp(App).use(createPinia()).use(router).use(ElementPlus, { locale: zhCn }).mount('#app')
