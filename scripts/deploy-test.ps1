$ErrorActionPreference = 'Stop'

# 一键构建并发布到测试服 jap-HCI。需要 npm、mvn、ssh、scp 和 tar 在 PATH 中。
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$remote = 'jap-HCI'
$remoteDir = 'jap-hci-test'
$archiveName = 'jap-frontend-' + [Guid]::NewGuid().ToString('N') + '.tar.gz'
$archivePath = Join-Path ([IO.Path]::GetTempPath()) $archiveName

function Invoke-DeployCommand {
    param([string]$Program, [string[]]$Arguments)

    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Program failed (exit $LASTEXITCODE)."
    }
}

foreach ($program in 'npm.cmd', 'mvn.cmd', 'ssh.exe', 'scp.exe', 'tar.exe') {
    Get-Command $program -ErrorAction Stop | Out-Null
}

Push-Location $repo
try {
    Write-Host '[1/4] 构建前端'
    Push-Location (Join-Path $repo 'frontend')
    try { Invoke-DeployCommand npm.cmd @('run', 'build') } finally { Pop-Location }

    Write-Host '[2/4] 构建后端'
    Push-Location (Join-Path $repo 'backend')
    try { Invoke-DeployCommand mvn.cmd @('-DskipTests', 'package') } finally { Pop-Location }

    $jar = Get-ChildItem (Join-Path $repo 'backend/target/*.jar') -File |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
    if (-not $jar) { throw '没有找到后端 JAR 包' }

    Write-Host "[3/4] 上传 $($jar.Name) 与前端产物"
    Invoke-DeployCommand tar.exe @('-czf', $archivePath, '-C', (Join-Path $repo 'frontend/dist'), '.')
    Invoke-DeployCommand scp.exe @($jar.FullName, $archivePath, "${remote}:$remoteDir/")
    $publish = "cd ~/$remoteDir && rm -f backend/target/*.jar && mv -- '$($jar.Name)' backend/target/ && rm -rf frontend/dist/* && tar -xzf '$archiveName' -C frontend/dist && rm -f -- '$archiveName'"
    Invoke-DeployCommand ssh.exe @($remote, $publish)

    Write-Host '[4/4] 重启容器并等待后端就绪'
    Invoke-DeployCommand ssh.exe @($remote, "cd ~/$remoteDir && sudo -n docker compose restart backend frontend")
    $check = 'for i in $(seq 1 45); do code=$(curl -s --max-time 3 -o /dev/null -w ''%{http_code}'' -X POST http://127.0.0.1:8086/api/auth/login -H ''Content-Type: application/json'' -d ''{}''); case $code in 200|400) exit 0;; esac; sleep 2; done; echo ''Login API did not become ready'' >&2; exit 1'
    Invoke-DeployCommand ssh.exe @($remote, $check)

    Write-Host '完成：http://129.28.41.192:8086'
}
finally {
    Pop-Location
    if (Test-Path -LiteralPath $archivePath) {
        Remove-Item -LiteralPath $archivePath
    }
}
