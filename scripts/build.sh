#!/usr/bin/env bash
# 打包 dnf_tw 插件：前端构建（产物进 src/main/resources/ui/）→ Maven 打包（shade MySQL 驱动 + PF4J Manifest）
# 用法：
#   bash scripts/build.sh              # 仅打包
#   bash scripts/build.sh --deploy     # 打包后热部署到平台仓库（调用平台 deploy-plugin.sh）
# 环境变量：
#   PLATFORM_REPO  平台仓库路径（默认 D:/program/ai/gpm-workspace/game_platform_manger，--deploy 时使用）
set -euo pipefail
cd "$(dirname "$0")/.."

echo "==> [1/3] 前端构建"
cd frontend
npm install --no-audit --no-fund
npm run build
cd ..

echo "==> [2/3] 后端打包"
mvn clean package -DskipTests

JAR="target/plugin-dnf-tw-1.0.0-SNAPSHOT.jar"
if [ ! -f "$JAR" ]; then
  echo "!! 未找到产物 $JAR" >&2
  exit 1
fi
echo "==> [3/3] 完成：$(cd target && pwd -W 2>/dev/null || pwd)/$(basename "$JAR")"

if [ "${1:-}" = "--deploy" ]; then
  PLATFORM_REPO="${PLATFORM_REPO:-D:/program/ai/gpm-workspace/game_platform_manger}"
  echo "==> 热部署到平台：$PLATFORM_REPO"
  PLUGIN_ID=plugin-dnf-tw \
  JAR_NAME="$(basename "$JAR")" \
    bash "$PLATFORM_REPO/scripts/deploy-plugin.sh" --skip-build --jar "$(pwd -W 2>/dev/null || pwd)/$JAR"
  echo "==> 部署完成，验证：GET /api/pf4j/plugin/dnf_tw/manifest"
fi
