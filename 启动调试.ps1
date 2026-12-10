param([switch]$Stop)

$root = $PSScriptRoot
$rt = Join-Path $root 'runtime'
. (Join-Path $rt 'env.ps1')
# env.ps1 里也定义了 $root（指向 runtime），dot-source 后会覆盖工程根目录，这里恢复
$root = Split-Path -Parent $rt

$be = Join-Path $root '交付包\backend'
$fe = Join-Path $root '交付包\frontend'
$dd = Join-Path $rt 'mariadb-data'
$lib = Join-Path $rt 'be-lib'
$nodeExe = Join-Path $rt 'node\node-v20.19.5-win-x64\node.exe'
$javaExe = Join-Path $rt 'jdk17\jdk-17.0.2\bin\java.exe'
$myExe = Join-Path $rt 'mariadb\mariadb-11.4.14-winx64\bin\mysqld.exe'

function Test-Port([int]$p) {
  return [bool](Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue)
}

function Stop-Port([int]$p) {
  Get-NetTCPConnection -State Listen -LocalPort $p -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
}

if ($Stop) {
  Stop-Port 4173
  Stop-Port 8080
  Get-Process mysqld -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
  Write-Host '已停止数据库 / 后端 / 前端' -ForegroundColor Yellow
  return
}

# ---------- 数据库 ----------
if (-not (Test-Port 3306)) {
  if (-not (Test-Path (Join-Path $dd 'mysql'))) {
    Write-Host '[!!] 数据库尚未初始化：请先初始化 runtime\mariadb-data' -ForegroundColor Red
    return
  }
  Start-Process -FilePath $myExe `
    -ArgumentList "--defaults-file=$dd\my.ini", "--datadir=$dd" `
    -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $rt 'mysqld.out.log') `
    -RedirectStandardError (Join-Path $rt 'mysqld.err.log')
  for ($i = 0; $i -lt 20; $i++) { Start-Sleep -Milliseconds 800; if (Test-Port 3306) { break } }
  if (Test-Port 3306) { Write-Host '[ok] 数据库已启动 3306' -ForegroundColor Green }
  else { Write-Host '[!!] 数据库启动失败，看 runtime\mysqld.err.log' -ForegroundColor Red; return }
} else {
  Write-Host '[--] 数据库已在运行 3306' -ForegroundColor DarkGray
}

# ---------- 后端 ----------
if (-not (Test-Port 8080)) {
  $jar = Join-Path $be 'target\wcs-1.0.0.jar'
  if (-not (Test-Path $lib)) {
    # 本机没有 Maven 仓库，从预构建 fat jar 中抽出依赖，直接用已编译的 target\classes 运行
    New-Item -ItemType Directory -Force -Path $lib | Out-Null
    $tmp = Join-Path $rt '_beltmp'
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    Push-Location $tmp
    & "$env:JAVA_HOME\bin\jar.exe" xf $jar 'BOOT-INF/lib'
    Pop-Location
    Get-ChildItem (Join-Path $tmp 'BOOT-INF\lib') -Filter *.jar |
      ForEach-Object { Move-Item $_.FullName (Join-Path $lib $_.Name) -Force }
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
  }

  $classes = Join-Path $be 'target\classes'
  if (Test-Path (Join-Path $classes 'com\qingcang\wcs\WcsApplication.class')) {
    Start-Process -FilePath $javaExe `
      -ArgumentList '-Dfile.encoding=UTF-8', '-Dspring.devtools.restart.enabled=false', '-cp', "$classes;$lib\*", 'com.qingcang.wcs.WcsApplication' `
      -WorkingDirectory $be -WindowStyle Hidden `
      -RedirectStandardOutput (Join-Path $rt 'backend.out.log') `
      -RedirectStandardError (Join-Path $rt 'backend.err.log')
  } else {
    Start-Process -FilePath $javaExe -ArgumentList '-Dfile.encoding=UTF-8', '-jar', $jar `
      -WorkingDirectory $be -WindowStyle Hidden `
      -RedirectStandardOutput (Join-Path $rt 'backend.out.log') `
      -RedirectStandardError (Join-Path $rt 'backend.err.log')
  }
  Write-Host '[...] 后端启动中（约 15 秒）' -ForegroundColor DarkGray
  for ($i = 0; $i -lt 60; $i++) { Start-Sleep -Seconds 2; if (Test-Port 8080) { break } }
  if (Test-Port 8080) { Write-Host '[ok] 后端已启动 8080' -ForegroundColor Green }
  else { Write-Host '[!!] 后端启动失败，看 runtime\backend.out.log' -ForegroundColor Red }
} else {
  Write-Host '[--] 后端已在运行 8080' -ForegroundColor DarkGray
}

# ---------- 前端 ----------
if (-not (Test-Port 4173)) {
  if (-not (Test-Path (Join-Path $fe 'node_modules'))) {
    Write-Host '[...] 前端依赖缺失，首次需 npm install' -ForegroundColor DarkGray
    & "$env:NODE_HOME\npm.cmd" install --registry=https://registry.npmmirror.com --no-audit --no-fund --prefix $fe
  }
  Start-Process -FilePath $nodeExe `
    -ArgumentList 'node_modules\vite\bin\vite.js', '--host', '0.0.0.0', '--port', '4173', '--strictPort' `
    -WorkingDirectory $fe -WindowStyle Hidden `
    -RedirectStandardOutput (Join-Path $rt 'frontend.out.log') `
    -RedirectStandardError (Join-Path $rt 'frontend.err.log')
  for ($i = 0; $i -lt 45; $i++) { Start-Sleep -Seconds 2; if (Test-Port 4173) { break } }
  if (Test-Port 4173) { Write-Host '[ok] 前端已启动 4173（监听 0.0.0.0）' -ForegroundColor Green }
  else { Write-Host '[!!] 前端启动失败，看 runtime\frontend.out.log' -ForegroundColor Red }
} else {
  Write-Host '[--] 前端已在运行 4173' -ForegroundColor DarkGray
}

$ip = (Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
  Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' } |
  Select-Object -First 1).IPAddress

Write-Host ''
Write-Host '访问地址' -ForegroundColor Cyan
Write-Host ("  本机   http://localhost:4173") -ForegroundColor Cyan
if ($ip) { Write-Host ("  局域网 http://{0}:4173" -f $ip) -ForegroundColor Yellow }
Write-Host '  账号 admin / 密码 quic@2025' -ForegroundColor DarkGray
Write-Host '  接口 http://localhost:8080/api/v1/warehouses' -ForegroundColor DarkGray
Write-Host '停止服务：.\启动调试.ps1 -Stop' -ForegroundColor DarkGray
