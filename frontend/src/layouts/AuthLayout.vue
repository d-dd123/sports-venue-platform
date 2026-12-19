<script setup lang="ts">
import AppToastHost from '@/components/ui/AppToastHost.vue';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { appEnv } from '@/config/env';
import { providePortalTheme } from '@/domain/portalTheme';
import { HERO_DAYLIGHT_PHOTO } from '@/domain/venueMedia';

providePortalTheme('consumer');

const brandName = appEnv.appTitle === '运动场馆预约与运营管理系统' ? '星动场' : appEnv.appTitle;

defineProps<{
  heading: string;
  subheading: string;
}>();
</script>

<template>
  <div
    class="ui-v2 ui-v2-pc-shell min-h-screen flex flex-col bg-surface-subtle text-ink"
    data-portal="consumer"
  >
    <!-- Minimal Daylight Top Bar (64px) -->
    <header class="h-16 border-b border-border-subtle bg-surface shrink-0">
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between px-8">
        <BrandMarkV2 />
        <span class="text-xs font-medium text-ink-muted">
          城市运动场馆在线预约与运营管理平台
        </span>
      </div>
    </header>

    <!-- Pure Daylight Architectural Split Canvas (12 cols, fits 1440x900 & 1280x800 cleanly) -->
    <main class="mx-auto flex w-full max-w-[1160px] flex-1 items-center px-8 py-6">
      <div class="grid w-full grid-cols-12 items-center gap-12">
        <!-- Left 7 Cols: Daylight Architectural Photography + Factual Product Specs -->
        <section class="col-span-7 flex flex-col gap-5" aria-label="平台概览">
          <div class="overflow-hidden rounded-overlay border border-border-subtle bg-surface">
            <img
              :src="HERO_DAYLIGHT_PHOTO"
              alt="自然采光现代室内综合运动场馆实景"
              class="aspect-[16/9] max-h-[340px] w-full object-cover object-center"
            />
          </div>

          <div class="space-y-2.5">
            <h1 class="text-[30px] font-semibold tracking-[-0.02em] leading-[1.25] text-ink">
              真实档期，按小时选场
            </h1>
            <p class="max-w-[54ch] text-[15px] leading-[1.6] text-ink-secondary">
              {{ brandName }}连接城市室内外运动场馆与运动者，透明展示逐小时分时报价与场地空闲状态，在线锁定连续时段并即时跟踪预约状态。
            </p>
          </div>

          <dl class="grid grid-cols-3 gap-6 border-t border-border-subtle pt-4">
            <div>
              <dt class="text-xs font-medium text-ink-muted">今起可查看档期</dt>
              <dd class="mt-1 text-base font-semibold text-ink num-tabular">30 天</dd>
              <dd class="mt-0.5 text-xs text-ink-muted">含今日及未来 29 天内</dd>
            </div>
            <div>
              <dt class="text-xs font-medium text-ink-muted">在线开放锁场</dt>
              <dd class="mt-1 text-base font-semibold text-ink num-tabular">未来 7 天 · 连选 4 小时</dd>
              <dd class="mt-0.5 text-xs text-ink-muted">同一场地 60 分钟整点连约</dd>
            </div>
            <div>
              <dt class="text-xs font-medium text-ink-muted">锁场支付与退改</dt>
              <dd class="mt-1 text-base font-semibold text-ink num-tabular">15 分钟 · 开场前 2 小时</dd>
              <dd class="mt-0.5 text-xs text-ink-muted">15 分钟支付保障，2 小时前免费退</dd>
            </div>
          </dl>
        </section>

        <!-- Right 5 Cols: Crisp Elevated White Auth Surface -->
        <section class="col-span-5" aria-label="账号认证表单">
          <div class="rounded-overlay border border-border-subtle bg-surface p-8">
            <div class="mb-6">
              <h2 class="text-[22px] font-semibold tracking-[-0.015em] leading-[1.35] text-ink">
                {{ heading }}
              </h2>
              <p class="mt-1.5 text-sm leading-[1.55] text-ink-muted">
                {{ subheading }}
              </p>
            </div>

            <slot />
          </div>
        </section>
      </div>
    </main>

    <!-- Quiet Architectural Footer -->
    <footer class="border-t border-border-subtle bg-surface py-3.5 shrink-0">
      <div class="mx-auto flex max-w-[1280px] items-center justify-between px-8 text-xs text-ink-muted">
        <span>{{ brandName }} · 专业运动场馆发现、排期与预约平台</span>
        <span>支持羽毛球、篮球、足球、网球、乒乓球、游泳与综合训练馆</span>
      </div>
    </footer>

    <AppToastHost />
  </div>
</template>
