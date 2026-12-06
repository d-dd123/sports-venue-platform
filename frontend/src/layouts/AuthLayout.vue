<script setup lang="ts">
import BrandLogo from '@/components/BrandLogo.vue';
import heroArenaImg from '@/assets/sports/hero-arena.jpg';

defineProps<{
  heading: string;
  subheading: string;
}>();
</script>

<template>
  <div class="auth-page">
    <aside class="auth-aside">
      <img :src="heroArenaImg" alt="现代室内篮球运动场馆" class="aside-bg-img" />
      <div class="aside-overlay" aria-hidden="true" />

      <div class="aside-inner">
        <BrandLogo theme="dark" />

        <div class="aside-hero">
          <h1 class="aside-title">随时开场，<br />把时间留给运动本身</h1>
          <p class="aside-desc">
            星动场连接城市运动场馆与运动者，提供真实空闲时段、透明分时报价与在线锁场结算。
          </p>
        </div>

        <div class="aside-highlights">
          <div class="highlight-item">
            <span class="highlight-index mono-text">01</span>
            <span>覆盖羽毛球、篮球、足球、网球、乒乓球、游泳与综合训练馆</span>
          </div>
          <div class="highlight-item">
            <span class="highlight-index mono-text">02</span>
            <span>实时查看未来 30 天排期与每小时明细价格</span>
          </div>
          <div class="highlight-item">
            <span class="highlight-index mono-text">03</span>
            <span>连续锁场、线上支付与行程变更一站完成</span>
          </div>
        </div>
      </div>

      <div class="aside-footer">
        <span>星动场 · 运动场馆在线预约平台</span>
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
        <span>星动场 · 专业运动场馆发现与预约</span>
      </footer>
    </main>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 480px 1fr;
  background-color: var(--svp-bg-page);
}

.auth-aside {
  position: relative;
  overflow: hidden;
  background-color: var(--svp-ink);
  color: var(--svp-text-inverse);
  padding: 40px 40px 32px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.aside-bg-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0.45;
}

.aside-overlay {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(18, 21, 20, 0.56) 0%,
    rgba(18, 21, 20, 0.8) 55%,
    rgba(18, 21, 20, 0.96) 100%
  );
}

.aside-inner,
.aside-footer {
  position: relative;
  z-index: 2;
}

.aside-inner {
  display: flex;
  flex-direction: column;
  gap: 48px;
}

.aside-hero {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.aside-title {
  margin: 0;
  font-size: 32px;
  font-weight: 700;
  line-height: 1.25;
  letter-spacing: -0.02em;
  color: var(--svp-text-inverse);
}

.aside-desc {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: rgba(244, 246, 245, 0.78);
}

.aside-highlights {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding-top: 24px;
  border-top: 1px solid rgba(255, 255, 255, 0.12);
}

.highlight-item {
  display: flex;
  align-items: baseline;
  gap: 12px;
  font-size: 13px;
  line-height: 1.6;
  color: rgba(244, 246, 245, 0.86);
}

.highlight-index {
  font-size: 12px;
  font-weight: 500;
  color: #6ee7b7;
  flex-shrink: 0;
}

.aside-footer {
  font-size: 12px;
  color: rgba(244, 246, 245, 0.56);
}

.auth-main {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-items: center;
  padding: 36px 24px 24px;
  background-color: var(--svp-bg-page);
}

.auth-mobile-brand {
  display: none;
  width: 100%;
  max-width: 432px;
  margin-bottom: 16px;
}

.auth-form-container {
  width: 100%;
  max-width: 432px;
  margin: auto 0;
  background-color: var(--svp-bg-card);
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-xl);
  box-shadow: var(--svp-shadow-sm);
  padding: 32px;
}

.auth-header {
  margin-bottom: 24px;
}

.auth-title {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  color: var(--svp-ink);
  line-height: 1.25;
}

.auth-subtitle {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
  text-wrap: balance;
}

.auth-footer {
  margin-top: 24px;
  font-size: 12px;
  color: var(--svp-text-muted);
}

@media (max-width: 960px) {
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
