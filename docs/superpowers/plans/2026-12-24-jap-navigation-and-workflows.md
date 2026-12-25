# 明法智辩（JAP）标注系统开发与验收计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**目标**　让用户从首页区分科研与教学，在任务内查看正确版本的指南，从案例浏览连续进入标注、批改和复习。

**架构**　沿用现有路由和角色判断，科研任务与教学任务分开查询。共用界面组件，保留各自的提交、评分及复习数据。首页分区展示两类动态，教学任务发布时保存指南版本。

**技术栈**　Vue 3、Vue Router、Pinia、Element Plus、Vue Flow、Vite、Vitest、Java 17、Spring Boot、MyBatis、JdbcTemplate、MySQL、H2、Maven。

**设计依据**　[完整修改计划书](../specs/2026-12-24-jap-navigation-and-workflows-design.md)。先做 01，再做 02–04，验收后按 05–06、07、08–10、11 分批推进。

功能实现、场景验收和 Git 提交分别勾选。未勾选的验收项仍需按所列场景逐项确认。

## 全局约束

- 路径相对仓库根目录。下文 F 代表 `frontend/src`，J 代表 `backend/src/main/java/edu/nju/jap`。接口省略统一前缀 `/api`，新增的组件和接口均为规划。
- 保留管理员配置、角色权限、既有链接、原文字符偏移、历史答卷与成绩。科研任务 ID 和教学任务 ID 分属不同空间。本次相似案例与画图功能均不调用外部模型。
- 侧栏默认展开教学、收起标注。正文默认 17px，首行缩进 2em。案例库每页 12 篇，行高 52/66px。科研摘要最多 3 条，相似案例首批 5 篇，学生和教师近期提交上限分别为 8 和 12。
- 在项目根目录执行命令。文件列表中的花括号代表同目录下的多个文件。测试断言列出关键预期，夹具沿用 HomeView.test.js 和 TeachingSchemaMigrationTest.java 的装配方式。仅为验证新增的临时测试在验证后清理，已有测试及其必要更新保留。每项提交只暂存该项正式变更。

## 重点回归场景

| 风险 | 预期 | 对应任务 |
| --- | --- | --- |
| 同案双任务、快切后旧请求晚到 | 指南正文和附件都属于当前任务 | 02、03 |
| 科研与教学编号相同，或退出后换人登录 | 链接、未读组数、数据按来源与账号隔离 | 01、04 |
| 从相似图谱返回深分页结果 | 还原搜索、标签、页码、位置 | 05、06 |
| 变更字体后跨段标注并撤销 | 原文切片、编号和关系一致 | 07 |
| 全对、未评分或复习期间产生新答卷 | 区分诊断状态，旧复习不覆盖新版本 | 08、09 |

---

### 01　双分组侧栏、角色入口和首页消息

- 修改 F/App.vue、F/styles/google-m3.css、F/router/index.js、F/teaching/{TaskView,HomeView}.vue、F/teaching/shared.js、F/views/{TaskListEntry,DataSelectView,AnnotateView}.vue、F/views/{admin/AdminTasksView,creator/CreatorTasksView,participant/ParticipantTasksView}.vue、F/components/task/TaskInlineDetail.vue，删除旧版 F/views/MessageCenter.vue
- 新增 F/components/ModuleNav.vue、F/stores/notices.js
- 验证 F/teaching/__tests__/HomeView.test.js、F/components/__tests__/ModuleNav.test.js
- 接口与依赖　buildNav(user) → {home,groups,account}，useNoticesStore() → {items,threads,unreadCounts,load,read,readAll,reset}。使用 GET /messages 的完整 list，复用消息清洗、messageRoute 和现有已读接口。

