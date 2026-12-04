import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TranslateModule } from '@ngx-translate/core';
import { of } from 'rxjs';
import { CvLayoutSpec } from '../../../../core/models/resume-design.model';
import { ResumeDraftApiService } from '../../services/resume-draft-api.service';
import { ResumeStateService } from '../../services/resume-state.service';
import { SavedCvLayout, SavedCvLayoutsApiService } from '../../services/saved-cv-layouts-api.service';
import { toResumeDesign } from '../../services/resume-design';
import { LayoutFormComponent } from './layout-form.component';

const SIDEBAR_RIGHT: CvLayoutSpec = {
  columns: 2,
  side: { width: 30, position: 'right', fill: 'tint' },
  sections: { main: ['summary', 'experience'], side: ['skills', 'languages'] },
};

function saved(id: string, spec: CvLayoutSpec | null, usable = true): SavedCvLayout {
  return { id, name: `Layout ${id}`, spec, usable, createdAt: '2026-11-01T10:00:00Z', updatedAt: '2026-11-01T10:00:00Z' };
}

describe('LayoutFormComponent saved CV layouts', () => {
  let fixture: ComponentFixture<LayoutFormComponent>;
  let component: LayoutFormComponent;
  let state: ResumeStateService;
  const api = {
    list: () => of([saved('a', SIDEBAR_RIGHT), saved('stale', null, false)]),
    delete: () => of(undefined),
    rename: (id: string, name: string) => of({ ...saved(id, SIDEBAR_RIGHT), name }),
    create: (name: string, spec: CvLayoutSpec) => of({ ...saved('new', spec), name }),
  };

  beforeEach(() => {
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
    return toResumeDesign({
      personalInfo: state.displayPersonalInfo(),
      socials: state.displaySocials(),
      data: state.resumeData(),
      settings: state.settings(),
      skillGroups: state.skillGroups(),
    }, key => key);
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

    expect(component.savedLayouts().map(l => l.id)).not.toContain('a');
    expect(design().layout).toBe('custom');
    expect(design().layoutSpec).toEqual(SIDEBAR_RIGHT);
  });

  it('does not pick a layout whose stored spec no longer validates', () => {
    state.updateSettings({ template: 'modern' });

    component.pickSaved(component.savedLayouts()[1]);

    expect(design().layout).toBe('modern');
  });

  it('marks only the built-in as picked after switching back from a saved layout', () => {
    // Bug: the saved card checks savedLayoutId alone, so it stays highlighted next to the built-in.
    component.pickSaved(component.savedLayouts()[0]);
    component.selectTemplate('executive');

    expect(activeCards()).toBe(1);
  });
});
