#!/usr/bin/env bash
# 一键构建并发布到测试服 jap-HCI（ubuntu@129.28.41.192）
# 用法：bash scripts/deploy-test.sh
set -euo pipefail
cd "$(dirname "$0")/.."

REMOTE="jap-HCI"
REMOTE_DIR="jap-hci-test"

echo "[1/4] 构建前端"
(cd frontend && npm run build)

echo "[2/4] 构建后端"
(cd backend && mvn -DskipTests package)

JAR="$(ls -t backend/target/*.jar | head -n 1)"
echo "[3/4] 上传 $(basename "$JAR") 与前端产物"
ssh "$REMOTE" "rm -f ~/$REMOTE_DIR/backend/target/*.jar"
scp "$JAR" "$REMOTE:$REMOTE_DIR/backend/target/"
tar -czf - -C frontend/dist . | ssh "$REMOTE" "rm -rf ~/$REMOTE_DIR/frontend/dist/* && tar -xzf - -C ~/$REMOTE_DIR/frontend/dist"

echo "[4/4] 重启容器并等待后端就绪"
ssh "$REMOTE" "cd ~/$REMOTE_DIR && sudo -n docker compose restart backend frontend"
ssh "$REMOTE" 'code=000; for i in $(seq 1 45); do code=$(curl -s -o /dev/null -w "%{http_code}" -X POST http://127.0.0.1:8086/api/auth/login -H "Content-Type: application/json" -d "{\"username\":\"admin\",\"password\":\"123456\"}" || true); [ "$code" = "200" ] && break; sleep 2; done; echo "login_api=$code"' 

echo "完成：http://129.28.41.192:8086"