- [ ] 用「角色切换与首页计数」构造回归用例，关键断言为 `expect(teacherMenu).toContain('教学任务'); expect(studentMenu).toContain('教学任务'); expect(studentMenu).not.toContain('标注指南'); expect(homeUnreadGroups).toBe(2); expect(afterLogout).toEqual({})`。
- [ ] 运行 `npm --prefix frontend test -- ModuleNav HomeView`，确认新用例能复现缺口或指出缺少的接口。
- [x] 按设计表建立两个独立展开按钮，师生「标注模块」下均显示「科研标注」（/tasks）。「教学模块」首项及任务列表标题统一为「教学任务」，教师进入 /teaching/tasks，学生进入 /learning/tasks。「个人中心」（/account）固定在两个分组之外的侧栏底部，收起两组后仍可访问。保留管理员「标签与指南」。本批只移除侧栏指南，保留现有任务内的查阅路径，直到 03 完成弹窗切换。
- [x] 按消息 ID 去重，按来源、任务和类型归组，未读优先。只在首页展示消息，支持分类筛选、单条已读和批量已读。切换账号清空缓存并忽略旧响应。教学列表保留原筛选，学生先按 classId 分组，教师从侧栏进入重置为本人全部发布记录。同步科研标注文案。
- [ ] 重跑本项命令，相关测试全部通过。检查师生从侧栏及首页进入「教学任务」的路径、列表标题和操作权限。键盘折叠不导航，两个分组均收起时仍可进入个人中心，深链接高亮正确，管理员权限不变。两个班级同名时仍独立展示。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: separate research and teaching navigation"`。

### 02　教学任务绑定指南并保存发布版本

- 修改 backend/src/main/resources/db/teaching.sql、J/teaching/{TeachingSchema,TeachingAssignmentService,TeachingController}.java、J/controller/ConfigController.java、F/teaching/TaskView.vue
- 新增 J/teaching/AssignmentGuideService.java
- 验证 backend/src/test/java/edu/nju/jap/teaching/{AssignmentGuideTest,TeachingSchemaMigrationTest}.java、F/teaching/__tests__/TaskView.test.js
- 接口与依赖　POST /teaching/assignments 增加 guideVersionId。GET /teaching/assignments/{id}/guide 返回 {source,config}，source 为 snapshot 或 legacy，config 为 GuideConfig 或 null。附件用同路径追加 /attachment。

- [ ] 用「同案两任务绑定不同版本」构造回归用例，关键断言为 `assertEquals(7L, guideA.id); assertEquals(9L, guideB.id); assertArrayEquals(original, archivedBytes)`。
- [ ] 运行 `npm --prefix frontend test -- TaskView` 和 `mvn -f backend/pom.xml "-Dtest=AssignmentGuideTest,TeachingSchemaMigrationTest" test`，确认新用例能复现缺口或指出缺少的接口。
- [x] 给 teaching_assignment 增加可空 guide_version_id、guide_snapshot_json、guide_attachment_key，迁移可重复执行。发布时通过 GuideConfigLoader.load 读取配置，与所选案例计分标签和关系代码核对，保存独立快照和只读附件副本。写入失败回滚并清理新副本。
- [x] 发布表单从 /configs/versions 选择、预览版本并纳入未保存检查。旧客户端未提供版本时仅选用兼容的启用版本，若缺失则明确提示。已发布任务编辑和补发不改变版本。原有历史空值返回 legacy。正文和附件均校验本人受派、任务所有者或管理员权限，通用附件接口区分管理和任务访问。
- [ ] 重跑本项命令，相关测试全部通过。同一任务多篇案例共享版本。替换源附件后旧任务仍看原件，旧库升级无丢失，未受派用户不可读取。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: bind published teaching assignments to guide snapshots"`。

### 03　统一任务内完整指南弹窗

- 修改 F/router/index.js、F/views/{AnnotateView,SegmentView,ReviewView,SegmentReviewView,DataSelectView}.vue、F/components/task/TaskInlineDetail.vue、F/views/learn/{ReasoningWorkbenchView,InteractiveGuideView}.vue、F/teaching/{WorkbenchView,SubmissionView,MistakeReviewPanel}.vue、J/controller/TaskController.java、J/service/TaskService.java
- 新增 F/components/task/TaskGuideDialog.vue、F/composables/useTaskGuide.js
- 验证 F/components/__tests__/TaskGuideDialog.test.js
- 接口与依赖　useTaskGuide().open({kind:'research'|'teaching',id:number}) → Promise<void>。教学读 02，科研用 configSnapshot 或 config 和 GET /tasks/{id}/guide/attachment，依据任务成员和管理员权限获取对应版本附件。

