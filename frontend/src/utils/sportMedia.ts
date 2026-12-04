import heroArenaImg from '@/assets/sports/hero-arena.jpg';
import badmintonImg from '@/assets/sports/badminton.jpg';
import footballImg from '@/assets/sports/football.svg';
import tennisImg from '@/assets/sports/tennis.svg';
import tableTennisImg from '@/assets/sports/table-tennis.svg';
import swimmingImg from '@/assets/sports/swimming.svg';
import fitnessImg from '@/assets/sports/fitness.svg';
import type { SportType } from '@/types/venue';

export const HERO_ARENA_IMAGE = heroArenaImg;

const SPORT_COVER_MAP: Record<SportType, string> = {
  BADMINTON: badmintonImg,
  BASKETBALL: heroArenaImg,
  FOOTBALL: footballImg,
  TENNIS: tennisImg,
  TABLE_TENNIS: tableTennisImg,
  SWIMMING: swimmingImg,
  FITNESS: fitnessImg,
  OTHER: heroArenaImg,
};

/**
 * 按单个运动项目返回对应场馆视觉封面图。
 */
export function getSportCoverImage(sport?: SportType | null): string {
  if (!sport) {
    return heroArenaImg;
  }
  return SPORT_COVER_MAP[sport] ?? heroArenaImg;
}

/**
 * 按场馆支持的运动项目列表选择最具代表性的封面图（优先选用首项运动）。
 */
export function getVenueCoverImage(sportTypes?: SportType[] | null): string {
  if (!sportTypes || sportTypes.length === 0) {
    return heroArenaImg;
  }
  return getSportCoverImage(sportTypes[0]);
}
