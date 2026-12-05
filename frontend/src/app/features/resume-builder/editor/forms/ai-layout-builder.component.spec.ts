import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import type { Mock } from 'vitest';
import { AiApiService } from '../../../../core/api/ai.api';
import { CvLayoutSpec } from '../../../../core/models/resume-design.model';
import { ResumeDraft } from '../../models/resume-builder.models';
import { ResumeDraftApiService } from '../../services/resume-draft-api.service';
import { ResumeStateService } from '../../services/resume-state.service';
import { type SavedCvLayout, SavedCvLayoutsApiService } from '../../services/saved-cv-layouts-api.service';
import { AiLayoutBuilderComponent } from './ai-layout-builder.component';

const AUTOSAVE_DEBOUNCE_MS = 1500;

const SIDEBAR_LEFT: CvLayoutSpec = {
  columns: 2,
  side: { width: 32, position: 'left', fill: 'solid' },
  sections: { main: ['summary', 'experience'], side: ['skills'] },
};
const NARROWER: CvLayoutSpec = { ...SIDEBAR_LEFT, side: { width: 26, position: 'left', fill: 'solid' } };

describe('AiLayoutBuilderComponent', () => {
  let fixture: ComponentFixture<AiLayoutBuilderComponent>;
  let component: AiLayoutBuilderComponent;
  let state: ResumeStateService;
  let buildCvLayout: Mock<(request: string, current: CvLayoutSpec | null) => ReturnType<AiApiService['buildCvLayout']>>;
  let create: Mock<(name: string, spec: CvLayoutSpec) => ReturnType<SavedCvLayoutsApiService['create']>>;
  let saveDraft: Mock<() => ReturnType<ResumeDraftApiService['saveDraft']>>;

  afterEach(() => vi.useRealTimers());

  beforeEach(() => {
    // Installed before the state service exists, so its autosave debounce runs on fake time.
    vi.useFakeTimers();
    buildCvLayout = vi.fn();
    create = vi.fn((name: string, spec: CvLayoutSpec) => of(saved(name, spec)));
    saveDraft = vi.fn(() => of({ id: 'd1' } as ResumeDraft));
    TestBed.configureTestingModule({
      imports: [AiLayoutBuilderComponent, TranslateModule.forRoot()],
      providers: [
        { provide: AiApiService, useValue: { buildCvLayout } },
        { provide: SavedCvLayoutsApiService, useValue: { create } },
        {
          provide: ResumeDraftApiService,
          useValue: { getDraft: () => of({ id: 'd1', jobId: null } as unknown as ResumeDraft), saveDraft },
        },
      ],
    });
    state = TestBed.inject(ResumeStateService);
    // A loaded draft, so autosave would really fire if the builder wrote to the settings.
    state.loadDraft('d1').subscribe();
    state.updateSettings({ template: 'modern' });
    vi.advanceTimersByTime(AUTOSAVE_DEBOUNCE_MS);
    saveDraft.mockClear();
    fixture = TestBed.createComponent(AiLayoutBuilderComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  function ask(request: string, reply: CvLayoutSpec): void {
    buildCvLayout.mockReturnValueOnce(of(reply));
    component.request.set(request);
    component.send();
    TestBed.tick();
  }

  it('sends the layout in the preview with a refine turn', () => {
    // Bug: a refine turn sends nothing (or the draft's own layout), so "narrower sidebar" builds a
    // new layout from scratch instead of changing the one she is looking at.
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    ask('Narrower sidebar', NARROWER);

    expect(buildCvLayout).toHaveBeenNthCalledWith(1, 'Two columns with a sidebar on the left', null);
    expect(buildCvLayout).toHaveBeenNthCalledWith(2, 'Narrower sidebar', SIDEBAR_LEFT);
    expect(state.previewSettings().layoutSpec).toEqual(NARROWER);
  });

  it('previews the layout without saving the draft or a layout', () => {
    // Bug: the builder writes the spec into the draft's settings, so autosave stores a layout
    // she only looked at, or it is stored as a saved layout before she names it.
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    vi.advanceTimersByTime(AUTOSAVE_DEBOUNCE_MS * 2);

    expect(state.previewSettings().template).toBe('custom');
    expect(state.previewSettings().layoutSpec).toEqual(SIDEBAR_LEFT);
    expect(state.settings().template).toBe('modern');
    expect(saveDraft).not.toHaveBeenCalled();
    expect(create).not.toHaveBeenCalled();
  });

  it('saves the previewed layout through the CV layouts API', () => {
    const emitted: SavedCvLayout[] = [];
    component.saved.subscribe(layout => emitted.push(layout));
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    ask('Narrower sidebar', NARROWER);

    component.name.set('  Sidebar left ');
    component.save();

    expect(create).toHaveBeenCalledExactlyOnceWith('Sidebar left', NARROWER);
    expect(emitted.map(l => l.name)).toEqual(['Sidebar left']);
  });

  it('drops the preview when she discards the layout or the builder closes', () => {
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    component.discard();
    expect(state.previewSettings().template).toBe('modern');

    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    fixture.destroy();
    expect(state.previewSettings().template).toBe('modern');
  });

  it('does not commit the previewed layout when she accepts a style change', () => {
    // Bug: the layout rides in the style panel's proposal slot, so the style panel's Accept (often
    // open beside the builder) writes an unsaved layout into the draft and autosaves it.
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    state.proposeStyle({ lineSpacing: 1.2 });

    state.acceptStyleProposal();

    expect(state.settings().template).toBe('modern');
    expect(state.settings().layoutSpec).toBeUndefined();
    expect(state.previewSettings().layoutSpec).toEqual(SIDEBAR_LEFT);
  });

  it('keeps the previewed layout when an edit to the draft follows', () => {
    // Bug: the preview is cleared by any settings edit while the builder still offers to save it,
    // so she saves a layout she can no longer see.
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);

    state.updateSettings({ lineSpacing: 1.3 });

    expect(state.previewSettings().layoutSpec).toEqual(SIDEBAR_LEFT);
  });

  it('tells her plainly when the layout stays invalid, and keeps the one she had', () => {
    // Bug: a refused reply clears the preview, or is reported as a generic failure.
    ask('Two columns with a sidebar on the left', SIDEBAR_LEFT);
    buildCvLayout.mockReturnValueOnce(throwError(() => new HttpErrorResponse({
      status: 422, error: { code: 'LAYOUT_INVALID' },
    })));
    component.request.set('Make it hexagonal');

    component.send();

    expect(component.notice()).toEqual({ key: 'resumeBuilder.layout.ai.invalid', error: true });
    expect(state.previewSettings().layoutSpec).toEqual(SIDEBAR_LEFT);
    expect(component.spec()).toEqual(SIDEBAR_LEFT);
  });
});

function saved(name: string, spec: CvLayoutSpec): SavedCvLayout {
  return { id: 'new', name, spec, usable: true, createdAt: '2026-12-01T10:00:00Z', updatedAt: '2026-12-01T10:00:00Z' };
}
