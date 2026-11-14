# 明法智辩

面向法律初学者的案例学习与论证提升平台。本仓库是 HCI 课程项目的新起点，保留旧项目的案例阅读、原文定位和论证表达思路，围绕「学生分析 → 教师反馈 → 学生修订」设计最小闭环。

## 当前状态

这是独立的新项目骨架，尚未迁移旧系统业务代码或数据。前端提供学生端与教师端的首页占位，后端提供健康检查接口。页面里的案例和人数为演示内容，不代表真实学习记录。

## 目录

- `frontend/`：Vue 3 + Vite，学生与教师的首页及后续学习流程。
- `backend/`：Spring Boot 3 + Java 17，后续承载案例、作品与反馈接口。
- `docs/PRODUCT.md`：目标用户、最小闭环和课程展示范围。

## 本地启动

需要 Node.js 18+、Java 17+ 和 Maven。

```powershell
cd frontend
npm install
npm run dev
```

```powershell
cd backend
mvn spring-boot:run
```

前端默认 http://localhost:5173，后端默认 http://localhost:8080。前端将 `/api` 转发到后端。

## 约定

课程演示中明确区分「已实现功能」「可交互原型」和「未来规划」。旧项目代码和数据不自动复制到新仓库；需要复用的部分经过逐项选择与改造。
