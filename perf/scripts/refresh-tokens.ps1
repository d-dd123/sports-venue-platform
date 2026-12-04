param(
    [string]$GatewayUrl = 'http://127.0.0.1:8080',
    [string]$Password = 'Perf123456',
    [int]$UserCount = 300,
    [int]$BatchSize = 16
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http

$perfRoot = Split-Path -Parent $PSScriptRoot
$dataDir = Join-Path $perfRoot 'data'
if (-not (Test-Path $dataDir)) {
    New-Item -ItemType Directory -Path $dataDir | Out-Null
}
$tokensPath = Join-Path $dataDir 'tokens.csv'

$httpClient = New-Object System.Net.Http.HttpClient
$httpClient.Timeout = [TimeSpan]::FromSeconds(15)

$rows = New-Object System.Collections.Generic.List[string]
$rows.Add('userId,phone,accessToken')

$failed = 0
try {
    for ($start = 1; $start -le $UserCount; $start += $BatchSize) {
        $end = [Math]::Min($start + $BatchSize - 1, $UserCount)
        $tasks = @()
        for ($i = $start; $i -le $end; $i++) {
            $phone = '1990000' + $i.ToString('D4')
            $bodyJson = ('{{"phone":"{0}","password":"{1}"}}' -f $phone, $Password)
            $content = New-Object System.Net.Http.StringContent($bodyJson, [System.Text.Encoding]::UTF8, 'application/json')
            $task = $httpClient.PostAsync("$GatewayUrl/api/auth/sessions", $content)
            $tasks += [PSCustomObject]@{ Index = $i; Phone = $phone; Task = $task; Content = $content }
        }

        $allTask = [System.Threading.Tasks.Task]::WhenAll([System.Threading.Tasks.Task[]]($tasks | ForEach-Object { $_.Task }))
        $null = $allTask.GetAwaiter().GetResult()

        foreach ($entry in $tasks) {
            try {
                $resp = $entry.Task.Result
                $respBody = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
                if (-not $resp.IsSuccessStatusCode) {
                    $failed++
                    Write-Warning "登录失败 phone=$($entry.Phone), status=$([int]$resp.StatusCode)"
                    continue
                }
                $parsed = $respBody | ConvertFrom-Json
                $token = $parsed.data.tokens.accessToken
                if ($parsed.code -ne 'SUCCESS' -or -not $token) {
                    $failed++
                    Write-Warning "登录响应异常 phone=$($entry.Phone), code=$($parsed.code)"
                    continue
                }
                $rows.Add(('{0},{1},{2}' -f $parsed.data.user.userId, $entry.Phone, $token))
            } finally {
                $entry.Content.Dispose()
            }
        }
    }
} finally {
    $httpClient.Dispose()
}

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($tokensPath, $rows, $utf8NoBom)

$tokenCount = $rows.Count - 1
Write-Host ("tokens.csv 已生成：{0}，有效 Token 数：{1}，失败数：{2}" -f $tokensPath, $tokenCount, $failed)
if ($failed -gt 0 -or $tokenCount -lt $UserCount) {
    throw "部分压测账号登录失败，请检查 gateway-service (8080) 与 user-service (8081) 状态"
}
