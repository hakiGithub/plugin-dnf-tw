# 打包 dnf_tw 插件：前端构建（产物进 src/main/resources/ui/）→ Maven 打包（shade MySQL 驱动 + PF4J Manifest）
# 用法：
#   powershell -File scripts\build.ps1              # 仅打包
#   powershell -File scripts\build.ps1 -Deploy      # 打包后热部署到平台仓库（经 Git Bash 调用 deploy-plugin.sh）
# 参数/环境变量：
#   -PlatformRepo  平台仓库路径（默认 D:\program\ai\gpm-workspace\game_platform_manger，-Deploy 时使用）
param(
    [switch]$Deploy,
    [string]$PlatformRepo = "D:\program\ai\gpm-workspace\game_platform_manger"
)
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")

Write-Host "==> [1/3] 前端构建" -ForegroundColor Cyan
Push-Location frontend
npm install --no-audit --no-fund
if ($LASTEXITCODE -ne 0) { throw "npm install 失败" }
npm run build
if ($LASTEXITCODE -ne 0) { throw "前端构建失败" }
Pop-Location

Write-Host "==> [2/3] 后端打包" -ForegroundColor Cyan
mvn clean package "-DskipTests"
if ($LASTEXITCODE -ne 0) { throw "Maven 打包失败" }

$jar = Resolve-Path "target\plugin-dnf-tw-1.0.0-SNAPSHOT.jar"
Write-Host "==> [3/3] 完成：$jar" -ForegroundColor Green

if ($Deploy) {
    Write-Host "==> 热部署到平台：$PlatformRepo" -ForegroundColor Cyan
    # deploy-plugin.sh 是 bash 脚本，经 Git Bash 执行（PF4J 卸载释放 Windows jar 锁 → 覆盖 → 热加载）
    $bash = "bash"
    if (-not (Get-Command $bash -ErrorAction SilentlyContinue)) {
        $gitBash = "C:\Program Files\Git\bin\bash.exe"
        if (Test-Path $gitBash) { $bash = $gitBash } else { throw "未找到 bash（需要 Git Bash 执行部署脚本）" }
    }
    & $bash -c "PLUGIN_ID=plugin-dnf-tw JAR_NAME=plugin-dnf-tw-1.0.0-SNAPSHOT.jar `"$PlatformRepo/scripts/deploy-plugin.sh`" --skip-build --jar `"$($jar.Path -replace '\\','/')`""
    if ($LASTEXITCODE -ne 0) { throw "部署失败" }
    Write-Host "==> 部署完成，验证：GET /api/pf4j/plugin/dnf_tw/manifest" -ForegroundColor Green
}
