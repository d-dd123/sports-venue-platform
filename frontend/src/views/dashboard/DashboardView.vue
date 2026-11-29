<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  Calendar,
  CircleCheckFilled,
  CopyDocument,
  EditPen,
  OfficeBuilding,
  Refresh,
  Setting,
  Shop,
  SwitchButton,
  Tickets,
  User,
  WarningFilled,
} from '@element-plus/icons-vue';
import { merchantApi } from '@/api/merchant';
import ChangePasswordDialog from '@/components/account/ChangePasswordDialog.vue';
import ChangePhoneDialog from '@/components/account/ChangePhoneDialog.vue';
import EditNicknameDialog from '@/components/account/EditNicknameDialog.vue';
import MerchantApplicationDialog from '@/components/merchant/MerchantApplicationDialog.vue';
import { navigationGroups } from '@/config/navigation';
import { useAuthStore } from '@/stores/auth';
import { isApiRequestError } from '@/types/api';
import type { RoleCode, UserProfile } from '@/types/auth';
import type { MerchantApplication } from '@/types/merchant';

const router = useRouter();
const authStore = useAuthStore();

const reloading = ref(false);
const nicknameDialogVisible = ref(false);
const phoneDialogVisible = ref(false);
const passwordDialogVisible = ref(false);
const merchantDialogVisible = ref(false);
const myMerchantApplication = ref<MerchantApplication | null>(null);
const canShowMerchantEntry = computed(
  () => Boolean(authStore.user) && !authStore.hasRole(['MERCHANT', 'PLATFORM_ADMIN']),
);

const roleLabels: Record<RoleCode, string> = {
  USER: '普通用户',
  MERCHANT: '商家',
  PLATFORM_ADMIN: '平台管理员',
};

const iconMap = {
  HomeFilled: OfficeBuilding,
  OfficeBuilding,
  Calendar,
  Tickets,
  Shop,
  Setting,
  User,
} as const;

const plannedModules = computed(() =>
  navigationGroups
    .flatMap((group) => group.items)
    .filter((item) => item.status === 'planned' && authStore.hasRole(item.roles)),
);

async function copyUserId(): Promise<void> {
  const userId = authStore.user?.userId;
  if (!userId) {
    return;
  }
  try {
    await navigator.clipboard.writeText(userId);
    ElMessage.success('已复制用户 ID');
  } catch {
    ElMessage.warning('浏览器未授权剪贴板写入');
  }
}

async function loadMyMerchantApplication(): Promise<void> {
  if (!canShowMerchantEntry.value) {
    myMerchantApplication.value = null;
    return;
  }
  try {
    myMerchantApplication.value = await merchantApi.getMyApplication();
  } catch (error) {
    if (isApiRequestError(error) && error.status === 404) {
      myMerchantApplication.value = null;
    }
  }
}

async function handleReloadUser(): Promise<void> {
  if (reloading.value) {
    return;
  }
  reloading.value = true;
  try {
    await authStore.fetchCurrentUser();
    await loadMyMerchantApplication();
    ElMessage.success('个人资料已更新');
  } catch (error) {
    ElMessage.error(isApiRequestError(error) ? error.message : '加载个人资料失败');
  } finally {
    reloading.value = false;
  }
}

function handleMerchantApplicationSuccess(application: MerchantApplication): void {
  myMerchantApplication.value = application;
  ElMessage.success('商家入驻申请已提交，请等待平台审核');
}

onMounted(() => {
  void loadMyMerchantApplication();
});

function handleNicknameUpdated(): void {
  ElMessage.success('昵称已更新');
}

async function handlePhoneChanged(result: {
  profile: UserProfile;
  phoneChanged: boolean;
  reloggedIn: boolean;
}): Promise<void> {
  if (result.phoneChanged && result.reloggedIn) {
    ElMessage.success(`手机号已更换为 ${result.profile.phone}，并已自动重新登录`);
    return;
  }
  if (result.phoneChanged) {
    ElMessage.warning(`手机号已更换为 ${result.profile.phone}，自动重新登录失败，请使用新手机号手动登录`);
    await router.replace({ name: 'login' });
    return;
  }
  ElMessage.info('当前已绑定该手机号，无需重复更换');
}

