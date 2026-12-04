param(
    [string]$GatewayUrl = 'http://127.0.0.1:8080',
    [string]$Password = 'Perf123456',
    [int]$UserCount = 300,
    [string]$MysqlExe = ''
)

$ErrorActionPreference = 'Stop'

function Resolve-CliTool {
    param([string]$Explicit, [string]$EnvVarName, [string[]]$CommandNames, [string]$Label)
    if ($Explicit) {
        if (Test-Path $Explicit) { return $Explicit }
        throw "指定的 $Label 路径不存在：$Explicit"
    }
    $fromEnv = [Environment]::GetEnvironmentVariable($EnvVarName)
    if ($fromEnv -and (Test-Path $fromEnv)) { return $fromEnv }
    foreach ($name in $CommandNames) {
        $cmd = Get-Command $name -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cmd -and $cmd.Source) { return $cmd.Source }
    }
    throw "未找到 $Label，请将其加入 PATH 或通过环境变量 $EnvVarName / 参数显式指定"
}

$MysqlExe = Resolve-CliTool -Explicit $MysqlExe -EnvVarName 'MYSQL_EXE' -CommandNames @('mysql.exe', 'mysql') -Label 'MySQL 客户端 (mysql)'

$perfRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $perfRoot
$localConfigPath = Join-Path $repoRoot 'user-service\src\main\resources\application-local.yaml'
$seedTemplatePath = Join-Path $perfRoot 'sql\seed_perf_data.sql'
$dataDir = Join-Path $perfRoot 'data'

if (-not (Test-Path $localConfigPath)) {
    throw "未找到本机数据库配置文件：$localConfigPath"
}
if (-not (Test-Path $dataDir)) {
    New-Item -ItemType Directory -Path $dataDir | Out-Null
}

# 1. 确保首个压测账号存在并通过网关生成合规 BCrypt(10) 密码摘要
$seedPhone = '19900000001'
try {
    $regBody = @{
        phone    = $seedPhone
        password = $Password
        nickname = '压测用户001'
    } | ConvertTo-Json -Compress
    $null = Invoke-RestMethod -Method Post -Uri "$GatewayUrl/api/users" -ContentType 'application/json; charset=utf-8' -Body $regBody
    Write-Host "已注册基准账号 $seedPhone 用于获取 BCrypt 摘要"
} catch {
    # 已存在时返回 409，随后直接复用库内摘要或登录确认密码
    Write-Host "基准账号 $seedPhone 已存在或跳过注册，继续读取密码摘要"
}

