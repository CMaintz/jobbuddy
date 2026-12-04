/**
 * A CV as the resume builder lays it out, in the shape the backend renders (`ResumeDesign`).
 * Built from the display variant of the builder's state, so anonymisation already applies, and
 * with headings already translated: the backend prints what it is given.
 */
export interface ResumeDesign {
  layout: string;
  pageSize: 'A4' | 'Letter';
  theme: {
    color: string;
    textColor?: string;
    font: string;
    scale: number;
    lineSpacing?: number;
    sectionSpacing?: number;
  };
  photo: { url?: string; shape?: string; size?: number; placement?: string };
  showSkillLevel: boolean;
  labels: Record<string, string>;
  person: { name: string; title: string; email: string; phone: string; location: string };
  summary: string;
  experience: ResumeDesignEntry[];
  education: ResumeDesignEntry[];
  projects: { title: string; date: string; description: string; skills: string[] }[];
  skillGroups: { category: string | null; skills: { name: string; level?: number }[] }[];
  languages: { name: string; proficiency: string }[];
  certifications: { name: string; issuer: string; date: string }[];
  /** `icon` is the builder's icon key; the backend draws its default for a key it lacks. */
  strengths: { title: string; description: string; icon: string }[];
  socials: { label: string; icon: string }[];
  customSections: { heading: string; body?: string; items: string[] }[];
  mainOrder: string[];
  sideOrder: string[];
  hidden: string[];
  sectionStyles: Record<string, {
    font?: string; bold?: boolean; italic?: boolean; color?: string; scale?: number;
  }>;
  /** The CV layout as data; only read when `layout` is `custom`. */
  layoutSpec?: CvLayoutSpec;
}

/** Section ids a CV layout spec can place in a column. */
type CvLayoutSectionId =
  | 'summary' | 'experience' | 'education' | 'projects' | 'skills' | 'languages' | 'certifications'
  | 'strengths' | 'socials' | 'custom';

/**
 * A CV layout described as data, mirroring the backend's closed vocabulary (`CvLayoutSpec`).
 * Every key is optional and defaults there. The backend refuses an unknown key or an
 * out-of-range value outright, so the export fails with a 400 rather than printing a guess.
 */
export interface CvLayoutSpec {
  columns?: 1 | 2;
  /** `width` is the side column's share of the page in percent, 25 to 40. */
  side?: { width?: number; position?: 'left' | 'right'; fill?: 'none' | 'tint' | 'solid' };
  header?: { style?: 'plain' | 'rule' | 'band'; photo?: 'left' | 'right' | 'none' };
  /** Each id at most once; a one-column spec has no side sections. */
  sections?: { main?: CvLayoutSectionId[]; side?: CvLayoutSectionId[] };
  /** `tracking` is letter-spacing in em, 0 to 0.1: wider breaks PDF text extraction. */
  headings?: { transform?: 'uppercase' | 'none'; rule?: boolean; accent?: boolean; tracking?: number };
  /** `scale` 0.85 to 1.2 on top of the theme's; `headingScale` 0.8 to 1.5. */
  typography?: { scale?: number; headingScale?: number };
  /** `#rrggbb` colours that replace the theme's accent and text colour. */
  palette?: { accent?: string; text?: string };
  dividers?: { sections?: boolean; columns?: boolean };
  icons?: boolean;
}

/**
 * A design's look without its content (backend `ResumeStyle`). As a patch every field is
 * optional and a present one replaces the whole value: `hidden` is the full hidden list.
 */
export type ResumeStyle = Partial<Pick<ResumeDesign, 'sectionStyles' | 'mainOrder' | 'sideOrder' | 'hidden'>>
  & { theme?: Partial<ResumeDesign['theme']> };

/** The backend's answer to fitting a design to a page count. `theme` is set only when it fits. */
export interface ResumeFit {
  fits: boolean;
  /** False when the CV already fit as it was. */
  changed: boolean;
  /** Pages of the fitting render, or of the tightest one tried when nothing fit. */
  pages: number;
  theme: ResumeDesign['theme'] | null;
}

export interface ResumeDesignEntry {
  title: string;
  subtitle: string;
  location: string;
  start: string;
  end: string;
  description?: string;
  skills: string[];
}
