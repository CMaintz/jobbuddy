import { Component, HostBinding, Input, Output, EventEmitter, booleanAttribute, ChangeDetectionStrategy } from '@angular/core';
import { JbIconComponent } from '../jb-icon/jb-icon.component';

@Component({
  selector: 'jb-button',
  imports: [JbIconComponent],
  templateUrl: './jb-button.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['./jb-button.component.css']
})
export class JbButtonComponent {
  @Input() icon?: string;
  @Input({ transform: booleanAttribute }) primary = false;
  @Input({ transform: booleanAttribute }) ghost = false;
  @Input({ transform: booleanAttribute }) small = false;
  @Input({ transform: booleanAttribute }) disabled = false;
  /** Full-width call-to-action variant. */
  @Input({ transform: booleanAttribute }) block = false;
  @Output() clicked = new EventEmitter<MouseEvent>();

  @HostBinding('class.w-full') get hostBlock() { return this.block; }

  // Padding lives only in the size classes: Tailwind orders utilities by its stylesheet,
  // not by class-attribute order, so a base padding would override the small size's.
  private static readonly BASE = 'inline-flex items-center gap-1.5 rounded-md text-sm font-medium cursor-pointer disabled:opacity-50 disabled:cursor-default';
  private static readonly DEFAULT = 'jb-btn bg-jb-surface-2 border border-jb-border text-jb-text';
  private static readonly PRIMARY = 'jb-btn-primary bg-jb-accent border';
  private static readonly GHOST = 'jb-btn-ghost bg-transparent border border-transparent text-jb-text-mid';
  private static readonly MD = 'py-1.5 px-2.5';
  private static readonly SM = 'jb-btn-sm py-1 px-2';

  get classes(): string {
    let variant = JbButtonComponent.DEFAULT;
    if (this.primary) variant = JbButtonComponent.PRIMARY;
    else if (this.ghost) variant = JbButtonComponent.GHOST;
    const size = this.small ? JbButtonComponent.SM : JbButtonComponent.MD;
    const parts = [JbButtonComponent.BASE, variant, size];
    if (this.block) parts.push('w-full justify-center');
    return parts.join(' ');
  }
}
