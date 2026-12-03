import type { RoleCode } from '@/types/auth';

export interface NavItemConfig {
  id: string;
  label: string;
  path: string;
  icon: 'HomeFilled' | 'OfficeBuilding' | 'Calendar' | 'Tickets' | 'Shop' | 'Setting' | 'User';
  status: 'active' | 'planned';
  description: string;
  roles?: RoleCode[];
}

export interface NavGroupConfig {
  groupLabel: string;
  items: NavItemConfig[];
}

/**
 * 集中式侧边栏导航配置：
 * 第一阶段开放“系统首页”，后续新增场馆发现、场地预约、订单管理、商家运营与平台管理时，
 * 只需补充对应路由并将 status 切换为 active 即可无缝挂载。
 */
export const navigationGroups: NavGroupConfig[] = [
  {
    groupLabel: '工作台',
    items: [
      {
        id: 'dashboard',
        label: '系统首页',
        path: '/dashboard',
        icon: 'HomeFilled',
        status: 'active',
        description: '个人账户资料、当前登录会话状态与功能工作区总览',
      },
    ],
  },
  {
    groupLabel: '运动服务',
    items: [
      {
        id: 'venues',
        label: '场馆发现',
        path: '/venues',
        icon: 'OfficeBuilding',
        status: 'active',
        description: '按运动项目、城市区域与场馆名称浏览已上架场馆、场地、排期与分时价格',
      },
      {
        id: 'bookings',
        label: '我的预约',
        path: '/bookings',
        icon: 'Calendar',
        status: 'active',
        description: '查看个人预约记录、时间片明细及关联待支付订单',
      },
      {
        id: 'orders',
        label: '我的订单',
        path: '/orders',
        icon: 'Tickets',
        status: 'active',
        description: '查看个人订单列表、逐片价格快照、模拟支付或取消未支付订单',
      },
    ],
  },
  {
    groupLabel: '运营与管理',
    items: [
      {
        id: 'merchant',
        label: '商家中心',
        path: '/merchant',
        icon: 'Shop',
        status: 'active',
        description: '管理名下场馆、场地排期、价格规则与商家主体信息',
        roles: ['MERCHANT'],
      },
      {
        id: 'merchant-orders',
        label: '商家订单',
        path: '/merchant/orders',
        icon: 'Tickets',
        status: 'active',
        description: '查看当前商家归属范围内的实时与历史订单',
        roles: ['MERCHANT'],
      },
      {
        id: 'admin',
        label: '商家与场馆管理',
        path: '/admin',
        icon: 'Setting',
        status: 'active',
        description: '商家入驻审核、商家主体启停与场馆审核监管',
        roles: ['PLATFORM_ADMIN'],
      },
      {
        id: 'admin-orders',
        label: '平台订单',
        path: '/admin/orders',
        icon: 'Tickets',
        status: 'active',
        description: '平台管理员只读检索全平台订单与支付留痕',
        roles: ['PLATFORM_ADMIN'],
      },
      {
        id: 'admin-users',
        label: '用户管理',
        path: '/admin/users',
        icon: 'User',
        status: 'active',
        description: '检索平台用户账号、启停账号、修改昵称与授权管理员',
        roles: ['PLATFORM_ADMIN'],
      },
    ],
  },
];
