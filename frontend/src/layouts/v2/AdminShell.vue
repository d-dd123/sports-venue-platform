<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  ArrowLeft,
  ChevronLeft,
  ChevronRight,
  FileWarning,
  LogOut,
  PanelLeft,
  ReceiptText,
  ShieldCheck,
  User,
  Users,
} from 'lucide-vue-next';
import AppConfirmModal from '@/components/ui/AppConfirmModal.vue';
import AppToastHost from '@/components/ui/AppToastHost.vue';
import BrandMarkV2 from '@/components/v2/BrandMarkV2.vue';
import { providePortalTheme, useAppToast } from '@/domain/portalTheme';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';

providePortalTheme('admin');

const route = useRoute();
const router = useRouter();
const authStore = useAuthStore();
const merchantStore = useMerchantStore();
const toast = useAppToast();

const sidebarCollapsed = ref(false);
const userMenuOpen = ref(false);
const logoutConfirmOpen = ref(false);
const userMenuRef = ref<HTMLElement | null>(null);

const navItems = [
  { id: 'admin', label: '审核与监管', path: '/admin', exact: true, icon: ShieldCheck },
  { id: 'admin-appeals', label: '申诉仲裁', path: '/admin/appeals', exact: false, icon: FileWarning },
  { id: 'admin-users', label: '用户管理', path: '/admin/users', exact: false, icon: Users },
  { id: 'admin-orders', label: '平台订单', path: '/admin/orders', exact: false, icon: ReceiptText },
];

const displayName = computed(() => authStore.user?.nickname || '平台管理员');
const avatarInitial = computed(() => displayName.value.slice(0, 1).toUpperCase());
const currentPageTitle = computed(() => String(route.meta.title || '审核与监管'));

