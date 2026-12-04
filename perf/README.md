# 星动场性能与并发压测套件（`perf/`）

本目录独立于业务代码，包含压测底座 SQL、运维脚本、JMeter 5.x 测试计划与一键并发回归套件（返回项目主页：[README.md](../README.md)）。

## 一、目录结构

```text
perf/
├── README.md
├── data/                              # 运行 prepare-perf-env.ps1 后动态生成（.csv 已 gitignore）
├── jmx/                               # 可直接导入 Apache JMeter 5.x 运行的测试计划
│   ├── p0-1-gateway-auth-baseline.jmx # 网关鉴权穿透基准
│   ├── p0-2-read-hotspots.jmx         # 高频读热点（可约时间片 70% + 场馆发现 30%）
│   ├── p0-3-booking-hotspot-race.jmx  # P0-3A 同场地同片 100 线程瞬间争抢（防超卖）
│   ├── p0-3b-booking-overlap-race.jmx # P0-3B 交叉连片 100 线程争抢（防部分占片）
│   ├── p0-3c-single-user-unpaid-limit.jmx # P0-3C 同用户并发 20 片（防未支付上限击穿）
│   ├── p0-4-booking-dispersed-tps.jmx # 多场地分散建单吞吐（300 笔无冲突写 TPS）
│   ├── c1-booking-idempotency-replay.jmx   # C-1 同 Idempotency-Key 并发重放
│   ├── c2-order-concurrent-pay.jmx         # C-2 同订单并发支付（防重复扣款）
│   ├── c3-order-pay-vs-cancel-race.jmx     # C-3 支付 vs 未支付取消竞态
│   ├── c4-booking-concurrent-refund.jmx    # C-4 已支付预约并发取消退款（防重复退款）
│   └── c5-refresh-token-concurrent-rotate.jmx # C-5 Refresh Token 并发单次轮换
├── scripts/
│   ├── prepare-perf-env.ps1           # 初始化压测账号/场馆并生成 tokens/slots 等 CSV
│   ├── refresh-tokens.ps1             # 一键重新登录并刷新 300 条有效 JWT Token
│   ├── reset-perf-bookings.ps1        # 仅清理压测产生的预约与订单数据
│   └── run-concurrency-suite.ps1      # 一键顺序运行 P0-3A/B/C + C-1～C-5 并核对 MySQL
└── sql/
    ├── seed_perf_data.sql             # 幂等初始化压测账号、商家、场馆与 20 片场地
    └── reset_perf_bookings.sql        # 按压测隔离 ID 清理预约与订单测试记录
```

## 二、压测底座账号与场馆（固定 `9000000000000xxxxx` 隔离 ID）

| 资源 | ID / 账号 | 说明 |
| --- | --- | --- |
| 压测普通用户（300 个） | `19900000001` ～ `19900000300` | 密码统一 `Perf123456`，`USER` 角色，`ACTIVE` |
| 压测商家主账号 | `19900009001`（`user_id=900000000000009001`） | 密码 `Perf123456`，`USER` + `MERCHANT` 角色 |
| 压测商家主体 | `merchant_id=900000000000010001` | 「星动压测体育运营有限公司」，`ACTIVE` |
| 压测标准场馆 | `venue_id=900000000000020001` | 「星动压测综合羽毛球馆」，`APPROVED` + `OPEN`，`Asia/Shanghai` |
| 压测场地（20 片） | `900000000000030001` ～ `900000000000030020` | `01`～`16` 羽毛球（`60`/`80` 元）；`01`～`04` 篮球（`120` 元） |
| 营业排期 | 周一至周日 `08:00` ～ `22:00` | 日间 `60.00` 元，18:00–22:00 `80.00` 元 |

## 三、常用命令

> 脚本默认从系统 `PATH` 自动查找 `mysql` 与 `jmeter`；如果未配置到 `PATH`，可通过环境变量 `MYSQL_EXE` / `JMETER_BAT` 或脚本参数 `-MysqlExe` / `-JmeterBat` 指定实际路径。

1. **首次拉取或跨天后初始化压测数据与 CSV**：
   ```powershell
   powershell -ExecutionPolicy Bypass -File perf\scripts\prepare-perf-env.ps1
   ```
2. **Access Token 30 分钟过期后一键刷新**：
   ```powershell
   powershell -ExecutionPolicy Bypass -File perf\scripts\refresh-tokens.ps1
   ```
3. **一键运行全部 8 组并发正确性回归测试并自动核对 MySQL**：
   ```powershell
   powershell -ExecutionPolicy Bypass -File perf\scripts\run-concurrency-suite.ps1
   ```
4. **单独手动清理压测产生的预约与订单**：
   ```powershell
   powershell -ExecutionPolicy Bypass -File perf\scripts\reset-perf-bookings.ps1
   ```
5. **在 `perf\jmx` 目录下用命令行跑单个压测并生成 HTML 报告**（需在当前目录执行以解析 `../data/*.csv`）：
   ```powershell
   cd perf\jmx
   jmeter -n -t p0-2-read-hotspots.jmx -l ..\results\p0-2.jtl -e -o ..\reports\p0-2
   ```