- [ ] 用「A 迟到时仍显示 B」构造回归用例，关键断言为 `expect(dialog.textContent).toContain('指南 B'); expect(dialog.textContent).not.toContain('指南 A'); expect(openNewTab).not.toHaveBeenCalled()`。
- [ ] 运行 `npm --prefix frontend test -- TaskGuideDialog`，确认新用例能复现缺口或指出缺少的接口。
- [x] 移除工作台 openGuide 中的新标签页跳转，将旧 /learn/guide 链接引导到按角色显示的任务选择入口，替换科研工作台仅有附件才显示的条件。按版本显示说明、一级二级标签、关系和全文附件。PDF 和文本内嵌，其他格式下载。历史教学任务在弹窗内明确区分通用参考。
- [x] 按来源与任务编号切换，关闭或换任务时取消旧请求、释放附件临时 URL。无任务的自选练习保留操作帮助和图例。恢复焦点、选区和滚动位置。
- [ ] 重跑本项命令，相关测试全部通过。无附件仍看完整配置。切换任务、网络失败和重试不会串版本或丢失草稿。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: open the current task guide in place"`。

### 04　统一首页分区展示教学、科研和消息

- 修改 F/teaching/HomeView.vue、F/stores/notices.js、J/controller/TaskController.java、J/service/TaskService.java、J/mapper/TaskMapper.java
- 新增 F/teaching/ResearchSummary.vue
- 验证 F/teaching/__tests__/HomeView.test.js、backend/src/test/java/edu/nju/jap/teaching/ResearchSummaryTest.java
- 接口与依赖　新增 GET /tasks/home-summary → {items:[{taskId,taskName,status,deadline}]}，沿用 TaskService.list 和 myTasks 的可见范围。教学仍用 GET /teaching/dashboard。

- [ ] 用「两类任务同号与单区失败」构造回归用例，关键断言为 `expect(researchLink).toBe('/tasks/8/data'); expect(teachingLink).toMatch(/^\/(learning\/tasks|learn\/assignment)\/8(\/|$)/); expect(researchItems.length).toBeLessThanOrEqual(3)`。
- [ ] 运行 `npm --prefix frontend test -- HomeView` 和 `mvn -f backend/pom.xml "-Dtest=ResearchSummaryTest" test`，确认新用例能复现缺口或指出缺少的接口。
- [x] 科研端先按本人角色及可见范围过滤，排除内部标准答案任务。教师优先待裁定，再按当前阶段截止时间升序（切割取 segmentationDeadline，其余取 deadline），学生仅展示本人仍可处理的事项。无截止排最后，同序取较新任务。取前三条前完成排序，避免只看科研列表第一页。
- [x] 科研待办与教学待办等宽并排，消息区位于下方。教学、科研、消息独立加载和重试。首页「教学任务」入口与 01 共用角色路由映射。保留教学继续作答和点评。共用消息按来源筛选，全部包含未归类消息。科研条目进入任务文书列表，查看全部进入 /tasks。
- [ ] 重跑本项命令，相关测试全部通过。用四种任务组合与同编号消息核验跳转。教学统计不受科研条数影响，读消息不移除待办。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: show separate research and teaching activity on home"`。

### 05　案例库紧凑列表

- 修改 F/teaching/LibraryView.vue、F/teaching/teaching.css
- 新增 F/teaching/CaseListRow.vue
- 验证 F/teaching/__tests__/LibraryView.test.js
- 接口与依赖　CaseListRow 接收 material、index、teacher、density，发出 open、practice、remove。列表查询使用 q、tag、page，历史记录独立保留 tab=history。