function isNavActive(item: (typeof navItems)[number]): boolean {
  if (item.exact) {
    return route.path === item.path || route.path.startsWith('/admin/venues/');
  }
  return route.path === item.path || route.path.startsWith(`${item.path}/`);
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
  <div class="ui-v2 ui-v2-pc-shell min-h-screen flex bg-canvas text-ink" data-portal="admin">
    <!-- Desktop Light Structured Sidebar (224px / 64px) -->
    <aside
      :class="[
        'flex flex-col shrink-0 border-r border-border-subtle bg-nav sticky top-0 h-screen transition-[width] duration-180',
        sidebarCollapsed ? 'w-16' : 'w-[224px]',
      ]"
    >
      <div
        class="flex h-14 items-center border-b border-border-subtle px-4 shrink-0"
        :class="sidebarCollapsed ? 'justify-center px-0' : 'justify-between'"
      >
        <button type="button" class="flex items-center min-w-0" @click="navigate('/admin')">
          <BrandMarkV2 subtitle="平台治理台" :collapsed="sidebarCollapsed" />
        </button>
      </div>

      <nav class="flex-1 p-2.5 space-y-1 overflow-y-auto" aria-label="平台治理导航">
        <button
          v-for="item in navItems"
          :key="item.id"
          type="button"
          :title="sidebarCollapsed ? item.label : undefined"
          :aria-current="isNavActive(item) ? 'page' : undefined"
          :class="[
            'relative flex w-full items-center gap-2.5 rounded-control text-[13px] font-medium transition-colors duration-120',
            sidebarCollapsed ? 'h-9 justify-center px-0' : 'h-9 px-3',
            isNavActive(item)
              ? 'bg-brand-soft text-brand font-semibold'
              : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
          ]"
          @click="navigate(item.path)"
        >
          <span
            v-if="isNavActive(item) && !sidebarCollapsed"
            class="absolute left-0 top-1.5 bottom-1.5 w-0.5 rounded-r bg-brand"
            aria-hidden="true"
          />
          <component :is="item.icon" class="h-4 w-4 shrink-0" :stroke-width="1.5" aria-hidden="true" />
          <span v-if="!sidebarCollapsed" class="truncate">{{ item.label }}</span>
        </button>
      </nav>

      <div class="border-t border-border-subtle p-2.5 space-y-1 shrink-0">
        <button
          type="button"
          :title="sidebarCollapsed ? '返回消费端' : undefined"
          :class="[
            'flex w-full items-center gap-2 rounded-control text-xs font-medium text-ink-secondary hover:bg-surface-hover hover:text-ink transition-colors',
            sidebarCollapsed ? 'h-8 justify-center px-0' : 'h-8 px-3',
          ]"
          @click="navigate('/dashboard')"
        >
          <ArrowLeft class="h-3.5 w-3.5 shrink-0" :stroke-width="1.5" aria-hidden="true" />
          <span v-if="!sidebarCollapsed" class="truncate">返回星动场首页</span>
        </button>

        <button
          type="button"
          :aria-label="sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'"
          :class="[
            'flex w-full items-center gap-2 rounded-control text-xs text-ink-muted hover:bg-surface-hover hover:text-ink transition-colors',
            sidebarCollapsed ? 'h-8 justify-center px-0' : 'h-8 px-3',
          ]"
          @click="sidebarCollapsed = !sidebarCollapsed"
        >
          <ChevronRight v-if="sidebarCollapsed" class="h-3.5 w-3.5" :stroke-width="1.5" />
          <ChevronLeft v-else class="h-3.5 w-3.5" :stroke-width="1.5" />
          <span v-if="!sidebarCollapsed">收起侧栏</span>
        </button>
      </div>
    </aside>

    <!-- Main Right Column -->
    <div class="flex min-w-0 flex-1 flex-col">
      <!-- Sticky Topbar (56px) -->
      <header
        class="sticky top-0 flex h-14 items-center justify-between gap-4 border-b border-border-subtle bg-surface px-6 shrink-0"
        :style="{ zIndex: 'var(--z-header)' }"
      >
        <div class="flex items-center gap-3 min-w-0">
          <nav class="flex items-center gap-1.5 text-xs min-w-0" aria-label="面包屑">
            <span class="text-ink-muted shrink-0">平台运营管理</span>
            <span class="text-border-strong">/</span>
            <span class="font-semibold text-ink truncate">{{ currentPageTitle }}</span>
          </nav>
        </div>

        <div ref="userMenuRef" class="relative shrink-0">
          <button
            type="button"
            class="flex h-8 items-center gap-2 rounded-control border border-border-subtle bg-surface-subtle pl-1.5 pr-2.5 text-xs font-medium text-ink hover:bg-surface-hover"
            :aria-expanded="userMenuOpen"
            @click.stop="userMenuOpen = !userMenuOpen"
          >
            <span class="flex h-5 w-5 items-center justify-center rounded bg-brand text-[11px] font-semibold text-white">
              {{ avatarInitial }}
            </span>
            <span class="max-w-[120px] truncate">{{ displayName }}</span>
          </button>

          <div
            v-if="userMenuOpen"
            role="menu"
            class="absolute right-0 mt-1.5 w-44 rounded-card border border-border-default bg-surface py-1"
            :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
          >
            <button
              type="button"
              role="menuitem"
              class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-ink-secondary hover:bg-surface-hover hover:text-ink"
              @click="navigate('/profile')"
            >
              <User class="h-3.5 w-3.5" :stroke-width="1.5" />
              <span>个人中心</span>
            </button>
            <button
              type="button"
              role="menuitem"
              class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-ink-secondary hover:bg-surface-hover hover:text-ink"
              @click="navigate('/dashboard')"
            >
              <PanelLeft class="h-3.5 w-3.5" :stroke-width="1.5" />
              <span>返回消费端</span>
            </button>
            <div class="my-1 border-t border-border-subtle" />
            <button
              type="button"
              role="menuitem"
              class="flex w-full items-center gap-2 px-3 py-2 text-left text-xs text-status-danger-text hover:bg-status-danger-bg"
              @click="userMenuOpen = false; logoutConfirmOpen = true"
            >
              <LogOut class="h-3.5 w-3.5" :stroke-width="1.5" />
              <span>退出登录</span>
            </button>
          </div>
        </div>
      </header>

      <!-- Fluid Governance Canvas (max-w 1680px) -->
      <main class="mx-auto w-full max-w-[1680px] flex-1 p-5">
        <router-view />
      </main>
    </div>

    <!-- Logout Modal -->
    <AppConfirmModal
      v-model:open="logoutConfirmOpen"
      title="确认退出登录"
      description="确定要退出当前管理员账号并结束本设备会话吗？"
      tone="danger"
      confirm-text="确认退出"
      :busy="authStore.loggingOut"
      @confirm="confirmLogout"
    />

    <AppToastHost />
  </div>
</template>
