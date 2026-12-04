export type NavIconName =
  | 'HomeFilled'
  | 'Compass'
  | 'Calendar'
  | 'Tickets'
  | 'Shop'
  | 'Document'
  | 'Setting'
  | 'User';

export interface NavItemConfig {
  id: string;
  label: string;
  path: string;
  icon: NavIconName;
  description: string;
  roles?: Array<'USER' | 'MERCHANT' | 'PLATFORM_ADMIN'>;
}

/** 消费端顶栏主导航 */
export const consumerNavItems: NavItemConfig[] = [
  {
    id: 'dashboard',
    label: '首页',
    path: '/dashboard',
    icon: 'HomeFilled',
    description: '发现精选运动场馆与近期行程安排',
  },
  {
    id: 'venues',
    label: '找场馆',
    path: '/venues',
    icon: 'Compass',
    description: '按运动项目与区域浏览可预约场馆与场地',
  },
  {
    id: 'bookings',
    label: '我的预约',
    path: '/bookings',
    icon: 'Calendar',
    description: '查看待支付与已确认的场馆预约行程',
  },
  {
    id: 'orders',
    label: '我的订单',
    path: '/orders',
    icon: 'Tickets',
    description: '管理待支付订单、费用明细与消费记录',
  },
];

/** 商家工作台侧边导航 */
export const merchantNavItems: NavItemConfig[] = [
  {
    id: 'merchant',
    label: '场馆管理',
    path: '/merchant',
    icon: 'Shop',
    description: '管理名下场馆、场地配置、营业时间与价格规则',
    roles: ['MERCHANT'],
  },
  {
    id: 'merchant-orders',
    label: '商家订单',
    path: '/merchant/orders',
    icon: 'Tickets',
    description: '查看名下场馆的全部实时与历史预约订单',
    roles: ['MERCHANT'],
  },
  {
    id: 'merchant-appeals',
    label: '申诉记录',
    path: '/merchant/appeals',
    icon: 'Document',
    description: '提交与查看主体停用恢复或场馆强下架整改申诉',
    roles: ['MERCHANT'],
  },
];

/** 平台管理后台侧边导航 */
export const adminNavItems: NavItemConfig[] = [
  {
    id: 'admin',
    label: '商家与场馆',
    path: '/admin',
    icon: 'Setting',
    description: '商家入驻审核、主体启停与场馆审核监管',
    roles: ['PLATFORM_ADMIN'],
  },
  {
    id: 'admin-appeals',
    label: '申诉审核',
    path: '/admin/appeals',
    icon: 'Document',
    description: '审核商家主体停用恢复申诉与场馆整改申诉',
    roles: ['PLATFORM_ADMIN'],
  },
  {
    id: 'admin-users',
    label: '用户管理',
    path: '/admin/users',
    icon: 'User',
    description: '平台账号检索、状态管控与管理员授权',
    roles: ['PLATFORM_ADMIN'],
  },
  {
    id: 'admin-orders',
    label: '平台订单',
    path: '/admin/orders',
    icon: 'Tickets',
    description: '全平台订单检索、费用明细与支付记录查看',
    roles: ['PLATFORM_ADMIN'],
  },
];