- [ ] 用「第二页与行内操作」构造回归用例，关键断言为 `expect(firstIndex).toBe(13); expect(openAfterPractice).toHaveLength(0); expect(visibleTags).toHaveLength(2)`。
- [ ] 运行 `npm --prefix frontend test -- LibraryView`，确认新用例能复现缺口或指出缺少的接口。
- [x] 替换案例卡片，按序号、案号、标题与摘要、标签、状态与操作排布。保留原搜索和完整标签值，缩写取明确映射，未知名称截断并提供全称。多余标签归入 +N。
- [x] 整行及键盘回车进入详情，行内练习、更多菜单和标签独立处理。保留权限、确认、归档与恢复。返回后按路由还原列表和滚动位置。
- [ ] 重跑本项命令，相关测试全部通过。检查长标题、触屏、密度切换、无标准答案、删除末条后的页码。学生和教师分开核对。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: replace case cards with compact rows"`。

### 06　详情内相似案例图谱

- 修改 F/teaching/{LibraryView,MaterialView,SimilarCaseGraph}.vue、J/teaching/{TeachingController,TeachingSearch}.java
- 验证 F/teaching/__tests__/{MaterialView,SimilarCaseGraph}.test.js、backend/src/test/java/edu/nju/jap/teaching/CaseGraphTest.java
- 接口与依赖　GET /teaching/graph?focus={id}&limit=5 返回 {nodes,edges,hasMore}。旧无参数查询保留兼容，列表不调用。

- [ ] 用「只返回可见邻居」构造回归用例，关键断言为 `assertEquals(5, neighbors.size()); assertFalse(ids.contains(hiddenId))`。
- [ ] 运行 `npm --prefix frontend test -- LibraryView MaterialView SimilarCaseGraph` 和 `mvn -f backend/pom.xml "-Dtest=CaseGraphTest" test`，确认新用例能复现缺口或指出缺少的接口。
- [x] 按当前中心计算候选相关度，排除自身、重复和不可见案例，复用文本与结构算法。每次增加 5 个，限制为可见数量。
- [x] 从详情「找相似案例」按需加载。图谱支持缩放、切换中心、返回原案，丢弃旧中心的迟到结果。旧 view=graph 链接有合法 focus 时转入对应详情，否则返回列表。
- [ ] 重跑本项命令，相关测试全部通过。图谱空白或失败时原文仍可读，从第三页切换两次中心后仍能回第三页原位置。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: scope case graphs to material details"`。

### 07A　统一编辑状态和依赖关系（数据正确性优先）

- 修改 F/views/AnnotateView.vue、F/views/learn/ReasoningWorkbenchView.vue、F/teaching/ReasoningEditor.vue、F/utils/reviewHelpers.js。新增 F/composables/useAnnotationEditor.js、F/utils/annotationEdits.js。
- 接口　useAnnotationEditor({initial,permissions,guide}) 返回 state、dispatch、undo、redo。状态包含要素、关系、稳定标识与显示编号映射、选中项及布局引用。各页面负责读取与写回原格式，教学评分仍使用原协议。
- [ ] 在 F/utils/__tests__/annotationEdits.test.js 验证删除 R2 后新增不同关系，断言 `expect(new Set(ids).size).toBe(ids.length)`。构造 R1(P1,P2)、R2(R1,P3)，删除 P1 后断言 `expect(relations).toHaveLength(0)`。先运行 `npm --prefix frontend test -- annotationEdits` 记录失败。
- [x] 替换按数组长度分配关系 ID 的逻辑。内部标识唯一且稳定。重排显示编号时统一生成 members、source、target、expression、formula 和图谱映射，既有后端标识按原格式保留。
- [x] 将增改、去重、成员数量和方向校验、环检测、递归依赖清理集中为同一套命令。删除、重排、改标签都以一次操作入栈，恢复选中项与布局引用。切换文书清空历史。
- [ ] 重跑用例，增加中间插入要素、删除后撤销及重做、嵌套关系改写、旧草稿往返序列化。验证无重号、无失效引用、无关关系不变。
- [ ] 单独提交 `fix: unify annotation edits and relation references`。

