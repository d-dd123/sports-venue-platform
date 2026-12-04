param(
    [string]$JmeterBat = '',
    [string]$MysqlExe = '',
    [string]$GatewayUrl = 'http://127.0.0.1:8080',
    [string]$TargetDate = ''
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

$JmeterBat = Resolve-CliTool -Explicit $JmeterBat -EnvVarName 'JMETER_BAT' -CommandNames @('jmeter.bat', 'jmeter') -Label 'Apache JMeter (jmeter)'
$MysqlExe = Resolve-CliTool -Explicit $MysqlExe -EnvVarName 'MYSQL_EXE' -CommandNames @('mysql.exe', 'mysql') -Label 'MySQL 客户端 (mysql)'

$perfRoot = Split-Path -Parent $PSScriptRoot
$repoRoot = Split-Path -Parent $perfRoot
$jmxDir = Join-Path $perfRoot 'jmx'
$resultsDir = Join-Path $perfRoot 'results'
$dataDir = Join-Path $perfRoot 'data'
$localConfigPath = Join-Path $repoRoot 'user-service\src\main\resources\application-local.yaml'

if (-not (Test-Path $resultsDir)) { New-Item -ItemType Directory -Path $resultsDir | Out-Null }

if (-not $TargetDate) {
    $tz = [System.TimeZoneInfo]::FindSystemTimeZoneById('China Standard Time')
    $shanghaiNow = [System.TimeZoneInfo]::ConvertTimeFromUtc([DateTime]::UtcNow, $tz)
    $TargetDate = $shanghaiNow.Date.AddDays(1).ToString('yyyy-MM-dd')
}
$FutureDate = ([DateTime]::ParseExact($TargetDate, 'yyyy-MM-dd', $null)).AddDays(1).ToString('yyyy-MM-dd')

$cfg = Get-Content $localConfigPath -Encoding UTF8 -Raw
$dbUser = if ($cfg -match '(?m)^\s*username:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { 'root' }
$dbPass = if ($cfg -match '(?m)^\s*password:\s*(.+)$') { $Matches[1].Trim().Trim('"').Trim("'") } else { '' }

function Invoke-MySql {
    param([string]$Sql)
    $env:MYSQL_PWD = $dbPass
    try {
        & $MysqlExe --default-character-set=utf8mb4 -N -s -h 127.0.0.1 -u $dbUser -e $Sql
    } finally {
        Remove-Item Env:\MYSQL_PWD -ErrorAction SilentlyContinue
    }
}

function Invoke-JMeterCase {
    param(
        [string]$Name,
        [string]$JmxFile,
        [string]$JtlName,
        [string[]]$Props = @()
    )
    Write-Host "`n==================== [$Name] ====================" -ForegroundColor Cyan
    $jtlPath = Join-Path $resultsDir $JtlName
    if (Test-Path $jtlPath) { Remove-Item $jtlPath -Force }
    $logPath = Join-Path $resultsDir ($JtlName -replace '\.jtl$', '.jmeter.log')
    if (Test-Path $logPath) { Remove-Item $logPath -Force }

    Push-Location $jmxDir
    try {
        $allArgs = @('-n', '-t', $JmxFile, '-l', $jtlPath, '-j', $logPath) + $Props
        $null = & $JmeterBat @allArgs
        if ($LASTEXITCODE -ne 0) {
            throw "JMeter 执行 $Name 失败，退出码：$LASTEXITCODE"
        }
    } finally {
        Pop-Location
    }

    $rows = Import-Csv $jtlPath
    $dist = $rows | Group-Object responseCode | Sort-Object Name | ForEach-Object { "$($_.Name)=$($_.Count)" }
    Write-Host ("JMeter 总样本={0}，HTTP状态码分布：{1}" -f $rows.Count, ($dist -join ', '))
    $err5xx = $rows | Where-Object { $_.responseCode -match '^5' -or $_.responseCode -eq 'Non HTTP response code: java.net.SocketTimeoutException' }
    if ($err5xx) {
        $samples = ($err5xx | Select-Object -First 3 | ForEach-Object { "$($_.responseCode):$($_.responseMessage)" }) -join ' | '
        Write-Warning ("发现异常响应样本数={0}，示例：{1}" -f $err5xx.Count, $samples)
    }
}

function Reset-PerfState {
    $null = powershell -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'reset-perf-bookings.ps1') -MysqlExe $MysqlExe
}

function New-PerfBooking {
    param(
        [string]$Token,
        [string]$CourtId,
        [string]$BizDate,
        [string]$UtcStart
    )
    $headers = @{
        Authorization     = "Bearer $Token"
        'Idempotency-Key' = [Guid]::NewGuid().ToString()
    }
    $body = @{
        venueId             = '900000000000020001'
        courtId             = $CourtId
        businessDate        = $BizDate
        slotStartAtUtcList  = @($UtcStart)
        expectedTotalAmount = 60.00
    } | ConvertTo-Json -Compress
    $resp = Invoke-RestMethod -Method Post -Uri "$GatewayUrl/api/bookings" -Headers $headers -ContentType 'application/json; charset=utf-8' -Body $body
    if (-not $resp.data.bookingId -or -not $resp.data.orderId) {
        throw "准备前置预约失败：$($resp | ConvertTo-Json -Compress)"
    }
    return $resp.data
}

function Wait-BookingConverged {
    param(
        [string]$BookingId,
        [string[]]$TargetStatuses,
        [int]$MaxWaitMs = 12000
    )
    $elapsed = 0
    while ($elapsed -lt $MaxWaitMs) {
        $status = (Invoke-MySql "SELECT booking_status FROM sports_venue_booking_db.booking WHERE booking_id = $BookingId;").Trim()
        if ($TargetStatuses -contains $status) {
            return $status
        }
        Start-Sleep -Milliseconds 400
        $elapsed += 400
    }
    return (Invoke-MySql "SELECT booking_status FROM sports_venue_booking_db.booking WHERE booking_id = $BookingId;").Trim()
}

$firstLine = (Get-Content (Join-Path $dataDir 'tokens.csv'))[1]
$firstParts = $firstLine -split ','
$firstUserId = $firstParts[0]
$firstToken = $firstParts[2]

Reset-PerfState

# 1. P0-3A: 100 threads same slot
Invoke-JMeterCase -Name 'P0-3A 同场地同片 100 线程瞬间争抢' -JmxFile 'p0-3-booking-hotspot-race.jmx' -JtlName 'p0-3a.jtl' -Props @("-JtargetDate=$TargetDate", '-JraceThreads=100')
$db3a = Invoke-MySql "SELECT CONCAT('occupancy=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE court_id = 900000000000030001), ', booking=', (SELECT COUNT(*) FROM sports_venue_booking_db.booking WHERE venue_id = 900000000000020001), ', orders=', (SELECT COUNT(*) FROM sports_venue_order_db.orders WHERE venue_id = 900000000000020001));"
Write-Host "MySQL 核对: $db3a"
Reset-PerfState

# 2. P0-3B: 100 threads overlapping slots
Invoke-JMeterCase -Name 'P0-3B 交叉连片 100 线程争抢' -JmxFile 'p0-3b-booking-overlap-race.jmx' -JtlName 'p0-3b.jtl' -Props @("-JtargetDate=$TargetDate")
$db3b = Invoke-MySql "SELECT CONCAT('occupancy=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE court_id = 900000000000030002), ', distinctBookingsInOcc=', (SELECT COUNT(DISTINCT booking_id) FROM sports_venue_booking_db.occupancy_slot WHERE court_id = 900000000000030002), ', booking=', (SELECT COUNT(*) FROM sports_venue_booking_db.booking WHERE venue_id = 900000000000020001), ', orders=', (SELECT COUNT(*) FROM sports_venue_order_db.orders WHERE venue_id = 900000000000020001));"
Write-Host "MySQL 核对: $db3b"
Reset-PerfState

# 3. P0-3C: Single user 20 threads distinct free slots
Invoke-JMeterCase -Name 'P0-3C 同用户并发 20 笔不同空闲片（限未支付 1 笔防击穿）' -JmxFile 'p0-3c-single-user-unpaid-limit.jmx' -JtlName 'p0-3c.jtl'
$db3c = Invoke-MySql "SELECT CONCAT('bookingTotal=', (SELECT COUNT(*) FROM sports_venue_booking_db.booking WHERE user_id = $firstUserId AND venue_id = 900000000000020001), ', occupancyTotal=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE court_id BETWEEN 900000000000030001 AND 900000000000030020), ', ordersTotal=', (SELECT COUNT(*) FROM sports_venue_order_db.orders WHERE user_id = $firstUserId AND venue_id = 900000000000020001));"
Write-Host "MySQL 核对: $db3c"
Reset-PerfState

# 4. C-1: Same Idempotency-Key 20-thread replay
$idemKey = 'perf-c1-' + [Guid]::NewGuid().ToString()
Invoke-JMeterCase -Name 'C-1 同 Idempotency-Key 20 线程并发重放' -JmxFile 'c1-booking-idempotency-replay.jmx' -JtlName 'c1.jtl' -Props @("-JtargetDate=$TargetDate", "-JidemKey=$idemKey")
$dbc1 = Invoke-MySql "SELECT CONCAT('booking=', (SELECT COUNT(*) FROM sports_venue_booking_db.booking WHERE venue_id = 900000000000020001), ', occupancy=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE court_id = 900000000000030003), ', orders=', (SELECT COUNT(*) FROM sports_venue_order_db.orders WHERE venue_id = 900000000000020001));"
Write-Host "MySQL 核对: $dbc1"
Reset-PerfState

# 5. C-2: 20 threads concurrent pay same order
$b2 = New-PerfBooking -Token $firstToken -CourtId '900000000000030004' -BizDate $TargetDate -UtcStart "${TargetDate}T03:00:00Z"
Invoke-JMeterCase -Name 'C-2 同订单 20 线程并发支付（防重复扣款）' -JmxFile 'c2-order-concurrent-pay.jmx' -JtlName 'c2.jtl' -Props @("-JorderId=$($b2.orderId)", '-JorderAmount=60.00', "-JaccessToken=$firstToken")
$b2Status = Wait-BookingConverged -BookingId $b2.bookingId -TargetStatuses @('CONFIRMED')
$dbc2 = Invoke-MySql "SELECT CONCAT('orderStatus=', (SELECT order_status FROM sports_venue_order_db.orders WHERE order_id = $($b2.orderId)), ', succeededPayments=', (SELECT COUNT(*) FROM sports_venue_order_db.payment_record WHERE order_id = $($b2.orderId) AND payment_status = 'SUCCEEDED'), ', totalPayments=', (SELECT COUNT(*) FROM sports_venue_order_db.payment_record WHERE order_id = $($b2.orderId)), ', bookingStatus=$b2Status, occStatus=', IFNULL((SELECT occupancy_status FROM sports_venue_booking_db.occupancy_slot WHERE booking_id = $($b2.bookingId) LIMIT 1), 'NONE'));"
Write-Host "MySQL 核对: $dbc2"
Reset-PerfState

# 6. C-3: 10 pay vs 10 cancel race
$b3 = New-PerfBooking -Token $firstToken -CourtId '900000000000030005' -BizDate $TargetDate -UtcStart "${TargetDate}T04:00:00Z"
Invoke-JMeterCase -Name 'C-3 支付 vs 未支付取消并发竞态（10 vs 10）' -JmxFile 'c3-order-pay-vs-cancel-race.jmx' -JtlName 'c3.jtl' -Props @("-JorderId=$($b3.orderId)", '-JorderAmount=60.00', "-JaccessToken=$firstToken")
$b3Status = Wait-BookingConverged -BookingId $b3.bookingId -TargetStatuses @('CONFIRMED', 'CANCELLED', 'EXPIRED')
$dbc3 = Invoke-MySql "SELECT CONCAT('orderStatus=', (SELECT order_status FROM sports_venue_order_db.orders WHERE order_id = $($b3.orderId)), ', closeReason=', IFNULL((SELECT close_reason FROM sports_venue_order_db.orders WHERE order_id = $($b3.orderId)), 'NULL'), ', succeededPayments=', (SELECT COUNT(*) FROM sports_venue_order_db.payment_record WHERE order_id = $($b3.orderId) AND payment_status = 'SUCCEEDED'), ', bookingStatus=$b3Status, occupancyCount=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE booking_id = $($b3.bookingId)));"
Write-Host "MySQL 核对: $dbc3"
Reset-PerfState

# 7. C-4: 20 threads concurrent post-payment cancel/refund
$b4 = New-PerfBooking -Token $firstToken -CourtId '900000000000030006' -BizDate $FutureDate -UtcStart "${FutureDate}T04:00:00Z"
$payHeaders = @{ Authorization = "Bearer $firstToken"; 'Idempotency-Key' = [Guid]::NewGuid().ToString() }
$null = Invoke-RestMethod -Method Post -Uri "$GatewayUrl/api/orders/$($b4.orderId)/pay" -Headers $payHeaders -ContentType 'application/json; charset=utf-8' -Body '{"amount":60.00}'
$b4PreStatus = Wait-BookingConverged -BookingId $b4.bookingId -TargetStatuses @('CONFIRMED')
if ($b4PreStatus -ne 'CONFIRMED') { throw "C-4 前置订单支付后预约未收敛为 CONFIRMED，当前=$b4PreStatus" }
Invoke-JMeterCase -Name 'C-4 已支付预约 20 线程并发取消退款（防重复退款）' -JmxFile 'c4-booking-concurrent-refund.jmx' -JtlName 'c4.jtl' -Props @("-JbookingId=$($b4.bookingId)", "-JaccessToken=$firstToken")
$b4PostStatus = Wait-BookingConverged -BookingId $b4.bookingId -TargetStatuses @('CANCELLED')
$dbc4 = Invoke-MySql "SELECT CONCAT('orderStatus=', (SELECT order_status FROM sports_venue_order_db.orders WHERE order_id = $($b4.orderId)), ', refundStatus=', (SELECT refund_status FROM sports_venue_order_db.orders WHERE order_id = $($b4.orderId)), ', succeededRefunds=', (SELECT COUNT(*) FROM sports_venue_order_db.refund_record WHERE order_id = $($b4.orderId) AND refund_status = 'SUCCEEDED'), ', bookingStatus=$b4PostStatus, occupancyCount=', (SELECT COUNT(*) FROM sports_venue_booking_db.occupancy_slot WHERE booking_id = $($b4.bookingId)));"
Write-Host "MySQL 核对: $dbc4"
Reset-PerfState

# 8. C-5: 20 threads concurrent refresh token rotate
$loginResp = Invoke-RestMethod -Method Post -Uri "$GatewayUrl/api/auth/sessions" -ContentType 'application/json; charset=utf-8' -Body '{"phone":"19900000001","password":"Perf123456"}'
$refreshToken = $loginResp.data.tokens.refreshToken
Invoke-JMeterCase -Name 'C-5 Refresh Token 20 线程并发单次轮换' -JmxFile 'c5-refresh-token-concurrent-rotate.jmx' -JtlName 'c5.jtl' -Props @("-JrefreshToken=$refreshToken")

# 收尾刷新 tokens.csv，保证用户后续直接拿去用时所有 Token 均有效
& (Join-Path $PSScriptRoot 'refresh-tokens.ps1') -GatewayUrl $GatewayUrl
