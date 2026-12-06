<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  ArrowDown,
  Back,
  Calendar,
  Compass,
  Document,
  Expand,
  Fold,
  HomeFilled,
  Menu,
  Setting,
  Shop,
  SwitchButton,
  Tickets,
  User,
  WarningFilled,
} from '@element-plus/icons-vue';
import BrandLogo from '@/components/BrandLogo.vue';
import GovernanceAppealDialog from '@/components/merchant/GovernanceAppealDialog.vue';
import {
  adminNavItems,
  consumerNavItems,
  merchantNavItems,
  type NavIconName,
  type NavItemConfig,
} from '@/config/navigation';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();
const merchantStore = useMerchantStore();

const sidebarCollapsed = ref(false);
const mobileMenuVisible = ref(false);
const merchantAppealDialogVisible = ref(false);

const iconMap: Record<NavIconName, unknown> = {
  HomeFilled,
  Compass,
  Calendar,
  Tickets,
  Shop,
  Document,
  Setting,
  User,
};

const isMerchantWorkspace = computed(() => route.path.startsWith('/merchant'));
const isAdminWorkspace = computed(() => route.path.startsWith('/admin'));
const isWorkspaceMode = computed(() => isMerchantWorkspace.value || isAdminWorkspace.value);

const workspaceTitle = computed(() =>
  isAdminWorkspace.value ? '平台管理后台' : '商家工作台',
);

const workspaceNavItems = computed<NavItemConfig[]>(() => {
  const source = isAdminWorkspace.value ? adminNavItems : merchantNavItems;
  return source.filter((item) => !item.roles || authStore.hasRole(item.roles));
});

const hasMerchantRole = computed(() => authStore.hasRole(['MERCHANT']));
const hasAdminRole = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));

const currentPageTitle = computed(() => route.meta.title || '星动场');
const displayName = computed(() => authStore.user?.nickname || '运动会员');
const displayInitial = computed(() => Array.from(displayName.value)[0] || '星');

function matchesNavPath(itemPath: string, currentPath: string): boolean {
  return currentPath === itemPath || currentPath.startsWith(`${itemPath}/`);
}

function isItemActive(item: NavItemConfig, list: NavItemConfig[]): boolean {
  if (!matchesNavPath(item.path, route.path)) {
    return false;
  }
  const hasMoreSpecificSibling = list.some(
    (other) =>
      other.path !== item.path &&
      other.path.length > item.path.length &&
      matchesNavPath(other.path, route.path),
  );
  return !hasMoreSpecificSibling;
}

function navigateTo(path: string): void {
  mobileMenuVisible.value = false;
  if (route.path !== path) {
    void router.push(path);
  }
}

async function handleLogout(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '退出后将结束当前设备的登录状态，是否确认退出？',
      '退出登录',
      {
        confirmButtonText: '确认退出',
        cancelButtonText: '取消',
        type: 'warning',
      },
    );
  } catch {
    return;
  }

  try {
    await authStore.logout();
    merchantStore.reset();
    ElMessage.success('已安全退出登录');
    await router.replace({ name: 'login' });
  } catch (error) {
    ElMessage.error(
      isApiRequestError(error) ? error.message : '退出失败，请检查服务状态后重试',
    );
  }
}

function handleUserCommand(command: string): void {
  if (command === 'profile') {
    navigateTo('/profile');
  } else if (command === 'merchant') {
    navigateTo('/merchant');
  } else if (command === 'admin') {
    navigateTo('/admin');
  } else if (command === 'consumer') {
    navigateTo('/dashboard');
  } else if (command === 'logout') {
    void handleLogout();
  }
}

watch(
  [() => authStore.user?.userId, hasMerchantRole, isMerchantWorkspace],
  ([userId, isMerchant, inMerchantWorkspace]) => {
    if (!userId) {
      merchantStore.reset();
      return;
    }
    if (isMerchant && inMerchantWorkspace) {
      void merchantStore.fetchMyMerchant();
    }
  },
  { immediate: true },
);

function handleMerchantAppealSubmitted(): void {
  void merchantStore.fetchMyMerchant(true);
}
</script>

