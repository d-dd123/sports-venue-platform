# 专项优化压测脚本（`perf/`）

本目录仅保留针对后端性能优化项（`I-12` 起）设计的轻量、可复现 JMeter 5.x 基准测试计划；运行时生成的 `data/*.csv`、`results/`、`reports/` 均已被 `.gitignore` 忽略。

## 目录结构

```text
perf/
├── README.md
└── jmx/
    ├── i12-gateway-auth.jmx     # I-12 网关鉴权缓存基准（并发 GET /api/users/me，Keep-Alive）
    ├── i13-read-hotspots.jmx    # I-13 高频读热点基准（50% 可约时间片 + 25% 场馆详情 + 25% 场馆列表）
    └── i14-booking-hotspot.jmx  # I-14 热点抢单基准（多线程抢占同一场地同一时间片，验证零超卖与快速拒绝）
```

## 运行方式

在 `perf/jmx` 目录下执行（可通过 `-J` 覆盖并发数、时长、目标场馆与日期参数）：

```powershell
Set-Location perf\jmx
jmeter -n -t i12-gateway-auth.jmx -l ..\results\i12-run.jtl "-Jthreads=50" "-Jrampup=3" "-Jduration=20"
jmeter -n -t i13-read-hotspots.jmx -l ..\results\i13-run.jtl "-Jthreads=50" "-Jrampup=3" "-Jduration=20" "-JvenueId=<venueId>" "-Jdate1=2026-12-27" "-Jdate2=2026-12-28"
jmeter -n -t i14-booking-hotspot.jmx -l ..\results\i14-run.jtl "-Jthreads=50" "-Jrampup=1" "-Jduration=15" "-JvenueId=<venueId>" "-JcourtId=<courtId>" "-JbusinessDate=2026-12-30" "-JslotStart=2026-12-30T01:00:00Z" "-JexpectedAmount=58.00"
```