### 07B　共用编辑器、工作台和原文定位

- 修改 F/views/AnnotateView.vue、F/views/learn/ReasoningWorkbenchView.vue、F/teaching/{MaterialView,ReasoningEditor}.vue、F/teaching/shared.js、F/components/GraphCanvas.vue、F/styles/{annotation-highlights,tonal-tags}.css
- 新增 F/components/WorkbenchLayout.vue、F/composables/useWorkbenchLayout.js、F/components/annotation/{AnnotationWorkbench,SourceText,ElementList,RelationBuilder,GraphPanel}.vue
- 验证 F/components/__tests__/WorkbenchLayout.test.js、F/teaching/__tests__/MaterialView.test.js
- 接口与依赖　WorkbenchLayout 提供 elements、document、graph、actions 插槽。接收 selectedId、readonly、canUndo、legend，发出 select(id)、undo。useWorkbenchLayout(userId) 管理面板宽度、显示、字体与复位。

- [ ] 用「换字体不改变原文区间」构造回归用例，关键断言为 `expect(body.slice(start,end)).toBe(originalSelection); expect(afterUndo.relations).toEqual(before.relations)`。
- [ ] 运行 `npm --prefix frontend test -- WorkbenchLayout MaterialView`，确认新用例能复现缺口或指出缺少的接口。
- [x] 原文上方放撤销、色块图例与显示设置。使用 tagTone 的 SF 绿、GF 玫红、GM 蓝、SM 琥珀色，科研自定义标签取本任务配置。编号独立，选中 ID 驱动三处定位。统一「要素定性练习」。
- [x] 科研标注与 FULL_GRAPH 均挂载 AnnotationWorkbench，使用 07A 的编辑状态。统一划选菜单、标签修改、要素拖排、关系回填编辑与删除确认。每个页面只注入数据、指南、权限、保存和提交适配器。共用保存状态与失败重试，课堂自动保存继续生效。
- [x] 支持面板调宽收起、图谱缩放复位、黑体宋体及字号。仅用样式缩进自然段。按账号保存布局。共用 GraphPanel 绑定 select-prop、select-relation 和布局事件，按稳定键定位。布局调整不改评分数据，只读时隐藏编辑动作。
- [ ] 从两种入口使用同一文书执行设计书 3.1 的完整操作序列。每步比较规范化状态和可见控件。分别检查锁定切割、课堂限时、过期只读、保存失败重试与重开草稿，不暴露标准答案。
- [ ] 重跑本项命令，相关测试全部通过。核对跨段、高亮重叠、原文已有缩进、窄屏复位和切换账号。撤销后图谱与原文一致，独立画图历史不变。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: align document and argument workspaces"`。

### 07C　其他相似界面的一致性

- 修改 F/views/{SegmentView,SegmentReviewView,ReviewView}.vue、F/teaching/{ReasoningEditor,WorkbenchView,SubmissionView,MistakeReviewPanel,HomeView,TaskView}.vue、F/teaching/{shared,diagnosticEngine,reviewSources}.js、F/views/learn/ReasoningWorkbenchView.vue。新增 F/teaching/taskPresentation.js。
- [ ] 在 F/utils/__tests__/reviewHelpers.test.js 和 F/teaching/__tests__/HomeView.test.js 检查跨段、单字、重复句、夹有序号的选区，以及离截止恰好 24 小时、已完成后截止、归档等情况。运行 `npm --prefix frontend test -- reviewHelpers HomeView MaterialView WorkbenchLayout`，记录不一致项。
- [x] 复用 selectionSpanFromSourceElement 并统一 DOM 标记，替换综合题 computeCleanTextRange 和案例编辑 prefix.toString() 两条路径。统一排除序号和边界换行，拒绝空白和重叠。单字按任务约束处理，有限制时显示原因。
- [x] 将示范与任务标准答案预览迁入 07B 的只读组件。报告双图分开维护焦点。复习复用编辑组件，按 09 限制可答范围。科研裁定保留多人对照和确认操作。
- [x] 在 taskPresentation.js 提供 modeName(mode)、labelFor(code,guide)、taskState(task,role,now)。合并题型映射和术语，任务指南优先。首页、消息和教学列表共用状态及可操作性判断，科研截止阶段另行计算。
- [ ] 重跑上列命令并核验同一节点在示范、预览、报告中能反向定位。同一教学任务与同一时刻下，首页和列表不能同时给出「继续作答」与「已截止」。
- [ ] 单独提交 `refactor: reuse selection, graph navigation and task presentation`。

