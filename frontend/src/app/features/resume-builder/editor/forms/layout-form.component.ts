import { Component, ElementRef, effect, inject, signal, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CdkDragDrop, DragDropModule, moveItemInArray } from '@angular/cdk/drag-drop';
import { TranslateModule, TranslateService } from '@ngx-translate/core';
import { ResumeStateService } from '../../services/resume-state.service';
import { TemplateType, SectionConfig, SectionTypography } from '../../models/resume-builder.models';
import { FONT_FAMILIES } from '../../data/font-families';
import { SavedCvLayout, SavedCvLayoutsApiService } from '../../services/saved-cv-layouts-api.service';
import { CvLayoutSketchComponent } from '../../shared/cv-layout-sketch.component';
import { AiLayoutBuilderComponent } from './ai-layout-builder.component';
import { NotifyService } from '../../../../shared/services/notify.service';

const TEMPLATES: { type: TemplateType; label: string; description: string }[] = [
  { type: 'classic', label: 'resumeBuilder.layout.tpl.classic.label', description: 'resumeBuilder.layout.tpl.classic.description' },
  { type: 'modern', label: 'resumeBuilder.layout.tpl.modern.label', description: 'resumeBuilder.layout.tpl.modern.description' },
  { type: 'modern-2col', label: 'resumeBuilder.layout.tpl.modern2col.label', description: 'resumeBuilder.layout.tpl.modern2col.description' },
  { type: 'minimal', label: 'resumeBuilder.layout.tpl.minimal.label', description: 'resumeBuilder.layout.tpl.minimal.description' },
  { type: 'executive', label: 'resumeBuilder.layout.tpl.executive.label', description: 'resumeBuilder.layout.tpl.executive.description' },
  { type: 'creative', label: 'resumeBuilder.layout.tpl.creative.label', description: 'resumeBuilder.layout.tpl.creative.description' },
];

/** Sections that can carry typography overrides (resume.typ styles each one on its own). */
const TYPOGRAPHY_SECTIONS: { id: string; label: string }[] = [
  { id: 'header', label: 'resumeBuilder.layout.typoSection.header' },
  { id: 'summary', label: 'resumeBuilder.layout.typoSection.summary' },
  { id: 'experience', label: 'resumeBuilder.layout.typoSection.experience' },
  { id: 'education', label: 'resumeBuilder.layout.typoSection.education' },
  { id: 'projects', label: 'resumeBuilder.layout.typoSection.projects' },
  { id: 'skills', label: 'resumeBuilder.layout.typoSection.skills' },
  { id: 'languages', label: 'resumeBuilder.layout.typoSection.languages' },
  { id: 'certifications', label: 'resumeBuilder.layout.typoSection.certifications' },
  { id: 'strengths', label: 'resumeBuilder.layout.typoSection.strengths' },
  { id: 'socials', label: 'resumeBuilder.layout.typoSection.socials' },
  { id: 'custom', label: 'resumeBuilder.layout.typoSection.custom' },
];

