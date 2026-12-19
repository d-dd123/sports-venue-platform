<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  LogOut,
  ShieldCheck,
  Store,
  User,
} from 'lucide-vue-next';
import AppConfirmModal from '@/components/ui/AppConfirmModal.vue';
import AppToastHost from '@/components/ui/AppToastHost.vue';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { providePortalTheme, useAppToast } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';

providePortalTheme('consumer');

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const merchantStore = useMerchantStore();
const toast = useAppToast();

const userMenuOpen = ref(false);
const logoutConfirmOpen = ref(false);
const userMenuRef = ref<HTMLElement | null>(null);

const navItems = [
  { id: 'dashboard', label: '首页', path: '/dashboard' },
  { id: 'venues', label: '找场馆', path: '/venues' },
  { id: 'bookings', label: '我的预约', path: '/bookings' },
  { id: 'orders', label: '我的订单', path: '/orders' },
];

const hasMerchantRole = computed(() => authStore.hasRole(['MERCHANT']));
const hasAdminRole = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));
const displayName = computed(() => authStore.user?.nickname || '运动会员');
const avatarInitial = computed(() => displayName.value.slice(0, 1).toUpperCase());

function isNavActive(path: string): boolean {
  return route.path === path || route.path.startsWith(`${path}/`);
}

function navigate(path: string): void {
  userMenuOpen.value = false;
  if (route.path !== path) {
    void router.push(path);
  }
}

async function confirmLogout(): Promise<void> {
  try {
    await authStore.logout();
    merchantStore.reset();
    logoutConfirmOpen.value = false;
    toast.success('已安全退出登录');
    await router.replace({ name: 'login' });
  } catch (error) {
    toast.error(isApiRequestError(error) ? error.message : '退出登录失败，请稍后重试');
  }
}

function handleDocumentClick(event: MouseEvent): void {
  if (userMenuRef.value && !userMenuRef.value.contains(event.target as Node)) {
    userMenuOpen.value = false;
  }
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick);
});

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick);
});
</script>

<template>
  <div class="ui-v2 ui-v2-pc-shell min-h-screen flex flex-col bg-canvas text-ink" data-portal="consumer">
    <!-- Sticky Translucent Top Navigation (64px) -->
    <header
      class="sticky top-0 h-16 border-b border-border-subtle backdrop-blur-md shrink-0"
      :style="{ backgroundColor: 'var(--bg-nav)', zIndex: 'var(--z-header)' }"
    >
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between gap-4 px-8">
        <!-- Left: Brand + Primary Nav -->
        <div class="flex items-center gap-6 min-w-0">
          <button
            type="button"
            class="flex items-center rounded-control focus-visible:outline-offset-4"
            @click="navigate('/dashboard')"
          >
            <BrandMarkV2 />
          </button>

          <nav class="flex items-center gap-1" aria-label="主导航">
            <button
              v-for="item in navItems"
              :key="item.id"
              type="button"
              :aria-current="isNavActive(item.path) ? 'page' : undefined"
              :class="[
                'h-9 px-3.5 rounded-control text-sm font-medium transition-colors duration-120',
                isNavActive(item.path)
                  ? 'bg-surface-muted text-ink font-semibold'
                  : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
              ]"
              @click="navigate(item.path)"
            >
              {{ item.label }}
            </button>
          </nav>
        </div>

        <!-- Right: Portal Switcher + User Menu -->
        <div class="flex items-center gap-2 shrink-0">
          <button
            v-if="hasMerchantRole"
            type="button"
            class="inline-flex h-8 items-center gap-1.5 rounded-control border border-border-default bg-surface px-2.5 text-xs font-medium text-ink-secondary hover:bg-surface-hover hover:text-ink transition-colors"
            @click="navigate('/merchant')"
          >
            <Store class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            <span>商家台</span>
          </button>
          <button
            v-if="hasAdminRole"
            type="button"
            class="inline-flex h-8 items-center gap-1.5 rounded-control border border-border-default bg-surface px-2.5 text-xs font-medium text-ink-secondary hover:bg-surface-hover hover:text-ink transition-colors"
            @click="navigate('/admin')"
          >
            <ShieldCheck class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
            <span>平台台</span>
          </button>

          <div ref="userMenuRef" class="relative">
            <button
              type="button"
              class="flex h-9 items-center gap-2 rounded-full border border-border-subtle bg-surface pl-1.5 pr-3 text-xs font-medium text-ink hover:bg-surface-hover transition-colors"
              :aria-expanded="userMenuOpen"
              @click.stop="userMenuOpen = !userMenuOpen"
            >
              <span
                class="flex h-6 w-6 items-center justify-center rounded-full bg-surface-muted text-xs font-semibold text-ink"
              >
                {{ avatarInitial }}
              </span>
              <span class="max-w-[100px] truncate">{{ displayName }}</span>
            </button>

            <div
              v-if="userMenuOpen"
              role="menu"
              class="absolute right-0 mt-2 w-48 rounded-card border border-border-default bg-surface py-1.5"
              :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
            >
              <div class="border-b border-border-subtle px-3 py-2">
                <div class="text-xs font-semibold text-ink truncate">{{ displayName }}</div>
                <div v-if="authStore.user?.phone" class="text-[11px] text-ink-muted num-tabular">
                  {{ authStore.user.phone }}
                </div>
              </div>
              <button
                type="button"
                role="menuitem"
                class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-ink-secondary hover:bg-surface-hover hover:text-ink"
                @click="navigate('/profile')"
              >
                <User class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                <span>个人中心</span>
              </button>
              <button
                v-if="hasMerchantRole"
                type="button"
                role="menuitem"
                class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-ink-secondary hover:bg-surface-hover hover:text-ink"
                @click="navigate('/merchant')"
              >
                <Store class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                <span>进入商家工作台</span>
              </button>
              <button
                v-if="hasAdminRole"
                type="button"
                role="menuitem"
                class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-ink-secondary hover:bg-surface-hover hover:text-ink"
                @click="navigate('/admin')"
              >
                <ShieldCheck class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                <span>进入平台管理台</span>
              </button>
              <div class="my-1 border-t border-border-subtle" />
              <button
                type="button"
                role="menuitem"
                class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-status-danger-text hover:bg-status-danger-bg"
                @click="userMenuOpen = false; logoutConfirmOpen = true"
              >
                <LogOut class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
                <span>退出登录</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </header>

    <!-- Main Centered Content Container (max-w 1280px) -->
    <main class="mx-auto w-full max-w-[1280px] flex-1 px-8 py-8">
      <router-view />
    </main>

    <!-- Logout Confirmation Modal -->
    <AppConfirmModal
      v-model:open="logoutConfirmOpen"
      title="确认退出登录"
      description="退出后将立即吊销当前设备会话，不影响您名下已创建的预约与订单。"
      tone="danger"
      confirm-text="确认退出"
      :busy="authStore.loggingOut"
      @confirm="confirmLogout"
    />

    <AppToastHost />
  </div>
</template>