<template>
  <!-- 消费端布局：纯白吸顶导航栏 + 现代宽屏画布 -->
  <div v-if="!isWorkspaceMode" class="consumer-shell">
    <header class="consumer-header">
      <div class="consumer-header-inner">
        <div class="header-left">
          <button
            type="button"
            class="mobile-menu-trigger"
            aria-label="打开导航菜单"
            @click="mobileMenuVisible = true"
          >
            <el-icon><Menu /></el-icon>
          </button>

          <button type="button" class="brand-link" @click="navigateTo('/dashboard')">
            <BrandLogo theme="light" />
          </button>

          <nav class="consumer-nav" aria-label="主导航">
            <button
              v-for="item in consumerNavItems"
              :key="item.id"
              type="button"
              class="consumer-nav-item"
              :class="{ 'is-active': isItemActive(item, consumerNavItems) }"
              @click="navigateTo(item.path)"
            >
              <span>{{ item.label }}</span>
            </button>
          </nav>
        </div>

        <div class="header-right">
          <div v-if="hasMerchantRole || hasAdminRole" class="workspace-switchers">
            <button
              v-if="hasMerchantRole"
              type="button"
              class="workspace-pill"
              @click="navigateTo('/merchant')"
            >
              <el-icon><Shop /></el-icon>
              <span>商家工作台</span>
            </button>
            <button
              v-if="hasAdminRole"
              type="button"
              class="workspace-pill is-admin"
              @click="navigateTo('/admin')"
            >
              <el-icon><Setting /></el-icon>
              <span>平台管理</span>
            </button>
          </div>

          <el-dropdown trigger="click" @command="handleUserCommand">
            <button type="button" class="user-trigger">
              <span class="user-avatar">{{ displayInitial }}</span>
              <span class="user-name">{{ displayName }}</span>
              <el-icon class="trigger-arrow"><ArrowDown /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>
                  <span>个人中心</span>
                </el-dropdown-item>
                <el-dropdown-item v-if="hasMerchantRole" command="merchant">
                  <el-icon><Shop /></el-icon>
                  <span>进入商家工作台</span>
                </el-dropdown-item>
                <el-dropdown-item v-if="hasAdminRole" command="admin">
                  <el-icon><Setting /></el-icon>
                  <span>进入平台管理</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout" :disabled="authStore.loggingOut">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
    </header>

    <main class="consumer-main">
      <div class="consumer-container">
        <router-view />
      </div>
    </main>

    <el-drawer
      v-model="mobileMenuVisible"
      direction="ltr"
      size="260px"
      :with-header="false"
    >
      <div class="mobile-drawer">
        <div class="mobile-drawer-head">
          <BrandLogo theme="light" />
        </div>
        <div class="mobile-drawer-nav">
          <button
            v-for="item in consumerNavItems"
            :key="item.id"
            type="button"
            class="mobile-nav-btn"
            :class="{ 'is-active': isItemActive(item, consumerNavItems) }"
            @click="navigateTo(item.path)"
          >
            <el-icon><component :is="iconMap[item.icon]" /></el-icon>
            <span>{{ item.label }}</span>
          </button>
          <button
            type="button"
            class="mobile-nav-btn"
            :class="{ 'is-active': route.path === '/profile' }"
            @click="navigateTo('/profile')"
          >
            <el-icon><User /></el-icon>
            <span>个人中心</span>
          </button>
        </div>
        <div v-if="hasMerchantRole || hasAdminRole" class="mobile-drawer-workspaces">
          <div class="mobile-section-label">角色工作台</div>
          <button
            v-if="hasMerchantRole"
            type="button"
            class="mobile-nav-btn"
            @click="navigateTo('/merchant')"
          >
            <el-icon><Shop /></el-icon>
            <span>商家工作台</span>
          </button>
          <button
            v-if="hasAdminRole"
            type="button"
            class="mobile-nav-btn"
            @click="navigateTo('/admin')"
          >
            <el-icon><Setting /></el-icon>
            <span>平台管理后台</span>
          </button>
        </div>
      </div>
    </el-drawer>
  </div>

  <!-- 商家 / 平台运营工作台布局：炭曜深黑专业侧边栏 -->
  <div v-else class="workspace-shell" :class="{ 'is-collapsed': sidebarCollapsed }">
    <aside class="workspace-sidebar">
      <div class="sidebar-brand">
        <BrandLogo theme="dark" :collapsed="sidebarCollapsed" />
      </div>

      <div v-if="!sidebarCollapsed" class="workspace-role-chip">
        <span class="role-dot" :class="{ 'is-admin': isAdminWorkspace }" />
        <span>{{ workspaceTitle }}</span>
      </div>

      <nav class="sidebar-nav" :aria-label="workspaceTitle">
        <button
          v-for="item in workspaceNavItems"
          :key="item.id"
          type="button"
          class="nav-item"
          :class="{ 'is-active': isItemActive(item, workspaceNavItems) }"
          :title="sidebarCollapsed ? item.label : undefined"
          @click="navigateTo(item.path)"
        >
          <el-icon class="nav-icon">
            <component :is="iconMap[item.icon]" />
          </el-icon>
          <span v-if="!sidebarCollapsed" class="nav-label">{{ item.label }}</span>
        </button>
      </nav>

      <div class="sidebar-bottom">
        <button
          type="button"
          class="back-consumer-btn"
          :title="sidebarCollapsed ? '返回星动场首页' : undefined"
          @click="navigateTo('/dashboard')"
        >
          <el-icon><Back /></el-icon>
          <span v-if="!sidebarCollapsed">返回星动场</span>
        </button>
      </div>
    </aside>

    <div class="workspace-body">
      <header class="workspace-topbar">
        <div class="topbar-left">
          <button
            type="button"
            class="collapse-btn"
            :title="sidebarCollapsed ? '展开导航栏' : '收起导航栏'"
            @click="sidebarCollapsed = !sidebarCollapsed"
          >
            <el-icon>
              <Expand v-if="sidebarCollapsed" />
              <Fold v-else />
            </el-icon>
          </button>
          <div class="topbar-title-group">
            <span class="workspace-tag">{{ workspaceTitle }}</span>
            <span class="topbar-sep">/</span>
            <span class="page-title">{{ currentPageTitle }}</span>
          </div>
        </div>

        <div class="topbar-right">
          <button
            type="button"
            class="workspace-pill"
            @click="navigateTo('/venues')"
          >
            <el-icon><Compass /></el-icon>
            <span>去逛场馆</span>
          </button>

          <el-dropdown trigger="click" @command="handleUserCommand">
            <button type="button" class="user-trigger">
              <span class="user-avatar">{{ displayInitial }}</span>
              <span class="user-name">{{ displayName }}</span>
              <el-icon class="trigger-arrow"><ArrowDown /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="consumer">
                  <el-icon><HomeFilled /></el-icon>
                  <span>返回星动场首页</span>
                </el-dropdown-item>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>
                  <span>个人中心</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout" :disabled="authStore.loggingOut">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="workspace-content">
        <div class="workspace-inner">
          <section
            v-if="isMerchantWorkspace && merchantStore.isDisabled"
            class="merchant-disabled-banner"
          >
            <div class="disabled-banner-main">
              <div class="disabled-banner-icon">
                <el-icon><WarningFilled /></el-icon>
              </div>
              <div class="disabled-banner-copy">
                <div class="disabled-banner-title">
                  商家主体已停用（当前为只读模式）
                </div>
                <p class="disabled-banner-reason">
                  停用原因：{{
                    merchantStore.disableReason || '平台已对当前商家主体执行停用管控，请联系管理员核实'
                  }}
                </p>
                <p class="disabled-banner-desc">
                  您仍可正常查看名下场馆配置、历史订单与经营记录，但所有新增、编辑及营业状态切换操作已暂停。
                </p>
              </div>
            </div>
            <div class="disabled-banner-actions">
              <el-tag
                v-if="merchantStore.pendingMerchantAppeal"
                type="warning"
                effect="dark"
              >
                恢复申诉审核中
              </el-tag>
              <el-button
                v-else
                type="danger"
                @click="merchantAppealDialogVisible = true"
              >
                提交恢复申诉
              </el-button>
              <el-button plain @click="navigateTo('/merchant/appeals')">
                查看申诉记录
              </el-button>
            </div>
          </section>

          <router-view />
        </div>
      </main>
    </div>

    <GovernanceAppealDialog
      v-model="merchantAppealDialogVisible"
      target-type="MERCHANT"
      :target-name="merchantStore.profile?.businessName || '当前商家主体'"
      :governance-reason="merchantStore.disableReason"
      :default-contact-name="merchantStore.profile?.contactName"
      :default-contact-phone="merchantStore.profile?.contactPhone"
      @submitted="handleMerchantAppealSubmitted"
    />
  </div>