async function handlePasswordChanged(): Promise<void> {
  ElMessage.success('密码修改成功，请使用新密码重新登录');
  await router.replace({ name: 'login' });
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
    ElMessage.error(
      isApiRequestError(error) ? error.message : '退出登录失败，请稍后重试',
    );
  }
}
</script>

<template>
  <div class="dashboard-page">
    <!-- 若启动恢复资料时遇到 503 或网络错误，保留会话并给出重试入口 -->
    <div v-if="authStore.bootstrapError && !authStore.user" class="svp-card error-card">
      <div class="error-card-main">
        <el-icon class="error-icon"><WarningFilled /></el-icon>
        <div>
          <div class="error-title">暂时无法加载个人资料</div>
          <div class="error-desc">{{ authStore.bootstrapError }}</div>
        </div>
      </div>
      <div class="error-actions">
        <el-button type="primary" :loading="reloading" :icon="Refresh" @click="handleReloadUser">
          重新加载
        </el-button>
        <el-button :loading="authStore.loggingOut" @click="handleLogout">返回登录</el-button>
      </div>
    </div>

    <template v-if="authStore.user">
      <!-- 顶部身份概览条 -->
      <section class="svp-card overview-banner">
        <div class="overview-main">
          <div class="overview-avatar">
            {{ Array.from(authStore.user.nickname)[0] || 'U' }}
          </div>
          <div class="overview-info">
            <div class="overview-title-row">
              <h1 class="overview-name">{{ authStore.user.nickname }}</h1>
              <el-tag
                size="small"
                :type="authStore.user.accountStatus === 'ACTIVE' ? 'success' : 'danger'"
                effect="light"
              >
                {{ authStore.user.accountStatus === 'ACTIVE' ? '账号正常' : '账号已停用' }}
              </el-tag>
            </div>
            <div class="overview-sub-row">
              <span class="mono-text">账号 ID: {{ authStore.user.userId }}</span>
              <span class="dot-sep">·</span>
              <span class="mono-text">绑定手机: {{ authStore.user.phone }}</span>
            </div>
          </div>
        </div>

        <div class="overview-actions">
          <el-button :loading="reloading" :icon="Refresh" @click="handleReloadUser">
            刷新资料
          </el-button>
          <el-button
            type="danger"
            plain
            :loading="authStore.loggingOut"
            :icon="SwitchButton"
            @click="handleLogout"
          >
            退出登录
          </el-button>
        </div>
      </section>

      <!-- 核心信息两栏网格 -->
      <div class="info-grid">
        <section class="svp-card panel-card">
          <div class="panel-header">
            <div>
              <h2 class="panel-title">个人资料</h2>
              <p class="panel-subtitle">当前登录账号的基础档案信息</p>
            </div>
          </div>

          <el-descriptions :column="1" border class="profile-descriptions">
            <el-descriptions-item label="用户 ID">
              <div class="value-action-cell">
                <span class="mono-text">{{ authStore.user.userId }}</span>
                <el-button link type="primary" :icon="CopyDocument" @click="copyUserId">
                  复制
                </el-button>
              </div>
            </el-descriptions-item>

            <el-descriptions-item label="当前昵称">
              <div class="value-action-cell">
                <span>{{ authStore.user.nickname }}</span>
                <el-button
                  link
                  type="primary"
                  :icon="EditPen"
                  @click="nicknameDialogVisible = true"
                >
                  修改
                </el-button>
              </div>
            </el-descriptions-item>

            <el-descriptions-item label="登录手机号">
              <span class="mono-text">{{ authStore.user.phone }}</span>
            </el-descriptions-item>

            <el-descriptions-item label="账号状态">
              <span class="status-inline">
                <el-icon class="status-ok-icon"><CircleCheckFilled /></el-icon>
                <span>{{ authStore.user.accountStatus === 'ACTIVE' ? '正常' : '已停用' }}</span>
              </span>
            </el-descriptions-item>

            <el-descriptions-item label="账号角色">
              <div class="value-action-cell">
                <div class="role-tags">
                  <el-tag
                    v-for="role in authStore.user.roles"
                    :key="role"
                    size="small"
                    :type="role === 'PLATFORM_ADMIN' ? 'warning' : role === 'MERCHANT' ? 'success' : 'info'"
                    effect="plain"
                  >
                    {{ roleLabels[role] ?? role }}
                  </el-tag>
                </div>

                <div v-if="canShowMerchantEntry" class="merchant-entry">
                  <el-tag
                    v-if="myMerchantApplication?.merchantStatus === 'PENDING'"
                    size="small"
                    type="warning"
                    effect="light"
                  >
                    入驻审核中
                  </el-tag>
                  <el-tag
                    v-else-if="myMerchantApplication?.merchantStatus === 'REJECTED'"
                    size="small"
                    type="danger"
                    effect="light"
                  >
                    申请已驳回
                  </el-tag>
                  <el-tag
                    v-else-if="myMerchantApplication?.merchantStatus === 'ACTIVE'"
                    size="small"
                    type="success"
                    effect="light"
                  >
                    已通过，请重登
                  </el-tag>
                  <el-tag
                    v-else-if="myMerchantApplication?.merchantStatus === 'DISABLED'"
                    size="small"
                    type="danger"
                    effect="light"
                  >
                    商家已停用
                  </el-tag>

                  <el-button
                    link
                    type="primary"
                    :icon="Shop"
                    @click="merchantDialogVisible = true"
                  >
                    {{
                      !myMerchantApplication
                        ? '申请成为商家'
                        : myMerchantApplication.merchantStatus === 'REJECTED'
                          ? '修改重提'
                          : '查看进度'
                    }}
                  </el-button>
                </div>
              </div>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="svp-card panel-card">
          <div class="panel-header">
            <div>
              <h2 class="panel-title">账户安全</h2>
              <p class="panel-subtitle">账号绑定信息与登录安全设置</p>
            </div>
          </div>

          <div class="security-items">
            <div class="security-row">
              <div class="security-main">
                <div class="security-label">绑定手机号</div>
                <div class="security-desc">
                  用于账号登录与身份验证（<span class="mono-text">{{ authStore.user.phone }}</span>）
                </div>
              </div>
              <div class="security-actions">
                <el-tag size="small" type="success" effect="plain">已绑定</el-tag>
                <el-button size="small" @click="phoneDialogVisible = true">
                  更换手机号
                </el-button>
              </div>
            </div>

            <div class="security-row">
              <div class="security-main">
                <div class="security-label">登录密码</div>
                <div class="security-desc">支持使用手机号与登录密码验证访问系统</div>
              </div>
              <div class="security-actions">
                <el-tag size="small" type="info" effect="plain">已设置</el-tag>
                <el-button size="small" @click="passwordDialogVisible = true">
                  修改密码
                </el-button>
              </div>
            </div>

            <div class="security-row">
              <div class="security-main">
                <div class="security-label">账号可用状态</div>
                <div class="security-desc">当前账号处于正常启用状态，可使用预约与订单服务</div>
              </div>
              <el-tag
                size="small"
                :type="authStore.user.accountStatus === 'ACTIVE' ? 'success' : 'danger'"
                effect="plain"
              >
                {{ authStore.user.accountStatus === 'ACTIVE' ? '正常可用' : '已停用' }}
              </el-tag>
            </div>
          </div>
        </section>
      </div>

      <!-- 后续业务工作区预留 -->
      <section class="svp-card panel-card">
        <div class="panel-header">
          <div>
            <h2 class="panel-title">业务功能导航</h2>
            <p class="panel-subtitle">
              场馆发现、场地预约、订单管理与运营能力将按版本规划逐步开放
            </p>
          </div>
        </div>

        <div class="modules-grid">
          <div v-for="mod in plannedModules" :key="mod.id" class="module-tile">
            <div class="module-tile-top">
              <div class="module-icon-wrap">
                <el-icon><component :is="iconMap[mod.icon]" /></el-icon>
              </div>
              <el-tag size="small" type="info" effect="plain">后续接入</el-tag>
            </div>
            <div class="module-name">{{ mod.label }}</div>
            <p class="module-desc">{{ mod.description }}</p>
          </div>
        </div>
      </section>
    </template>

    <EditNicknameDialog
      v-model="nicknameDialogVisible"
      :current-nickname="authStore.user?.nickname ?? ''"
      @success="handleNicknameUpdated"
    />

    <ChangePhoneDialog
      v-model="phoneDialogVisible"
      :current-phone="authStore.user?.phone ?? ''"
      @success="handlePhoneChanged"
    />

    <ChangePasswordDialog
      v-model="passwordDialogVisible"
      @success="handlePasswordChanged"
    />

    <MerchantApplicationDialog
      v-model="merchantDialogVisible"
      :application="myMerchantApplication"
      @success="handleMerchantApplicationSuccess"
    />
  </div>
