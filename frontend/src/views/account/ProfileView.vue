<script setup lang="ts">
import { useRouter } from 'vue-router';
import {
  Calendar,
  ChevronRight,
  Lock,
  LogOut,
  Pencil,
  Phone,
  ReceiptText,
  RefreshCw,
  ShieldCheck,
  Store,
} from 'lucide-vue-next';
import ChangePasswordDialog from '@/components/account/ChangePasswordDialog.vue';
import ChangePhoneDialog from '@/components/account/ChangePhoneDialog.vue';
import EditNicknameDialog from '@/components/account/EditNicknameDialog.vue';
import MerchantApplicationDialog from '@/components/merchant/MerchantApplicationDialog.vue';
import {
  AppButton,
  AppConfirmModal,
  AppErrorState,
  StatusBadge,
} from '@/components/ui';
import { useAccountProfile } from '@/composables/useAccountProfile';
import {
  ACCOUNT_STATUS_SPEC,
  MERCHANT_STATUS_SPEC,
  ROLE_CODE_SPEC,
} from '@/domain/statusRegistry';

const router = useRouter();
const {
  authStore,
  merchantStore,
  reloading,
  bookingCount,
  orderCount,
  nicknameModalOpen,
  phoneModalOpen,
  passwordModalOpen,
  merchantDrawerOpen,
  logoutConfirmOpen,
  myMerchantApplication,
  isMerchant,
  isAdmin,
  canShowMerchantEntry,
  avatarInitial,
  handleReloadUser,
  handleMerchantApplicationSuccess,
  handleNicknameUpdated,
  handlePhoneChanged,
  handlePasswordChanged,
  executeLogout,
} = useAccountProfile();
</script>

