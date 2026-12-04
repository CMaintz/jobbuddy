import { Component, ChangeDetectionStrategy, computed, input } from '@angular/core';
import { CvLayoutSpec } from '../../../core/models/resume-design.model';

/**
 * A thumbnail of a CV layout drawn from its spec: header, columns, side fill and accent. It is
 * drawn here rather than rendered by Typst, so a list of saved layouts costs no renders and
 * never competes with the live preview for a renderer. The defaults mirror `CvLayoutSpec`'s.
 */
@Component({
  selector: 'app-cv-layout-sketch',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg
      viewBox="0 0 60 80"
      class="block w-full h-auto rounded-sm"
      [attr.role]="label() ? 'img' : null"
      [attr.aria-label]="label() || null"
      [attr.aria-hidden]="label() ? null : 'true'"
    >
      <rect width="60" height="80" fill="#ffffff" stroke="#d1d5db" stroke-width="0.6" />
      @if (s().band) {
        <rect width="60" height="14" [attr.fill]="s().accent" />
      }
      @if (s().photo !== 'none') {
        <circle
          [attr.cx]="s().photo === 'left' ? 9 : 51"
          cy="7"
          r="3.5"
          [attr.fill]="s().band ? '#ffffff' : '#cbd5e1'"
        />
      }
      <rect
        [attr.x]="s().photo === 'left' ? 15 : 5"
        y="4"
        width="24"
        height="3"
        [attr.fill]="s().band ? '#ffffff' : '#111827'"
      />
      @if (s().rule) {
        <rect x="5" y="13" width="50" height="0.6" [attr.fill]="s().accent" />
      }
      @if (s().side) {
        <rect [attr.x]="s().side!.x" y="16" [attr.width]="s().side!.width" height="64" [attr.fill]="s().side!.fill" />
      }
      @for (line of s().mainLines; track $index) {
        <rect
          [attr.x]="line.x"
          [attr.y]="line.y"
          [attr.width]="line.width"
          height="1.6"
          [attr.fill]="line.heading ? s().accent : '#9ca3af'"
        />
      }
      @for (line of s().sideLines; track $index) {
        <rect
          [attr.x]="line.x"
          [attr.y]="line.y"
          [attr.width]="line.width"
          height="1.6"
          [attr.fill]="line.heading ? s().sideHeading : s().sideText"
        />
      }
    </svg>
  `,
})
export class CvLayoutSketchComponent {
  readonly spec = input.required<CvLayoutSpec>();
  /** Empty hides the sketch from screen readers, for a card whose text already names the layout. */
  readonly label = input('');
  /** The draft's theme colour, which the layout uses unless its palette sets an accent. */
  readonly themeColor = input('#18324a');

  protected readonly s = computed(() => sketch(this.spec(), this.themeColor()));
}

interface Line {
  x: number;
  y: number;
  width: number;
  heading: boolean;
}

function sketch(spec: CvLayoutSpec, themeColor: string) {
  const accent = spec.palette?.accent ?? themeColor;
  const twoColumns = (spec.columns ?? 2) === 2;
  const fill = spec.side?.fill ?? 'tint';
  const sideWidth = Math.round((60 * (spec.side?.width ?? 32)) / 100);
  const sideLeft = (spec.side?.position ?? 'right') === 'left';
  const side = twoColumns
    ? {
        x: sideLeft ? 0 : 60 - sideWidth,
        width: sideWidth,
        fill: fill === 'solid' ? accent : fill === 'tint' ? '#e5e7eb' : '#ffffff',
      }
    : null;
  const mainX = side && sideLeft ? sideWidth + 4 : 5;
  const mainWidth = (side ? 60 - sideWidth : 60) - 9;
  return {
    accent,
    band: spec.header?.style === 'band',
    rule: (spec.header?.style ?? 'rule') === 'rule',
    photo: spec.header?.photo ?? 'right',
    side,
    mainLines: lines(mainX, mainWidth, 5),
    sideLines: side ? lines(side.x + 3, side.width - 6, 3) : [],
    sideHeading: fill === 'solid' ? '#ffffff' : accent,
    sideText: fill === 'solid' ? '#e5e7eb' : '#9ca3af',
  };
}

/** A heading and two text lines per section, stacked down the column. */
function lines(x: number, width: number, sections: number): Line[] {
  const out: Line[] = [];
  for (let i = 0; i < sections; i++) {
    const y = 20 + i * 11;
    out.push({ x, y, width: width * 0.5, heading: true });
    out.push({ x, y: y + 3.5, width, heading: false });
    out.push({ x, y: y + 6.5, width: width * 0.8, heading: false });
  }
  return out.filter((l) => l.y < 78);
}
