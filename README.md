# 明法智辩

明法智辩是面向法学学习与教学的裁判文书解构平台。平台围绕一份真实文书，将阅读原文、切分命题、识别命题性质、梳理论证关系、查看反馈与订正串成可练习、可协作、可追溯的流程。

项目使用 Vue 3、Vite、Spring Boot 3、Java 17 和 MySQL，包含科研协同标注、教学任务、案例学习、错题复习和系统管理等模块。

**代码仓库**：[github.com/MiaoYuxuan123/JAP](https://github.com/MiaoYuxuan123/JAP)

## 平台流程

~~~mermaid
flowchart LR
    subgraph Research["科研标注"]
        D["文书与指南"] --> A["多人标注"]
        A --> R["协同裁定"]
        R --> E["结果查看与导出"]
    end

    subgraph Teaching["教学训练"]
        C["案例库"] --> T["教师发布任务"]
        T --> S["学生作答"]
        S --> G["自动评分与教师评语"]
        G --> M["错题复习与订正"]
    end

    Admin["系统管理员维护账号、文书、标签与指南"] --> D
    Admin --> C
~~~

~~~mermaid
flowchart TB
    User["学生 / 教师 / 管理员"] --> Web["Vue 3 前端"]
    Web --> API["Spring Boot REST API"]
    API --> ResearchService["科研任务、标注与裁定"]
    API --> TeachingService["班级、案例、任务、评分与错题"]
    API --> AdminService["账号、指南与邮件配置"]
    ResearchService --> DB[("MySQL")]
    TeachingService --> DB
    AdminService --> DB
~~~

第一张图概括师生使用流程，第二张图概括系统模块之间的调用关系。

## 目录

- [项目模块](#项目模块)
- [自动评分](#自动评分)
- [技术结构](#技术结构)
- [本地运行与配置](#本地运行)
- [发布到 HCI 测试服](#发布到-hci-测试服)
- [课程说明](#课程说明)


## 项目模块

### 科研标注与协同裁定

科研标注模块服务于需要多人协作完成的裁判文书分析任务。

- 教师创建任务，选择文书、标注指南、截止时间和参与成员，并为成员配置标注员或裁定者职责。
- 标注员在共用工作台中阅读原文，标出命题片段、选择命题标签，并建立支持、反驳、组合、匹配、同一等论证关系。
- 工作台联动原文、要素列表、关系列表和论证图谱。选择某个要素或关系时，可查看其原文位置及图谱关联。
- 文本切割作为独立阶段管理。标注员提交切分结果后，由裁定者查看差异并确认，确认后进入后续标注阶段。
- 裁定者可以对比不同标注员的结果，采纳、退回或在现有结果上修改。最终确认结果保存在裁定记录中。
- 文书列表按任务阶段展示进度，并提供结果查看和导出入口。

该模块让多人参与的法律文书标注过程有明确分工和阶段记录，也便于追踪原文、标注内容与最终裁定之间的关系。

### 教学任务与课堂管理

教学模块帮助教师把案例和标准答案组织成班级训练，并管理学生提交与反馈。

- 教师创建班级，通过加入码或账号添加学生，并可补发任务给新加入的成员。
- 教师从案例库选择案例，设置任务名称、题型、截止时间和是否允许重做，再预览并发布任务。
- 发布时保存标准答案、指南和受派学生名单快照。以后修改案例或指南，不会改变已经发布任务的评分依据。
- 学生从首页待办进入任务，可完成文本切割、命题定性、关系判断或综合解构。草稿保存在服务端，学生可以继续完成未提交的作答。
- 教师查看学生提交记录、各版本成绩和班级错因分布，并针对答卷撰写评语。
- 教师可导出成绩、作答与批改数据，用于教学检查和课程归档。

模块把班级、任务、提交、成绩和评语连在一起，减少教师手工汇总进度和批改结果的工作。

### 案例库与自选练习

案例库为课堂训练和学生自主学习提供统一的案例入口。

- 教师可维护案例名称、案号、正文、标签、标准命题和论证关系。
- 学生按标题、案号、正文关键词和标签查找案例，并查看案例正文和标准解构。
- 学生可对已配置标准答案的案例发起自选练习，练习结果进入个人记录。
- 案例详情可查看相似案例及其关联依据，帮助发现同类争点或论证结构。

案例库既是教师布置任务的内容来源，也是学生课外练习和查阅材料的入口。

### 错题复习与订正

系统根据批改结果整理需要复习的题目，并保留错题对应的原文和历史作答。

- 错题按命题切分、标签定性和关系判断等问题类型组织。
- 复习工作台展示原答卷上下文和标准内容，便于学生理解具体错在什么位置。
- 学生可以针对单个问题重新作答、查看对照结果，并记录复习掌握情况。
- 复习记录与正式提交成绩分开保存，错题订正不会覆盖原始成绩或历史版本。

该模块将分数反馈延伸为定位问题、重做练习和确认掌握的学习闭环。

### 首页、进度与消息

首页依据当前账号身份汇总科研和教学待办。

- 科研待办按文书当前阶段和账号职责显示可处理事项。
- 学生查看待作答教学任务和最近提交记录。
- 教师查看待点评答卷、班级学生与任务统计。
- 提醒消息归入对应待办，并支持筛选未读消息和批量标记已读。
- 教师首页提供班级高频错因分布，点击错因可以查看对应答卷。

首页突出当前需要处理的事项，让不同角色快速进入对应工作台。

### 系统管理与账号服务

管理员可以维护平台运行所需的公共资源。

- 管理全局文书及正文。
- 配置标签、关系类型和标注指南版本。
- 管理教师、学生及其他账号的角色权限。
- 配置邮件服务，支持邮箱验证和密码找回。

科研任务内的标注员、裁定者职责与平台账号角色分别管理，便于按任务实际需要分配协作人员。

## 自动评分

评分由服务端完成，避免客户端自行提交分数。

- 文本切割按原文位置进行匹配，采用 IoU ≥ 0.8 作为匹配阈值，并按 F1 计算百分制得分。
- 标签选择根据标准命题标签计算正确率。
- 关系选择比较关系类型、成员和方向。J、I 类型不区分成员顺序。
- 综合解构由切割、标签、关系／图示三部分组成，权重为 30%、30%、40%。
- 完全未作答不能提交。部分作答中的空选按错误处理。
- 每次提交保留独立版本，教师评语单独保存。成绩统计使用最新有效提交。

## 技术结构

| 目录 | 内容 |
| --- | --- |
| `frontend/src/views` | 科研文书、任务、标注、裁定、结果及管理页面 |
| `frontend/src/components/annotation` | 原文、要素、关系和图谱组成的共用标注工作台 |
| `frontend/src/teaching` | 教学首页、案例库、班级任务、批改报告和错题复习 |
| `frontend/src/stores` | 登录身份、消息等前端状态 |
| `backend/src/main/java/edu/nju/jap/service` | 科研任务、文书、标注、裁定和导出业务 |
| `backend/src/main/java/edu/nju/jap/teaching` | 教学班级、案例、任务、评分、提交和错题业务 |
| `backend/src/main/resources/mapper` | 数据访问映射 |
| `backend/src/main/resources/db` | 数据库结构与初始化脚本 |

前端通过 REST API 与后端交互。教学服务端在发布任务时保存标准答案和指南快照，评分、权限判断和裁定确认均在后端执行。

## 本地运行

### 环境要求

- JDK 17 或更高版本
- Maven
- Node.js 和 npm
- 应用默认连接 MySQL。后端测试使用 H2 内存数据库

### 启动后端

在 PowerShell 中执行：

```powershell
cd backend
mvn spring-boot:run
```

默认 API 地址为 `http://localhost:8080`。

### 启动前端

另开一个 PowerShell 窗口：

```powershell
cd frontend
npm install
npm run dev
```

默认访问地址为 `http://localhost:5173`。开发服务器将 `/api` 请求代理到本地后端。可通过 `API_PROXY_TARGET` 指定其他 API 地址。

后端运行配置位于 `backend/src/main/resources/application.yml`。当前应用默认按 MySQL 配置启动，开发机需要先运行 MySQL 服务，并设置连接环境变量。示例使用本机数据库，数据库名可由 JDBC URL 中的 `jap` 修改：

~~~powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/jap?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false'
$env:DB_COMMON_USER = 'root'
$env:DB_COMMON_PWD = '你的MySQL密码'
$env:JWT_SECRET = '替换为至少32字节的随机密钥'
cd backend
mvn spring-boot:run
~~~

JDBC URL 中启用了首次连接时自动创建数据库。MySQL 用户仍需拥有创建表和执行初始化迁移所需的权限。后端会在首次启动时初始化平台表结构。

可选环境变量如下：

| 变量 | 用途 |
| --- | --- |
| `DB_URL` | MySQL JDBC 连接地址 |
| `DB_COMMON_USER`、`DB_COMMON_PWD` | 数据库账号与密码 |
| `JWT_SECRET` | JWT 签名密钥，至少 32 字节 |
| `JWT_EXPIRATION_HOURS` | 普通登录令牌有效小时数 |
| `JWT_REMEMBER_ME_EXPIRATION_HOURS` | 记住我令牌有效小时数 |
| `AI_BASE_URL`、`AI_API_KEY`、`AI_MODEL` | 可选的 OpenAI 兼容模型服务 |
| `SERVER_PORT` | 后端监听端口，默认 8080 |
| `SMTP_HOST`、`SMTP_PORT`、`SMTP_USERNAME`、`SMTP_PASSWORD` | 可选的邮件服务环境配置 |

没有配置 AI 服务时，类题检索等本地功能仍可使用，生成式回答不可用。配置 OpenAI 兼容服务的示例：

~~~powershell
$env:AI_BASE_URL = 'https://你的模型服务/v1'
$env:AI_MODEL = '你的模型名称'
$env:AI_API_KEY = '你的模型密钥'
~~~

邮箱验证与密码找回可由管理员在系统管理页面配置 SMTP。需要通过环境变量启用邮件找回时，可设置：

~~~powershell
$env:EMAIL_RECOVERY_ENABLED = 'true'
$env:EMAIL_PUBLIC_BASE_URL = 'http://localhost:5173'
$env:EMAIL_FROM = 'no-reply@example.com'
~~~

不要把数据库密码、JWT 密钥、SMTP 授权码或模型密钥提交到仓库。

### 构建与测试

```powershell
# 前端
cd frontend
npm test
npm run build

# 后端
cd ..\backend
mvn test
```

## 发布到 HCI 测试服

在 Windows PowerShell 中从仓库根目录执行：

```powershell
.\scripts\deploy-test.ps1
```

需要本机安装 Node.js、Maven、JDK、OpenSSH 和 tar，并在 SSH 配置中配置 `jap-HCI`。脚本构建前后端、上传构建产物并重启测试服容器。部署目标配置在脚本的远程主机和项目目录变量中。

## 课程说明

HCI 设计分析与评估材料位于 `docs/HCI-设计分析与评估指南.md`。产品功能说明和开发记录位于 `docs/`。
