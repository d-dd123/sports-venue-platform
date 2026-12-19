import heroDaylightArena from '@/assets/sports/hero-daylight-arena.webp';
import badminton01 from '@/assets/sports/badminton-01.webp';
import badminton02 from '@/assets/sports/badminton-02.webp';
import badminton03 from '@/assets/sports/badminton-03.webp';
import badminton04 from '@/assets/sports/badminton-04.webp';
import basketball01 from '@/assets/sports/basketball-01.webp';
import basketball02 from '@/assets/sports/basketball-02.webp';
import basketball03 from '@/assets/sports/basketball-03.webp';
import tableTennis01 from '@/assets/sports/table-tennis-01.webp';
import tableTennis02 from '@/assets/sports/table-tennis-02.webp';
import football01 from '@/assets/sports/football-01.webp';
import football02 from '@/assets/sports/football-02.webp';
import tennis01 from '@/assets/sports/tennis-01.webp';
import tennis02 from '@/assets/sports/tennis-02.webp';
import swimming01 from '@/assets/sports/swimming-01.webp';
import fitness01 from '@/assets/sports/fitness-01.webp';
import other01 from '@/assets/sports/other-01.webp';
import type { SportType } from '@/types/venue';

/**
 * 首页与认证页专属明亮自然采光旗舰综合场馆 Hero 主图（不与任何篮球卡片复用）。
 */
export const HERO_DAYLIGHT_PHOTO: string = heroDaylightArena;

/**
 * 全 8 类运动项目本地静态明亮建筑摄影默认图库（WebP 高压缩，0 外链依赖）。
 */
export const SPORT_PHOTO_GALLERY: Record<SportType, readonly string[]> = {
  BADMINTON: [badminton01, badminton02, badminton03, badminton04],
  BASKETBALL: [basketball01, basketball02, basketball03],
  TABLE_TENNIS: [tableTennis01, tableTennis02],
  FOOTBALL: [football01, football02],
  TENNIS: [tennis01, tennis02],
  SWIMMING: [swimming01],
  FITNESS: [fitness01],
  OTHER: [other01],
};

/**
 * 确定性 32 位 FNV-1a + Murmur3 fmix32 哈希（打破 Snowflake / 连续 ID 奇偶规律，避免列表相邻撞图）。
 */
function stableHash32(input: string, salt = 3): number {
  let h = (2166136261 ^ salt) >>> 0;
  for (let i = 0; i < input.length; i += 1) {
    h ^= input.charCodeAt(i);
    h = Math.imul(h, 16777619) >>> 0;
  }
  h ^= h >>> 16;
  h = Math.imul(h, 0x85ebca6b) >>> 0;
  h ^= h >>> 13;
  h = Math.imul(h, 0xc2b2ae35) >>> 0;
  h ^= h >>> 16;
  return h >>> 0;
}

export interface VenueCoverResolveOptions {
  /** 场馆自定义上传的真实封面图 URL（优先级最高，绝不覆盖） */
  coverUrl?: string | null;
  /** 当前展示的运动项目类型 */
  sportType?: SportType | null;
  /** 场馆逻辑 ID，用于同品类多图确定性防撞图分配 */
  venueId?: string | null;
}

/**
 * 解析场馆封面图：
 * 1. 优先返回后端/数据库下发的自定义 `coverUrl`（保证真实上传图片最高优先级）；
 * 2. 若无自定义图，则按 `sportType` + `venueId` 从该品类多视角本地摄影库中确定性选图；
 * 3. 无运动项目信息时回退至旗舰自然采光综合馆主图。
 */
export function resolveVenueCoverPhoto(options: VenueCoverResolveOptions): string | null {
  const customUrl = options.coverUrl?.trim();
  if (customUrl) {
    return customUrl;
  }

  const sport = options.sportType;
  if (!sport) {
    return HERO_DAYLIGHT_PHOTO;
  }

  const gallery = SPORT_PHOTO_GALLERY[sport];
  if (!gallery || gallery.length === 0) {
    return null;
  }

  if (gallery.length === 1) {
    return gallery[0] ?? null;
  }

  const id = options.venueId?.trim();
  if (!id) {
    return gallery[0] ?? null;
  }

  const index = stableHash32(`${id}:${sport}`) % gallery.length;
  return gallery[index] ?? gallery[0] ?? null;
}