### 08　全文诊断与教师点评

- 修改 F/teaching/{SubmissionView,HomeView,CommentEditor}.vue、F/teaching/diagnosticEngine.js
- 验证 F/teaching/__tests__/{SubmissionView,HomeView,diagnosticEngine}.test.js
- 接口与依赖　resolveDiagnosis({graded,hasOriginal,propIssues,relIssues}) → 'ungraded'|'missing'|'correct'|'propsCorrect'|'issues'。原有关系页仍按关系题独立判断。

- [ ] 用「只有关系错误时保留要素全文」构造回归用例，关键断言为 `expect(propsStatus).toBe('propsCorrect'); expect(leftText).toContain(original); expect(ungradedStatus).not.toBe('correct')`。
- [ ] 运行 `npm --prefix frontend test -- SubmissionView HomeView diagnosticEngine`，确认新用例能复现缺口或指出缺少的接口。
- [x] 先判断答卷及评分状态。要素页始终渲染可用的全文与本人标记，可切换参考答案。将全对提示放右栏，区分要素全对与整份全对。错因按统一图例编号关联右栏，移除重复解释。
- [x] 首页将写评语移到答卷标题旁。保留 focus=write 跳转，答卷内靠近诊断区放置评语编辑器，切换答卷时按提交 ID 隔离草稿。
- [ ] 重跑本项命令，相关测试全部通过。在课堂和自选报告分别验证全对、混合错因、仅关系错、未评分和缺失原文。教师能从待点评一键聚焦。
- [ ] 仅提交本项正式变更，使用 `git commit -m "fix: retain annotated text in correct submissions"`。

### 09　错题复习沿用作业布局

- 修改 F/teaching/{MistakeReviewView,MistakeReviewPanel}.vue、F/teaching/{reviewSources,reviewCheckpoint}.js、J/teaching/{TeachingAssignmentService,PracticeRecords}.java
- 新增 F/teaching/ReviewWorkbench.vue
- 验证 F/teaching/__tests__/ReviewWorkbench.test.js、backend/src/test/java/edu/nju/jap/teaching/TeachingMistakeReviewTest.java
- 接口与依赖　ReviewWorkbench 接收 item、source、reviewKey、version、body，发出 answer(payload)。沿用 /teaching/mistakes/review 与 /teaching/practice/review，不调用作业提交接口。

- [ ] 用「旧版本不得覆盖新答卷」构造回归用例，关键断言为 `expect(changedIds).toEqual([currentId]); expect(submitCalls).toBe(0); expect(scoreAfter).toBe(scoreBefore)`。
- [ ] 运行 `npm --prefix frontend test -- ReviewWorkbench` 和 `mvn -f backend/pom.xml "-Dtest=TeachingMistakeReviewTest" test`，确认新用例能复现缺口或指出缺少的接口。
- [x] 保留搜索与筛选，按案例、错题类型、待复习数、操作组织列表。用答卷对应版本加载全文，若缺失则明确提示，不用最新案例替换。复用 07 布局和原题型控件。
- [x] 仅当前错题可答，其余内容只读。作答后展示解析。复习记录继续按来源和版本保存，失败可重试，版本冲突提示重载。课堂复习可查 03 原任务指南。
- [ ] 重跑本项命令，相关测试全部通过。覆盖切割、定性、关系和综合训练中的单项错题，核对先答后看、进度、原成绩和返回筛选。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: reuse assignment workspace for single mistake review"`。

