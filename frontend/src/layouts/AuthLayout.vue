<script setup lang="ts">
import BrandLogo from '@/components/BrandLogo.vue';
import { appEnv } from '@/config/env';

defineProps<{
  heading: string;
  subheading: string;
}>();
</script>

<template>
  <div class="auth-page">
    <aside class="auth-aside">
      <div class="aside-inner">
        <BrandLogo theme="dark" />

        <div class="aside-hero">
          <span class="aside-tag">运动场馆预约服务</span>
          <h1 class="aside-title">{{ appEnv.appTitle }}</h1>
          <p class="aside-desc">
            面向运动用户、场馆商家与平台管理员的一站式服务平台，轻松完成找场馆、订时段与订单管理。
          </p>
        </div>

        <div class="aside-specs">
          <div class="spec-item">
            <span class="spec-label">场馆快速发现</span>
            <span class="spec-value">按运动项目与城市区域浏览已营业场馆、场地及实时价格</span>
          </div>
          <div class="spec-item">
            <span class="spec-label">在线时段预约</span>
            <span class="spec-value">按小时选择连续空闲场地时段，下单后即可在线确认预约</span>
          </div>
          <div class="spec-item">
            <span class="spec-label">订单轻松管理</span>
            <span class="spec-value">随时查看预约详情与历史订单状态，出行安排一目了然</span>
          </div>
        </div>
      </div>

      <div class="aside-footer">
        <span class="mono-text">{{ appEnv.appTitle }}</span>
      </div>
    </aside>

    <main class="auth-main">
      <div class="auth-mobile-brand">
        <BrandLogo theme="light" />
      </div>

      <div class="auth-form-container">
        <div class="auth-header">
          <h2 class="auth-title">{{ heading }}</h2>
          <p class="auth-subtitle">{{ subheading }}</p>
        </div>

        <slot />
      </div>

      <footer class="auth-footer">
        <span>{{ appEnv.appTitle }}</span>
      </footer>
    </main>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 420px 1fr;
  background-color: var(--svp-bg-card);
}

.auth-aside {
  background-color: var(--svp-bg-sidebar);
  color: var(--svp-text-inverse);
  padding: 36px 36px 28px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  border-right: 1px solid var(--svp-sidebar-border);
  /* 细腻的建筑网格底纹，克制无渐变 */
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.03) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.03) 1px, transparent 1px);
  background-size: 28px 28px;
}

.aside-inner {
  display: flex;
  flex-direction: column;
  gap: 40px;
}

.aside-hero {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.aside-tag {
  display: inline-block;
  align-self: flex-start;
  padding: 3px 9px;
  font-size: 11px;
  font-family: var(--svp-font-mono);
  color: #93c5fd;
  background-color: rgba(59, 130, 246, 0.14);
  border: 1px solid rgba(59, 130, 246, 0.28);
  border-radius: var(--svp-radius-sm);
}

.aside-title {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  line-height: 1.35;
  color: #ffffff;
}

.aside-desc {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.65;
  color: #94a3b8;
}

.aside-specs {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding-top: 24px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
}

.spec-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.spec-label {
  font-size: 12.5px;
  font-weight: 600;
  color: #e2e8f0;
}

.spec-value {
  font-size: 12.5px;
  color: #94a3b8;
  line-height: 1.5;
}

.aside-footer {
  font-size: 12px;
  color: #64748b;
  padding-top: 20px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
}

.auth-main {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-items: center;
  padding: 32px 24px 24px;
  background-color: var(--svp-bg-page);
}

.auth-mobile-brand {
  display: none;
  width: 100%;
  max-width: 420px;
  margin-bottom: 16px;
}

.auth-form-container {
  width: 100%;
  max-width: 420px;
  margin: auto 0;
  background-color: var(--svp-bg-card);
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-lg);
  box-shadow: var(--svp-shadow-sm);
  padding: 32px;
}

.auth-header {
  margin-bottom: 24px;
}

.auth-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.auth-subtitle {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.auth-footer {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 24px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

@media (max-width: 900px) {
  .auth-page {
    grid-template-columns: 1fr;
  }

  .auth-aside {
    display: none;
  }

  .auth-mobile-brand {
    display: block;
  }
}
</style>
