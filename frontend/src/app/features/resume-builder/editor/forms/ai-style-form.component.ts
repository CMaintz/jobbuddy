import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { TranslateModule, TranslateService } from '@ngx-translate/core';
import { AiApiService } from '../../../../core/api/ai.api';
import { DocumentRenderApiService, renderFailureKey } from '../../../../core/api/document-render.api';
import { ResumeDesign, ResumeFit, ResumeStyle } from '../../../../core/models/resume-design.model';
import { JbButtonComponent } from '../../../../shared/components/jb-button/jb-button.component';
import { ResumeStateService } from '../../services/resume-state.service';
import { toResumeDesign } from '../../services/resume-design';
import { styleToSettings, toResumeStyle } from '../../services/resume-style';

const STYLE_PROMPTS = [
  'resumeBuilder.aiStyle.prompt.tighter',
  'resumeBuilder.aiStyle.prompt.lessColour',
  'resumeBuilder.aiStyle.prompt.calmer',
  'resumeBuilder.aiStyle.prompt.serif',
];

const FIT_TARGETS = [1, 2];

/** Translation key and parameters of the last outcome worth telling her about. */
interface Notice {
  key: string;
  params?: Record<string, unknown>;
  error?: boolean;
}

/**
 * The design half of the AI tailor panel: a style change asked for in words, or a fit to a page
 * count. Both land as a proposal the preview shows; nothing is saved until she accepts, and the
 * last accepted change can be undone.
 */
@Component({
  selector: 'app-ai-style-form',
  imports: [FormsModule, TranslateModule, JbButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './ai-style-form.component.html',
})
export class AiStyleFormComponent {
  protected state = inject(ResumeStateService);
  private aiApi = inject(AiApiService);
  private renderApi = inject(DocumentRenderApiService);
  private translate = inject(TranslateService);
  private destroyRef = inject(DestroyRef);

  readonly stylePrompts = STYLE_PROMPTS;
  readonly fitTargets = FIT_TARGETS;
  readonly request = signal('');
  readonly busy = signal(false);
  readonly notice = signal<Notice | null>(null);

  constructor() {
    // The accept and discard buttons live here, so a proposal must not outlive the panel.
    this.destroyRef.onDestroy(() => this.state.discardStyleProposal());
  }

  addPrompt(key: string): void {
    const prompt = this.translate.instant(key);
    const current = this.request().trim();
    this.request.set(current ? `${current.replace(/\.?$/, '.')} ${prompt}.` : `${prompt}.`);
  }

  proposeStyle(): void {
    const request = this.request().trim();
    if (!request) return;
    this.run(this.aiApi.proposeResumeStyle(request, toResumeStyle(this.design())), patch => {
      this.propose(patch);
      this.request.set('');
    }, styleFailure);
  }

  fit(pages: number): void {
    this.run(this.renderApi.fitResume(this.design(), pages), fit => this.showFit(fit),
      err => ({ key: renderFailureKey(err), error: true }));
  }

  accept(): void {
    this.state.acceptStyleProposal();
    this.notice.set(null);
  }

  discard(): void {
    this.state.discardStyleProposal();
    this.notice.set(null);
  }

  undo(): void {
    this.state.undoStyle();
    this.notice.set(null);
  }

  private run<T>(call: Observable<T>, done: (result: T) => void, failed: (err: unknown) => Notice): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.notice.set(null);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.busy.set(false);
        done(result);
      },
      error: err => {
        this.busy.set(false);
        this.notice.set(failed(err));
      },
    });
  }

  /** Stacks on a proposal already showing, so "tighter" then "less colour" keeps both. */
  private propose(patch: ResumeStyle): void {
    const settings = styleToSettings(patch, this.state.previewSettings());
    this.state.proposeStyle({ ...this.state.styleProposal(), ...settings });
  }

  private showFit(fit: ResumeFit): void {
    if (!fit.fits || !fit.theme) {
      this.notice.set({ key: 'resumeBuilder.aiStyle.fitTooLong', params: { pages: fit.pages } });
    } else if (!fit.changed) {
      this.notice.set({ key: 'resumeBuilder.aiStyle.fitAlready' });
    } else {
      const { scale, lineSpacing, sectionSpacing } = fit.theme;
      this.propose({ theme: { scale, lineSpacing, sectionSpacing } });
    }
  }

  /** The design as the preview renders it, pending proposal included, so fitting starts from it. */
  private design(): ResumeDesign {
    return toResumeDesign(this.state.designSource(), key => this.translate.instant(key));
  }
}

function styleFailure(err: unknown): Notice {
  const code = err instanceof HttpErrorResponse && err.status === HttpStatusCode.UnprocessableEntity
    ? (err.error as { code?: string } | null)?.code : undefined;
  if (code === 'STYLE_EMPTY') return { key: 'resumeBuilder.aiStyle.noSetting' };
  if (code === 'STYLE_INVALID') return { key: 'resumeBuilder.aiStyle.invalid', error: true };
  return { key: 'resumeBuilder.aiStyle.failed', error: true };
}