</template>

<style scoped>
/* ===== 消费端布局 ===== */
.consumer-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: var(--svp-bg-page);
}

.consumer-header {
  position: sticky;
  top: 0;
  z-index: 40;
  height: 60px;
  background-color: var(--svp-bg-card);
  border-bottom: 1px solid var(--svp-border);
}

.consumer-header-inner {
  max-width: 1280px;
  height: 100%;
  margin: 0 auto;
  padding: 0 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 32px;
}

.brand-link {
  border: 0;
  padding: 0;
  background: transparent;
  cursor: pointer;
}

.mobile-menu-trigger {
  display: none;
  width: 36px;
  height: 36px;
  border-radius: var(--svp-radius-md);
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-card);
  color: var(--svp-text-primary);
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 18px;
}

.consumer-nav {
  display: flex;
  align-items: center;
  gap: 4px;
}

.consumer-nav-item {
  border: 0;
  background: transparent;
  color: var(--svp-text-secondary);
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  height: 36px;
  padding: 0 12px;
  border-radius: var(--svp-radius-md);
  cursor: pointer;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.consumer-nav-item:hover {
  color: var(--svp-ink);
  background-color: var(--svp-bg-subtle);
}

.consumer-nav-item.is-active {
  font-weight: 600;
  background-color: var(--svp-primary-soft);
  color: var(--svp-primary);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.workspace-switchers {
  display: flex;
  align-items: center;
  gap: 8px;
}

.workspace-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  padding: 0 12px;
  border-radius: var(--svp-radius-md);
  border: 1px solid var(--svp-border);
  background-color: var(--svp-bg-card);
  color: var(--svp-text-secondary);
  font-family: inherit;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color var(--svp-duration-fast) var(--svp-ease),
    background-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.workspace-pill:hover {
  border-color: var(--svp-primary-border);
  color: var(--svp-primary);
  background-color: var(--svp-primary-soft);
}

.workspace-pill.is-admin:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-ink);
  background-color: var(--svp-bg-subtle);
}

