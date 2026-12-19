import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import { appEnv } from '@/config/env';
import { useAuthStore } from '@/stores/auth';
import type { RoleCode } from '@/types/auth';

declare module 'vue-router' {
  interface RouteMeta {
    title?: string;
    requiresAuth?: boolean;
    guestOnly?: boolean;
    roles?: RoleCode[];
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/LoginView.vue'),
    meta: {
      title: '登录',
      guestOnly: true,
    },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/auth/RegisterView.vue'),
    meta: {
      title: '注册账号',
      guestOnly: true,
    },
  },
  {
    path: '/',
    component: () => import('@/layouts/v2/ConsumerShell.vue'),
    meta: {
      requiresAuth: true,
    },
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/DashboardView.vue'),
        meta: {
          title: '首页',
          requiresAuth: true,
        },
      },
      {
        path: 'venues',
        name: 'venues',
        component: () => import('@/views/venue/VenueDiscoveryView.vue'),
        meta: {
          title: '找场馆',
          requiresAuth: true,
        },
      },
      {
        path: 'venues/:venueId',
        name: 'venue-detail',
        component: () => import('@/views/venue/VenueDiscoveryDetailView.vue'),
        meta: {
          title: '场馆详情',
          requiresAuth: true,
        },
      },
      {
        path: 'bookings',
        name: 'bookings',
        component: () => import('@/views/booking/MyBookingsView.vue'),
        meta: {
          title: '我的预约',
          requiresAuth: true,
        },
      },
      {
        path: 'orders',
        name: 'orders',
        component: () => import('@/views/order/MyOrdersView.vue'),
        meta: {
          title: '我的订单',
          requiresAuth: true,
        },
      },
      {
        path: 'orders/:orderId',
        name: 'order-detail',
        component: () => import('@/views/order/OrderDetailView.vue'),
        meta: {
          title: '订单详情',
          requiresAuth: true,
        },
      },
      {
        path: 'profile',
        name: 'profile',
        component: () => import('@/views/account/ProfileView.vue'),
        meta: {
          title: '个人中心',
          requiresAuth: true,
        },
      },
    ],
  },
  {
    path: '/merchant',
    component: () => import('@/layouts/v2/MerchantShell.vue'),
    meta: {
      requiresAuth: true,
      roles: ['MERCHANT'],
    },
    children: [
      {
        path: '',
        name: 'merchant',
        component: () => import('@/views/merchant/MerchantVenueView.vue'),
        meta: {
          title: '经营概览',
          requiresAuth: true,
          roles: ['MERCHANT'],
        },
      },
      {
        path: 'orders',
        name: 'merchant-orders',
        component: () => import('@/views/merchant/MerchantOrderView.vue'),
        meta: {
          title: '商家订单',
          requiresAuth: true,
          roles: ['MERCHANT'],
        },
      },
      {
        path: 'appeals',
        name: 'merchant-appeals',
        component: () => import('@/views/merchant/MerchantAppealView.vue'),
        meta: {
          title: '治理申诉记录',
          requiresAuth: true,
          roles: ['MERCHANT'],
        },
      },
      {
        path: 'venues/:venueId',
        name: 'merchant-venue-detail',
        component: () => import('@/views/merchant/MerchantVenueDetailView.vue'),
        meta: {
          title: '场馆与场地管理',
          requiresAuth: true,
          roles: ['MERCHANT'],
        },
      },
    ],
  },
  {
    path: '/admin',
    component: () => import('@/layouts/v2/AdminShell.vue'),
    meta: {
      requiresAuth: true,
      roles: ['PLATFORM_ADMIN'],
    },
    children: [
      {
        path: '',
        name: 'admin',
        component: () => import('@/views/admin/AdminMerchantView.vue'),
        meta: {
          title: '审核与运营治理',
          requiresAuth: true,
          roles: ['PLATFORM_ADMIN'],
        },
      },
      {
        path: 'appeals',
        name: 'admin-appeals',
        component: () => import('@/views/admin/AdminAppealView.vue'),
        meta: {
          title: '治理申诉仲裁',
          requiresAuth: true,
          roles: ['PLATFORM_ADMIN'],
        },
      },
      {
        path: 'venues/:venueId',
        name: 'admin-venue-detail',
        component: () => import('@/views/admin/AdminVenueDetailView.vue'),
        meta: {
          title: '场馆详情与监管',
          requiresAuth: true,
          roles: ['PLATFORM_ADMIN'],
        },
      },
      {
        path: 'users',
        name: 'admin-users',
        component: () => import('@/views/admin/AdminUserView.vue'),
        meta: {
          title: '用户管理',
          requiresAuth: true,
          roles: ['PLATFORM_ADMIN'],
        },
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('@/views/admin/AdminOrderView.vue'),
        meta: {
          title: '平台订单',
          requiresAuth: true,
          roles: ['PLATFORM_ADMIN'],
        },
      },
    ],
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/error/ForbiddenView.vue'),
    meta: {
      title: '无权限访问',
    },
  },
  {
    path: '/404',
    name: 'not-found',
    component: () => import('@/views/error/NotFoundView.vue'),
    meta: {
      title: '页面不存在',
    },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'catch-all-not-found',
    component: () => import('@/views/error/NotFoundView.vue'),
    meta: {
      title: '页面不存在',
    },
  },
];

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
});

/**
 * 校验 redirect 查询参数，仅允许站内相对路径，防止开放重定向漏洞。
 */
export function resolveSafeRedirect(rawRedirect: unknown): string {
  if (typeof rawRedirect !== 'string') {
    return '/dashboard';
  }
  const trimmed = rawRedirect.trim();
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) {
    return '/dashboard';
  }
  return trimmed;
}

router.beforeEach(async (to) => {
  const authStore = useAuthStore();

  // 首次导航先尝试从本地存储与 GET /api/users/me 恢复认证会话
  if (!authStore.initialized) {
    await authStore.bootstrap();
  }

  const requiresAuth = to.matched.some((record) => record.meta.requiresAuth);
  const guestOnly = to.matched.some((record) => record.meta.guestOnly);

  if (requiresAuth && !authStore.isAuthenticated) {
    return {
      name: 'login',
      query: to.fullPath && to.fullPath !== '/dashboard' ? { redirect: to.fullPath } : undefined,
    };
  }

  if (guestOnly && authStore.isAuthenticated) {
    return { name: 'dashboard' };
  }

  const requiredRoles = to.matched.flatMap((record) => record.meta.roles ?? []);
  if (requiredRoles.length > 0 && !authStore.bootstrapError) {
    if (!authStore.user || !authStore.hasRole(requiredRoles)) {
      return {
        name: 'forbidden',
        query: { from: to.fullPath },
      };
    }
  }

  return true;
});

router.afterEach((to) => {
  const pageTitle = to.meta.title;
  document.title = pageTitle ? `${pageTitle} - ${appEnv.appTitle}` : appEnv.appTitle;
});

export default router;
