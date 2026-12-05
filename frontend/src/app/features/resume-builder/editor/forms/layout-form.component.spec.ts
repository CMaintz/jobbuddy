import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { NEVER, Observable, of } from 'rxjs';
import type { Mock } from 'vitest';
import { CvLayoutSpec } from '../../../../core/models/resume-design.model';
import { ResumeDraftApiService } from '../../services/resume-draft-api.service';
import { ResumeStateService } from '../../services/resume-state.service';
import { type SavedCvLayout, SavedCvLayoutsApiService } from '../../services/saved-cv-layouts-api.service';
import { toResumeDesign } from '../../services/resume-design';
import { LayoutFormComponent } from './layout-form.component';

const SIDEBAR_RIGHT: CvLayoutSpec = {
  columns: 2,
  side: { width: 30, position: 'right', fill: 'tint' },
  sections: { main: ['summary', 'experience'], side: ['skills', 'languages'] },
};

function saved(id: string, spec: CvLayoutSpec | null, usable = true): SavedCvLayout {
  return {
    id,
    name: `Layout ${id}`,
    spec,
    usable,
    createdAt: '2026-11-01T10:00:00Z',
    updatedAt: '2026-11-01T10:00:00Z',
  };
}

describe('LayoutFormComponent saved CV layouts', () => {
  let fixture: ComponentFixture<LayoutFormComponent>;
  let component: LayoutFormComponent;
  let state: ResumeStateService;
  let api: {
    list: () => Observable<SavedCvLayout[]>;
    delete: () => Observable<void>;
    rename: Mock<(id: string, name: string) => Observable<SavedCvLayout>>;
    create: Mock<(name: string, spec: CvLayoutSpec) => Observable<SavedCvLayout>>;
  };

  beforeEach(() => {
    api = {
      list: () => of([saved('a', SIDEBAR_RIGHT), saved('stale', null, false)]),
      delete: () => of(undefined),
      rename: vi.fn((id: string, name: string) => of({ ...saved(id, SIDEBAR_RIGHT), name })),
      create: vi.fn((name: string, spec: CvLayoutSpec) => of({ ...saved('new', spec), name })),
    };
    TestBed.configureTestingModule({
      imports: [LayoutFormComponent, TranslateModule.forRoot()],
      providers: [
        { provide: ResumeDraftApiService, useValue: {} },
        { provide: SavedCvLayoutsApiService, useValue: api },
      ],
    });
    state = TestBed.inject(ResumeStateService);
    fixture = TestBed.createComponent(LayoutFormComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  /** What the preview and the PDF export send to the backend. */
  function design() {
    return toResumeDesign(
      {
        personalInfo: state.displayPersonalInfo(),
        socials: state.displaySocials(),
        data: state.resumeData(),
        settings: state.settings(),
        skillGroups: state.skillGroups(),
      },
      (key) => key
    );
  }

  function activeCards(): number {
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).querySelectorAll('.rb-tpl-card.active').length;
  }

  it('renders the draft in the custom layout with the picked spec', () => {
    // Bug: the spec is copied but the layout stays built-in (or the other way round), so the
    // preview ignores the layout she picked.
    component.pickSaved(component.savedLayouts()[0]);

    expect(design().layout).toBe('custom');
    expect(design().layoutSpec).toEqual(SIDEBAR_RIGHT);
  });

  it('keeps the draft rendering when the layout it uses is deleted', () => {
    // The draft holds its own copy of the spec: deleting the saved layout must not reset the
    // draft to a built-in or leave it custom without a spec.
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const layout = component.savedLayouts()[0];
    component.pickSaved(layout);

    component.deleteSaved(layout);

    expect(component.savedLayouts().map((l) => l.id)).not.toContain('a');
    expect(design().layout).toBe('custom');
    expect(design().layoutSpec).toEqual(SIDEBAR_RIGHT);
  });

  it('does not pick a layout whose stored spec no longer validates', () => {
    state.updateSettings({ template: 'modern' });

    component.pickSaved(component.savedLayouts()[1]);

    expect(design().layout).toBe('modern');
  });

  it('marks the newly saved layout as the one in use', () => {
    // Bug: the draft is not pointed at the new layout, so the "current" card stays and offers
    // to save the same layout again.
    state.updateSettings({ template: 'custom', layoutSpec: { columns: 1 } });

    component.saveCurrent('Single column');

    expect(api.create).toHaveBeenCalledWith('Single column', { columns: 1 });
    expect(component.isSavedActive(component.savedLayouts()[0])).toBe(true);
    expect(component.isUnsavedCustom).toBe(false);
  });

  it('lists a layout built with AI and applies it to the draft', () => {
    // Bug: the saved layout only reaches the picker after a reload, or the draft goes back to its
    // old layout once the builder's preview closes.
    const built = { ...saved('built', SIDEBAR_RIGHT), name: 'From AI' };

    component.layoutBuilt(built);

    expect(component.savedLayouts()[0]).toEqual(built);
    expect(component.isSavedActive(built)).toBe(true);
    expect(design().layoutSpec).toEqual(SIDEBAR_RIGHT);
  });

  it('saves once when she presses Enter again while the save is still running', () => {
    api.create.mockReturnValue(NEVER);
    state.updateSettings({ template: 'custom', layoutSpec: { columns: 1 } });

    component.saveCurrent('Single column');
    component.saveCurrent('Single column');

    expect(api.create).toHaveBeenCalledTimes(1);
  });

  it('renames once when Enter is followed by the blur of the closing input', () => {
    const layout = component.savedLayouts()[0];
    component.renamingId.set(layout.id);

    component.rename(layout, 'Wide sidebar');
    component.rename(layout, 'Wide sidebar');

    expect(api.rename).toHaveBeenCalledTimes(1);
  });

  it('does not rename after Escape, even when the input then blurs', () => {
    const layout = component.savedLayouts()[0];
    component.renamingId.set(layout.id);

    component.cancelRename();
    component.rename(layout, 'Half typed');

    expect(api.rename).not.toHaveBeenCalled();
  });

  it('marks only the built-in as picked after switching back from a saved layout', () => {
    // Bug: the saved card checks savedLayoutId alone, so it stays highlighted next to the built-in.
    component.pickSaved(component.savedLayouts()[0]);
    component.selectTemplate('executive');

    expect(activeCards()).toBe(1);
  });
});
