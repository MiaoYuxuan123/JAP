# 教学平台功能完善 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** 将已确认的教学平台设计实现为可持久化、权限隔离的完整教学与检索流程。

**Architecture:** 保留原协同标注模块，新增 teaching 领域承载班级、版本化教学任务、提交、错题与素材。路由外壳接入真实认证；评分和检索作为独立可验证组件。新表使用幂等增量建表，不破坏旧数据。

**Tech Stack:** Vue 3 / Pinia / Vue Router / Element Plus / Spring Boot 3 / Java 17 / JDBC / MyBatis / H2 / MySQL。

**Spec:** ../specs/2026-12-06-teaching-platform-design.md（用户已确认）。

## Global Constraints

- 保留管理员、原有协同任务和已有数据。
- 在 integration 工作区实施，不提交、推送或发布。
- 保留用户已有 frontend/package-lock.json 修改。
- 交付前删除本次新增的临时测试、日志、脚本与数据库。
- 综合评分切割 30%、标签 30%、关系／图示 40%；新流程与旧版成绩分开。

## Review Focus

- 学生直接访问教师、他人班级、答卷与标准答案时应拒绝。
- 同案不同任务、重复提交与重做必须保持独立且幂等。
- 过期、归档班级、无标准答案、空答案不产生虚假完成和成绩。
- 资料更新和退出后会话一致；新用户没有演示进度。
- 中文导出、检索无匹配、模型失败、持久化重启具有明确结果。

## Task 1: 注册与真实身份

**Files:** AuthService.java、AuthController.java、WebConfig.java、SimpleAuthInterceptor.java、frontend/src/App.vue、router/index.js、views/RegisterView.vue、views/LoginView.vue。
**Interfaces:** POST /api/auth/register {username,realName,password,confirmPassword}；原登录返回 token/user；服务端每次请求刷新角色。
- [x] 写临时接口验证：注册、重名、非学生角色注入、登录、未认证请求。
- [x] 验证未实现时失败；实现注册校验、哈希和数据库唯一冲突处理。
- [x] 替换 App 演示身份为路由外壳；加入注册页及角色导航。
- [x] 执行注册测试、前端认证既有测试与构建。

## Task 2: 教学数据、班级与素材

**Files:** backend/.../teaching/TeachingSchema.java、TeachingService.java、TeachingController.java、resources/db/teaching.sql、frontend/src/teaching/ManagementView.vue。
**Interfaces:** /api/teaching/classes、/classes/join、/classes/{id}/members；/materials 与 /materials/{id}；统一采用驼峰 JSON。
- [x] 临时集成测试覆盖教师建班、学生加入、跨教师拒绝、素材标准发布与查询。
- [x] 新表由独立 ApplicationRunner 增量初始化；复制八例标准素材，保留旧版任务入口。
- [x] 实现班级维护、成员分配、素材正文／标签／标准答案维护及归档。
- [x] 执行接口测试，重启内存／临时文件数据库验证无破坏。

## Task 3: 发布、草稿、评分和反馈

**Files:** TeachingService.java、TeachingController.java、TeachingGrader.java、frontend/src/teaching/TaskView.vue、WorkbenchView.vue。
**Interfaces:** /assignments（班级、素材、训练模式、截止、allowRetry）；/assignments/{id}、/draft、/submissions；/submissions/{id}/comment；/mistakes。
- [x] 先写切割一对一、标签、方向与嵌套图、空答和非法图的失败测试。
- [x] 实现独立评分组件；任务固定标准快照和题目 ID；服务端验证名单、截止、作答类型、幂等键。
- [x] 提交保存历史，错题按任务／用户／题目去重，订正更新掌握状态；成绩采用最新提交。
- [x] 接通工作台、教师答卷、评论、任务补发、消息及成绩 ZIP 导出。
- [x] 接口测试完整教师→学生→评分→错题→订正→导出流程，覆盖跨任务隔离。

## Task 4: 首页、资料、真实检索与助手

**Files:** TeachingSearch.java、TeachingAssistant.java、TeachingService.java、TeachingController.java、frontend/src/teaching/HomeView.vue、LibraryView.vue、ProfileView.vue。
**Interfaces:** /dashboard、/search、/graph、/assistant；复用 /users/me、/users/{id} 与邮箱验证服务。
- [x] 测试新用户零统计、中文检索、相似文书自身排除和稳定排序、学生检索权限。
- [x] 实现中文二元 TF-IDF／标签检索、图谱与真实来源跳转；可选模型后端配置、超时与失败回退。
- [x] 接通首页、消息、资料、案例学习和工作台类题助手。
- [ ] 前端响应式与键盘操作的手工检查被用户中止；模型未配置行为已通过接口验证。

## Task 5: 全量验证、审阅和交付

**Files:** README.md、docs/PRODUCT.md、正式代码；临时验证在 .teaching-work/ 中，最终删除。
- [x] 执行 npm test、npm run build、mvn test，分别报告既有失败和新增验证结果。
- [ ] 隔离后端及关键 API 已验证；浏览器操作被用户中止，视觉验收待完成。
- [x] 按 requesting-code-review 使用独立审阅者检查全部未提交改动，修复重要问题并复验。
- [x] 更新启动、注册、身份、评分与模型配置文档；核对功能覆盖。
- [x] 仅清理本次临时内容；保留原测试和用户改动。记录实际验证结果及剩余限制。