### 10　近期提交、高频错因与个人中心

- 修改 F/teaching/{HomeView,ProfileView}.vue、F/teaching/teaching.css、docs/PRODUCT.md
- 验证 F/teaching/__tests__/{HomeView,ProfileView}.test.js
- 接口与依赖　消费 TeachingDashboard.get 已返回的 recent、topErrors[].count、sources，保留原统计范围。

- [x] 用「提交记录上限与错因排序」构造回归用例，关键断言为 `expect(studentRows).toHaveLength(8); expect(teacherRows).toHaveLength(12); expect(bars.map(b=>b.count)).toEqual([6,5,4,3,2])`。
- [x] 运行 `npm --prefix frontend test -- HomeView ProfileView`，确认新用例能复现缺口或指出缺少的接口。
- [x] 显示最近 8 次提交、最近提交（最多 12 条）及日期时间。教师按学生、任务、案例的最新答卷统计。前五项错因按次数降序，共用零基线和最大值，点击查看来源。
- [x] 将账号与安全移至右上，窄屏放身份信息后。删除重复副标题，减少圆角。按已交付范围同步产品文档。
- [ ] 重跑本项命令，相关测试全部通过。验证无答卷、无错因、并列次数、少于上限、窄屏和账号设置交互。
- [ ] 仅提交本项正式变更，使用 `git commit -m "feat: clarify recent submissions and error frequencies"`。

### 11　预留案例相似度分析接口

- 修改 J/teaching/TeachingSearch.java，新增 J/teaching/CaseSimilarityProvider.java。
- 接口与依赖　沿用 06 的图谱查询入口。后端内部接口 `List<Long> findSimilar(long focusId, Set<Long> visibleIds, int limit)` 返回按相关性排列的案例 ID。现有图谱所需的边信息继续由现有逻辑提供。暂不要求特定评分尺度、模型输出或分析步骤。
- [ ] 在 06 的 CaseGraphTest 中以固定案例集记录当前排序、节点和边，覆盖无匹配、不可见案例和数量限制。
- [x] 通过现有文本和结构算法提供默认实现。权限检查在接口外完成，返回结果排除自身、重复及越权 ID。无需新增对外端点、模型配置或前端 AI 入口。
- [ ] 运行 `mvn -f backend/pom.xml "-Dtest=CaseGraphTest" test` 和 `npm --prefix frontend test -- SimilarCaseGraph`，确认默认结果与 06 一致，未配置 AI 时图谱可用。
- [ ] 仅提交本项正式变更，使用 `git commit -m "refactor: isolate case similarity provider"`。

**暂缓范围**　AI 辅助画图移出本期开发和验收。保留手动画图、布局编辑和撤销功能。相似度分析方法确定后再安排具体实现和效果评估。

## 分批交付与回退

- [ ] 01 单独检查师生和管理员导航，02–04 联调后再检查旧任务、同案双指南及跨模块首页。教学指南先部署可空字段和兼容接口，再切换前端。回退界面时保留已保存的任务版本及附件。
- [ ] 05–06 检查从案例搜索到详情、图谱、原案及列表的完整返回路径。保留旧图谱接口直至旧链接验证通过。
- [ ] 07–10 用同一案例分别走科研标注、示范、课堂提交、批改和错题复习。用 1440px、1024px、390px 窗宽检查侧栏、图例、弹窗和阅读区，核对缩放后选区。
- [ ] 各批提交前运行 `npm --prefix frontend test`、`npm --prefix frontend run build`、`mvn -f backend/pom.xml test` 和 `git diff --check`。记录失败范围，区分既有失败与新增回归。清除临时夹具和验证文件。
- [ ] 11 验收接口兼容性和默认检索结果，确认无需模型服务即可完成相似案例查询及图谱浏览。