</template>

<style scoped>
.dashboard-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.error-card {
  padding: 20px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.error-card-main {
  display: flex;
  align-items: center;
  gap: 12px;
}

.error-icon {
  font-size: 22px;
  color: var(--svp-warning);
}

.error-title {
  font-weight: 600;
  color: var(--svp-text-primary);
}

.error-desc {
  margin-top: 2px;
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.error-actions {
  display: flex;
  gap: 10px;
}

.overview-banner {
  padding: 22px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.overview-main {
  display: flex;
  align-items: center;
  gap: 16px;
}

.overview-avatar {
  width: 50px;
  height: 50px;
  border-radius: var(--svp-radius-lg);
  background-color: var(--svp-primary);
  color: #ffffff;
  font-size: 20px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.overview-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.overview-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.overview-name {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.overview-sub-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.dot-sep {
  color: var(--svp-border-strong);
}

.overview-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.info-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}

.panel-card {
  padding: 20px 24px;
}

.panel-header {
  margin-bottom: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--svp-border);
}

.panel-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.panel-subtitle {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--svp-text-muted);
}

.profile-descriptions :deep(.el-descriptions__label) {
  width: 112px;
  font-weight: 500;
  color: var(--svp-text-secondary);
  background-color: var(--svp-bg-subtle);
}

.value-action-cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.status-inline {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 500;
  color: var(--svp-success);
}

.status-ok-icon {
  font-size: 15px;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.merchant-entry {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.security-items {
  display: flex;
  flex-direction: column;
}

.security-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 0;
  border-bottom: 1px solid var(--svp-border);
}

.security-row:first-child {
  padding-top: 2px;
}

.security-row:last-child {
  border-bottom: 0;
  padding-bottom: 2px;
}

.security-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.security-label {
  font-size: 13.5px;
  font-weight: 500;
  color: var(--svp-text-primary);
}

.security-desc {
  font-size: 12px;
  color: var(--svp-text-muted);
  line-height: 1.45;
}

.security-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.modules-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 14px;
}

.module-tile {
  padding: 16px;
  border: 1px solid var(--svp-border);
  border-radius: var(--svp-radius-md);
  background-color: var(--svp-bg-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.module-tile-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.module-icon-wrap {
  width: 32px;
  height: 32px;
  border-radius: var(--svp-radius-md);
  background-color: var(--svp-bg-card);
  border: 1px solid var(--svp-border);
  color: var(--svp-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
}

.module-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-text-primary);
}

.module-desc {
  margin: 0;
  font-size: 12.5px;
  color: var(--svp-text-muted);
  line-height: 1.5;
}

@media (max-width: 960px) {
  .info-grid {
    grid-template-columns: 1fr;
  }
}
</style>
