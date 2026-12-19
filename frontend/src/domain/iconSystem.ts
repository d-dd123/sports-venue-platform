/**
 * Unified PC Design System Icon Standards (lucide-vue-next).
 * Size scale: xs (14px inline controls), sm (16px default UI), md (20px headers/nav), lg (24px empty/error states).
 * Stroke scale: regular (1.5px), medium (1.75px emphasis / primary CTAs).
 */
export type AppIconSize = 'xs' | 'sm' | 'md' | 'lg';
export type AppIconStroke = 'regular' | 'medium';

export const ICON_SIZE_PX: Record<AppIconSize, number> = {
  xs: 14,
  sm: 16,
  md: 20,
  lg: 24,
};

export const ICON_STROKE_WIDTH: Record<AppIconStroke, number> = {
  regular: 1.5,
  medium: 1.75,
};
