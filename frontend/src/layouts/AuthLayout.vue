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
      <img :src="heroArenaImg" alt="" class="aside-bg-img" aria-hidden="true" />
      <div class="aside-overlay" aria-hidden="true" />

      <div class="aside-inner">
        <BrandLogo theme="dark" />

        <div class="aside-hero">
          <span class="aside-tag">XINGDONG SPORTS</span>
          <h1 class="aside-title">随时开场，<br />热爱不等待</h1>
          <p class="aside-desc">
            星动场汇聚城市优质体育馆与专业球场，一站式完成挑场馆、选时段、锁场地与线上结算。
          </p>
        </div>

        <div class="aside-highlights">
          <div class="highlight-item">
            <span class="highlight-dot" />
            <span>覆盖羽毛球、篮球、足球、网球、游泳健身等热门运动</span>
          </div>
          <div class="highlight-item">
            <span class="highlight-dot" />
            <span>实时查看未来 30 天场馆排期与分时段透明价格</span>
          </div>
          <div class="highlight-item">
            <span class="highlight-dot" />
            <span>线上选场锁位、快速支付与行程日程管理一步到位</span>
          </div>
        </div>
      </div>

      <div class="aside-footer">
        <span>星动场 · 专业运动场馆发现与预约平台</span>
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
        <span>星动场 · XINGDONG SPORTS</span>
      </footer>
    </main>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 460px 1fr;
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
  opacity: 0.42;
}

.aside-overlay {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(17, 19, 24, 0.68) 0%,
    rgba(17, 19, 24, 0.82) 55%,
    rgba(17, 19, 24, 0.96) 100%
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
  gap: 44px;
}

.aside-hero {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.aside-tag {
  display: inline-block;
  align-self: flex-start;
  padding: 4px 10px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.1em;
  font-family: var(--svp-font-mono);
  color: var(--svp-primary);
  background-color: rgba(0, 181, 120, 0.14);
  border: 1px solid rgba(0, 181, 120, 0.34);
  border-radius: 999px;
}

.aside-title {
  margin: 0;
  font-size: 32px;
  font-weight: 700;
  line-height: 1.25;
  letter-spacing: -0.01em;
  color: #ffffff;
}

.aside-desc {
  margin: 0;
  font-size: 14px;
  line-height: 1.7;
  color: rgba(248, 250, 252, 0.78);
}

.aside-highlights {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-top: 24px;
  border-top: 1px solid rgba(255, 255, 255, 0.12);
}

.highlight-item {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: rgba(248, 250, 252, 0.86);
}

.highlight-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  background-color: var(--svp-primary);
  flex-shrink: 0;
}

.aside-footer {
  font-size: 12px;
  color: rgba(248, 250, 252, 0.56);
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
  max-width: 430px;
  margin-bottom: 16px;
}

.auth-form-container {
  width: 100%;
  max-width: 430px;
  margin: auto 0;
  background-color: var(--svp-bg-card);
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-xl);
  box-shadow: var(--svp-shadow-md);
  padding: 36px 34px;
}

.auth-header {
  margin-bottom: 24px;
}

.auth-title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  color: var(--svp-ink);
}

.auth-subtitle {
  margin: 6px 0 0;
  font-size: 13.5px;
  color: var(--svp-text-muted);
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
