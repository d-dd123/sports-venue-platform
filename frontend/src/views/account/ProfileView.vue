<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  ArrowRight,
  Calendar,
  EditPen,
  Lock,
  Phone,
  Refresh,
  Setting,
  Shop,
  SwitchButton,
  Tickets,
  WarningFilled,
} from '@element-plus/icons-vue';
import { bookingApi } from '@/api/booking';
import { merchantApi } from '@/api/merchant';
import { orderApi } from '@/api/order';
import ChangePasswordDialog from '@/components/account/ChangePasswordDialog.vue';
import ChangePhoneDialog from '@/components/account/ChangePhoneDialog.vue';
import EditNicknameDialog from '@/components/account/EditNicknameDialog.vue';
import MerchantApplicationDialog from '@/components/merchant/MerchantApplicationDialog.vue';
import { useAuthStore } from '@/stores/auth';
import { useMerchantStore } from '@/stores/merchant';
import { isApiRequestError } from '@/types/api';
import type { RoleCode, UserProfile } from '@/types/auth';
import type { MerchantApplication } from '@/types/merchant';

const router = useRouter();
const authStore = useAuthStore();

const reloading = ref(false);
const bookingCount = ref<number | null>(null);
const orderCount = ref<number | null>(null);

const nicknameDialogVisible = ref(false);
const phoneDialogVisible = ref(false);
const passwordDialogVisible = ref(false);
const merchantDialogVisible = ref(false);
const myMerchantApplication = ref<MerchantApplication | null>(null);

const isMerchant = computed(() => authStore.hasRole(['MERCHANT']));
const isAdmin = computed(() => authStore.hasRole(['PLATFORM_ADMIN']));
const canShowMerchantEntry = computed(
  () => Boolean(authStore.user) && !isMerchant.value && !isAdmin.value,
);

const roleLabels: Record<RoleCode, string> = {
  USER: '运动会员',
  MERCHANT: '合作商家',
  PLATFORM_ADMIN: '平台管理员',
};

async function loadOverviewCounts(): Promise<void> {
  const [bookingRes, orderRes] = await Promise.allSettled([
    bookingApi.listMyBookings({ page: 1, pageSize: 1 }),
    orderApi.listMyOrders({ page: 1, pageSize: 1 }),
  ]);
  if (bookingRes.status === 'fulfilled') {
    bookingCount.value = bookingRes.value.total;
  }
  if (orderRes.status === 'fulfilled') {
    orderCount.value = orderRes.value.total;
  }
}