@Component({
  selector: 'app-layout-form',
  imports: [FormsModule, DragDropModule, TranslateModule, CvLayoutSketchComponent, AiLayoutBuilderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './layout-form.component.html',
})
export class LayoutFormComponent {
  private state = inject(ResumeStateService);
  private layoutsApi = inject(SavedCvLayoutsApiService);
  private notify = inject(NotifyService);
  private translate = inject(TranslateService);
  templates = TEMPLATES;
  typographySections = TYPOGRAPHY_SECTIONS;
  fonts = FONT_FAMILIES;
  expandedTypo = signal<string | null>(null);

  /** Her saved CV layouts, most recently changed first. */
  readonly savedLayouts = signal<SavedCvLayout[]>([]);
  /**
   * Until the list has arrived, a draft picked from a saved layout cannot be told from one that
   * was never saved, and offering "save" then would make a duplicate.
   */
  private readonly layoutsLoaded = signal(false);
  readonly renamingId = signal<string | null>(null);
  readonly naming = signal(false);
  readonly saving = signal(false);
  readonly building = signal(false);

  /** The name inputs appear on a click; without focus their Enter, Escape and blur never fire. */
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  constructor() {
    this.layoutsApi.list().subscribe({
      next: layouts => {
        this.savedLayouts.set(layouts);
        this.layoutsLoaded.set(true);
      },
      error: this.notify.onError('resumeBuilder.layout.saved.loadFailed'),
    });
    effect(() => this.nameInput()?.nativeElement.focus());
  }

  get settings() { return this.state.settings(); }
  get leftColumn() { return this.state.settings().leftColumn; }
  get rightColumn() { return this.state.settings().rightColumn; }

  /**
   * Built-in sections are stored with their English default name, so they are labelled by id;
   * anything without a known id keeps its own name (the translate pipe passes it through).
   */
  sectionLabel(section: SectionConfig): string {
    return TYPOGRAPHY_SECTIONS.find(s => s.id === section.id)?.label ?? section.name;
  }

  /** Closes the AI builder too: its preview would otherwise hide the layout she just picked. */
  selectTemplate(type: TemplateType): void {
    this.building.set(false);
    this.state.updateSettings({ template: type });
  }

  /** The draft uses the custom layout, whether or not it still matches a saved one. */
  get isCustom(): boolean { return this.settings.template === 'custom'; }

  /** Custom, but from no saved layout she still has: the card that keeps it visible and savable. */
  get isUnsavedCustom(): boolean {
    return this.isCustom && this.layoutsLoaded() && !this.savedLayouts().some(l => this.isSavedActive(l));
  }

  isSavedActive(layout: SavedCvLayout): boolean {
    return this.isCustom && this.settings.savedLayoutId === layout.id;
  }

  /**
   * Copies the spec onto the draft rather than referencing the saved layout, so renaming,
   * changing or deleting it later never changes or breaks this CV.
   */
  pickSaved(layout: SavedCvLayout): void {
    if (!layout.usable || !layout.spec) return;
    // Its preview would otherwise hide the layout she just picked.
    this.building.set(false);
    this.state.updateSettings({
      template: 'custom', layoutSpec: structuredClone(layout.spec), savedLayoutId: layout.id,
    });
  }

  /** A layout she built with AI and saved: listed with the others and applied to this draft. */
  layoutBuilt(layout: SavedCvLayout): void {
    this.savedLayouts.update(list => [layout, ...list]);
    this.pickSaved(layout);
  }

  saveCurrent(name: string): void {
    const trimmed = name.trim();
    // A second Enter while the first save is on its way would store the layout twice.
    if (!trimmed || this.saving()) return;
    this.saving.set(true);
    this.layoutsApi.create(trimmed, this.settings.layoutSpec ?? {}).subscribe({
      next: layout => {
        this.savedLayouts.update(list => [layout, ...list]);
        this.state.updateSettings({ savedLayoutId: layout.id });
        this.naming.set(false);
        this.saving.set(false);
      },
      error: () => {
        this.saving.set(false);
        this.notify.error('resumeBuilder.layout.saved.saveFailed');
      },
    });
  }

  cancelRename(): void {
    this.renamingId.set(null);
  }

  /**
   * Enter, and the blur that follows when the input goes away, both land here; only the first
   * counts, and Escape clears the id first so its blur cancels instead of saving.
   */
  rename(layout: SavedCvLayout, name: string): void {
    if (this.renamingId() !== layout.id) return;
    const trimmed = name.trim();
    this.renamingId.set(null);
    if (!trimmed || trimmed === layout.name) return;
    this.layoutsApi.rename(layout.id, trimmed).subscribe({
      next: renamed => this.savedLayouts.update(list => list.map(l => l.id === renamed.id ? renamed : l)),
      error: this.notify.onError('resumeBuilder.layout.saved.saveFailed'),
    });
  }

  /** A draft that uses it keeps its own copy of the spec and goes on rendering unchanged. */
  deleteSaved(layout: SavedCvLayout): void {
    const question = this.translate.instant('resumeBuilder.layout.saved.deleteConfirm', { name: layout.name });
    if (!window.confirm(question)) return;
    this.layoutsApi.delete(layout.id).subscribe({
      next: () => this.savedLayouts.update(list => list.filter(l => l.id !== layout.id)),
      error: this.notify.onError('resumeBuilder.layout.saved.deleteFailed'),
    });
  }

  toggleSection(column: 'leftColumn' | 'rightColumn', index: number): void {
    const cols = [...this.state.settings()[column]];
    cols[index] = { ...cols[index], visible: !cols[index].visible };
    this.state.updateLayoutColumn(column, cols);
  }

  drop(column: 'leftColumn' | 'rightColumn', event: CdkDragDrop<SectionConfig[]>): void {
    const cols = [...this.state.settings()[column]];
    moveItemInArray(cols, event.previousIndex, event.currentIndex);
    this.state.updateLayoutColumn(column, cols);
  }

  // ── Per-section typography ────────────────────────────────────

  typo(id: string): SectionTypography {
    return this.state.settings().sectionTypography?.[id] ?? {};
  }

  hasOverrides(id: string): boolean {
    const t = this.typo(id);
    return !!(t.fontFamily || (t.sizeScale && t.sizeScale !== 1) || t.bold || t.italic || t.color);
  }

  setTypo(id: string, patch: Partial<SectionTypography>): void {
    const current = this.state.settings().sectionTypography ?? {};
    this.state.updateSettings({
      sectionTypography: { ...current, [id]: { ...current[id], ...patch } },
    });
  }

  resetTypo(id: string): void {
    const current = { ...(this.state.settings().sectionTypography ?? {}) };
    delete current[id];
    this.state.updateSettings({ sectionTypography: current });
  }
}
