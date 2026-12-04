import { ResumeDesign, ResumeStyle } from '../../../core/models/resume-design.model';
import { ResumeSettings, SectionConfig, SectionTypography } from '../models/resume-builder.models';
import { FONT_SCALES } from './resume-design';

type FontSize = ResumeSettings['fontSize'];
type ThemePatch = NonNullable<ResumeStyle['theme']>;
type SectionStylePatch = ResumeDesign['sectionStyles'][string];

/** Theme fields stored under another name but as the same value. */
const THEME_SETTINGS = {
  color: 'themeColor', textColor: 'textColor', font: 'fontFamily',
  lineSpacing: 'lineSpacing', sectionSpacing: 'sectionSpacing',
} as const satisfies Partial<Record<keyof ThemePatch, keyof ResumeSettings>>;

const SECTION_SETTINGS = {
  font: 'fontFamily', bold: 'bold', italic: 'italic', color: 'color', scale: 'sizeScale',
} as const satisfies Record<keyof SectionStylePatch, keyof SectionTypography>;

/** The style part of a design: what a style request may show the model, with no content. */
export function toResumeStyle(design: ResumeDesign): ResumeStyle {
  const { theme, sectionStyles, mainOrder, sideOrder, hidden } = design;
  return { theme, sectionStyles, mainOrder, sideOrder, hidden };
}

/**
 * A style patch as builder settings over `base`. Only what the patch names comes back, so
 * spreading the result over the settings leaves everything else as it was. Fields of a theme or
 * section style that the patch leaves out keep their value; `hidden` is the whole hidden list.
 */
export function styleToSettings(patch: ResumeStyle, base: ResumeSettings): Partial<ResumeSettings> {
  return {
    ...themeSettings(patch.theme),
    ...typographySettings(patch.sectionStyles, base),
    ...columnSettings(patch, base),
  };
}

function themeSettings(theme: ThemePatch | undefined): Partial<ResumeSettings> {
  const out: Partial<Record<keyof ResumeSettings, unknown>> = {};
  for (const [field, setting] of Object.entries(THEME_SETTINGS)) {
    const value = theme?.[field as keyof typeof THEME_SETTINGS];
    if (value != null) out[setting] = value;
  }
  if (theme?.scale != null) out.fontSize = nearestFontSize(theme.scale);
  return out as Partial<ResumeSettings>;
}

function typographySettings(
  styles: ResumeStyle['sectionStyles'], base: ResumeSettings,
): Partial<ResumeSettings> {
  if (!styles || Object.keys(styles).length === 0) return {};
  const sectionTypography = { ...(base.sectionTypography ?? {}) };
  for (const [id, style] of Object.entries(styles)) {
    const typo: Record<string, unknown> = { ...sectionTypography[id] };
    for (const [field, setting] of Object.entries(SECTION_SETTINGS)) {
      const value = style[field as keyof SectionStylePatch];
      if (value != null) typo[setting] = value;
    }
    sectionTypography[id] = typo as SectionTypography;
  }
  return { sectionTypography };
}

function columnSettings(patch: ResumeStyle, base: ResumeSettings): Partial<ResumeSettings> {
  if (!patch.mainOrder && !patch.sideOrder && !patch.hidden) return {};
  const byId = new Map([...base.leftColumn, ...base.rightColumn].map(c => [c.id, c]));
  const hidden = patch.hidden ? new Set(patch.hidden) : null;
  const column = (ids: string[] | undefined, current: SectionConfig[]): SectionConfig[] =>
    (ids ? ids.map(id => byId.get(id)).filter((c): c is SectionConfig => !!c) : current)
      .map(c => (hidden ? { ...c, visible: !hidden.has(c.id) } : c));
  return {
    leftColumn: column(patch.mainOrder, base.leftColumn),
    rightColumn: column(patch.sideOrder, base.rightColumn),
  };
}

/** The builder stores text size as a level; the server only sends a level's scale. */
function nearestFontSize(scale: number): FontSize {
  const levels = Object.entries(FONT_SCALES) as [FontSize, number][];
  return levels.reduce((best, level) =>
    Math.abs(level[1] - scale) < Math.abs(best[1] - scale) ? level : best)[0];
}
