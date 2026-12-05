import { Component, Input, ChangeDetectionStrategy } from '@angular/core';

export type PillTone = 'neutral' | 'accent' | 'success' | 'info' | 'danger' | 'violet';

/**
 * Full class names, never built as 'pill-' + tone, so a search for a tone's class finds every
 * place that applies it.
 */
export const PILL_CLASS: Record<PillTone, string> = {
  neutral: 'pill pill-neutral',
  accent: 'pill pill-accent',
  success: 'pill pill-success',
  info: 'pill pill-info',
  danger: 'pill pill-danger',
  violet: 'pill pill-violet',
};

@Component({
  selector: 'jb-pill',
  templateUrl: './jb-pill.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['./jb-pill.component.css']
})
export class JbPillComponent {
  @Input() tone: PillTone = 'neutral';

  get pillClass(): string {
    return PILL_CLASS[this.tone];
  }
}
