import { Component, inject, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ResumeStateService } from '../../services/resume-state.service';
import { TranslateModule } from '@ngx-translate/core';
import { ResumeSettings } from '../../models/resume-builder.models';
import { FONT_FAMILIES } from '../../data/font-families';
import { JbToggleComponent } from '../../../../shared/components/jb-toggle/jb-toggle.component';

/** Layouts that print no photo, so the photo settings would change nothing she can see. */
const LAYOUTS_WITHOUT_PHOTO = new Set(['minimal']);

@Component({
  selector: 'app-settings-form',
  imports: [FormsModule, TranslateModule, JbToggleComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './settings-form.component.html',
})
export class SettingsFormComponent {
  private state = inject(ResumeStateService);
  fonts = FONT_FAMILIES;
  presetColors = ['#18324a', '#2563eb', '#16a34a', '#9333ea', '#dc2626', '#ea580c', '#0891b2', '#374151'];
  presetTextColors = ['#111827', '#1f2937', '#374151', '#0f172a', '#292524', '#1e3a5f'];
  get settings() { return this.state.settings(); }
  get showsPhoto(): boolean {
    if (this.settings.template === 'custom') return this.settings.layoutSpec?.header?.photo !== 'none';
    return !LAYOUTS_WITHOUT_PHOTO.has(this.settings.template);
  }
  update(field: string, value: unknown): void {
    this.state.updateSettings({ [field]: value } as Partial<ResumeSettings>);
  }
}