.consumer-main {
  flex: 1;
  padding: 28px 24px 48px;
}

.consumer-container {
  max-width: 1280px;
  margin: 0 auto;
}

/* ===== 公共用户下拉触发器 ===== */
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 12px 0 4px;
  border-radius: var(--svp-radius-md);
  border: 1px solid var(--svp-border);
  background: var(--svp-bg-card);
  cursor: pointer;
  font-family: inherit;
  transition:
    border-color var(--svp-duration-fast) var(--svp-ease),
    background-color var(--svp-duration-fast) var(--svp-ease);
}

.user-trigger:hover {
  border-color: var(--svp-border-strong);
  background-color: var(--svp-bg-page);
}

.user-avatar {
  width: 28px;
  height: 28px;
  border-radius: var(--svp-radius-sm);
  background-color: var(--svp-ink);
  color: var(--svp-text-inverse);
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.user-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-text-primary);
  max-width: 112px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.trigger-arrow {
  font-size: 12px;
  color: var(--svp-text-muted);
}

/* ===== 移动端抽屉 ===== */
.mobile-drawer {
  display: flex;
  flex-direction: column;
  gap: 20px;
  padding: 4px 0;
}

.mobile-drawer-head {
  padding-bottom: 16px;
  border-bottom: 1px solid var(--svp-border);
}

.mobile-drawer-nav,
.mobile-drawer-workspaces {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mobile-section-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--svp-text-muted);
  padding: 8px 12px 4px;
}

.mobile-nav-btn {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 40px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--svp-radius-md);
  background: transparent;
  color: var(--svp-text-secondary);
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
}

.mobile-nav-btn.is-active {
  background: var(--svp-primary-soft);
  color: var(--svp-primary);
  font-weight: 600;
}

/* ===== 运营工作台布局 ===== */
.workspace-shell {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 240px 1fr;
  transition: grid-template-columns var(--svp-duration-base) var(--svp-ease);
}

.workspace-shell.is-collapsed {
  grid-template-columns: 64px 1fr;
}

.workspace-sidebar {
  background-color: var(--svp-bg-sidebar);
  color: var(--svp-text-sidebar);
  border-right: 1px solid var(--svp-sidebar-border);
  display: flex;
  flex-direction: column;
  position: sticky;
  top: 0;
  height: 100vh;
}

.sidebar-brand {
  height: 60px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  border-bottom: 1px solid var(--svp-sidebar-border);
}

.is-collapsed .sidebar-brand {
  justify-content: center;
  padding: 0;
}

