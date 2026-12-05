import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { TranslateModule, TranslateService } from '@ngx-translate/core';
import { AiApiService } from '../../../../core/api/ai.api';
import { CvLayoutSpec } from '../../../../core/models/resume-design.model';
import { JbButtonComponent } from '../../../../shared/components/jb-button/jb-button.component';
import { NotifyService } from '../../../../shared/services/notify.service';
import { ResumeStateService } from '../../services/resume-state.service';
import { SavedCvLayout, SavedCvLayoutsApiService } from '../../services/saved-cv-layouts-api.service';

/** Translation key of the last outcome worth telling her about. */
interface Notice {
  key: string;
  error: boolean;
}

const EXAMPLES = [
  'resumeBuilder.layout.ai.example.sidebar',
  'resumeBuilder.layout.ai.example.oneColumn',
  'resumeBuilder.layout.ai.example.band',
];

/**
 * Builds a CV layout from her description, then changes it turn by turn. Each layout shows in
 * the preview over her draft (`ResumeStateService.previewLayout`), so nothing is saved until she
 * saves it under a name; then it goes to her CV layouts and the parent applies it.
 */
@Component({
  selector: 'app-ai-layout-builder',
  imports: [FormsModule, TranslateModule, JbButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ai-layout-builder.component.html',
})
export class AiLayoutBuilderComponent {
  private state = inject(ResumeStateService);
  private aiApi = inject(AiApiService);
  private layoutsApi = inject(SavedCvLayoutsApiService);
  private notify = inject(NotifyService);
  private translate = inject(TranslateService);
  private destroyRef = inject(DestroyRef);

  /** The layout she saved; the parent lists and applies it. */
  readonly saved = output<SavedCvLayout>();
  readonly closed = output<void>();

  readonly examples = EXAMPLES;
  readonly request = signal('');
  readonly name = signal('');
  /** The layout in the preview, which the next turn changes. */
  readonly spec = signal<CvLayoutSpec | null>(null);
  /** Her turns so far, so she can see what the layout was built from. */
  readonly asks = signal<string[]>([]);
  readonly busy = signal(false);
  readonly saving = signal(false);
  readonly notice = signal<Notice | null>(null);

  constructor() {
    // The save and discard buttons live here, so the preview must not outlive the builder.
    this.destroyRef.onDestroy(() => this.state.clearLayoutPreview());
  }

  useExample(key: string): void {
    this.request.set(this.translate.instant(key));
  }

  send(): void {
    const request = this.request().trim();
    // Not while saving: the save would apply the layout from before this turn and close the builder.
    if (!request || this.busy() || this.saving()) return;
    this.busy.set(true);
    this.notice.set(null);
    this.aiApi.buildCvLayout(request, this.spec()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: spec => {
        this.busy.set(false);
        this.spec.set(spec);
        this.asks.update(asks => [...asks, request]);
        // She may have typed her next change while this one was on its way.
        if (this.request().trim() === request) this.request.set('');
        // A preview, not a settings write: autosave reads only the settings, so the draft keeps
        // its own layout until she saves this one.
        this.state.previewLayout(spec);
      },
      error: err => {
        this.busy.set(false);
        this.notice.set(failureKey(err));
      },
    });
  }

  save(): void {
    const spec = this.spec();
    const trimmed = this.name().trim();
    // A second Enter while the first save is on its way would store the layout twice, and a save
    // during a turn would store the layout the turn is about to replace.
    if (!spec || !trimmed || this.saving() || this.busy()) return;
    this.saving.set(true);
    this.layoutsApi.create(trimmed, spec).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: layout => {
        this.saving.set(false);
        this.saved.emit(layout);
      },
      error: () => {
        this.saving.set(false);
        this.notify.error('resumeBuilder.layout.saved.saveFailed');
      },
    });
  }

  discard(): void {
    this.state.clearLayoutPreview();
    this.closed.emit();
  }
}

/** A request no layout key covers is guidance, not a failure, so it is not shown as an error. */
function failureKey(err: unknown): Notice {
  const code = err instanceof HttpErrorResponse && err.status === HttpStatusCode.UnprocessableEntity
    ? (err.error as { code?: string } | null)?.code : undefined;
  if (code === 'LAYOUT_EMPTY') return { key: 'resumeBuilder.layout.ai.empty', error: false };
  if (code === 'LAYOUT_INVALID') return { key: 'resumeBuilder.layout.ai.invalid', error: true };
  return { key: 'resumeBuilder.layout.ai.failed', error: true };
}
