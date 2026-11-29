<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  ArrowDown,
  Calendar,
  Expand,
  Fold,
  HomeFilled,
  OfficeBuilding,
  Refresh,
  Setting,
  Shop,
  SwitchButton,
  Tickets,
  User,
} from '@element-plus/icons-vue';
import BrandLogo from '@/components/BrandLogo.vue';
import { navigationGroups, type NavItemConfig } from '@/config/navigation';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';

const router = useRouter();
const route = useRoute();
const authStore = useAuthStore();

const sidebarCollapsed = ref(false);
const refreshingProfile = ref(false);

const iconMap = {
  HomeFilled,
  OfficeBuilding,
  Calendar,
  Tickets,
  Shop,
  Setting,
  User,
} as const;

const visibleNavGroups = computed(() =>
  navigationGroups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => {
        if (!item.roles || item.roles.length === 0) {
          return true;
        }
        return authStore.hasRole(item.roles);
      }),
    }))
    .filter((group) => group.items.length > 0),
);

const currentPageTitle = computed(() => route.meta.title || '系统首页');

const displayName = computed(() => authStore.user?.nickname || '已登录用户');

const displayInitial = computed(() => Array.from(displayName.value)[0] || 'U');

function matchesNavPath(itemPath: string, currentPath: string): boolean {
  return currentPath === itemPath || currentPath.startsWith(`${itemPath}/`);
}

function isItemActive(item: NavItemConfig): boolean {
  if (!matchesNavPath(item.path, route.path)) {
    return false;
  }
  const hasMoreSpecificSibling = visibleNavGroups.value
    .flatMap((group) => group.items)
    .some(
      (other) =>
        other.path !== item.path &&
        other.path.length > item.path.length &&
        matchesNavPath(other.path, route.path),
    );
  return !hasMoreSpecificSibling;
}

function handleNavClick(item: NavItemConfig): void {
  if (item.status === 'planned') {
    ElMessage.info(`「${item.label}」模块将在后续阶段上线`);
    return;
  }
  if (route.path !== item.path) {
    router.push(item.path);
  }
}

async function handleRefreshProfile(): Promise<void> {
  if (refreshingProfile.value) {
    return;
  }
  refreshingProfile.value = true;
  try {
    await authStore.fetchCurrentUser();
    ElMessage.success('已同步最新用户资料');
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '同步用户资料失败');
  } finally {
    refreshingProfile.value = false;
  }
}

async function handleLogout(): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '退出后将结束当前设备的登录状态，不影响其他已登录设备。是否确认退出？',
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
    ElMessage.success('已安全退出登录');
    await router.replace({ name: 'login' });
  } catch (error) {
    // 遵循后端 Fail-Closed 原则：若 503 或网络失败导致服务端未能撤销会话，不伪造退出成功
    ElMessage.error(
      isApiRequestError(error) ? error.message : '退出失败，请检查服务状态后重试',
    );
  }
}

function handleUserCommand(command: string): void {
  if (command === 'refresh') {
    void handleRefreshProfile();
  } else if (command === 'logout') {
    void handleLogout();
  }
}
</script>