.workspace-role-chip {
  margin: 20px 16px 8px;
  padding: 0 8px;
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  font-weight: 500;
  color: var(--svp-text-sidebar);
}

.role-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background-color: #34d399;
}

.role-dot.is-admin {
  background-color: var(--svp-energy);
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  padding: 4px 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-item {
  position: relative;
  width: 100%;
  height: 36px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--svp-radius-md);
  background: transparent;
  color: var(--svp-text-sidebar);
  font-family: inherit;
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.is-collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.nav-item:hover {
  background-color: var(--svp-bg-sidebar-hover);
  color: var(--svp-text-inverse);
}

.nav-item.is-active {
  background-color: var(--svp-bg-sidebar-active);
  color: var(--svp-text-inverse);
  font-weight: 600;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.06);
}

.nav-item.is-active::before {
  content: '';
  position: absolute;
  left: 0;
  top: 8px;
  bottom: 8px;
  width: 3px;
  border-radius: 0 2px 2px 0;
  background-color: var(--svp-primary);
}

.is-collapsed .nav-item.is-active::before {
  display: none;
}

.nav-icon {
  width: 16px;
  font-size: 16px;
  flex-shrink: 0;
}

.nav-label {
  flex: 1;
  text-align: left;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sidebar-bottom {
  padding: 12px;
  border-top: 1px solid var(--svp-sidebar-border);
}

.back-consumer-btn {
  width: 100%;
  height: 36px;
  padding: 0 12px;
  border-radius: var(--svp-radius-md);
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: rgba(255, 255, 255, 0.03);
  color: var(--svp-text-sidebar);
  font-family: inherit;
  font-size: 13px;
  font-weight: 500;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  cursor: pointer;
  transition:
    background-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.back-consumer-btn:hover {
  background: rgba(255, 255, 255, 0.08);
  color: var(--svp-text-inverse);
}

.workspace-body {
  display: flex;
  flex-direction: column;
  min-width: 0;
  background-color: var(--svp-bg-page);
}

.workspace-topbar {
  height: 60px;
  padding: 0 24px;
  background-color: var(--svp-bg-card);
  border-bottom: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  position: sticky;
  top: 0;
  z-index: 20;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.collapse-btn {
  width: 32px;
  height: 32px;
  border-radius: var(--svp-radius-md);
  border: 1px solid var(--svp-border);
  background-color: var(--svp-bg-card);
  color: var(--svp-text-secondary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition:
    border-color var(--svp-duration-fast) var(--svp-ease),
    color var(--svp-duration-fast) var(--svp-ease);
}

.collapse-btn:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-text-primary);
}

.topbar-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.workspace-tag {
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-text-muted);
}

.topbar-sep {
  color: var(--svp-border-strong);
}

.page-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.workspace-content {
  flex: 1;
  padding: 24px;
}

.workspace-inner {
  max-width: 1440px;
  margin: 0 auto;
}

.merchant-disabled-banner {
  margin-bottom: 20px;
  padding: 16px 20px;
  border-radius: var(--svp-radius-lg);
  background-color: var(--svp-danger-bg);
  border: 1px solid var(--svp-danger-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.disabled-banner-main {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  flex: 1;
  min-width: 260px;
}

.disabled-banner-icon {
  width: 36px;
  height: 36px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-card);
  border: 1px solid var(--svp-danger-border);
  color: var(--svp-danger);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  flex-shrink: 0;
}

.disabled-banner-copy {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.disabled-banner-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-danger-text);
}

.disabled-banner-reason {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-danger);
}

.disabled-banner-desc {
  margin: 0;
  font-size: 12px;
  color: var(--svp-danger-text);
  line-height: 1.5;
}

.disabled-banner-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

@media (max-width: 860px) {
  .consumer-nav,
  .workspace-switchers {
    display: none;
  }

  .mobile-menu-trigger {
    display: inline-flex;
  }

  .consumer-header-inner {
    padding: 0 16px;
  }

  .consumer-main {
    padding: 20px 16px 36px;
  }

  .workspace-shell,
  .workspace-shell.is-collapsed {
    grid-template-columns: 64px 1fr;
  }

  .workspace-topbar {
    padding: 0 16px;
  }

  .workspace-content {
    padding: 16px;
  }

  .user-name,
  .workspace-tag,
  .topbar-sep {
    display: none;
  }
}
</style>
