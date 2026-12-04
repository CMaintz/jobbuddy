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