<template>
  <div class="app-shell" :class="{ 'is-collapsed': sidebarCollapsed }">
    <aside class="app-sidebar">
      <div class="sidebar-brand">
        <BrandLogo theme="dark" :collapsed="sidebarCollapsed" />
      </div>

      <nav class="sidebar-nav" aria-label="主导航">
        <div v-for="group in visibleNavGroups" :key="group.groupLabel" class="nav-group">
          <div v-if="!sidebarCollapsed" class="nav-group-title">{{ group.groupLabel }}</div>
          <button
            v-for="item in group.items"
            :key="item.id"
            type="button"
            class="nav-item"
            :class="{
              'is-active': isItemActive(item),
              'is-planned': item.status === 'planned',
            }"
            :title="sidebarCollapsed ? item.label : undefined"
            @click="handleNavClick(item)"
          >
            <el-icon class="nav-icon">
              <component :is="iconMap[item.icon]" />
            </el-icon>
            <span v-if="!sidebarCollapsed" class="nav-label">{{ item.label }}</span>
            <span v-if="!sidebarCollapsed && item.status === 'planned'" class="nav-badge">
              规划中
            </span>
          </button>
        </div>
      </nav>

      <div v-if="!sidebarCollapsed" class="sidebar-footer">
        <span class="mono-text">Sports Venue Platform v1.0</span>
      </div>
    </aside>

    <div class="app-workspace">
      <header class="app-topbar">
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
          <div class="breadcrumb-title">
            <span class="page-title">{{ currentPageTitle }}</span>
          </div>
        </div>

        <div class="topbar-right">
          <el-dropdown trigger="click" @command="handleUserCommand">
            <button type="button" class="user-trigger">
              <span class="user-avatar">{{ displayInitial }}</span>
              <span class="user-meta">
                <span class="user-name">{{ displayName }}</span>
                <span v-if="authStore.user?.phone" class="user-phone mono-text">
                  {{ authStore.user.phone }}
                </span>
              </span>
              <el-icon class="trigger-arrow"><ArrowDown /></el-icon>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="refresh" :disabled="refreshingProfile">
                  <el-icon><Refresh /></el-icon>
                  <span>同步用户资料</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout" :disabled="authStore.loggingOut">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出当前会话</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="app-content">
        <div class="content-inner">
          <router-view />
        </div>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: grid;
  grid-template-columns: 236px 1fr;
  transition: grid-template-columns 0.18s ease;
}

.app-shell.is-collapsed {
  grid-template-columns: 68px 1fr;
}

.app-sidebar {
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
  height: 56px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  border-bottom: 1px solid var(--svp-sidebar-border);
}

.is-collapsed .sidebar-brand {
  justify-content: center;
  padding: 0;
}

.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  padding: 16px 10px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-group-title {
  padding: 0 10px 6px;
  font-size: 11px;
  font-weight: 600;
  color: #64748b;
  letter-spacing: 0.04em;
}

.nav-item {
  width: 100%;
  height: 38px;
  padding: 0 10px;
  border: 0;
  border-radius: var(--svp-radius-md);
  background: transparent;
  color: var(--svp-text-sidebar);
  font-family: inherit;
  font-size: 13.5px;
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  transition: background-color 0.15s ease, color 0.15s ease;
}

.is-collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.nav-item:hover {
  background-color: var(--svp-bg-sidebar-hover);
  color: #ffffff;
}

.nav-item.is-active {
  background-color: var(--svp-bg-sidebar-active);
  color: #ffffff;
  font-weight: 500;
}

.nav-item.is-planned {
  color: #94a3b8;
}

.nav-icon {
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

.nav-badge {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: var(--svp-radius-sm);
  background-color: rgba(148, 163, 184, 0.12);
  color: #94a3b8;
}

.sidebar-footer {
  padding: 12px 16px;
  border-top: 1px solid var(--svp-sidebar-border);
  font-size: 11.5px;
  color: #64748b;
}

.app-workspace {
  display: flex;
  flex-direction: column;
  min-width: 0;
  background-color: var(--svp-bg-page);
}

.app-topbar {
  height: 56px;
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
  transition: border-color 0.15s ease, color 0.15s ease;
}

.collapse-btn:hover {
  border-color: var(--svp-border-strong);
  color: var(--svp-text-primary);
}

.page-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  padding: 4px 10px 4px 6px;
  border-radius: var(--svp-radius-md);
  border: 1px solid transparent;
  background: transparent;
  cursor: pointer;
  font-family: inherit;
  transition: background-color 0.15s ease, border-color 0.15s ease;
}

.user-trigger:hover {
  background-color: var(--svp-bg-subtle);
  border-color: var(--svp-border);
}

.user-avatar {
  width: 30px;
  height: 30px;
  border-radius: var(--svp-radius-md);
  background-color: var(--svp-primary);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.user-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.2;
}

.user-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-text-primary);
}

.user-phone {
  font-size: 11px;
  color: var(--svp-text-muted);
}

.trigger-arrow {
  font-size: 12px;
  color: var(--svp-text-muted);
}

.app-content {
  flex: 1;
  padding: 24px;
}

.content-inner {
  max-width: 1160px;
  margin: 0 auto;
}

@media (max-width: 768px) {
  .app-shell,
  .app-shell.is-collapsed {
    grid-template-columns: 64px 1fr;
  }

  .app-topbar {
    padding: 0 16px;
  }

  .app-content {
    padding: 16px;
  }

  .user-meta {
    display: none;
  }
}
</style>
