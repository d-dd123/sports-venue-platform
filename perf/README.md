# 专项优化压测脚本（`perf/`）

本目录仅保留针对后端性能优化项（`I-12` 起）设计的轻量、可复现 JMeter 5.x 基准测试计划；运行时生成的 `data/*.csv`、`results/`、`reports/` 均已被 `.gitignore` 忽略。

## 目录结构

```text
perf/
├── README.md
└── jmx/
    └── i12-gateway-auth.jmx   # I-12 网关鉴权缓存基准（并发 GET /api/users/me，Keep-Alive）
```

## 运行方式

在 `perf/jmx` 目录下执行（可通过 `-J` 覆盖并发数、时长与 Token CSV 路径）：

```powershell
Set-Location perf\jmx
jmeter -n -t i12-gateway-auth.jmx -l ..\results\i12-run.jtl "-Jthreads=50" "-Jrampup=3" "-Jduration=20"
```