async function loadMyMerchantApplication(): Promise<void> {
  if (isMerchant.value) {
    myMerchantApplication.value = null;
    await useMerchantStore().fetchMyMerchant();
    return;
  }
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
    await Promise.all([loadMyMerchantApplication(), loadOverviewCounts()]);
    ElMessage.success('个人资料已同步');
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

function handleNicknameUpdated(): void {
  ElMessage.success('昵称已更新');
}

async function handlePhoneChanged(result: {
  profile: UserProfile;
  phoneChanged: boolean;
  reloggedIn: boolean;
}): Promise<void> {
  if (result.phoneChanged && result.reloggedIn) {
    ElMessage.success(`手机号已更换为 ${result.profile.phone}`);
    return;
  }
  if (result.phoneChanged) {
    ElMessage.warning(`手机号已更换为 ${result.profile.phone}，请使用新手机号重新登录`);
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
    ElMessage.success('已安全退出登录');
    await router.replace({ name: 'login' });
  } catch (error) {
    ElMessage.error(
      isApiRequestError(error) ? error.message : '退出登录失败，请稍后重试',
    );
  }
}

onMounted(() => {
  void loadMyMerchantApplication();
  void loadOverviewCounts();
});
</script>

<template>
  <div class="profile-page">
    <div v-if="authStore.bootstrapError && !authStore.user" class="svp-surface-card error-card">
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
      <!-- 顶部个人名片 -->
      <section class="svp-surface-card profile-hero">
        <div class="hero-left">
          <div class="profile-avatar">
            {{ Array.from(authStore.user.nickname)[0] || '星' }}
          </div>
          <div class="profile-meta">
            <div class="name-row">
              <h1 class="profile-name">{{ authStore.user.nickname }}</h1>
              <el-tag
                size="small"
                :type="authStore.user.accountStatus === 'ACTIVE' ? 'success' : 'danger'"
                effect="light"
              >
                {{ authStore.user.accountStatus === 'ACTIVE' ? '正常使用中' : '账号已停用' }}
              </el-tag>
            </div>
            <div class="phone-row mono-text">绑定手机：{{ authStore.user.phone }}</div>
            <div class="role-row">
              <el-tag
                v-for="role in authStore.user.roles"
                :key="role"
                size="small"
                effect="plain"
              >
                {{ roleLabels[role] ?? role }}
              </el-tag>
            </div>
          </div>
        </div>

        <div class="hero-actions">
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

      <!-- 我的运动记录快捷入口 -->
      <div class="stats-grid">
        <button type="button" class="svp-surface-card stat-card" @click="router.push({ name: 'bookings' })">
          <div class="stat-icon is-green">
            <el-icon><Calendar /></el-icon>
          </div>
          <div class="stat-main">
            <span class="stat-label">我的预约</span>
            <strong class="stat-value mono-text">
              {{ bookingCount !== null ? `${bookingCount} 笔` : '查看行程' }}
            </strong>
          </div>
          <el-icon class="stat-arrow"><ArrowRight /></el-icon>
        </button>

        <button type="button" class="svp-surface-card stat-card" @click="router.push({ name: 'orders' })">
          <div class="stat-icon is-dark">
            <el-icon><Tickets /></el-icon>
          </div>
          <div class="stat-main">
            <span class="stat-label">我的订单</span>
            <strong class="stat-value mono-text">
              {{ orderCount !== null ? `${orderCount} 笔` : '查看订单' }}
            </strong>
          </div>
          <el-icon class="stat-arrow"><ArrowRight /></el-icon>
        </button>
      </div>

      <!-- 账号与安全设置（简洁列表风格） -->
      <section class="svp-surface-card settings-card">
        <div class="card-head">
          <h2 class="card-title">账号与安全</h2>
          <p class="card-subtitle">维护个人昵称、登录手机号与密码安全</p>
        </div>

        <div class="setting-list">
          <div class="setting-row">
            <div class="setting-left">
              <div class="setting-icon"><el-icon><EditPen /></el-icon></div>
              <div>
                <div class="setting-label">运动昵称</div>
                <div class="setting-desc">当前显示为「{{ authStore.user.nickname }}」</div>
              </div>
            </div>
            <el-button size="small" @click="nicknameDialogVisible = true">修改昵称</el-button>
          </div>

          <div class="setting-row">
            <div class="setting-left">
              <div class="setting-icon"><el-icon><Phone /></el-icon></div>
              <div>
                <div class="setting-label">绑定手机号</div>
                <div class="setting-desc">
                  当前绑定 <span class="mono-text">{{ authStore.user.phone }}</span>，用于登录与预约联系
                </div>
              </div>
            </div>
            <el-button size="small" @click="phoneDialogVisible = true">更换手机号</el-button>
          </div>

          <div class="setting-row">
            <div class="setting-left">
              <div class="setting-icon"><el-icon><Lock /></el-icon></div>
              <div>
                <div class="setting-label">登录密码</div>
                <div class="setting-desc">定期更新密码有助于保障账号安全</div>
              </div>
            </div>
            <el-button size="small" @click="passwordDialogVisible = true">修改密码</el-button>
          </div>
        </div>
      </section>

      <!-- 商家合作或工作台入口 -->
      <section v-if="canShowMerchantEntry" class="svp-surface-card partner-card">
        <div class="partner-main">
          <div class="partner-icon"><el-icon><Shop /></el-icon></div>
          <div>
            <div class="partner-title-row">
              <h2 class="card-title">场馆合作入驻</h2>
              <el-tag
                v-if="myMerchantApplication?.merchantStatus === 'PENDING'"
                size="small"
                type="warning"
              >
                入驻审核中
              </el-tag>
              <el-tag
                v-else-if="myMerchantApplication?.merchantStatus === 'REJECTED'"
                size="small"
                type="danger"
              >
                申请未通过
              </el-tag>
              <el-tag
                v-else-if="myMerchantApplication?.merchantStatus === 'ACTIVE'"
                size="small"
                type="success"
              >
                已通过，请重新登录
              </el-tag>
              <el-tag
                v-else-if="myMerchantApplication?.merchantStatus === 'DISABLED'"
                size="small"
                type="danger"
              >
                合作已停用
              </el-tag>
            </div>
            <p class="card-subtitle">
              经营体育场馆？申请入驻星动场，在线管理场地排期、价格与预约订单。
            </p>
          </div>
        </div>
        <el-button type="primary" @click="merchantDialogVisible = true">
          {{
            !myMerchantApplication
              ? '申请成为商家'
              : myMerchantApplication.merchantStatus === 'REJECTED'
                ? '修改并重新提交'
                : '查看申请进度'
          }}
        </el-button>
      </section>

      <section v-else-if="isMerchant || isAdmin" class="svp-surface-card partner-card">
        <div class="partner-main">
          <div class="partner-icon">
            <el-icon><component :is="isAdmin ? Setting : Shop" /></el-icon>
          </div>
          <div>
            <h2 class="card-title">
              {{
                isAdmin
                  ? '平台管理后台'
                  : useMerchantStore().isDisabled
                    ? '商家工作台（主体已停用 · 只读模式）'
                    : '商家工作台'
              }}
            </h2>
            <p class="card-subtitle">
              {{
                isAdmin
                  ? '审核商家与场馆入驻、管理平台用户与全站订单'
                  : useMerchantStore().isDisabled
                    ? `停用原因：${useMerchantStore().disableReason || '当前可只读查看历史数据，并前往申诉记录提交恢复申诉'}`
                    : '管理您的运动场馆、场地排期、分时价格与经营订单'
              }}
            </p>
          </div>
        </div>
        <el-button
          :type="isMerchant && useMerchantStore().isDisabled ? 'danger' : 'primary'"
          @click="
            router.push(
              isAdmin
                ? { name: 'admin' }
                : useMerchantStore().isDisabled
                  ? '/merchant/appeals'
                  : { name: 'merchant' },
            )
          "
        >
          {{ isMerchant && useMerchantStore().isDisabled ? '前往申诉恢复' : '进入工作台' }}
        </el-button>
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
.profile-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
  max-width: 860px;
  margin: 0 auto;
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
  color: var(--svp-ink);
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

.profile-hero {
  padding: 26px 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.hero-left {
  display: flex;
  align-items: center;
  gap: 18px;
}

.profile-avatar {
  width: 64px;
  height: 64px;
  border-radius: 999px;
  background-color: var(--svp-ink);
  color: var(--svp-primary);
  font-size: 24px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.profile-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.name-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.profile-name {
  margin: 0;
  font-size: 21px;
  font-weight: 700;
  color: var(--svp-ink);
}

.phone-row {
  font-size: 13px;
  color: var(--svp-text-secondary);
}

.role-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.hero-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.stat-card {
  padding: 18px 22px;
  border: 1px solid var(--svp-border);
  display: flex;
  align-items: center;
  gap: 14px;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition: border-color 0.15s ease, transform 0.15s ease, box-shadow 0.15s ease;
}

.stat-card:hover {
  border-color: var(--svp-primary);
  transform: translateY(-2px);
  box-shadow: var(--svp-shadow-sm);
}

.stat-icon {
  width: 44px;
  height: 44px;
  border-radius: var(--svp-radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.stat-icon.is-green {
  background: var(--svp-primary-soft);
  color: var(--svp-primary-hover);
}

.stat-icon.is-dark {
  background: var(--svp-bg-subtle);
  color: var(--svp-ink);
}

.stat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.stat-label {
  font-size: 13px;
  color: var(--svp-text-muted);
}

.stat-value {
  font-size: 18px;
  font-weight: 700;
  color: var(--svp-ink);
}

.stat-arrow {
  color: var(--svp-text-muted);
}

.settings-card {
  padding: 22px 26px;
}

.card-head {
  padding-bottom: 14px;
  border-bottom: 1px solid var(--svp-border);
}

.card-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--svp-ink);
}

.card-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--svp-text-muted);
}

.setting-list {
  display: flex;
  flex-direction: column;
}

.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 16px 0;
  border-bottom: 1px solid var(--svp-border);
}

.setting-row:last-child {
  border-bottom: 0;
  padding-bottom: 4px;
}

.setting-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.setting-icon {
  width: 36px;
  height: 36px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
}

.setting-label {
  font-size: 14px;
  font-weight: 600;
  color: var(--svp-ink);
}

.setting-desc {
  font-size: 12.5px;
  color: var(--svp-text-muted);
  margin-top: 2px;
}

.partner-card {
  padding: 20px 26px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
}

.partner-main {
  display: flex;
  align-items: center;
  gap: 14px;
}

.partner-icon {
  width: 44px;
  height: 44px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-energy-soft);
  color: var(--svp-energy);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.partner-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

@media (max-width: 640px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
}
</style>