$cfg = Get-Content $localConfigPath -Encoding UTF8 -Raw
$dbUser = if ($cfg -match '(?m)^\s*username:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { 'root' }
$dbPass = if ($cfg -match '(?m)^\s*password:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { '' }

$env:MYSQL_PWD = $dbPass
$tmpSql = [System.IO.Path]::GetTempFileName()
try {
    $bcryptHash = (& $MysqlExe --default-character-set=utf8mb4 -N -s -h 127.0.0.1 -u $dbUser -D sports_venue_user_db -e "SELECT password_hash FROM user_account WHERE phone = '$seedPhone' LIMIT 1;").Trim()
    if (-not $bcryptHash -or -not $bcryptHash.StartsWith('$2')) {
        throw "未能在 user_account 中获取到有效的 BCrypt 密码摘要"
    }

    $rawSql = Get-Content $seedTemplatePath -Encoding UTF8 -Raw
    $renderedSql = $rawSql.Replace('__PERF_BCRYPT_HASH__', $bcryptHash)
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($tmpSql, $renderedSql, $utf8NoBom)

    cmd /c """$MysqlExe"" --default-character-set=utf8mb4 -h 127.0.0.1 -u $dbUser < ""$tmpSql"""
    if ($LASTEXITCODE -ne 0) {
        throw "执行压测基础数据初始化 SQL 失败，退出码：$LASTEXITCODE"
    }

    $counts = & $MysqlExe --default-character-set=utf8mb4 -N -s -h 127.0.0.1 -u $dbUser -e "SELECT (SELECT COUNT(*) FROM sports_venue_user_db.user_account WHERE phone BETWEEN '19900000001' AND '19900000300'), (SELECT COUNT(*) FROM sports_venue_venue_db.merchant WHERE merchant_id = 900000000000010001 AND merchant_status = 'ACTIVE'), (SELECT COUNT(*) FROM sports_venue_venue_db.venue WHERE venue_id = 900000000000020001 AND venue_status = 'OPEN' AND review_status = 'APPROVED'), (SELECT COUNT(*) FROM sports_venue_venue_db.court WHERE venue_id = 900000000000020001 AND court_status = 'ACTIVE');"
    Write-Host ("数据库压测底座校验（users / merchant / venue / courts）：{0}" -f ($counts -join ' '))
} finally {
    Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    Remove-Item $tmpSql -ErrorAction SilentlyContinue
}

# 2. 批量登录并生成 tokens.csv
& (Join-Path $PSScriptRoot 'refresh-tokens.ps1') -GatewayUrl $GatewayUrl -Password $Password -UserCount $UserCount

# 3. 生成场馆日期 CSV、分散压测 slots.csv（320 个不冲突羽毛球时段）及单用户并发测试 single-user-slots.csv
$tz = [System.TimeZoneInfo]::FindSystemTimeZoneById('China Standard Time')
$shanghaiNow = [System.TimeZoneInfo]::ConvertTimeFromUtc([DateTime]::UtcNow, $tz)
$tomorrowLocal = $shanghaiNow.Date.AddDays(1)

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

# availability-dates.csv（未来 6 天，用于余量查询随机日期）
$dateRows = New-Object System.Collections.Generic.List[string]
$dateRows.Add('businessDate')
for ($d = 0; $d -lt 6; $d++) {
    $dateRows.Add($tomorrowLocal.AddDays($d).ToString('yyyy-MM-dd'))
}
[System.IO.File]::WriteAllLines((Join-Path $dataDir 'availability-dates.csv'), $dateRows, $utf8NoBom)

# slots.csv（避开 tomorrowLocal，使用 tomorrow+1 .. tomorrow+4，16 片羽毛球场 × 每日 5 个时段 × 4 天 = 320 个互不重叠时段）
$slotRows = New-Object System.Collections.Generic.List[string]
$slotRows.Add('venueId,courtId,businessDate,slotStartAtUtc,expectedTotalAmount')
$localHours = @(9, 10, 14, 18, 20)
for ($dayOffset = 1; $dayOffset -le 4; $dayOffset++) {
    $bizDate = $tomorrowLocal.AddDays($dayOffset)
    $bizDateStr = $bizDate.ToString('yyyy-MM-dd')
    for ($c = 1; $c -le 16; $c++) {
        $courtId = (900000000000030000 + $c).ToString()
        foreach ($hr in $localHours) {
            $localStart = $bizDate.AddHours($hr)
            $utcStartStr = $localStart.AddHours(-8).ToString('yyyy-MM-ddTHH:mm:ssZ')
            $price = if ($hr -lt 18) { '60.00' } else { '80.00' }
            $slotRows.Add(("900000000000020001,{0},{1},{2},{3}" -f $courtId, $bizDateStr, $utcStartStr, $price))
        }
    }
}
[System.IO.File]::WriteAllLines((Join-Path $dataDir 'slots.csv'), $slotRows, $utf8NoBom)

# single-user-slots.csv（用于 P0-3 子用例 C：单用户并发抢 20 个不同空闲时段，使用 tomorrow+5）
$singleRows = New-Object System.Collections.Generic.List[string]
$singleRows.Add('venueId,courtId,businessDate,slotStartAtUtc,expectedTotalAmount')
$singleBizDate = $tomorrowLocal.AddDays(5)
$singleBizDateStr = $singleBizDate.ToString('yyyy-MM-dd')
$singleUtcStr = $singleBizDate.AddHours(10).AddHours(-8).ToString('yyyy-MM-ddTHH:mm:ssZ')
for ($c = 1; $c -le 20; $c++) {
    $courtId = (900000000000030000 + $c).ToString()
    $price = if ($c -le 16) { '60.00' } else { '120.00' }
    $singleRows.Add(("900000000000020001,{0},{1},{2},{3}" -f $courtId, $singleBizDateStr, $singleUtcStr, $price))
}
[System.IO.File]::WriteAllLines((Join-Path $dataDir 'single-user-slots.csv'), $singleRows, $utf8NoBom)

Write-Host ("CSV 生成完成：availability-dates={0} 天, slots={1} 条, single-user-slots={2} 条，热点争抢推荐日期={3}" -f ($dateRows.Count - 1), ($slotRows.Count - 1), ($singleRows.Count - 1), $tomorrowLocal.ToString('yyyy-MM-dd'))

# 4. 冒烟验证：用第 1 个压测用户 Token 查询场馆可预约时间片
$firstTokenLine = (Get-Content (Join-Path $dataDir 'tokens.csv'))[1]
$firstToken = ($firstTokenLine -split ',')[2]
$availUrl = "$GatewayUrl/api/venues/900000000000020001/availability?businessDate=$($tomorrowLocal.ToString('yyyy-MM-dd'))"
$availResp = Invoke-RestMethod -Method Get -Uri $availUrl -Headers @{ Authorization = "Bearer $firstToken" }
if ($availResp.code -ne 'SUCCESS' -or -not $availResp.data.isOpen) {
    throw "冒烟验证失败：GET $availUrl 返回 code=$($availResp.code), isOpen=$($availResp.data.isOpen)"
}
Write-Host ("冒烟验证成功：场馆={0}，可用场地数={1}，首场首片价格={2}" -f $availResp.data.venueName, $availResp.data.courts.Count, $availResp.data.courts[0].slots[0].unitAmount)