<template>
  <div class="mx-auto max-w-[900px] space-y-6">
    <!-- Bootstrap Error Fallback -->
    <AppErrorState
      v-if="authStore.bootstrapError && !authStore.user"
      variant="card"
      title="暂时无法加载个人资料"
      :description="authStore.bootstrapError"
      retry-text="重新加载"
      :retrying="reloading"
      @retry="handleReloadUser"
    >
      <template #actions>
        <AppButton variant="secondary" @click="logoutConfirmOpen = true">返回登录</AppButton>
      </template>
    </AppErrorState>

    <template v-if="authStore.user">
      <!-- 1. Profile Identity Header Card -->
      <section class="flex items-center justify-between gap-6 rounded-card border border-border-subtle bg-surface p-6">
        <div class="flex items-center gap-5 min-w-0">
          <div class="flex h-16 w-16 shrink-0 items-center justify-center rounded-card border border-border-default bg-surface-subtle text-2xl font-semibold text-ink select-none">
            {{ avatarInitial }}
          </div>

          <div class="min-w-0 space-y-2">
            <div class="flex items-center gap-2.5 flex-wrap">
              <h1 class="text-[22px] font-semibold tracking-[-0.015em] text-ink truncate">
                {{ authStore.user.nickname }}
              </h1>
              <StatusBadge :spec="ACCOUNT_STATUS_SPEC[authStore.user.accountStatus]" />
            </div>

            <div class="text-sm text-ink-secondary num-tabular">
              绑定手机号：{{ authStore.user.phone }}
            </div>

            <div class="flex flex-wrap items-center gap-1.5">
              <StatusBadge
                v-for="role in authStore.user.roles"
                :key="role"
                :spec="ROLE_CODE_SPEC[role]"
                compact
              />
            </div>
          </div>
        </div>

        <div class="flex items-center gap-2.5 shrink-0">
          <AppButton variant="secondary" :loading="reloading" @click="handleReloadUser">
            <template #icon>
              <RefreshCw class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </template>
            刷新资料
          </AppButton>
          <AppButton
            variant="danger-outline"
            :loading="authStore.loggingOut"
            @click="logoutConfirmOpen = true"
          >
            <template #icon>
              <LogOut class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </template>
            退出登录
          </AppButton>
        </div>
      </section>

      <!-- 2. Activity Summary Links (Bookings & Orders) -->
      <section class="grid grid-cols-2 gap-4" aria-label="我的运动记录">
        <router-link
          to="/bookings"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
        >
          <span class="flex h-11 w-11 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <Calendar class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-xs font-medium text-ink-muted">我的预约</div>
            <div class="mt-0.5 text-xl font-semibold text-ink num-tabular">
              {{ bookingCount !== null ? `${bookingCount} 笔` : '查看行程' }}
            </div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </router-link>

        <router-link
          to="/orders"
          class="group flex items-center gap-4 rounded-card border border-border-subtle bg-surface p-5 transition-colors duration-120 hover:border-border-strong hover:bg-surface-subtle"
        >
          <span class="flex h-11 w-11 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary group-hover:text-brand">
            <ReceiptText class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <div class="text-xs font-medium text-ink-muted">我的订单</div>
            <div class="mt-0.5 text-xl font-semibold text-ink num-tabular">
              {{ orderCount !== null ? `${orderCount} 笔` : '查看账单' }}
            </div>
          </div>
          <ChevronRight class="h-4 w-4 shrink-0 text-ink-muted group-hover:text-ink" :stroke-width="1.5" aria-hidden="true" />
        </router-link>
      </section>

      <!-- 3. Account & Security Grouped Settings -->
      <section class="rounded-card border border-border-subtle bg-surface" aria-label="账号与安全设置">
        <div class="border-b border-border-subtle px-6 py-4">
          <h2 class="text-base font-semibold text-ink">账号与安全</h2>
          <p class="mt-0.5 text-xs text-ink-muted">维护个人显示昵称、绑定登录手机号与账号密码</p>
        </div>

        <div class="divide-y divide-border-subtle px-6">
          <div class="flex items-center justify-between gap-4 py-4">
            <div class="flex items-center gap-3.5 min-w-0">
              <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary">
                <Pencil class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
              </span>
              <div class="min-w-0">
                <div class="text-sm font-semibold text-ink">运动昵称</div>
                <div class="mt-0.5 text-xs text-ink-muted truncate">
                  当前显示为「{{ authStore.user.nickname }}」
                </div>
              </div>
            </div>
            <AppButton variant="secondary" size="sm" @click="nicknameModalOpen = true">
              修改昵称
            </AppButton>
          </div>

          <div class="flex items-center justify-between gap-4 py-4">
            <div class="flex items-center gap-3.5 min-w-0">
              <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary">
                <Phone class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
              </span>
              <div class="min-w-0">
                <div class="text-sm font-semibold text-ink">登录手机号</div>
                <div class="mt-0.5 text-xs text-ink-muted">
                  当前绑定 <span class="font-medium text-ink-secondary num-tabular">{{ authStore.user.phone }}</span>，变更后其他设备会话将立即失效
                </div>
              </div>
            </div>
            <AppButton variant="secondary" size="sm" @click="phoneModalOpen = true">
              更换手机号
            </AppButton>
          </div>

          <div class="flex items-center justify-between gap-4 py-4">
            <div class="flex items-center gap-3.5 min-w-0">
              <span class="flex h-9 w-9 shrink-0 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-secondary">
                <Lock class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
              </span>
              <div class="min-w-0">
                <div class="text-sm font-semibold text-ink">登录密码</div>
                <div class="mt-0.5 text-xs text-ink-muted">
                  修改密码后全部设备需使用新密码重新登录
                </div>
              </div>
            </div>
            <AppButton variant="secondary" size="sm" @click="passwordModalOpen = true">
              修改密码
            </AppButton>
          </div>
        </div>
      </section>

      <!-- 4. Merchant Onboarding / Role Workspace Section -->
      <section
        v-if="canShowMerchantEntry"
        class="flex items-center justify-between gap-6 rounded-card border border-border-subtle bg-surface p-6"
      >
        <div class="flex items-start gap-4 min-w-0">
          <span class="flex h-11 w-11 shrink-0 items-center justify-center rounded-control border border-brand-border bg-brand-soft text-brand">
            <Store class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 space-y-1">
            <div class="flex items-center gap-2.5 flex-wrap">
              <h2 class="text-base font-semibold text-ink">场馆合作入驻</h2>
              <StatusBadge
                v-if="myMerchantApplication"
                :spec="MERCHANT_STATUS_SPEC[myMerchantApplication.merchantStatus]"
                compact
              />
            </div>
            <p class="text-xs leading-relaxed text-ink-secondary">
              <template v-if="myMerchantApplication?.merchantStatus === 'REJECTED'">
                上次入驻申请未通过{{ myMerchantApplication.reviewReason ? `（原因：${myMerchantApplication.reviewReason}）` : '' }}，可在右侧抽屉修改资料并重新提交。
              </template>
              <template v-else-if="myMerchantApplication?.merchantStatus === 'PENDING'">
                您的入驻申请正在平台审核中，可随时查看当前提交的经营主体信息。
              </template>
              <template v-else-if="myMerchantApplication?.merchantStatus === 'ACTIVE'">
                您的商家资格已审核通过，若顶栏暂未显示商家入口请退出并重新登录。
              </template>
              <template v-else>
                经营体育场馆？使用当前账号直接申请入驻星动场，在线管理场地排期、分时价格与订单。
              </template>
            </p>
          </div>
        </div>

        <AppButton variant="primary" size="md" @click="merchantDrawerOpen = true">
          {{
            !myMerchantApplication
              ? '申请成为商家'
              : myMerchantApplication.merchantStatus === 'REJECTED'
                ? '修改并重新提交'
                : '查看申请进度'
          }}
        </AppButton>
      </section>

      <section
        v-else-if="isMerchant || isAdmin"
        class="flex items-center justify-between gap-6 rounded-card border border-border-subtle bg-surface p-6"
      >
        <div class="flex items-start gap-4 min-w-0">
          <span
            :class="[
              'flex h-11 w-11 shrink-0 items-center justify-center rounded-control border',
              isMerchant && merchantStore.isDisabled
                ? 'border-status-danger-border bg-status-danger-bg text-status-danger-text'
                : 'border-brand-border bg-brand-soft text-brand',
            ]"
          >
            <ShieldCheck v-if="isAdmin" class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
            <Store v-else class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
          </span>
          <div class="min-w-0 space-y-1">
            <h2 class="text-base font-semibold text-ink">
              {{
                isAdmin
                  ? '平台运营管理台'
                  : merchantStore.isDisabled
                    ? '商家工作台（主体已停用 · 只读模式）'
                    : '商家工作台'
              }}
            </h2>
            <p class="text-xs leading-relaxed text-ink-secondary">
              {{
                isAdmin
                  ? '处理商家与场馆入驻审核、治理申诉仲裁、平台用户与全站订单监控。'
                  : merchantStore.isDisabled
                    ? `停用原因：${merchantStore.disableReason || '当前仅支持只读浏览历史数据，请前往申诉记录提交主体恢复申诉。'}`
                    : '管理名下场馆基础资料、场地启停、营业排期、分时价格规则与商家订单。'
              }}
            </p>
          </div>
        </div>

        <AppButton
          :variant="isMerchant && merchantStore.isDisabled ? 'danger' : 'primary'"
          size="md"
          @click="
            router.push(
              isAdmin
                ? { name: 'admin' }
                : merchantStore.isDisabled
                  ? '/merchant/appeals'
                  : { name: 'merchant' },
            )
          "
        >
          {{ isMerchant && merchantStore.isDisabled ? '前往申诉恢复' : '进入工作台' }}
        </AppButton>
      </section>
    </template>

    <!-- Controlled Account Security Modals & Merchant Application Drawer -->
    <EditNicknameDialog
      v-model="nicknameModalOpen"
      :current-nickname="authStore.user?.nickname ?? ''"
      @success="handleNicknameUpdated"
    />

    <ChangePhoneDialog
      v-model="phoneModalOpen"
      :current-phone="authStore.user?.phone ?? ''"
      @success="handlePhoneChanged"
    />

    <ChangePasswordDialog
      v-model="passwordModalOpen"
      @success="handlePasswordChanged"
    />

    <MerchantApplicationDialog
      v-model="merchantDrawerOpen"
      :application="myMerchantApplication"
      @success="handleMerchantApplicationSuccess"
    />

    <AppConfirmModal
      v-model:open="logoutConfirmOpen"
      title="确认退出登录"
      description="退出后将立即吊销当前设备会话，不影响您名下已创建的预约与订单。"
      tone="danger"
      confirm-text="确认退出"
      :busy="authStore.loggingOut"
      @confirm="executeLogout"
    />
  </div>
</template>
