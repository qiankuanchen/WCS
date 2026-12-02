param([switch]$Stop)

$root = $PSScriptRoot
$rt = Join-Path $root 'runtime'
. (Join-Path $rt 'env.ps1')

$be = Join-Path $root '交付包\backend'
$fe = Join-Path $root '交付包\frontend'
$dd = Join-Path $rt 'mariadb-data'

function Test-Port([int]$p) {
  return [bool](Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue)
}

function Stop-Port([int]$p) {
  Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
}

if ($Stop) {
  Stop-Port 5173
  Stop-Port 8080
  Get-Process mysqld -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
  Write-Host '已停止数据库 / 后端 / 前端' -ForegroundColor Yellow
  return
}

if (-not (Test-Port 3306)) {
  Start-Process -FilePath "$env:MYSQL_HOME\bin\mysqld.exe" `
    -ArgumentList "--defaults-file=$dd\my.ini", "--datadir=$dd" `
    -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $rt 'mysqld.out.log') `
    -RedirectStandardError (Join-Path $rt 'mysqld.err.log')
  Start-Sleep -Seconds 6
  if (Test-Port 3306) { Write-Host '[ok] 数据库已启动 3306' -ForegroundColor Green }
  else { Write-Host '[!!] 数据库启动失败，看 runtime\mysqld.err.log' -ForegroundColor Red }
} else {
  Write-Host '[--] 数据库已在运行 3306' -ForegroundColor DarkGray
}

if (-not (Test-Port 8080)) {
  Start-Process -FilePath "$env:MAVEN_HOME\bin\mvn.cmd" `
    -ArgumentList '-B', '-DskipTests', 'spring-boot:run' `
    -WorkingDirectory $be -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $rt 'backend.out.log') `
    -RedirectStandardError (Join-Path $rt 'backend.err.log')
  Write-Host '[...] 后端编译启动中（首次约 20 秒）' -ForegroundColor DarkGray
  for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 2
    if (Test-Port 8080) { break }
  }
  if (Test-Port 8080) { Write-Host '[ok] 后端已启动 8080' -ForegroundColor Green }
  else { Write-Host '[!!] 后端启动失败，看 runtime\backend.out.log' -ForegroundColor Red }
} else {
  Write-Host '[--] 后端已在运行 8080' -ForegroundColor DarkGray
}

if (-not (Test-Port 5173)) {
  if (-not (Test-Path (Join-Path $fe 'node_modules'))) {
    Write-Host '[...] 首次安装前端依赖' -ForegroundColor DarkGray
    & "$env:NODE_HOME\npm.cmd" install --registry=https://registry.npmmirror.com --no-audit --no-fund
  }
  Start-Process -FilePath "$env:NODE_HOME\npm.cmd" `
    -ArgumentList 'run', 'dev' -WorkingDirectory $fe -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $rt 'frontend.out.log') `
    -RedirectStandardError (Join-Path $rt 'frontend.err.log')
  for ($i = 0; $i -lt 30; $i++) {
    Start-Sleep -Seconds 2
    if (Test-Port 5173) { break }
  }
  if (Test-Port 5173) { Write-Host '[ok] 前端已启动 5173' -ForegroundColor Green }
  else { Write-Host '[!!] 前端启动失败，看 runtime\frontend.out.log' -ForegroundColor Red }
} else {
  Write-Host '[--] 前端已在运行 5173' -ForegroundColor DarkGray
}

Write-Host ''
Write-Host '访问 http://localhost:5173/master/warehouse' -ForegroundColor Cyan
Write-Host '接口 http://localhost:8080/api/v1/warehouses' -ForegroundColor Cyan
Write-Host '停止服务：.\启动调试.ps1 -Stop' -ForegroundColor DarkGray
