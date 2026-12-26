# 百味成席 · 前端

Vue 3 + TypeScript + Vite + Element Plus + Pinia + Vue Router + Axios。

## 启动
```bash
npm install   # 已配置 npmmirror 镜像（.npmrc）
npm run dev   # http://localhost:5173
npm run build # 构建到 dist/
```
开发代理：`/api` → `http://localhost:8080`，`/ws` → `ws://localhost:8080`（见 vite.config.ts）。请先启动后端。
