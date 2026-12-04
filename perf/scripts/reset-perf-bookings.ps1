param(
    [string]$MysqlExe = 'E:\develop\MySQL\MySQL Server 8.0\bin\mysql.exe'
)

$ErrorActionPreference = 'Stop'

$perfRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $perfRoot
$localConfigPath = Join-Path $repoRoot 'user-service\src\main\resources\application-local.yaml'
$resetSqlPath = Join-Path $perfRoot 'sql\reset_perf_bookings.sql'

if (-not (Test-Path $localConfigPath)) {
    throw "未找到本机数据库配置文件：$localConfigPath"
}
if (-not (Test-Path $MysqlExe)) {
    throw "未找到 mysql.exe：$MysqlExe"
}

$cfg = Get-Content $localConfigPath -Encoding UTF8 -Raw
$dbUser = if ($cfg -match '(?m)^\s*username:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { 'root' }
$dbPass = if ($cfg -match '(?m)^\s*password:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { '' }

$env:MYSQL_PWD = $dbPass
try {
    cmd /c """$MysqlExe"" --default-character-set=utf8mb4 -h 127.0.0.1 -u $dbUser < ""$resetSqlPath"""
    if ($LASTEXITCODE -ne 0) {
        throw "执行压测预约/订单清理 SQL 失败，退出码：$LASTEXITCODE"
    }
    $verify = & $MysqlExe --default-character-set=utf8mb4 -N -s -h 127.0.0.1 -u $dbUser -e "SELECT (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE court_id BETWEEN 900000000000030001 AND 900000000000030020), (SELECT COUNT(*) FROM sports_venue_booking_db.booking WHERE venue_id = 900000000000020001), (SELECT COUNT(*) FROM sports_venue_order_db.orders WHERE venue_id = 900000000000020001);"
    Write-Host ("清理完成（occupancy_slot / booking / orders 残留数）：{0}" -f ($verify -join ' '))
} finally {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
}
